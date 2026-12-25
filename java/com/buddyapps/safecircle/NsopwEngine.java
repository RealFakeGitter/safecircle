package com.buddyapps.safecircle;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONObject;

/**
 * Runs the official NSOPW search page in a WebView and asks its own JavaScript to call the
 * NSOPW search service. This keeps requests same-origin with www.nsopw.gov and lets the page's
 * normal browser checks complete, while the app only ever talks to the official service.
 */
final class NsopwEngine {
    interface Listener {
        void onReady();
        void onError(String message);
        void onResult(String id, int httpStatus, String body);
    }

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WebView web;
    private boolean ready;
    private boolean destroyed;
    private boolean reloadScheduled;
    private int failedAttempts;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    NsopwEngine(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        createWebView();
    }

    WebView getView() {
        return web;
    }

    private void createWebView() {
        WebView w = new WebView(context);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            try { w.setForceDarkAllowed(false); } catch (Exception ignored) {}
        }
        w.setBackgroundColor(Color.TRANSPARENT);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        // A plain mobile browser identification works better with the federal site's CDN than a "wv" WebView token.
        try {
            String ua = s.getUserAgentString();
            if (ua != null) s.setUserAgentString(ua.replace("; wv", ""));
        } catch (Exception ignored) {}
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(w, true);
        w.addJavascriptInterface(new Bridge(), "SCBridge");
        w.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                if (!destroyed) injectReadinessPoll();
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (!destroyed && request != null && request.isForMainFrame()) {
                    scheduleReconnect(2500);
                }
            }
        });
        w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        // 1x1 and effectively transparent: it exists to run the page's JS, not to be seen.
        w.setAlpha(0.01f);
        w.setLayoutParams(new FrameLayout.LayoutParams(1, 1));
        w.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        w.setFocusable(false);
        w.setClickable(false);
        web = w;
        try {
            w.onResume();
            w.resumeTimers();
        } catch (Exception ignored) {}
        w.loadUrl(Registry.NSOPW_URL);
    }

    private void injectReadinessPoll() {
        if (web == null || destroyed) return;
        String js = "(function(){"
                + "if (window.__scPoll) return;"
                + "var tries=0;"
                + "window.__scPoll=setInterval(function(){"
                + "tries++;"
                + "if (typeof window.NSOPWForm === 'object' && document.getElementById('firstname')) {"
                + "clearInterval(window.__scPoll); window.__scPoll=null;"
                + "if (!window.__scReady) { window.__scReady=true;"
                + "window.__scCall=function(id, body){"
                + "fetch('" + Registry.API_URL + "',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)})"
                + ".then(function(r){return r.text().then(function(t){"
                + "if(t.length>4000000)t=t.substring(0,4000000);"
                + "SCBridge.onResult(id, r.status, t);"
                + "});})"
                + ".catch(function(e){SCBridge.onResult(id,0,String(e&&e.message?e.message:e));});"
                + "};"
                + "SCBridge.onReady();"
                + "}"
                + "} else if (tries>44) { clearInterval(window.__scPoll); window.__scPoll=null; SCBridge.onNotReady(); }"
                + "},500);"
                + "})();";
        web.evaluateJavascript(js, null);
    }

    private void scheduleReconnect(long delayMs) {
        if (destroyed || ready || reloadScheduled) return;
        reloadScheduled = true;
        main.postDelayed(new Runnable() {
            @Override public void run() {
                reloadScheduled = false;
                if (destroyed || ready) return;
                failedAttempts++;
                if (failedAttempts <= 3) reload();
                else listener.onError("Couldn't connect to NSOPW.");
            }
        }, delayMs);
    }

    void reload() {
        if (destroyed || web == null) return;
        ready = false;
        reloadScheduled = false;
        try {
            web.stopLoading();
            web.loadUrl(Registry.NSOPW_URL);
            web.resumeTimers();
        } catch (Exception ignored) {}
    }

    void call(String id, JSONObject body) {
        if (destroyed || web == null || !ready) {
            listener.onResult(id, 0, "Engine not ready");
            return;
        }
        String js = "(window.__scCall ? window.__scCall(" + JSONObject.quote(id) + "," + body.toString()
                + ") : SCBridge.onResult(" + JSONObject.quote(id) + ",0,'Engine not ready'));";
        try {
            web.evaluateJavascript(js, null);
        } catch (Exception e) {
            listener.onResult(id, 0, "Engine error");
        }
    }

    boolean isReady() {
        return ready && !destroyed;
    }

    void destroy() {
        if (destroyed) return;
        destroyed = true;
        ready = false;
        main.removeCallbacksAndMessages(null);
        WebView w = web;
        web = null;
        if (w != null) {
            try {
                w.stopLoading();
                w.loadUrl("about:blank");
                w.removeJavascriptInterface("SCBridge");
                w.clearHistory();
                w.removeAllViews();
                w.destroy();
            } catch (Exception ignored) {}
        }
    }

    private final class Bridge {
        @JavascriptInterface public void onReady() {
            main.post(new Runnable() {
                @Override public void run() {
                    if (destroyed) return;
                    ready = true;
                    failedAttempts = 0;
                    reloadScheduled = false;
                    listener.onReady();
                }
            });
        }

        @JavascriptInterface public void onNotReady() {
            main.post(new Runnable() {
                @Override public void run() {
                    if (destroyed || ready) return;
                    scheduleReconnect(1500);
                }
            });
        }

        @JavascriptInterface public void onResult(final String id, final int status, final String body) {
            main.post(new Runnable() {
                @Override public void run() {
                    if (destroyed) return;
                    listener.onResult(id == null ? "" : id, status, body == null ? "" : body);
                }
            });
        }
    }
}
