package com.buddyapps.safecircle;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Controls and displays the optional proximity monitor. */
final class AlertsTab implements MainActivity.TabPage {
    private static final double[] RADII = {0.5, 1.0, 2.0, 3.0};

    private final MainActivity activity;
    private final ScrollView scroll;
    private final TextView[] radiusChips = new TextView[4];
    private final TextView prepText;
    private final TextView toggleBtn;
    private final TextView statusPill;
    private final TextView statusText;
    private final TextView metaText;
    private final TextView warnText;
    private final TextView checkBtn;
    private final TextView matchesLabel;
    private final LinearLayout matchesHolder;
    private final TextView emptyText;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private double radius = 1.0;
    private boolean starting;
    private boolean active;
    private boolean destroyed;
    private String lastMatchSig = "";

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!active || destroyed) return;
            refresh();
            handler.postDelayed(this, 10_000L);
        }
    };

    AlertsTab(MainActivity activity) {
        this.activity = activity;
        Context c = activity;
        radius = sanitize(MonitorService.savedRadius(c));

        scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setClipToPadding(false);

        LinearLayout content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 24));
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- Setup card ----
        LinearLayout setup = Ui.card(c, 16);
        setup.addView(Ui.label(c, "Proximity alerts", Ui.TEAL));
        TextView head = Ui.bold(c, "Alerts near your phone", 18, Ui.TEXT);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = Ui.dp(c, 6);
        setup.addView(head, hp);
        TextView blurb = Ui.tv(c, "While alerts are on, SafeCircle periodically checks the official registry around your phone and notifies you when a registered address is inside your radius. Alerts run only while you keep them on.",
                13, Ui.MUTED, false);
        blurb.setLineSpacing(0, 1.12f);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = Ui.dp(c, 5);
        bp.bottomMargin = Ui.dp(c, 12);
        setup.addView(blurb, bp);

        setup.addView(Ui.label(c, "Notify me within", Ui.MUTED));
        LinearLayout chipsRow = new LinearLayout(c);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams crp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crp.topMargin = Ui.dp(c, 8);
        for (int i = 0; i < RADII.length; i++) {
            final double r = RADII[i];
            TextView chip = Ui.tv(c, Registry.radiusLabel(r), 13.5f, Ui.TEXT_2, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = i == 0 ? 0 : Ui.dp(c, 3);
            lp.rightMargin = i == RADII.length - 1 ? 0 : Ui.dp(c, 3);
            chip.setOnClickListener(v -> onRadiusClicked(r));
            chipsRow.addView(chip, lp);
            radiusChips[i] = chip;
        }
        setup.addView(chipsRow, crp);

        prepText = Ui.tv(c, "", 12, Ui.MUTED, false);
        prepText.setLineSpacing(0, 1.12f);
        LinearLayout.LayoutParams ptp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ptp.topMargin = Ui.dp(c, 9);
        setup.addView(prepText, ptp);

        toggleBtn = Ui.button(c, "Start alerts", "primary");
        LinearLayout.LayoutParams tbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbp.topMargin = Ui.dp(c, 12);
        toggleBtn.setOnClickListener(v -> onToggleClicked());
        setup.addView(toggleBtn, tbp);
        content.addView(setup, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- Status card ----
        LinearLayout statusCard = Ui.card(c, 16);
        LinearLayout.LayoutParams scp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scp.topMargin = Ui.dp(c, 12);
        LinearLayout statusHead = new LinearLayout(c);
        statusHead.setOrientation(LinearLayout.HORIZONTAL);
        statusHead.setGravity(Gravity.CENTER_VERTICAL);
        statusHead.addView(Ui.label(c, "Current check", Ui.TEAL), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statusPill = Ui.tv(c, "OFF", 10.5f, Ui.MUTED, true);
        statusPill.setLetterSpacing(0.08f);
        statusPill.setPadding(Ui.dp(c, 9), Ui.dp(c, 4), Ui.dp(c, 9), Ui.dp(c, 4));
        statusHead.addView(statusPill);
        statusCard.addView(statusHead);

        statusText = Ui.tv(c, "", 14.5f, Ui.TEXT, true);
        statusText.setLineSpacing(0, 1.12f);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stp.topMargin = Ui.dp(c, 9);
        statusCard.addView(statusText, stp);

        metaText = Ui.tv(c, "", 12, Ui.MUTED, false);
        metaText.setLineSpacing(0, 1.12f);
        LinearLayout.LayoutParams mtp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mtp.topMargin = Ui.dp(c, 5);
        statusCard.addView(metaText, mtp);

        warnText = Ui.tv(c, "", 12.5f, Ui.AMBER, false);
        warnText.setLineSpacing(0, 1.12f);
        warnText.setBackground(Ui.roundStroke(c, Ui.AMBER_BG, Ui.AMBER_LINE, 10, 1));
        warnText.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = Ui.dp(c, 10);
        statusCard.addView(warnText, wp);

        checkBtn = Ui.button(c, "Check now", "secondary");
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbp.topMargin = Ui.dp(c, 11);
        checkBtn.setOnClickListener(v -> checkNow());
        statusCard.addView(checkBtn, cbp);

        LinearLayout matchesHead = new LinearLayout(c);
        matchesHead.setOrientation(LinearLayout.HORIZONTAL);
        matchesHead.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mhp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mhp.topMargin = Ui.dp(c, 14);
        matchesLabel = Ui.label(c, "Nearby registered addresses", Ui.TEAL);
        matchesHead.addView(matchesLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statusCard.addView(matchesHead, mhp);

        matchesHolder = new LinearLayout(c);
        matchesHolder.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mhp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mhp2.topMargin = Ui.dp(c, 4);
        statusCard.addView(matchesHolder, mhp2);

        emptyText = Ui.tv(c, "", 13, Ui.MUTED, false);
        emptyText.setLineSpacing(0, 1.12f);
        LinearLayout.LayoutParams etp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etp.topMargin = Ui.dp(c, 6);
        statusCard.addView(emptyText, etp);
        content.addView(statusCard, scp);

        // ---- Limits card ----
        LinearLayout limits = Ui.card(c, 16);
        LinearLayout.LayoutParams lcp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lcp.topMargin = Ui.dp(c, 12);
        limits.addView(Ui.label(c, "How alerts work & limits", Ui.MUTED));
        limits.addView(limit(c, "Official NSOPW radius search",
                "The registry search accepts 1, 2, or 3 mile steps. SafeCircle queries the smallest step that covers your chosen radius, then keeps only addresses inside your exact radius."));
        limits.addView(limit(c, "Coverage gaps",
                "Only registries that provide map coordinates can be checked. Some states or dense areas may return no coordinates or too many records; when a wider check hits the record cap, SafeCircle retries at 1 mile and tells you."));
        limits.addView(limit(c, "Not real-time",
                "Checks run about every 1–2 minutes while alerts are on and the phone has a location. Battery-saving settings can delay background work. SafeCircle does not keep a location history."));
        limits.addView(limit(c, "Repeat notifications",
                "To avoid noise, each registered address alerts you at most once every 12 hours."));
        limits.addView(limit(c, "Not a safety guarantee",
                "Registry data can be outdated, incomplete, or wrong. Alerts never replace your own judgment or emergency services. In an emergency, call 911."));
        content.addView(limits, lcp);

        refresh();
    }

    private TextView limit(Context c, String title, String body) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(c, 10);
        TextView t = Ui.bold(c, title, 13.5f, Ui.TEXT);
        TextView b = Ui.tv(c, body, 12.5f, Ui.TEXT_2, false);
        b.setLineSpacing(0, 1.12f);
        // Return a compact single TextView with title line for simplicity.
        t.setText(title + "\n" + body);
        t.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL));
        t.setTextSize(12.5f);
        t.setTextColor(Ui.TEXT_2);
        t.setLineSpacing(0, 1.13f);
        return t;
    }

    @Override public View view() { return scroll; }

    @Override public void onShown() {
        active = true;
        handler.removeCallbacks(ticker);
        refresh();
        handler.postDelayed(ticker, 10_000L);
        // If the activity was recreated while the service is still running, this catches up promptly.
        if (MonitorService.isRunning() && MonitorService.sUpdatedAt == 0L) {
            handler.postDelayed(this::refresh, 600L);
        }
    }

    @Override public void onHidden() {
        active = false;
        handler.removeCallbacks(ticker);
    }

    @Override public void onEngineReady() {}
    @Override public void onEngineError(String message) {}

    private static double sanitize(double r) {
        double best = RADII[1];
        double diff = Double.MAX_VALUE;
        for (double v : RADII) {
            double d = Math.abs(v - r);
            if (d < diff) { diff = d; best = v; }
        }
        return best;
    }

    private void onRadiusClicked(double r) {
        if (Math.abs(r - radius) < 0.001) return;
        radius = sanitize(r);
        MonitorService.saveRadius(activity, radius);
        refresh();
        if (MonitorService.isRunning()) {
            // Apply the new radius on the next check, which we request now.
            checkNow();
        }
    }

    private void onToggleClicked() {
        if (starting) return;
        if (MonitorService.isRunning()) {
            stopMonitor();
        } else {
            startMonitor();
        }
    }

    private void startMonitor() {
        activity.ensurePermissions(true, this::doStartMonitor);
    }

    private void doStartMonitor() {
        if (destroyed) return;
        if (!LocationHelper.hasLocationPermission(activity)) {
            Ui.toast(activity, "Location permission is required for alerts.");
            refresh();
            return;
        }
        MonitorService.saveRadius(activity, radius);
        starting = true;
        updateToggle();
        try {
            Intent i = new Intent(activity, MonitorService.class).setAction(MonitorService.ACTION_START);
            if (Build.VERSION.SDK_INT >= 26) activity.startForegroundService(i);
            else activity.startService(i);
            handler.postDelayed(() -> {
                starting = false;
                if (!destroyed) refresh();
            }, 1200L);
        } catch (Exception e) {
            starting = false;
            Ui.toast(activity, "Couldn't start alerts on this phone.");
            refresh();
        }
    }

    private void stopMonitor() {
        try {
            activity.stopService(new Intent(activity, MonitorService.class));
        } catch (Exception ignored) {}
        handler.postDelayed(() -> {
            if (!destroyed) refresh();
        }, 350L);
    }

    private void checkNow() {
        if (!MonitorService.isRunning()) {
            Ui.toast(activity, "Start alerts first.");
            return;
        }
        try {
            activity.startService(new Intent(activity, MonitorService.class).setAction(MonitorService.ACTION_REFRESH));
        } catch (Exception e) {
            Ui.toast(activity, "Couldn't request a check right now.");
        }
        refresh();
    }

    void refresh() {
        if (destroyed) return;
        boolean running = MonitorService.isRunning();

        // Chips
        for (int i = 0; i < RADII.length; i++) {
            boolean sel = Math.abs(RADII[i] - radius) < 0.001;
            radiusChips[i].setTextColor(sel ? Ui.ON_ACCENT : Ui.TEXT_2);
            radiusChips[i].setBackground(Ui.ripple(activity, sel ? Ui.TEAL : Ui.FIELD, 0x4414B8A6, 18,
                    sel ? Ui.TEAL : Ui.LINE_2, 1));
        }

        // Preparation text
        if (!LocationHelper.hasLocationPermission(activity)) {
            prepText.setText("Location permission is needed when you start alerts. You can still use the Map tab without it by typing a place.");
            prepText.setTextColor(Ui.AMBER);
        } else if (!MonitorService.notificationsAllowed(activity)) {
            prepText.setText("Notifications are off, so alerts can check in the background but won't notify you until you allow notifications in Settings.");
            prepText.setTextColor(Ui.AMBER);
        } else {
            prepText.setText("Checks run about every 1–2 minutes while alerts are on and the phone has a location. No location history is kept.");
            prepText.setTextColor(Ui.MUTED);
        }

        updateToggle();
        toggleBtn.setVisibility(View.VISIBLE);

        // Status pill
        if (running) {
            statusPill.setText("ON");
            statusPill.setTextColor(Ui.GREEN);
            statusPill.setBackground(Ui.round(activity, Ui.GREEN_BG, 20));
        } else {
            statusPill.setText(starting ? "STARTING" : "OFF");
            statusPill.setTextColor(Ui.MUTED);
            statusPill.setBackground(Ui.round(activity, Ui.FIELD, 20));
        }

        String status = MonitorService.sStatus == null ? "" : MonitorService.sStatus.trim();
        if (!running) {
            status = starting ? "Starting alert monitoring…" : "Alerts are off. Start them to check for registered addresses near your phone.";
        } else if (status.isEmpty()) {
            status = "Starting alert monitoring…";
        }
        statusText.setText(status);
        statusText.setTextColor(running ? Ui.TEXT : Ui.TEXT_2);

        // Meta line
        StringBuilder meta = new StringBuilder();
        if (running) {
            long updated = MonitorService.sUpdatedAt;
            if (updated > 0L) {
                meta.append("Last checked ").append(new SimpleDateFormat("h:mm a", Locale.US).format(new Date(updated)));
            } else {
                meta.append("No completed check yet");
            }
            if (MonitorService.sHasCenter) {
                meta.append("  ·  ").append(String.format(Locale.US, "%.4f, %.4f", MonitorService.sCenterLat, MonitorService.sCenterLng));
            }
            meta.append("  ·  Radius ").append(Registry.radiusLabel(radius));
            int apiDist = MonitorService.sApiDist;
            if (apiDist > 0 && apiDist != (int) Math.ceil(radius - 0.001)) {
                meta.append(" (searched ").append(apiDist).append(" mi)");
            }
            meta.append(". ");
        }
        meta.append("Registry data can be incomplete — verify at the source. Not an emergency service; call 911.");
        metaText.setText(meta.toString());

        String warn = MonitorService.sWarnings == null ? "" : MonitorService.sWarnings.trim();
        if (running && !warn.isEmpty()) {
            warnText.setText(warn);
            warnText.setVisibility(View.VISIBLE);
        } else {
            warnText.setVisibility(View.GONE);
            warnText.setText("");
        }

        checkBtn.setVisibility(running ? View.VISIBLE : View.GONE);

        // Matches
        JSONArray matches = running && MonitorService.sMatches != null ? MonitorService.sMatches : new JSONArray();
        int count = matches.length();
        String sig = running + "|" + MonitorService.sUpdatedAt + "|" + radius + "|" + count + "|" + MonitorService.sStatus;
        if (!sig.equals(lastMatchSig)) {
            lastMatchSig = sig;
            rebuildMatches(matches, running, count);
        }
        matchesLabel.setText("Nearby registered addresses" + (count > 0 ? "  ·  " + count : ""));
        if (!running) {
            emptyText.setText("Start alerts to see registered addresses near your phone here.");
            emptyText.setVisibility(View.VISIBLE);
            matchesLabel.setVisibility(View.GONE);
        } else if (MonitorService.sUpdatedAt > 0L && count == 0) {
            emptyText.setText("No registered addresses were found within " + Registry.radiusLabel(radius) + " in the latest check. Coverage depends on which registries provide map coordinates.");
            emptyText.setVisibility(View.VISIBLE);
            matchesLabel.setVisibility(View.VISIBLE);
        } else if (count == 0) {
            emptyText.setText("Waiting for the first completed check…");
            emptyText.setVisibility(View.VISIBLE);
            matchesLabel.setVisibility(View.VISIBLE);
        } else {
            emptyText.setVisibility(View.GONE);
            matchesLabel.setVisibility(View.VISIBLE);
        }
    }

    private void updateToggle() {
        boolean running = MonitorService.isRunning();
        toggleBtn.setEnabled(!starting);
        toggleBtn.setAlpha(starting ? 0.7f : 1f);
        if (starting) {
            toggleBtn.setText("Starting alert monitoring…");
            Ui.stylePrimaryButton(toggleBtn);
            toggleBtn.setAlpha(0.7f);
        } else if (running) {
            toggleBtn.setText("Stop alerts");
            Ui.styleDangerButton(toggleBtn);
        } else {
            toggleBtn.setText("Start alerts");
            Ui.stylePrimaryButton(toggleBtn);
        }
    }

    private void rebuildMatches(JSONArray matches, boolean running, int count) {
        matchesHolder.removeAllViews();
        if (!running || count == 0) return;
        for (int i = 0; i < count; i++) {
            JSONObject m = matches.optJSONObject(i);
            if (m == null) continue;
            if (i > 0) {
                View d = Ui.divider(activity);
                matchesHolder.addView(d);
            }
            matchesHolder.addView(matchRow(m));
        }
    }

    private LinearLayout matchRow(JSONObject m) {
        Context c = activity;
        Registry.Person p = Registry.Person.fromJson(m.optJSONObject("person"));
        double dist = m.optDouble("distMi", 0);
        String typeLabel = m.optString("typeLabel", "Registered location");
        String note = "About " + Registry.distanceLabel(dist) + " from your last check location  ·  " + typeLabel;

        LinearLayout outer = new LinearLayout(c);
        outer.setOrientation(LinearLayout.HORIZONTAL);
        outer.setGravity(Gravity.TOP);
        outer.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 10));
        outer.setBackground(Ui.ripple(c, Color.TRANSPARENT, 0x3314B8A6, 10, Color.TRANSPARENT, 0));
        outer.setClickable(true);
        outer.setFocusable(true);

        ImageView photo = new ImageView(c);
        photo.setContentDescription(p.imageUri.isEmpty()
                ? "No official registry photo available"
                : "Official registry photo of " + p.displayName());
        PhotoLoader.get(c).bind(photo, p.imageUri, 10);
        LinearLayout.LayoutParams php = new LinearLayout.LayoutParams(Ui.dp(c, 58), Ui.dp(c, 68));
        php.rightMargin = Ui.dp(c, 11);
        outer.addView(photo, php);

        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = Ui.bold(c, p.displayName(), 15.5f, Ui.TEXT);
        name.setLineSpacing(0, 1.05f);
        top.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView distView = Ui.tv(c, Registry.distanceLabel(dist), 12.5f, Ui.TEAL_DARK, true);
        distView.setBackground(Ui.round(c, Ui.TEAL_LIGHT, 20));
        distView.setPadding(Ui.dp(c, 9), Ui.dp(c, 4), Ui.dp(c, 9), Ui.dp(c, 4));
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dp.leftMargin = Ui.dp(c, 8);
        top.addView(distView, dp);
        row.addView(top);

        String meta = p.ageLabel() + "  ·  " + p.genderLabel() + "  ·  " + SearchTab.jurisdictionLabel(p.jur);
        TextView metaView = Ui.tv(c, meta, 12.5f, Ui.TEXT_2, false);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.topMargin = Ui.dp(c, 4);
        row.addView(metaView, mp);

        StringBuilder addr = new StringBuilder();
        addr.append(typeLabel);
        if (p.absconder) addr.append("  ·  Listed as absconded");
        TextView typeView = Ui.tv(c, addr.toString(), 12, p.absconder ? Ui.RED : Ui.TEAL_DARK, true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = Ui.dp(c, 5);
        row.addView(typeView, tp);

        String street = Registry.titleCaseAddress(m.optString("street", ""));
        StringBuilder line2 = new StringBuilder();
        String city = Registry.titleCase(m.optString("city", ""));
        if (!city.isEmpty()) line2.append(city);
        String state = m.optString("state", "");
        if (!state.isEmpty()) {
            if (line2.length() > 0) line2.append(", ");
            line2.append(state);
        }
        String zip = m.optString("zip", "");
        if (!zip.isEmpty()) {
            if (line2.length() > 0) line2.append(' ');
            line2.append(zip);
        }
        String addrText = (street.isEmpty() ? "Street address not listed" : street) + (line2.length() > 0 ? ", " + line2 : "");
        TextView addrView = Ui.tv(c, addrText, 13, Ui.TEXT, false);
        addrView.setLineSpacing(0, 1.1f);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = Ui.dp(c, 3);
        row.addView(addrView, ap);

        TextView more = Ui.tv(c, "Details & official record  ›", 12.5f, Ui.TEAL, true);
        LinearLayout.LayoutParams mrp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrp.topMargin = Ui.dp(c, 6);
        row.addView(more, mrp);

        outer.addView(row, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        outer.setOnClickListener(v -> activity.openDetail(p, note));
        return outer;
    }

    @Override
    public void destroy() {
        destroyed = true;
        active = false;
        handler.removeCallbacksAndMessages(null);
    }
}
