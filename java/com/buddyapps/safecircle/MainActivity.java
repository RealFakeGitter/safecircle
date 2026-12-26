package com.buddyapps.safecircle;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** SafeCircle: search the official national registry, view a map, optional proximity alerts, and research links. */
public class MainActivity extends Activity {
    interface TabPage {
        View view();
        void onShown();
        void onHidden();
        void onEngineReady();
        void onEngineError(String message);
        void destroy();
    }

    private static final String PREF = "safecircle";
    private static final String KEY_ACK = "acknowledged";
    private static final int REQ_PERMS = 501;

    private LinearLayout header;
    private TextView subtitle;
    private FrameLayout content;
    private LinearLayout nav;
    private LinearLayout[] navItems = new LinearLayout[5];
    private ImageView[] navIcons = new ImageView[5];
    private TextView[] navLabels = new TextView[5];
    private final String[] tabKeys = {"search", "map", "alerts", "research", "world"};
    private final String[] tabSubtitles = {
            "Official national registry search",
            "Registered locations near a place",
            "Optional proximity alerts",
            "News and court records",
            "UK, Nigeria and other countries"
    };

    private SearchTab searchTab;
    private MapTab mapTab;
    private AlertsTab alertsTab;
    private ResearchTab researchTab;
    private WorldTab worldTab;
    private TabPage[] pages;
    private int currentTab = -1;

    private NsopwEngine engine;
    private boolean engineReady;
    private boolean resumed;
    private boolean destroyed;
    private Runnable engineRetry;

