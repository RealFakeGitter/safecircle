package com.buddyapps.safecircle;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.Locale;

/**
 * Shows an official state registry record inside the app, so reading it never closes SafeCircle or
 * loses the person's search. A browser button is still available in the header.
 */
public class RecordActivity extends Activity {
    static final String EXTRA_URL = "url";
    static final String EXTRA_LABEL = "label";
    static final String EXTRA_STATE = "state";

    private WebView web;
    private LinearLayout errorOverlay;
    private TextView errorText;
    private ProgressBar progress;
    private LinearLayout header;
    private LinearLayout errorCard;
    private String url = "";
    private String label = "";

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setupWindow();
        url = safe(getIntent().getStringExtra(EXTRA_URL));
        label = safe(getIntent().getStringExtra(EXTRA_LABEL));
        if (label.isEmpty()) label = RecordParser.hostOf(url);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        // Header: back, title + registry name, and an explicit browser action.
        header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(Ui.BG);
        header.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(Ui.TEXT);
        back.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        back.setBackground(Ui.ripple(this, Color.TRANSPARENT, 0x55E6EDF7, 24, Color.TRANSPARENT, 0));
        back.setOnClickListener(v -> finish());
        back.setContentDescription("Back to registry details");
        header.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.tv(this, "Official record", 18, Ui.TEXT, true);
        titles.addView(title);
        TextView sub = Ui.tv(this, label, 12, Ui.MUTED, false);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subP = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subP.topMargin = Ui.dp(this, 1);
        titles.addView(sub, subP);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = Ui.dp(this, 4);
        tp.rightMargin = Ui.dp(this, 6);
        header.addView(titles, tp);

