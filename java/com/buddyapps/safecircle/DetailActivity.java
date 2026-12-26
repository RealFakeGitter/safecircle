package com.buddyapps.safecircle;

import android.app.Activity;
import android.content.Intent;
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
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

/** Full-screen details for one registry result, plus paths to official records, maps, and research. */
public class DetailActivity extends Activity {
    private Registry.Person person;
    private String extraNote;
    private LinearLayout header;
    private LinearLayout summaryContent;
    private int summarySeq;
    private boolean destroyed;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setupWindow();
        try {
            String raw = getIntent().getStringExtra("person");
            person = Registry.Person.fromJson(raw == null ? null : new JSONObject(raw));
        } catch (Exception e) {
            person = new Registry.Person();
        }
        extraNote = getIntent().getStringExtra("note");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(Ui.BG);
        header.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(Ui.TEXT);
        back.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        back.setBackground(Ui.ripple(this, Color.TRANSPARENT, 0x55E6EDF7, 24, Color.TRANSPARENT, 0));
        back.setOnClickListener(v -> finish());
        back.setContentDescription("Back");
        header.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));

        TextView title = Ui.tv(this, "Registry details", 19, Ui.TEXT, true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = Ui.dp(this, 4);
        header.addView(title, tp);
        root.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View headerLine = new View(this);
        headerLine.setBackgroundColor(Ui.LINE);
        root.addView(headerLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 1) / 2)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 24));
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        buildContent(content);
        setContentView(root);
        applyInsets(root, scroll);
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
            try {
                w.getDecorView().setSystemUiVisibility(0);
            } catch (Exception ignored) {}
        }
    }

    private void applyInsets(View root, ScrollView scroll) {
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
            header.setPadding(Ui.dp(this, 8), top + Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
            scroll.setPadding(0, 0, 0, bottom);
            return insets;
        });
    }

    private void buildContent(LinearLayout content) {
        String name = person.displayName();

        if (extraNote != null && !extraNote.trim().isEmpty()) {
            LinearLayout note = Ui.notice(this, Ui.TEAL_LIGHT, Ui.LINE_2, Ui.TEAL_DARK, extraNote.trim());
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            np.bottomMargin = Ui.dp(this, 12);
            content.addView(note, np);
        }

        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.TOP);

        ImageView photo = new ImageView(this);
        photo.setContentDescription(person.imageUri.isEmpty()
                ? "No official registry photo available"
                : "Official registry photo of " + name);
        PhotoLoader.get(this).bind(photo, person.imageUri, 14);
        LinearLayout.LayoutParams php = new LinearLayout.LayoutParams(Ui.dp(this, 104), Ui.dp(this, 122));
        php.rightMargin = Ui.dp(this, 14);
        headRow.addView(photo, php);

        LinearLayout headText = new LinearLayout(this);
        headText.setOrientation(LinearLayout.VERTICAL);

        TextView nameView = Ui.bold(this, name, 25, Ui.TEXT);
        nameView.setLineSpacing(0, 1.05f);
        headText.addView(nameView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        StringBuilder sub = new StringBuilder();
        sub.append(person.ageLabel()).append("  ·  ").append(person.genderLabel());
        String dob = person.dobLabel();
        if (!dob.isEmpty()) sub.append("\nBorn ").append(dob);
        if (!person.jur.isEmpty()) {
            String stateName = Registry.stateName(person.jur);
            sub.append("\n").append(stateName.equalsIgnoreCase(person.jur) ? person.jur : stateName + " (" + person.jur + ")");
        }
        TextView subView = Ui.tv(this, sub.toString(), 14, Ui.TEXT_2, false);
        subView.setLineSpacing(0, 1.15f);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = Ui.dp(this, 8);
        headText.addView(subView, sp);

        if (!person.imageUri.isEmpty()) {
            TextView photoNote = Ui.tv(this, "Photo from the reporting registry", 11.5f, Ui.MUTED, false);
            LinearLayout.LayoutParams pnp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pnp.topMargin = Ui.dp(this, 8);
            headText.addView(photoNote, pnp);
        }

        headRow.addView(headText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams hrp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hrp.bottomMargin = Ui.dp(this, 14);
        content.addView(headRow, hrp);

        if (person.absconder) {
            LinearLayout warn = Ui.notice(this, Ui.RED_BG, Ui.RED_LINE, Ui.RED,
                    "Listed as absconded. The person's registered address may be stale or unknown. Verify with the official registry.");
            LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wp.bottomMargin = Ui.dp(this, 12);
            content.addView(warn, wp);
        }

        // Offense & conviction summary (read from the official state record page)
        LinearLayout summaryCard = Ui.card(this, 16);
        summaryContent = new LinearLayout(this);
        summaryContent.setOrientation(LinearLayout.VERTICAL);
        summaryCard.addView(summaryContent, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams sumP = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sumP.bottomMargin = Ui.dp(this, 12);
        content.addView(summaryCard, sumP);

        // Locations
        LinearLayout locCard = Ui.card(this, 16);
        locCard.addView(Ui.label(this, "Registered locations  ·  " + person.locations.size(), Ui.TEAL));
        if (person.locations.isEmpty()) {
            TextView none = Ui.tv(this, "No registered locations are listed in this result. Check the official record.", 14, Ui.TEXT_2, false);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.topMargin = Ui.dp(this, 10);
            locCard.addView(none, p);
        } else {
            for (int i = 0; i < person.locations.size(); i++) {
                Registry.Loc loc = person.locations.get(i);
                if (i > 0) locCard.addView(Ui.divider(this));

                LinearLayout topRow = new LinearLayout(this);
                topRow.setOrientation(LinearLayout.HORIZONTAL);
                topRow.setGravity(Gravity.CENTER_VERTICAL);
                TextView type = pill(loc.typeLabel(), loc.isResidence() ? Ui.RED_BG : Ui.AMBER_BG,
                        loc.isResidence() ? Ui.RED : Ui.AMBER);
                topRow.addView(type);
                if (!loc.name.isEmpty()) {
                    TextView facility = Ui.tv(this, loc.name, 12, Ui.MUTED, true);
                    LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    fp.leftMargin = Ui.dp(this, 8);
                    topRow.addView(facility, fp);
                } else {
                    topRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
                }
                LinearLayout.LayoutParams trp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                trp.topMargin = i == 0 ? Ui.dp(this, 10) : 0;
                trp.bottomMargin = Ui.dp(this, 8);
                locCard.addView(topRow, trp);

                String street = loc.line1();
                TextView streetView = Ui.bold(this, street.isEmpty() ? "Street address not listed" : street, 15.5f, Ui.TEXT);
                locCard.addView(streetView);

                String line2 = loc.line2();
                if (!line2.isEmpty()) {
                    TextView l2 = Ui.tv(this, line2, 14, Ui.TEXT_2, false);
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    p.topMargin = Ui.dp(this, 2);
                    locCard.addView(l2, p);
                }
                if (!loc.county.isEmpty()) {
                    TextView county = Ui.tv(this, "County: " + Registry.titleCase(loc.county), 12.5f, Ui.MUTED, false);
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    p.topMargin = Ui.dp(this, 3);
                    locCard.addView(county, p);
                }
                TextView geo = Ui.tv(this, loc.hasGeo() ? "Map coordinates provided by the registry" : "No map coordinates provided for this location",
                        12, loc.hasGeo() ? Ui.TEAL_DARK : Ui.MUTED, false);
                LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                gp.topMargin = Ui.dp(this, 5);
                locCard.addView(geo, gp);
            }
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 12);
        content.addView(locCard, lp);

        // Aliases
        if (!person.aliases.isEmpty()) {
            LinearLayout aliasCard = Ui.card(this, 16);
            aliasCard.addView(Ui.label(this, "Known aliases  ·  " + person.aliasCount, Ui.TEAL));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < person.aliases.size(); i++) {
                if (i > 0) sb.append('\n');
                sb.append("• ").append(person.aliases.get(i));
            }
            int remaining = person.aliasCount - person.aliases.size();
            if (remaining > 0) sb.append("\n+ ").append(remaining).append(" more listed at the official record");
            TextView av = Ui.tv(this, sb.toString(), 14, Ui.TEXT_2, false);
            av.setLineSpacing(Ui.dp(this, 2), 1.1f);
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ap.topMargin = Ui.dp(this, 9);
            aliasCard.addView(av, ap);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.bottomMargin = Ui.dp(this, 12);
            content.addView(aliasCard, alp);
        }

        // Actions
        TextView research = Ui.button(this, "Research news & court records", "primary");
        research.setOnClickListener(v -> openResearch());
        content.addView(research, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        String uri = person.uri == null ? "" : person.uri.trim();
        if (!uri.startsWith("https://") && !uri.startsWith("http://")) uri = "";
        final String finalUri = uri;

        if (person.hasGeo()) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.topMargin = Ui.dp(this, 9);
            TextView mapBtn = Ui.button(this, "Show on map", "secondary");
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            mp.rightMargin = Ui.dp(this, 5);
            row.addView(mapBtn, mp);
            TextView recBtn = Ui.button(this, finalUri.isEmpty() ? "Open NSOPW ↗" : "Official record ↗", "navy");
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            op.leftMargin = Ui.dp(this, 5);
            row.addView(recBtn, op);
            mapBtn.setOnClickListener(v -> openMap());
            recBtn.setText(finalUri.isEmpty() ? "Open NSOPW" : "Official record");
            recBtn.setOnClickListener(v -> openRecord());
            content.addView(row, rp);
        } else {
            TextView recBtn = Ui.button(this, finalUri.isEmpty() ? "Open NSOPW" : "Open official registry record", "navy");
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            op.topMargin = Ui.dp(this, 9);
            recBtn.setOnClickListener(v -> openRecord());
            content.addView(recBtn, op);
        }
        TextView browserLink = Ui.tv(this, "Opens inside SafeCircle — your search stays open  ·  open in browser ↗", 12.5f, Ui.MUTED, false);
        browserLink.setGravity(Gravity.CENTER);
        browserLink.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 2));
        browserLink.setOnClickListener(v -> Ui.openUrl(this, finalUri.isEmpty() ? Registry.NSOPW_URL : finalUri));
        content.addView(browserLink, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Source
        LinearLayout sourceCard = Ui.card(this, 16);
        LinearLayout.LayoutParams scp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scp.topMargin = Ui.dp(this, 16);
        scp.bottomMargin = Ui.dp(this, 12);
        sourceCard.addView(Ui.label(this, "Source & verification", Ui.MUTED));
        TextView source = Ui.tv(this, "From the official NSOPW search service, retrieved " + Ui.today()
                + ". Participating registries maintain the data; NSOPW aggregates it. Information can be delayed, incomplete, or incorrect. Verify with the official record before acting on it.",
                13, Ui.TEXT_2, false);
        source.setLineSpacing(Ui.dp(this, 2), 1.1f);
        LinearLayout.LayoutParams srcP = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srcP.topMargin = Ui.dp(this, 8);
        sourceCard.addView(source, srcP);
        TextView link = Ui.tv(this, "Open NSOPW.gov ↗", 13.5f, Ui.TEAL, true);
        link.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 2));
        link.setOnClickListener(v -> Ui.openUrl(this, Registry.NSOPW_HOME));
        sourceCard.addView(link);
        content.addView(sourceCard, scp);

        // Use lawful card
        LinearLayout lawful = Ui.card(this, 16);
        lawful.addView(Ui.label(this, "Use it lawfully", Ui.MUTED));
        TextView lawText = Ui.tv(this, "This public information is for personal and community safety. Do not use it to harass, intimidate, threaten, or retaliate against anyone. In an emergency, call 911.",
                13, Ui.TEXT_2, false);
        lawText.setLineSpacing(Ui.dp(this, 2), 1.1f);
        LinearLayout.LayoutParams ltp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ltp.topMargin = Ui.dp(this, 8);
        lawful.addView(lawText, ltp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp2.bottomMargin = Ui.dp(this, 4);
        content.addView(lawful, lp2);

        startSummaryLoad();
    }

    // ---- Offense & conviction summary ----

    private void startSummaryLoad() {
        final int seq = ++summarySeq;
        String uri = person.uri == null ? "" : person.uri.trim();
        if (!(uri.startsWith("https://") || uri.startsWith("http://"))) {
            renderSummary(null, "This result doesn't include a link to an official state record, so there is no state page to summarize.");
            return;
        }
        showSummaryLoading();
        RecordFetcher.fetch(uri, (summary, error) -> {
            if (destroyed || isFinishing() || seq != summarySeq) return;
            renderSummary(summary, error);
        });
    }

    private LinearLayout summaryHeaderRow(String classification) {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.label(this, "Offense & conviction summary", Ui.TEAL),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (classification != null && !classification.trim().isEmpty()) {
            TextView c = pill(classification.trim(), Ui.BLUE_BG, Ui.NAVY_2);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.leftMargin = Ui.dp(this, 8);
            head.addView(c, cp);
        }
        return head;
    }

    private void showSummaryLoading() {
        summaryContent.removeAllViews();
        summaryContent.addView(summaryHeaderRow(null));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ProgressBar spin = new ProgressBar(this);
        row.addView(spin, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        TextView t = Ui.tv(this, "Reading offense details from the official state registry…", 13.5f, Ui.TEXT_2, false);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = Ui.dp(this, 10);
        row.addView(t, tp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = Ui.dp(this, 12);
        summaryContent.addView(row, rp);
    }

    private void addSummaryMessage(String text, int color, float sizeSp, int topMarginDp) {
        TextView t = Ui.tv(this, text, sizeSp, color, false);
        t.setLineSpacing(Ui.dp(this, 2), 1.14f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(this, topMarginDp);
        summaryContent.addView(t, p);
    }

    private void addSummaryActions(boolean primary) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = Ui.dp(this, 12);
        TextView retry = Ui.button(this, "Try again", "secondary");
        LinearLayout.LayoutParams rtp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rtp.rightMargin = Ui.dp(this, 5);
        retry.setOnClickListener(v -> startSummaryLoad());
        row.addView(retry, rtp);
        if (primary) {
            TextView open = Ui.button(this, "Open official record", "navy");
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
            op.leftMargin = Ui.dp(this, 5);
            open.setOnClickListener(v -> openRecord());
            row.addView(open, op);
        }
        summaryContent.addView(row, rp);
    }

    private void addSummaryRow(String label, String value, int topDp) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        TextView l = Ui.tv(this, label, 12, Ui.MUTED, true);
        l.setLineSpacing(Ui.dp(this, 1), 1.1f);
        row.addView(l, new LinearLayout.LayoutParams(Ui.dp(this, 98), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView v = Ui.tv(this, value, 13.5f, Ui.TEXT_2, false);
        v.setLineSpacing(Ui.dp(this, 1), 1.14f);
        row.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(this, topDp);
        summaryContent.addView(row, p);
    }

    private void renderSummary(RecordSummary s, String error) {
        summaryContent.removeAllViews();
        if (error != null || s == null) {
            summaryContent.addView(summaryHeaderRow(null));
            addSummaryMessage(error != null ? error : "Couldn't summarize this record right now.", Ui.TEXT_2, 13.5f, 9);
            addSummaryMessage("You can still read the full record inside SafeCircle — your search stays open when you return.", Ui.MUTED, 12.5f, 7);
            addSummaryActions(true);
            return;
        }
        if (!s.supported || s.items.isEmpty()) {
            summaryContent.addView(summaryHeaderRow(null));
            addSummaryMessage(s.reason != null && !s.reason.isEmpty()
                    ? s.reason : "The app couldn't summarize this registry's page.", Ui.TEXT_2, 13.5f, 9);
            addSummaryMessage("Open the full official record inside SafeCircle to read the offense details there. Your search and results stay open when you come back.", Ui.MUTED, 12.5f, 7);
            addSummaryActions(true);
            return;
        }

        summaryContent.addView(summaryHeaderRow(s.classification));
        String lastGroup = "";
        boolean first = true;
        for (RecordSummary.Item it : s.items) {
            if (it.group != null && !it.group.isEmpty() && !it.group.equalsIgnoreCase(lastGroup)) {
                TextView g = Ui.label(this, it.group, Ui.TEAL);
                LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                gp.topMargin = Ui.dp(this, first ? 12 : 14);
                gp.bottomMargin = Ui.dp(this, 2);
                summaryContent.addView(g, gp);
                lastGroup = it.group;
                first = false;
            }
            if (!first) summaryContent.addView(Ui.divider(this));
            first = false;
            if (it.title != null && !it.title.isEmpty()) {
                TextView title = Ui.bold(this, it.title, 15.5f, Ui.TEXT);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tp.topMargin = Ui.dp(this, 10);
                summaryContent.addView(title, tp);
            }
            boolean hasTitle = it.title != null && !it.title.isEmpty();
            if (it.code != null && !it.code.isEmpty()) {
                TextView code = Ui.tv(this, it.code, 12.5f, Ui.TEAL_DARK, true);
                code.setLetterSpacing(0.02f);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cp.topMargin = Ui.dp(this, hasTitle ? 3 : 10);
                summaryContent.addView(code, cp);
            }
            boolean anyRow = false;
            for (String[] r : it.rows) {
                if (r == null || r.length < 2) continue;
                addSummaryRow(r[0], r[1], anyRow ? 6 : (hasTitle || (it.code != null && !it.code.isEmpty()) ? 8 : 10));
                anyRow = true;
            }
        }

        if (s.note != null && !s.note.isEmpty()) {
            addSummaryMessage(s.note, Ui.AMBER, 12.5f, 11);
        }
        String source = "Summarized from " + s.sourceName
                + (s.sourceHost.isEmpty() ? "" : " (" + s.sourceHost + ")")
                + ". Registries can update or correct records, so check the full official record before relying on a detail.";
        addSummaryMessage(source, Ui.MUTED, 12, 12);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        summarySeq++;
        super.onDestroy();
    }

    private void openRecord() {
        String uri = person.uri == null ? "" : person.uri.trim();
        if (!(uri.startsWith("https://") || uri.startsWith("http://"))) uri = Registry.NSOPW_HOME;
        String state = Registry.stateName(person.jur);
        String host = RecordParser.hostOf(uri);
        String label;
        if (state == null || state.isEmpty() || state.equalsIgnoreCase(person.jur)) label = host;
        else label = state + "  ·  " + host;
        Intent i = new Intent(this, RecordActivity.class);
        i.putExtra(RecordActivity.EXTRA_URL, uri);
        i.putExtra(RecordActivity.EXTRA_LABEL, label);
        startActivity(i);
    }

    private TextView pill(String text, int bg, int fg) {
        TextView t = Ui.tv(this, text, 11.5f, fg, true);
        t.setBackground(Ui.round(this, bg, 20));
        t.setPadding(Ui.dp(this, 9), Ui.dp(this, 4), Ui.dp(this, 9), Ui.dp(this, 4));
        return t;
    }

    private void openResearch() {
        Registry.Loc l = person.primaryLocation();
        String loc = "";
        if (l != null) {
            loc = l.cityState();
            if (loc.isEmpty() && !person.jur.isEmpty()) loc = person.jur;
        }
        Intent i = new Intent(this, MainActivity.class);
        i.putExtra("tab", "research");
        i.putExtra("researchName", person.displayName());
        i.putExtra("researchLoc", loc);
        i.putExtra("autoNews", true);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
        finish();
    }

    private void openMap() {
        Intent i = new Intent(this, MainActivity.class);
        i.putExtra("tab", "map");
        i.putExtra("mapPerson", person.toJson().toString());
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
        finish();
    }
}