    private Runnable pendingPermissionAction;
    private boolean pendingAskNotifications;
    private boolean firstRunDialogShowing;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setupWindow();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        // Header — uses the same palette as the rest of the screen so the whole app keeps one look.
        header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(Ui.BG);
        header.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView appTitle = Ui.bold(this, "SafeCircle", 22, Ui.TEXT);
        appTitle.setLetterSpacing(0.01f);
        titles.addView(appTitle);
        subtitle = Ui.tv(this, tabSubtitles[0], 12, Ui.MUTED, false);
        LinearLayout.LayoutParams subP = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subP.topMargin = Ui.dp(this, 1);
        titles.addView(subtitle, subP);
        header.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView about = Ui.tv(this, "About", 13, Ui.TEAL_DARK, true);
        about.setGravity(Gravity.CENTER);
        about.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
        about.setBackground(Ui.ripple(this, Ui.TEAL_LIGHT, 0x4414B8A6, 20, 0x00000000, 0));
        about.setOnClickListener(v -> showAboutDialog(false));
        about.setContentDescription("About SafeCircle and responsible use");
        header.addView(about, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View headerLine = new View(this);
        headerLine.setBackgroundColor(Ui.LINE);
        root.addView(headerLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 1) / 2)));

        // Content
        content = new FrameLayout(this);
        content.setBackgroundColor(Ui.BG);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bottom navigation
        nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(Ui.CARD);
        nav.setElevation(Ui.dp(this, 12));
        nav.setPadding(0, 0, 0, 0);
        String[] labels = {"Search", "Map", "Alerts", "Research", "World"};
        int[] icons = {R.drawable.ic_search, R.drawable.ic_map, R.drawable.ic_bell, R.drawable.ic_doc, R.drawable.ic_globe};
        for (int i = 0; i < 5; i++) {
            final int index = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 8));
            item.setBackground(Ui.ripple(this, Color.TRANSPARENT, 0x3314B8A6, 0, Color.TRANSPARENT, 0));
            item.setClickable(true);
            item.setFocusable(true);
            item.setContentDescription(labels[i] + " tab");
            ImageView iv = new ImageView(this);
            iv.setImageResource(icons[i]);
            item.addView(iv, new LinearLayout.LayoutParams(Ui.dp(this, 23), Ui.dp(this, 23)));
            TextView tv = Ui.tv(this, labels[i], 11f, Ui.MUTED, true);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Ui.dp(this, 3);
            item.addView(tv, tlp);
            item.setOnClickListener(v -> switchTabByIndex(index));
            nav.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            navItems[i] = item;
            navIcons[i] = iv;
            navLabels[i] = tv;
        }
        root.addView(nav, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Tabs
        searchTab = new SearchTab(this);
        mapTab = new MapTab(this);
        alertsTab = new AlertsTab(this);
        researchTab = new ResearchTab(this);
        worldTab = new WorldTab(this);
        pages = new TabPage[]{searchTab, mapTab, alertsTab, researchTab, worldTab};
        for (TabPage p : pages) {
            View v = p.view();
            content.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            v.setVisibility(View.GONE);
        }

        // Hidden engine WebView (1x1) used only to query the official NSOPW service.
        engine = new NsopwEngine(getApplicationContext(), new NsopwEngine.Listener() {
            @Override public void onReady() {
                if (destroyed) return;
                engineReady = true;
                cancelEngineRetry();
                for (TabPage p : pages) p.onEngineReady();
            }

            @Override public void onError(String message) {
                if (destroyed) return;
                engineReady = false;
                for (TabPage p : pages) p.onEngineError(message);
                scheduleEngineRetry();
            }

            @Override public void onResult(String id, int httpStatus, String body) {
                if (destroyed) return;
                if (id != null && id.startsWith("search")) searchTab.onResult(id, httpStatus, body);
                else if (id != null && id.startsWith("map")) mapTab.onResult(id, httpStatus, body);
            }
        });
        content.addView(engine.getView(), new FrameLayout.LayoutParams(1, 1, Gravity.TOP | Gravity.START));

        setContentView(root);
        applyInsets(root);
        MonitorService.setUiListener(() -> {
            if (alertsTab != null) alertsTab.refresh();
        });

        String requested = saved != null ? saved.getString("tab") : null;
        int start = 0;
        Intent extras = getIntent();
        if (extras != null) {
            String tab = extras.getStringExtra("tab");
            if (tab != null) start = indexOfTab(tab);
            handleExtras(extras);
        } else if (requested != null) {
            start = indexOfTab(requested);
        }
        switchTabByIndex(start);

        SharedPreferences prefs = getSharedPreferences(PREF, MODE_PRIVATE);
        if (!prefs.getBoolean(KEY_ACK, false)) {
            showAboutDialog(true);
        }
    }

    private void handleExtras(Intent intent) {
        if (intent == null) return;
        String tab = intent.getStringExtra("tab");
        if ("research".equals(tab)) {
            String name = intent.getStringExtra("researchName");
            String loc = intent.getStringExtra("researchLoc");
            boolean autoNews = intent.getBooleanExtra("autoNews", false);
            if (name != null) {
                researchTab.prefill(name, loc == null ? "" : loc, autoNews);
            }
        } else if ("map".equals(tab)) {
            String pj = intent.getStringExtra("mapPerson");
            if (pj != null) mapTab.showPerson(pj);
        }
        // Consume one-shot extras so a later resume does not re-run them.
        intent.removeExtra("autoNews");
        intent.removeExtra("mapPerson");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent == null) return;
        String tab = intent.getStringExtra("tab");
        if (tab != null) switchTabByIndex(indexOfTab(tab));
        handleExtras(intent);
    }

    private int indexOfTab(String key) {
        for (int i = 0; i < tabKeys.length; i++) if (tabKeys[i].equals(key)) return i;
        return 0;
    }

    private void switchTabByIndex(int index) {
        index = Math.max(0, Math.min(4, index));
        if (index == currentTab) {
            refreshNav();
            return;
        }
        if (currentTab >= 0) pages[currentTab].onHidden();
        currentTab = index;
        for (int i = 0; i < pages.length; i++) {
            pages[i].view().setVisibility(i == index ? View.VISIBLE : View.GONE);
        }
        subtitle.setText(tabSubtitles[index]);
        refreshNav();
        pages[index].onShown();
        if (index == 2) alertsTab.refresh();
    }

    private void refreshNav() {
        for (int i = 0; i < 5; i++) {
            boolean sel = i == currentTab;
            int color = sel ? Ui.TEAL : Ui.MUTED;
            navIcons[i].setColorFilter(color);
            navLabels[i].setTextColor(color);
            navLabels[i].setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            navItems[i].setSelected(sel);
        }
    }

    public void switchTab(String key) {
        switchTabByIndex(indexOfTab(key));
    }

    boolean isEngineReady() {
        return engineReady && engine != null && engine.isReady();
    }

    boolean callEngine(String id, JSONObject body) {
        if (!isEngineReady()) return false;
        engine.call(id, body);
        return true;
    }

    void retryEngine() {
        if (engine == null) return;
        cancelEngineRetry();
        engineReady = false;
        engine.reload();
        maybeShowFirstRunAfterDelay();
    }

    private void cancelEngineRetry() {
        if (engineRetry != null) {
            content.removeCallbacks(engineRetry);
            engineRetry = null;
        }
    }

    private void scheduleEngineRetry() {
        if (destroyed || engineRetry != null) return;
        engineRetry = new Runnable() {
            @Override public void run() {
                engineRetry = null;
                if (destroyed || isEngineReady() || engine == null) return;
                engine.reload();
                // If the reload fails, onError schedules the next retry.
            }
        };
        content.postDelayed(engineRetry, 15_000L);
    }

    /** Called by tabs when the hidden engine connection failed, to show a retry now. */
    void engineFailed(String message) {
        engineReady = false;
        for (TabPage p : pages) p.onEngineError(message);
        scheduleEngineRetry();
    }

    void openDetail(Registry.Person p, String note) {
        Intent i = new Intent(this, DetailActivity.class);
        i.putExtra("person", p.toJson().toString());
        if (note != null) i.putExtra("note", note);
        startActivity(i);
    }

    void openResearchFor(String name, String location, boolean autoNews) {
        researchTab.prefill(name, location == null ? "" : location, autoNews);
        switchTabByIndex(3);
        pages[3].onShown();
    }

    void openMapForPerson(String personJson) {
        mapTab.showPerson(personJson);
        switchTabByIndex(1);
    }

    void openMapForResults(ArrayList<Registry.Person> people) {
        mapTab.showPeople(people);
        switchTabByIndex(1);
    }

    void scanMapArea(double lat, double lng, String label, int radius) {
        mapTab.scanArea(lat, lng, label, radius);
    }

    // ---- Permissions ----

    void ensurePermissions(boolean askNotifications, Runnable onReady) {
        List<String> missing = new ArrayList<>();
        boolean hasLoc = LocationHelper.hasLocationPermission(this);
        if (!hasLoc) {
            missing.add(Manifest.permission.ACCESS_FINE_LOCATION);
            missing.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        boolean askNotif = askNotifications && Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED;
        if (askNotif) missing.add(Manifest.permission.POST_NOTIFICATIONS);
        if (missing.isEmpty()) {
            onReady.run();
            return;
        }
        pendingPermissionAction = onReady;
        pendingAskNotifications = askNotif;
        requestPermissions(missing.toArray(new String[0]), REQ_PERMS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_PERMS) return;
        Runnable action = pendingPermissionAction;
        boolean askedNotif = pendingAskNotifications;
        pendingPermissionAction = null;
        pendingAskNotifications = false;
        if (LocationHelper.hasLocationPermission(this)) {
            if (askedNotif && !MonitorService.notificationsAllowed(this)) {
                Ui.toast(this, "Notifications are off. Alerts will still check, but won't show until you allow notifications in Settings.");
            }
            if (action != null) action.run();
        } else {
            Ui.toast(this, "Location permission is required for this. You can also map an area by typing a place.");
        }
        if (alertsTab != null) alertsTab.refresh();
    }

    // ---- Window & dialogs ----

    private void setupWindow() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 29) {
            try { w.getDecorView().setForceDarkAllowed(false); } catch (Exception ignored) {}
        }
        if (Build.VERSION.SDK_INT >= 30) {
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= 29) w.setNavigationBarContrastEnforced(false);
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getDecorView().getWindowInsetsController();
            if (c != null) {
                // Native dark UI: keep status/navigation bar icons light (no light-bar appearance).
                c.setSystemBarsAppearance(0,
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS | WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
            }
        } else {
            w.setStatusBarColor(Ui.BG);
            w.setNavigationBarColor(Ui.CARD);
            try {
                w.getDecorView().setSystemUiVisibility(0);
            } catch (Exception ignored) {}
        }
    }

    private void applyInsets(View root) {
        if (Build.VERSION.SDK_INT < 30) return;
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
            int top = bars.top;
            int imeOverlap = Math.max(0, ime.bottom - bars.bottom);
            header.setPadding(Ui.dp(this, 18), top + Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
            nav.setPadding(0, 0, 0, bars.bottom + imeOverlap);
            return insets;
        });
        root.requestApplyInsets();
    }

    private void maybeShowFirstRunAfterDelay() {
        // kept for callers before the first dialog is shown
    }

    private void showAboutDialog(boolean firstRun) {
        if (firstRun && firstRunDialogShowing) return;
        if (firstRun) firstRunDialogShowing = true;

        final AlertDialog dialog = new AlertDialog.Builder(this).create();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 22), Ui.dp(this, 20), Ui.dp(this, 22), Ui.dp(this, 8));

        TextView title = Ui.bold(this, firstRun ? "Welcome to SafeCircle" : "About SafeCircle", 21, Ui.TEXT);
        box.addView(title);
        TextView lead = Ui.tv(this, "A community safety tool built on the official U.S. Department of Justice national sex offender public registry (NSOPW), with more countries in the World tab.",
                14, Ui.TEXT_2, false);
        lead.setLineSpacing(0, 1.15f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        lp.bottomMargin = Ui.dp(this, 12);
        box.addView(lead, lp);

        String[] heads = {"Public data, verified at the source", "Alerts have limits", "Other countries", "Use it lawfully", "Your privacy", "Research is third-party"};
        String[] bodies = {
                "Registry data comes from NSOPW and participating state, territorial, and tribal registries. It can be delayed, incomplete, or incorrect. Offense and conviction summaries are read from the official state record page when you open a result, and official records open inside the app so your search stays put. Always confirm details at the source.",
                "Proximity alerts use the official NSOPW radius search. Only registries that supply map coordinates can be checked this way, and dense areas may return incomplete results. Alerts are not real-time tracking or a guarantee of safety.",
                "The World tab adds a third-party UK community database (offenders.org.uk, built from news reports — the UK has no public register), Nigeria's official NAPTIP convicted-offender register, and browser links to other countries' registers and official checks. These records can be delayed, incomplete, or wrong; always verify at the source.",
                "This information is for personal and community safety. Never use it to harass, intimidate, threaten, or retaliate against anyone. In an emergency, call 911.",
                "No accounts, ads, or analytics. Your location stays on your phone except for the coordinates sent to the official NSOPW service to run a radius search. Searches are not saved to a server by SafeCircle. Your last search is kept only on your phone so results survive closing the app, and nothing is fetched from state registries except when you open a person.",
                "News and court links open third-party sites. Same-name results may be about a different person, so check dates, places, and other details before drawing conclusions."
        };
        for (int i = 0; i < heads.length; i++) {
            TextView h = Ui.label(this, heads[i], Ui.TEAL);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hp.topMargin = Ui.dp(this, 6);
            box.addView(h, hp);
            TextView b = Ui.tv(this, bodies[i], 13, Ui.TEXT_2, false);
            b.setLineSpacing(0, 1.12f);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.topMargin = Ui.dp(this, 3);
            bp.bottomMargin = Ui.dp(this, 6);
            box.addView(b, bp);
        }
        TextView foot = Ui.tv(this, "NSOPW is a service of the U.S. Department of Justice. SafeCircle is an independent app and is not affiliated with the U.S. government, NAPTIP, offenders.org.uk, or any other government or site.",
                11.5f, Ui.MUTED, false);
        foot.setLineSpacing(0, 1.1f);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.topMargin = Ui.dp(this, 8);
        box.addView(foot, fp);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(box);
        dialog.setView(scroll);
        dialog.setCancelable(!firstRun);
        dialog.setCanceledOnTouchOutside(!firstRun);
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, firstRun ? "I understand" : "Close", (d, which) -> {
            getSharedPreferences(PREF, MODE_PRIVATE).edit().putBoolean(KEY_ACK, true).apply();
            if (firstRun) firstRunDialogShowing = false;
        });
        if (firstRun) {
            dialog.setOnDismissListener(d -> firstRunDialogShowing = false);
        }
        try {
            dialog.show();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(Ui.roundStroke(this, Ui.CARD, Ui.LINE, 20, 1));
                WindowManagerLayout.clamp(dialog, this);
            }
        } catch (Exception e) {
            firstRunDialogShowing = false;
        }
    }

    /** Small helper to keep dialog width comfortable on large screens. */
    private static final class WindowManagerLayout {
        static void clamp(AlertDialog dialog, Activity activity) {
            try {
                android.view.WindowManager.LayoutParams lp = dialog.getWindow().getAttributes();
                int width = activity.getResources().getDisplayMetrics().widthPixels;
                lp.width = Math.min(width - Ui.dp(activity, 24), Ui.dp(activity, 540));
                dialog.getWindow().setAttributes(lp);
            } catch (Exception ignored) {}
        }
    }

    @Override
    public void onBackPressed() {
        if (currentTab != 0) {
            switchTabByIndex(0);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        try {
            if (engine != null && engine.getView() != null) {
                engine.getView().onResume();
                engine.getView().resumeTimers();
            }
        } catch (Exception ignored) {}
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (currentTab >= 0) out.putString("tab", tabKeys[currentTab]);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        MonitorService.setUiListener(null);
        cancelEngineRetry();
        if (mapTab != null) mapTab.destroy();
        if (researchTab != null) researchTab.destroy();
        if (alertsTab != null) alertsTab.destroy();
        if (searchTab != null) searchTab.destroy();
        if (worldTab != null) worldTab.destroy();
        if (engine != null) engine.destroy();
        super.onDestroy();
    }
}
