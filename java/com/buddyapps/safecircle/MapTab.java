package com.buddyapps.safecircle;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.location.Address;
import android.location.Geocoder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Leaflet map (bundled assets) with official NSOPW radius scans and result mapping. */
final class MapTab implements MainActivity.TabPage {
    private static final long GATE_MS = 20_000L;
    private static final int MAX_MARKERS = 450;

    private final MainActivity activity;
    private final LinearLayout root;
    private final EditText placeInput;
    private final TextView statusText;
    private final TextView warnText;
    private final LinearLayout statusBox;
    private final TextView[] chips = new TextView[3];
    private final int[] chipMiles = {1, 2, 3};
    private final TextView locateBtn;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService geocodePool = Executors.newSingleThreadExecutor();
    private final Pattern coordPattern = Pattern.compile("^\\s*(-?\\d{1,2}(?:\\.\\d+)?)\\s*,\\s*(-?\\d{1,3}(?:\\.\\d+)?)\\s*$");

    private WebView web;
    private boolean mapReady;
    private boolean destroyed;
    private int radius = 1;
    private String sceneJson;
    private int markerCount;
    private final HashMap<String, String> photoCache = new HashMap<>();
    private final HashSet<String> photoPending = new HashSet<>();

    private boolean engineOk;
    private boolean pendingScan;
    private boolean querying;
    private String activeId;
    private int seq;
    private double pendLat, pendLng;
    private String pendLabel = "";
    private int pendRadius = 1;
    private double scanLat, scanLng;
    private String scanLabel = "";
    private int scanRadius = 1;
    private boolean hasCenter;
    private double centerLat, centerLng;
    private String centerLabel = "";
    private int geoSeq;
    private boolean locating;

    private final Runnable scanRunnable = new Runnable() {
        @Override public void run() {
            startPendingScan();
        }
    };

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    MapTab(MainActivity activity) {
        this.activity = activity;
        Context c = activity;

        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        // Controls
        LinearLayout controls = new LinearLayout(c);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setBackgroundColor(Ui.CARD);
        controls.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
        controls.setElevation(Ui.dp(c, 2));

        LinearLayout row1 = new LinearLayout(c);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        placeInput = Ui.textInput(c, "City, State or ZIP");
        placeInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        placeInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                onMapAreaClicked();
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ip.rightMargin = Ui.dp(c, 8);
        row1.addView(placeInput, ip);
        TextView mapBtn = Ui.button(c, "Map area", "primary");
        mapBtn.setTextSize(14);
        mapBtn.setPadding(Ui.dp(c, 14), Ui.dp(c, 11), Ui.dp(c, 14), Ui.dp(c, 11));
        mapBtn.setOnClickListener(v -> onMapAreaClicked());
        row1.addView(mapBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        controls.addView(row1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout row2 = new LinearLayout(c);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams r2p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2p.topMargin = Ui.dp(c, 8);
        TextView rl = Ui.tv(c, "Radius", 12.5f, Ui.MUTED, true);
        row2.addView(rl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView chip = Ui.tv(c, chipMiles[i] + " mi", 12.5f, Ui.TEXT_2, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Ui.dp(c, 11), Ui.dp(c, 7), Ui.dp(c, 11), Ui.dp(c, 7));
            LinearLayout.LayoutParams cip = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cip.leftMargin = Ui.dp(c, 6);
            chip.setOnClickListener(v -> onChipClicked(idx));
            row2.addView(chip, cip);
            chips[i] = chip;
        }
        row2.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1f));
        locateBtn = Ui.tv(c, "Use my location", 12.5f, Ui.NAVY, true);
        locateBtn.setGravity(Gravity.CENTER);
        locateBtn.setPadding(Ui.dp(c, 10), Ui.dp(c, 7), Ui.dp(c, 10), Ui.dp(c, 7));
        locateBtn.setBackground(Ui.ripple(c, Ui.CARD, 0x3314B8A6, 10, Ui.LINE_2, 1));
        locateBtn.setOnClickListener(v -> useMyLocation());
        LinearLayout.LayoutParams lbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lbp.leftMargin = Ui.dp(c, 6);
        row2.addView(locateBtn, lbp);
        controls.addView(row2, r2p);
        root.addView(controls, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Status strip
        statusBox = new LinearLayout(c);
        statusBox.setOrientation(LinearLayout.VERTICAL);
        statusBox.setPadding(Ui.dp(c, 12), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8));
        statusBox.setBackgroundColor(Ui.TEAL_LIGHT);
        statusText = Ui.tv(c, "", 12.5f, Ui.TEAL_DARK, false);
        statusText.setLineSpacing(0, 1.1f);
        statusBox.addView(statusText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        warnText = Ui.tv(c, "", 12, Ui.AMBER, false);
        warnText.setLineSpacing(0, 1.1f);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = Ui.dp(c, 5);
        warnText.setVisibility(View.GONE);
        statusBox.addView(warnText, wlp);
        statusBox.setOnClickListener(v -> {
            if (!engineOk && pendingScan && !querying) {
                setStatus("Reconnecting to NSOPW…", Ui.BLUE_BG, Ui.BLUE);
                setWarn("");
                activity.retryEngine();
            }
        });
        root.addView(statusBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Map
        FrameLayout mapWrap = new FrameLayout(c);
        mapWrap.setBackgroundColor(Ui.BG);
        web = new WebView(c);
        if (Build.VERSION.SDK_INT >= 29) {
            try { web.setForceDarkAllowed(false); } catch (Exception ignored) {}
        }
        web.setBackgroundColor(Ui.BG);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        web.addJavascriptInterface(new MapBridge(), "AndroidMap");
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                if (destroyed) return;
                mapReady = true;
                pushScene();
            }
        });
        mapWrap.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(mapWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        web.loadUrl("file:///android_asset/map.html");

        setStatus("Search for a place or use your location to scan for registered addresses.", Ui.BLUE_BG, Ui.BLUE);
        setWarn("");
        refreshChips();
    }