        TextView browser = Ui.tv(this, "Browser ↗", 13, Ui.TEAL_DARK, true);
        browser.setGravity(Gravity.CENTER);
        browser.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
        browser.setBackground(Ui.ripple(this, Ui.TEAL_LIGHT, 0x4414B8A6, 20, 0x00000000, 0));
        browser.setOnClickListener(v -> Ui.openUrl(this, currentUrl()));
        browser.setContentDescription("Open this record in your browser instead");
        header.addView(browser, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View headerLine = new View(this);
        headerLine.setBackgroundColor(Ui.LINE);
        root.addView(headerLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 1) / 2)));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setMax(100);
        try { progress.setProgressTintList(ColorStateList.valueOf(Ui.TEAL)); } catch (Exception ignored) {}
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 3)));

        FrameLayout content = new FrameLayout(this);
        content.setBackgroundColor(Ui.BG);

        web = new WebView(this);
        web.setBackgroundColor(Ui.BG);
        web.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadsImagesAutomatically(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(false);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(s.getUserAgentString() + " SafeCircle/1.2");
        if (Build.VERSION.SDK_INT >= 33) {
            try { s.setAlgorithmicDarkeningAllowed(false); } catch (Exception ignored) {}
        }
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleNavigation(request == null ? null : request.getUrl());
            }

            @Override
            public void onPageStarted(WebView view, String u, Bitmap favicon) {
                if (u != null && !u.startsWith("about:")) {
                    progress.setVisibility(View.VISIBLE);
                    hideError();
                }
            }

            @Override
            public void onPageFinished(WebView view, String u) {
                progress.setVisibility(View.GONE);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    progress.setVisibility(View.GONE);
                    String desc = error == null || error.getDescription() == null ? "" : String.valueOf(error.getDescription());
                    showError("Couldn't load this official record" + (desc.isEmpty() ? "." : " (" + desc + ").")
                            + " The registry may be temporarily down or blocking in-app browsers. Try again, or open the record in your browser.");
                }
            }
        });
        content.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Error overlay (dark, matching the rest of the app)
        errorOverlay = new LinearLayout(this);
        errorOverlay.setOrientation(LinearLayout.VERTICAL);
        errorOverlay.setGravity(Gravity.CENTER);
        errorOverlay.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18));
        errorOverlay.setBackgroundColor(Ui.BG);
        errorOverlay.setVisibility(View.GONE);
        errorOverlay.setClickable(true);
        errorCard = Ui.card(this, 18);
        errorCard.addView(Ui.label(this, "Official record", Ui.TEAL));
        errorText = Ui.tv(this, "", 14, Ui.TEXT_2, false);
        errorText.setLineSpacing(Ui.dp(this, 2), 1.14f);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ep.topMargin = Ui.dp(this, 9);
        errorCard.addView(errorText, ep);
        TextView retry = Ui.button(this, "Try again", "secondary");
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = Ui.dp(this, 14);
        retry.setOnClickListener(v -> load());
        errorCard.addView(retry, rp);
        TextView openBrowser = Ui.button(this, "Open in browser", "navy");
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = Ui.dp(this, 8);
        openBrowser.setOnClickListener(v -> Ui.openUrl(this, currentUrl()));
        errorCard.addView(openBrowser, bp);
        errorOverlay.addView(errorCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(errorOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        applyInsets(root, content);

        if (url.isEmpty()) {
            showError("This result doesn't include a link to an official record. You can search NSOPW.gov in your browser instead.");
        } else {
            load();
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }

    private String currentUrl() {
        String live = null;
        try { live = web == null ? null : web.getUrl(); } catch (Exception ignored) {}
        if (live != null && (live.startsWith("https://") || live.startsWith("http://"))) return live;
        return url;
    }

    private void load() {
        if (url.isEmpty()) return;
        hideError();
        progress.setVisibility(View.VISIBLE);
        try {
            web.loadUrl(url);
        } catch (Exception e) {
            progress.setVisibility(View.GONE);
            showError("Couldn't open this official record. Try again, or open it in your browser.");
        }
    }

    private boolean handleNavigation(Uri uri) {
        if (uri == null) return false;
        String u = uri.toString();
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.US);
        if (scheme.equals("http") || scheme.equals("https")) {
            String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.US);
            // WebView can't display PDFs; hand those to a real browser / PDF viewer.
            if (path.endsWith(".pdf") || path.endsWith(".doc") || path.endsWith(".docx")) {
                Ui.openUrl(this, u);
                return true;
            }
            return false; // keep normal links inside the in-app viewer
        }
        // tel:, mailto:, intent: and similar links go to the system handler.
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (Exception ignored) {}
        return true;
    }

    private void showError(String message) {
        errorText.setText(message);
        errorOverlay.setVisibility(View.VISIBLE);
        try { web.setVisibility(View.INVISIBLE); } catch (Exception ignored) {}
    }

    private void hideError() {
        errorOverlay.setVisibility(View.GONE);
        try { web.setVisibility(View.VISIBLE); } catch (Exception ignored) {}
    }

    private void setupWindow() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 29) {
            try { w.getDecorView().setForceDarkAllowed(false); } catch (Exception ignored) {}
        }
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) w.setNavigationBarContrastEnforced(false);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getDecorView().getWindowInsetsController();
            if (c != null) {
                c.setSystemBarsAppearance(0,
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS | WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
            }
        } else {
            try { w.getDecorView().setSystemUiVisibility(0); } catch (Exception ignored) {}
        }
    }

    private void applyInsets(View root, View content) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                top = bars.top;
                bottom = bars.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            header.setPadding(Ui.dp(this, 8), top + Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            content.setPadding(0, 0, 0, bottom);
            return insets;
        });
        root.requestApplyInsets();
    }

    @Override
    public void onBackPressed() {
        if (web != null) {
            try {
                if (web.canGoBack()) {
                    web.goBack();
                    return;
                }
            } catch (Exception ignored) {}
        }
        super.onBackPressed();
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            if (web != null) {
                web.onResume();
                web.resumeTimers();
            }
        } catch (Exception ignored) {}
    }

    @Override
    protected void onPause() {
        try {
            if (web != null) web.onPause();
        } catch (Exception ignored) {}
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        try {
            if (web != null) {
                web.stopLoading();
                web.setWebViewClient(new WebViewClient());
                web.removeAllViews();
                web.destroy();
                web = null;
            }
        } catch (Exception ignored) {}
        super.onDestroy();
    }
}