    @Override public View view() { return root; }

    @Override public void onShown() {
        try {
            if (web != null) {
                web.onResume();
                web.resumeTimers();
            }
        } catch (Exception ignored) {}
        handler.postDelayed(() -> {
            if (destroyed) return;
            pushScene();
            if (web != null) {
                try {
                    web.evaluateJavascript("(function(){window.dispatchEvent(new Event('resize'));})();", null);
                } catch (Exception ignored) {}
            }
        }, 160L);
    }

    @Override public void onHidden() {
        hideKeyboard();
    }

    @Override public void onEngineReady() {
        engineOk = true;
        if (pendingScan && !querying) {
            handler.removeCallbacks(scanRunnable);
            handler.post(scanRunnable);
        }
    }

    @Override public void onEngineError(String message) {
        engineOk = false;
        if (pendingScan && !querying) {
            setStatus("Can't reach NSOPW. Tap here to retry the scan.", Ui.RED_BG, Ui.RED);
        }
    }

    private void setStatus(String text, int bg, int fg) {
        statusBox.setBackgroundColor(bg);
        statusText.setTextColor(fg);
        statusText.setText(text);
    }

    private void setWarn(String text) {
        if (text == null || text.trim().isEmpty()) {
            warnText.setVisibility(View.GONE);
            warnText.setText("");
        } else {
            warnText.setText(text.trim());
            warnText.setVisibility(View.VISIBLE);
        }
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            View f = activity.getCurrentFocus();
            if (imm != null && f != null) imm.hideSoftInputFromWindow(f.getWindowToken(), 0);
        } catch (Exception ignored) {}
    }

    private void refreshChips() {
        for (int i = 0; i < chips.length; i++) {
            boolean sel = chipMiles[i] == radius;
            chips[i].setTextColor(sel ? Ui.ON_ACCENT : Ui.TEXT_2);
            chips[i].setBackground(Ui.ripple(activity, sel ? Ui.TEAL : Ui.FIELD, 0x4414B8A6, 18,
                    sel ? Ui.TEAL : Ui.LINE_2, 1));
        }
    }

    private void onChipClicked(int idx) {
        int newRadius = chipMiles[idx];
        if (newRadius == radius) return;
        if (querying) {
            Ui.toast(activity, "Wait for the current scan to finish.");
            return;
        }
        radius = newRadius;
        refreshChips();
        if (hasCenter) {
            scanArea(centerLat, centerLng, centerLabel, radius);
        }
    }

    private void onMapAreaClicked() {
        hideKeyboard();
        if (querying) {
            Ui.toast(activity, "A scan is already running.");
            return;
        }
        String q = placeInput.getText() == null ? "" : placeInput.getText().toString().trim();
        if (q.isEmpty()) {
            setStatus("Enter a city, state, ZIP, or coordinates like 39.74, -104.99.", Ui.RED_BG, Ui.RED);
            setWarn("");
            return;
        }
        final int mySeq = ++geoSeq;
        Matcher m = coordPattern.matcher(q);
        if (m.matches()) {
            try {
                double lat = Double.parseDouble(m.group(1));
                double lng = Double.parseDouble(m.group(2));
                if (lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180) {
                    scanArea(lat, lng, String.format(Locale.US, "%.3f, %.3f", lat, lng), radius);
                    return;
                }
            } catch (Exception ignored) {}
        }
        setStatus("Finding \"" + q + "\"…", Ui.BLUE_BG, Ui.BLUE);
        setWarn("");
        final String query = q;
        geocodePool.execute(() -> {
            final List<Address> found;
            try {
                Geocoder geocoder = new Geocoder(activity, Locale.US);
                found = geocoder.getFromLocationName(query, 3);
            } catch (Exception e) {
                handler.post(() -> {
                    if (destroyed || mySeq != geoSeq) return;
                    setStatus("Couldn't look up that place. Check your connection, or enter coordinates like 39.74, -104.99.", Ui.RED_BG, Ui.RED);
                });
                return;
            }
            handler.post(() -> {
                if (destroyed || mySeq != geoSeq) return;
                if (found == null || found.isEmpty()) {
                    setStatus("Couldn't find \"" + query + "\". Try \"City, State\" or a ZIP code, or use your location.", Ui.RED_BG, Ui.RED);
                    return;
                }
                Address pick = found.get(0);
                for (Address a : found) {
                    if ("US".equalsIgnoreCase(a.getCountryCode())) { pick = a; break; }
                }
                String label = placeLabel(pick, query);
                scanArea(pick.getLatitude(), pick.getLongitude(), label, radius);
            });
        });
    }

    private static String placeLabel(Address a, String fallback) {
        String city = a.getLocality();
        if (city == null || city.isEmpty()) city = a.getSubAdminArea();
        if (city == null || city.isEmpty()) city = a.getFeatureName();
        String state = a.getAdminArea();
        if (state == null) state = "";
        StringBuilder sb = new StringBuilder();
        if (city != null && !city.isEmpty()) sb.append(Registry.titleCase(city));
        if (!state.isEmpty() && !state.equalsIgnoreCase(city == null ? "" : city)) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(state);
        }
        if (sb.length() == 0) return fallback;
        return sb.toString();
    }

    private void useMyLocation() {
        if (querying) {
            Ui.toast(activity, "A scan is already running.");
            return;
        }
        activity.ensurePermissions(false, this::locateAndScan);
    }

    private void locateAndScan() {
        if (destroyed || locating) return;
        locating = true;
        setStatus("Getting your location…", Ui.BLUE_BG, Ui.BLUE);
        setWarn("");
        locateBtn.setAlpha(0.6f);
        LocationHelper.getCurrent(activity, new LocationHelper.Callback() {
            @Override public void onLocation(double lat, double lng, float accuracyM) {
                locating = false;
                locateBtn.setAlpha(1f);
                if (destroyed) return;
                scanArea(lat, lng, "Your location", radius);
            }

            @Override public void onError(String message) {
                locating = false;
                locateBtn.setAlpha(1f);
                if (destroyed) return;
                setStatus(message, Ui.RED_BG, Ui.RED);
                setWarn("");
            }
        });
    }

    /** Starts (or queues) a radius scan around a point. */
    void scanArea(double lat, double lng, String label, int requestedRadius) {
        if (destroyed) return;
        if (querying) {
            setStatus("A scan is already running. Try again when it finishes.", Ui.RED_BG, Ui.RED);
            return;
        }
        if (label == null || label.trim().isEmpty()) label = "Search point";
        radius = Math.max(1, Math.min(3, requestedRadius));
        pendRadius = radius;
        refreshChips();
        pendLat = lat;
        pendLng = lng;
        pendLabel = label.trim();
        pendingScan = true;
        setWarn("");
        startPendingScan();
    }

    private void startPendingScan() {
        if (destroyed || !pendingScan || querying) return;
        if (!activity.isEngineReady()) {
            engineOk = false;
            setStatus("Connecting to NSOPW… the scan of " + pendLabel + " will start automatically.", Ui.BLUE_BG, Ui.BLUE);
            return;
        }
        engineOk = true;
        long wait = ApiClock.remainingMs(activity, GATE_MS);
        if (wait > 0) {
            long secs = (wait + 999) / 1000;
            setStatus("Registry rate limit — scanning within " + Registry.radiusLabel(pendRadius) + " of " + pendLabel + " in " + secs + "s…", Ui.BLUE_BG, Ui.BLUE);
            handler.removeCallbacks(scanRunnable);
            handler.postDelayed(scanRunnable, wait + 500L);
            return;
        }
        try {
            JSONObject body = new JSONObject();
            body.put("latitude", pendLat);
            body.put("longitude", pendLng);
            body.put("distance", pendRadius);
            body.put("clientIp", "");
            if (!ApiClock.tryAcquire(activity, GATE_MS)) {
                handler.removeCallbacks(scanRunnable);
                handler.postDelayed(scanRunnable, 1500L);
                return;
            }
            seq++;
            activeId = "map-" + seq;
            scanningSetup(pendLat, pendLng, pendLabel, pendRadius);
            querying = true;
            pendingScan = false;
            setStatus("Scanning within " + Registry.radiusLabel(scanRadius) + " of " + scanLabel + "…", Ui.BLUE_BG, Ui.BLUE);
            if (!activity.callEngine(activeId, body)) {
                querying = false;
                activeId = null;
                pendingScan = true;
                engineOk = false;
                setStatus("Connecting to NSOPW… the scan will start automatically.", Ui.BLUE_BG, Ui.BLUE);
            }
        } catch (Exception e) {
            querying = false;
            activeId = null;
            setStatus("Couldn't start the scan. Try again.", Ui.RED_BG, Ui.RED);
        }
    }

    private void scanningSetup(double lat, double lng, String label, int r) {
        scanLat = lat;
        scanLng = lng;
        scanLabel = label;
        scanRadius = r;
    }

    public void onResult(String id, int httpStatus, String body) {
        if (activeId == null || !activeId.equals(id)) return;
        activeId = null;
        querying = false;

        Registry.Result result;
        try {
            result = Registry.parseSearch(body, scanLat, scanLng);
        } catch (Exception e) {
            String m = e.getMessage() == null ? "" : e.getMessage();
            if (httpStatus == 429 || m.contains("429") || m.contains("slow down")) {
                setStatus(Registry.errorForStatus(429), Ui.RED_BG, Ui.RED);
            } else if (m.startsWith("The registry") || m.startsWith("NSOPW") || m.startsWith("Enter") || m.startsWith("One of") || m.startsWith("That")) {
                setStatus(m, Ui.RED_BG, Ui.RED);
            } else if (httpStatus >= 500) {
                setStatus("NSOPW is having trouble right now (" + httpStatus + "). Try again shortly.", Ui.RED_BG, Ui.RED);
            } else {
                setStatus("Couldn't get results from NSOPW. Check your connection and try again.", Ui.RED_BG, Ui.RED);
            }
            setWarn("");
            return;
        }

        // If the wider search hits the registry's record cap, fall back to a 1-mile scan.
        if (result.hasTooMany && scanRadius > 1) {
            radius = 1;
            refreshChips();
            pendLat = scanLat;
            pendLng = scanLng;
            pendLabel = scanLabel;
            pendRadius = 1;
            pendingScan = true;
            long wait = ApiClock.remainingMs(activity, GATE_MS);
            long secs = (wait + 999) / 1000;
            setWarn(result.warningText);
            setStatus("Too many records at " + Registry.radiusLabel(scanRadius) + " for some registries. Retrying at 1 mi"
                    + (secs > 0 ? " in " + secs + "s…" : "…"), Ui.AMBER_BG, Ui.AMBER);
            handler.removeCallbacks(scanRunnable);
            handler.postDelayed(scanRunnable, wait + 600L);
            return;
        }

        hasCenter = true;
        centerLat = scanLat;
        centerLng = scanLng;
        centerLabel = scanLabel;
        pendRadius = scanRadius;
        radius = scanRadius;
        refreshChips();

        JSONArray markers = new JSONArray();
        int count = 0;
        for (Registry.Person p : result.people) {
            Registry.Loc loc = p.nearestLoc != null ? p.nearestLoc : p.primaryLocation();
            if (loc == null || !loc.hasGeo()) continue;
            if (count >= MAX_MARKERS) break;
            JSONObject m = markerFor(p, loc, "Age " + (p.age > 0 ? String.valueOf(p.age) : "not listed")
                    + "  ·  " + p.genderLabel() + "  ·  " + Registry.distanceLabel(p.nearestMi) + " away");
            if (m != null) {
                markers.put(m);
                count++;
            }
        }

        JSONObject scene = new JSONObject();
        try {
            JSONObject center = new JSONObject();
            center.put("lat", scanLat);
            center.put("lng", scanLng);
            scene.put("center", center);
            scene.put("centerLabel", scanLabel);
            scene.put("radiusMi", scanRadius);
            scene.put("markers", markers);
            setScene(scene);
        } catch (Exception ignored) {}

        String summary;
        if (count == 0) {
            summary = "No mapped registered addresses within " + Registry.radiusLabel(scanRadius) + " of " + scanLabel + ".";
        } else {
            summary = count + " registered address" + (count == 1 ? "" : "es") + " within " + Registry.radiusLabel(scanRadius) + " of " + scanLabel + ".";
            if (result.truncated || count >= MAX_MARKERS) summary += " Showing the nearest " + count + ".";
            summary += " Tap a marker for details.";
        }
        setStatus(summary, Ui.TEAL_LIGHT, Ui.TEAL_DARK);
        setWarn(result.warningText == null ? "" : result.warningText);
    }

    private JSONObject markerFor(Registry.Person p, Registry.Loc loc, String meta) {
        try {
            JSONObject m = new JSONObject();
            m.put("title", p.displayName());
            m.put("meta", meta);
            m.put("typeLabel", loc.typeLabel());
            m.put("line1", loc.line1());
            m.put("line2", loc.line2());
            m.put("uri", p.uri == null ? "" : p.uri);
            m.put("absconder", p.absconder);
            m.put("photo", p.imageUri == null ? "" : p.imageUri);
            m.put("lat", loc.lat);
            m.put("lng", loc.lng);
            return m;
        } catch (Exception e) {
            return null;
        }
    }

    /** Shows all mapped locations for one selected person. */
    void showPerson(String personJson) {
        if (destroyed) return;
        Registry.Person p;
        try {
            p = Registry.Person.fromJson(new JSONObject(personJson));
        } catch (Exception e) {
            return;
        }
        JSONArray markers = new JSONArray();
        for (Registry.Loc loc : p.locations) {
            if (!loc.hasGeo()) continue;
            JSONObject m = markerFor(p, loc, "Age " + (p.age > 0 ? String.valueOf(p.age) : "not listed") + "  ·  " + p.genderLabel());
            if (m != null) markers.put(m);
        }
        if (markers.length() == 0) {
            setStatus("This record doesn't include map coordinates. The official record may have more location details.", Ui.AMBER_BG, Ui.AMBER);
            setWarn("");
            return;
        }
        try {
            JSONObject scene = new JSONObject();
            scene.put("center", JSONObject.NULL);
            scene.put("radiusMi", 0);
            scene.put("markers", markers);
            setScene(scene);
        } catch (Exception ignored) {}
        hasCenter = false;
        setStatus("Showing " + markers.length() + " mapped location" + (markers.length() == 1 ? "" : "s")
                + " for " + p.displayName() + ". Tap a marker for details or the official record.", Ui.TEAL_LIGHT, Ui.TEAL_DARK);
        setWarn("");
    }

    /** Shows mapped locations for name-search results. */
    void showPeople(ArrayList<Registry.Person> people) {
        if (destroyed || people == null) return;
        JSONArray markers = new JSONArray();
        int mappedPeople = 0;
        int total = 0;
        for (Registry.Person p : people) {
            if (!p.hasGeo()) continue;
            boolean added = false;
            for (Registry.Loc loc : p.locations) {
                if (!loc.hasGeo()) continue;
                if (markers.length() >= MAX_MARKERS) break;
                JSONObject m = markerFor(p, loc, "Age " + (p.age > 0 ? String.valueOf(p.age) : "not listed") + "  ·  " + p.genderLabel());
                if (m != null) {
                    markers.put(m);
                    added = true;
                    total++;
                }
            }
            if (added) mappedPeople++;
        }
        if (markers.length() == 0) {
            setStatus("None of these results include map coordinates. Open a result to see its official record.", Ui.AMBER_BG, Ui.AMBER);
            setWarn("");
            return;
        }
        try {
            JSONObject scene = new JSONObject();
            scene.put("center", JSONObject.NULL);
            scene.put("radiusMi", 0);
            scene.put("markers", markers);
            setScene(scene);
        } catch (Exception ignored) {}
        hasCenter = false;
        String summary = "Showing " + total + " mapped location" + (total == 1 ? "" : "s") + " for " + mappedPeople
                + " of " + people.size() + " search results with coordinates. Tap a marker for details.";
        if (markers.length() >= MAX_MARKERS) summary += " Only the first " + MAX_MARKERS + " locations are shown.";
        setStatus(summary, Ui.TEAL_LIGHT, Ui.TEAL_DARK);
        setWarn("");
    }

    private void setScene(JSONObject scene) {
        JSONObject copy;
        try {
            copy = new JSONObject(scene.toString());
            copy.put("center", scene.isNull("center") ? JSONObject.NULL : scene.opt("center"));
            JSONArray ms = scene.optJSONArray("markers");
            copy.put("markers", ms == null ? new JSONArray() : ms);
            sceneJson = copy.toString();
        } catch (Exception e) {
            sceneJson = scene.toString();
        }
        markerCount = 0;
        pushScene();
    }

    private void pushScene() {
        if (destroyed || !mapReady || sceneJson == null || web == null) return;
        String safe = sceneJson.replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
        String js = "(function(){try{if(window.SCMap){window.SCMap.setScene(" + safe + ");}}catch(e){}})();";
        try {
            web.evaluateJavascript(js, null);
        } catch (Exception ignored) {}
    }

    @Override
    public void destroy() {
        destroyed = true;
        handler.removeCallbacksAndMessages(null);
        geocodePool.shutdownNow();
        web = null;
        sceneJson = null;
    }

    private final class MapBridge {
        @JavascriptInterface
        public void openUri(final String uri) {
            activity.runOnUiThread(() -> {
                if (destroyed || uri == null) return;
                String u = uri.trim();
                if (u.startsWith("https://") || u.startsWith("http://")) Ui.openUrl(activity, u);
            });
        }

        @JavascriptInterface
        public void onSceneShown(int count) {
            markerCount = count;
        }

        @JavascriptInterface
        public void requestPhoto(final String pid, final String url) {
            if (pid == null || pid.isEmpty()) return;
            final String clean = PhotoLoader.normalizeUrl(url);
            if (clean.isEmpty()) {
                deliverPhoto(pid, "");
                return;
            }
            activity.runOnUiThread(() -> {
                if (destroyed) return;
                String cached = photoCache.get(clean);
                if (cached != null) {
                    deliverPhoto(pid, cached);
                    return;
                }
                final String key = pid + "|" + clean;
                synchronized (photoPending) {
                    if (!photoPending.add(key)) return;
                }
                PhotoLoader.get(activity).loadThumb(clean, bmp -> {
                    String encoded = bmp == null ? null : thumbnailDataUrl(bmp);
                    synchronized (photoPending) { photoPending.remove(key); }
                    if (destroyed) return;
                    if (encoded == null) {
                        deliverPhoto(pid, "");
                        return;
                    }
                    photoCache.put(clean, encoded);
                    deliverPhoto(pid, encoded);
                });
            });
        }
    }

    private void deliverPhoto(String pid, String dataUrl) {
        WebView w = web;
        if (destroyed || w == null) return;
        String js = "(function(){try{if(window.SCMap&&window.SCMap.setPhoto){window.SCMap.setPhoto("
                + JSONObject.quote(pid) + "," + JSONObject.quote(dataUrl) + ");}}catch(e){}})();";
        try { w.evaluateJavascript(js, null); } catch (Exception ignored) {}
    }

    /** Center-crops a cached registry photo to a small JPEG data URL for the map popup. */
    private static String thumbnailDataUrl(Bitmap src) {
        if (src == null || src.isRecycled()) return null;
        final int tw = 200, th = 236;
        Bitmap scaled = null, cropped = null;
        try {
            float scale = Math.max((float) tw / src.getWidth(), (float) th / src.getHeight());
            int sw = Math.max(tw, Math.round(src.getWidth() * scale));
            int sh = Math.max(th, Math.round(src.getHeight() * scale));
            scaled = Bitmap.createScaledBitmap(src, sw, sh, true);
            int x = Math.max(0, (sw - tw) / 2);
            int y = Math.max(0, (sh - th) / 2);
            cropped = Bitmap.createBitmap(scaled, x, y, tw, th);
            ByteArrayOutputStream out = new ByteArrayOutputStream(16 * 1024);
            if (!cropped.compress(Bitmap.CompressFormat.JPEG, 78, out)) return null;
            return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable e) {
            return null;
        } finally {
            if (cropped != null && cropped != scaled && cropped != src) cropped.recycle();
            if (scaled != null && scaled != src) scaled.recycle();
        }
    }
}
