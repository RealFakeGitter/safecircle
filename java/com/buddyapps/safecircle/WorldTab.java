package com.buddyapps.safecircle;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * World tab: searchable UK community records (offenders.org.uk), Nigeria's official NAPTIP
 * convicted-offender register, and browser links to other countries' registers and official checks.
 */
final class WorldTab implements MainActivity.TabPage {
    private static final int NG_CHUNK = 8;

    private final MainActivity activity;
    private final ScrollView scroll;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private boolean destroyed;

    // ---- UK state ----
    private final EditText ukInput;
    private final TextView[] ukChips = new TextView[3];
    private final TextView ukBtn;
    private final TextView ukStatus;
    private final LinearLayout ukResults;
    private final TextView ukMore;
    private String ukSex = "";
    private boolean ukLoading;
    private int ukReq;
    private String ukQuery = "";
    private int ukPage, ukPages, ukTotal;
    private final ArrayList<WorldRegistry.UkRecord> ukRecords = new ArrayList<>();

    // ---- Nigeria state ----
    private final EditText ngInput;
    private final TextView ngBtn;
    private final TextView ngStatus;
    private final LinearLayout ngResults;
    private final TextView ngMore;
    private boolean ngLoading;
    private int ngReq;
    private String ngQuery = "";
    private int ngTotal, ngShown;
    private final ArrayList<WorldRegistry.NgRecord> ngRecords = new ArrayList<>();

    WorldTab(MainActivity activity) {
        this.activity = activity;
        final Context c = activity;

        scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setClipToPadding(false);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);

        LinearLayout content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 28));
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- Intro ----
        LinearLayout intro = card(c);
        intro.addView(Ui.label(c, "World registries", Ui.TEAL));
        TextView ihead = Ui.bold(c, "Public records beyond the U.S.", 18, Ui.TEXT);
        intro.addView(ihead, topMargin(c, 6));
        TextView iblurb = Ui.tv(c, "The official U.S. national search is in the Search tab. Here you can search a UK community records database and Nigeria's official convicted-offender register, and open other countries' registers in your browser.", 13, Ui.MUTED, false);
        iblurb.setLineSpacing(0, 1.12f);
        intro.addView(iblurb, topMargin(c, 5));
        LinearLayout iwarn = Ui.notice(c, Ui.AMBER_BG, Ui.AMBER_LINE, Ui.AMBER,
                "Most countries do not publish sex offender registers. The UK has no public register: the UK records here come from offenders.org.uk, a third-party site built from news reports — not a police register. Treat every record as unverified, check the original source, and never use it to harass anyone.");
        intro.addView(iwarn, topMargin(c, 12));
        content.addView(intro);

        // ---- United Kingdom ----
        LinearLayout uk = card(c);
        uk.addView(Ui.label(c, "United Kingdom  ·  third-party", Ui.TEAL));
        uk.addView(Ui.bold(c, "UK public records", 18, Ui.TEXT), topMargin(c, 6));
        TextView ukBlurb = Ui.tv(c, "Searches offenders.org.uk, a community database compiled from UK news reports. You can search a name, a place or a keyword. Each record links to the article it came from.", 13, Ui.MUTED, false);
        ukBlurb.setLineSpacing(0, 1.12f);
        uk.addView(ukBlurb, topMargin(c, 5));

        ukInput = Ui.textInput(c, "Name, place or keyword");
        ukInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        ukInput.setImeActionLabel("Search", EditorInfo.IME_ACTION_SEARCH);
        uk.addView(ukInput, topMargin(c, 12));
        ukInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                startUkSearch();
                return true;
            }
            return false;
        });

        LinearLayout ukSexRow = new LinearLayout(c);
        ukSexRow.setOrientation(LinearLayout.HORIZONTAL);
        ukSexRow.setGravity(Gravity.CENTER_VERTICAL);
        String[] sexLabels = {"All", "Male", "Female"};
        String[] sexValues = {"", "male", "female"};
        for (int i = 0; i < 3; i++) {
            final String value = sexValues[i];
            TextView chip = chip(c, sexLabels[i]);
            ukChips[i] = chip;
            chip.setOnClickListener(v -> {
                ukSex = value;
                refreshUkChips();
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) cp.leftMargin = Ui.dp(c, 8);
            ukSexRow.addView(chip, cp);
        }
        uk.addView(ukSexRow, topMargin(c, 10));
        refreshUkChips();

        ukBtn = Ui.button(c, "Search UK records", "primary");
        ukBtn.setOnClickListener(v -> startUkSearch());
        uk.addView(ukBtn, topMargin(c, 12));

        ukStatus = Ui.tv(c, "Search by name, or by a place or keyword such as “Liverpool”.", 12.5f, Ui.MUTED, false);
        ukStatus.setLineSpacing(0, 1.12f);
        uk.addView(ukStatus, topMargin(c, 10));
        content.addView(uk);

        ukResults = new LinearLayout(c);
        ukResults.setOrientation(LinearLayout.VERTICAL);
        content.addView(ukResults, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ukMore = Ui.button(c, "Load more UK results", "secondary");
        ukMore.setVisibility(View.GONE);
        ukMore.setOnClickListener(v -> loadMoreUk());
        LinearLayout.LayoutParams ump = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ump.bottomMargin = Ui.dp(c, 12);
        content.addView(ukMore, ump);

        // ---- Nigeria ----
        LinearLayout ng = card(c);
        ng.addView(Ui.label(c, "Nigeria  ·  official NAPTIP register", Ui.TEAL));
        ng.addView(Ui.bold(c, "Nigeria sexual offender database", 18, Ui.TEXT), topMargin(c, 6));
        TextView ngBlurb = Ui.tv(c, "Searches Nigeria's National Sexual Offender Database (NSOD), run by the government agency NAPTIP. It lists convicted cases only, so the same person can appear more than once; most records do not include a photo.", 13, Ui.MUTED, false);
        ngBlurb.setLineSpacing(0, 1.12f);
        ng.addView(ngBlurb, topMargin(c, 5));

        ngInput = Ui.textInput(c, "Surname, other names or alias");
        ngInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        ngInput.setImeActionLabel("Search", EditorInfo.IME_ACTION_SEARCH);
        ng.addView(ngInput, topMargin(c, 12));
        ngInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                startNgSearch();
                return true;
            }
            return false;
        });

        ngBtn = Ui.button(c, "Search Nigeria register", "primary");
        ngBtn.setOnClickListener(v -> startNgSearch());
        ng.addView(ngBtn, topMargin(c, 12));

        ngStatus = Ui.tv(c, "Enter a surname or part of a name to search convicted cases.", 12.5f, Ui.MUTED, false);
        ngStatus.setLineSpacing(0, 1.12f);
        ng.addView(ngStatus, topMargin(c, 10));
        content.addView(ng);

        ngResults = new LinearLayout(c);
        ngResults.setOrientation(LinearLayout.VERTICAL);
        content.addView(ngResults, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ngMore = Ui.button(c, "Show more matches", "secondary");
        ngMore.setVisibility(View.GONE);
        ngMore.setOnClickListener(v -> {
            ngShown = Math.min(ngRecords.size(), ngShown + NG_CHUNK);
            renderNgChunk();
        });
        LinearLayout.LayoutParams nmp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nmp.bottomMargin = Ui.dp(c, 12);
        content.addView(ngMore, nmp);

        // ---- More countries and official checks ----
        LinearLayout more = card(c);
        more.addView(Ui.label(c, "More countries and official checks", Ui.TEAL));
        more.addView(Ui.bold(c, "Open other registers in your browser", 18, Ui.TEXT), topMargin(c, 6));
        TextView mBlurb = Ui.tv(c, "Many countries keep their registers private and only let police or vetting agencies check them. These official public registers and help services open in your browser; some are in local languages or may change.", 13, Ui.MUTED, false);
        mBlurb.setLineSpacing(0, 1.12f);
        more.addView(mBlurb, topMargin(c, 5));

        more.addView(subHead(c, "Public registers in other countries"));
        more.addView(linkRow(c, "South Korea — Sex Offender Notification e  ↗",
                "Official public register (Korean only). Search by conditions, school radius or map.",
                "https://www.sexoffender.go.kr/indexN.nsc"));
        more.addView(linkRow(c, "Poland — Register of Sexual Offence Perpetrators  ↗",
                "Official register (Polish and English). Search by name; shows photos, date of birth and region.",
                "https://rps.ms.gov.pl/"));
        more.addView(linkRow(c, "Maldives — Child Sex Offender Registry  ↗",
                "Official registry from the Maldives Ministry of Health.",
                "https://offenders.health.gov.mv/"));
        more.addView(linkRow(c, "Canada (Manitoba) — Sex Offender Notifications  ↗",
                "Provincial notification program; not a searchable register. The page explains how to ask for information.",
                "https://www.gov.mb.ca/justice/commsafe/notification/index.html"));
        more.addView(linkRow(c, "United States — NSOPW  ↗",
                "Official U.S. Department of Justice national registry (also searchable in the Search tab).",
                "https://www.nsopw.gov/"));

        more.addView(subHead(c, "Official checks in the UK"));
        more.addView(linkRow(c, "United Kingdom — Sarah's Law (police disclosure)  ↗",
                "Ask the police whether someone who has access to your child has a record for child sexual offences. Call 101 or use this gov.uk guidance.",
                "https://www.gov.uk/guidance/find-out-if-a-person-has-a-record-for-child-sexual-offences"));
        more.addView(linkRow(c, "United Kingdom — DBS check  ↗",
                "Official criminal record checks for employers and volunteers working with children or vulnerable adults.",
                "https://www.gov.uk/find-out-dbs-check"));

        more.addView(subHead(c, "Help and reporting"));
        more.addView(linkRow(c, "Stop It Now (UK)  ↗",
                "Free, confidential helpline and online help for anyone worried about child sexual abuse.",
                "https://www.stopitnow.org.uk/"));
        more.addView(linkRow(c, "NSPCC (UK)  ↗",
                "Report concerns about a child online, or call 0808 800 5000.",
                "https://www.nspcc.org.uk/keeping-children-safe/reporting-abuse/"));
        more.addView(linkRow(c, "CyberTipline (US)  ↗",
                "Report suspected child sexual exploitation to the National Center for Missing & Exploited Children.",
                "https://www.missingkids.org/gethelpnow/cybertipline"));

        more.addView(subHead(c, "Where this list comes from"));
        more.addView(linkRow(c, "OSINT-me — list of public sex offender registers  ↗",
                "The 2021 article that inspired this list. It also discusses countries such as Canada, the UK and Ireland that do not publish registers.",
                "https://osintme.com/index.php/2021/08/31/osint-list-of-public-sex-offenders-registers/"));
        content.addView(more);

        TextView foot = Ui.tv(c, "SafeCircle is not affiliated with offenders.org.uk, NAPTIP, or any government. World records can be outdated, incomplete or about a different person with the same name — always verify at the source. In an emergency, call your local emergency number.", 11.5f, Ui.MUTED, false);
        foot.setLineSpacing(0, 1.12f);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.leftMargin = Ui.dp(c, 4);
        fp.rightMargin = Ui.dp(c, 4);
        fp.topMargin = Ui.dp(c, 2);
        content.addView(foot, fp);
    }

    @Override public View view() { return scroll; }
    @Override public void onShown() {}
    @Override public void onHidden() { hideKeyboard(); }
    @Override public void onEngineReady() {}
    @Override public void onEngineError(String message) {}

    @Override
    public void destroy() {
        destroyed = true;
        pool.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    // ---- UK search ----

    private void refreshUkChips() {
        String[] values = {"", "male", "female"};
        for (int i = 0; i < ukChips.length; i++) {
            boolean sel = values[i].equals(ukSex);
            ukChips[i].setTextColor(sel ? Ui.ON_ACCENT : Ui.TEXT_2);
            ukChips[i].setBackground(Ui.ripple(activity, sel ? Ui.TEAL : Ui.FIELD, 0x4414B8A6, 18, sel ? Ui.TEAL : Ui.LINE_2, 1));
            ukChips[i].setSelected(sel);
        }
    }

    private void startUkSearch() {
        if (destroyed || ukLoading) return;
        String q = ukInput.getText() == null ? "" : ukInput.getText().toString().trim().replaceAll("\\s+", " ");
        if (q.length() < 2) {
            setStatus(ukStatus, "Enter a name, place or keyword (at least 2 characters).", Ui.RED);
            try { ukInput.requestFocus(); } catch (Exception ignored) {}
            return;
        }
        if (q.length() > 100) q = q.substring(0, 100);
        hideKeyboard();
        ukQuery = q;
        ukPage = 0;
        ukPages = 0;
        ukTotal = 0;
        ukRecords.clear();
        ukResults.removeAllViews();
        ukMore.setVisibility(View.GONE);
        ukLoading = true;
        final int seq = ++ukReq;
        final String sex = ukSex;
        final String query = q;
        ukBtn.setText("Searching…");
        setStatus(ukStatus, "Searching UK records for “" + query + "”…", Ui.MUTED);
        pool.execute(() -> {
            try {
                String html = WorldRegistry.fetchHtml(WorldRegistry.ukSearchUrl(query, sex, 1));
                final WorldRegistry.UkPage page = WorldRegistry.parseUk(html);
                main.post(() -> {
                    if (destroyed || seq != ukReq) return;
                    ukLoading = false;
                    ukBtn.setText("Search UK records");
                    onUkPage(page, true);
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (destroyed || seq != ukReq) return;
                    ukLoading = false;
                    ukBtn.setText("Search UK records");
                    setStatus(ukStatus, "Couldn't reach offenders.org.uk right now. Check your connection and try again.", Ui.RED);
                });
            }
        });
    }

    private void loadMoreUk() {
        if (destroyed || ukLoading || ukPage >= ukPages) return;
        ukLoading = true;
        final int seq = ++ukReq;
        final int next = ukPage + 1;
        final String q = ukQuery;
        final String sex = ukSex;
        ukMore.setText("Loading page " + next + "…");
        pool.execute(() -> {
            try {
                String html = WorldRegistry.fetchHtml(WorldRegistry.ukSearchUrl(q, sex, next));
                final WorldRegistry.UkPage page = WorldRegistry.parseUk(html);
                main.post(() -> {
                    if (destroyed || seq != ukReq) return;
                    ukLoading = false;
                    onUkPage(page, false);
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (destroyed || seq != ukReq) return;
                    ukLoading = false;
                    ukMore.setText("Load more UK results");
                    setStatus(ukStatus, "Couldn't load more UK results. Check your connection and tap again.", Ui.RED);
                });
            }
        });
    }

    private void onUkPage(WorldRegistry.UkPage page, boolean reset) {
        ukPage = page.page;
        ukPages = page.pages;
        ukTotal = reset ? page.total : Math.max(ukTotal, page.total);
        if (reset) {
            ukRecords.clear();
            ukResults.removeAllViews();
        }
        if (page.records.isEmpty()) {
            if (reset) {
                setStatus(ukStatus, "No UK records matched “" + ukQuery + "”. Try a shorter name, part of a name, or a place.", Ui.MUTED);
            }
            ukMore.setVisibility(View.GONE);
            return;
        }
        for (WorldRegistry.UkRecord r : page.records) {
            ukRecords.add(r);
            ukResults.addView(ukCard(r));
        }
        String count = String.format(Locale.US, "%,d", ukTotal) + (ukTotal == 1 ? " UK record" : " UK records")
                + " for “" + ukQuery + "” · page " + ukPage + " of " + Math.max(ukPages, ukPage);
        setStatus(ukStatus, count, Ui.MUTED);
        if (ukPage < ukPages) {
            ukMore.setText("Load more UK results (page " + (ukPage + 1) + " of " + ukPages + ")");
            ukMore.setVisibility(View.VISIBLE);
        } else {
            ukMore.setVisibility(View.GONE);
        }
    }

    private View ukCard(final WorldRegistry.UkRecord r) {
        final Context c = activity;
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(c, 15), Ui.dp(c, 14), Ui.dp(c, 15), Ui.dp(c, 13));
        card.setBackground(Ui.ripple(c, Ui.CARD, 0x3314B8A6, 16, Ui.LINE, 1));
        card.setClickable(true);
        card.setFocusable(true);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.bottomMargin = Ui.dp(c, 10);
        card.setLayoutParams(cp);

        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);

        ImageView photo = new ImageView(c);
        photo.setContentDescription(r.photoUrl.isEmpty() ? "No photo available" : "Photo of " + r.name);
        PhotoLoader.get(c).bind(photo, r.photoUrl, 12);
        LinearLayout.LayoutParams php = new LinearLayout.LayoutParams(Ui.dp(c, 70), Ui.dp(c, 82));
        php.rightMargin = Ui.dp(c, 12);
        row.addView(photo, php);

        LinearLayout info = new LinearLayout(c);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.bold(c, r.name.isEmpty() ? "Unknown name" : r.name, 17, Ui.TEXT);
        name.setLineSpacing(0, 1.05f);
        info.addView(name);

        StringBuilder meta = new StringBuilder();
        if (!r.age.isEmpty()) meta.append("Age ").append(r.age);
        if (!r.gender.isEmpty()) {
            if (meta.length() > 0) meta.append("  ·  ");
            meta.append(r.gender);
        }
        if (!r.city.isEmpty()) {
            if (meta.length() > 0) meta.append("  ·  ");
            meta.append(r.city);
        }
        if (meta.length() > 0) {
            TextView mv = Ui.tv(c, meta.toString(), 12.5f, Ui.TEXT_2, true);
            info.addView(mv, topMargin(c, 2));
        }
        if (!r.date.isEmpty()) {
            info.addView(Ui.tv(c, "Record date " + r.date, 11.5f, Ui.MUTED, false), topMargin(c, 1));
        }
        if (!r.summary.isEmpty()) {
            TextView sv = Ui.tv(c, r.summary, 13, Ui.TEXT_2, false);
            sv.setMaxLines(3);
            sv.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(sv, topMargin(c, 5));
        }
        final TextView toggle = Ui.tv(c, "View details  ›", 13.5f, Ui.TEAL, true);
        info.addView(toggle, topMargin(c, 6));
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final LinearLayout details = new LinearLayout(c);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setVisibility(View.GONE);
        final boolean[] built = {false};
        card.setOnClickListener(v -> {
            if (!built[0]) {
                buildUkDetails(c, details, r);
                built[0] = true;
            }
            boolean show = details.getVisibility() != View.VISIBLE;
            details.setVisibility(show ? View.VISIBLE : View.GONE);
            toggle.setText(show ? "Hide details  ˅" : "View details  ›");
        });
        card.addView(details, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.setContentDescription("UK record for " + r.name + ". Tap for details.");
        return card;
    }

    private void buildUkDetails(Context c, LinearLayout details, WorldRegistry.UkRecord r) {
        details.addView(Ui.divider(c), topMargin(c, 12));
        if (!r.locations.isEmpty()) {
            details.addView(Ui.label(c, "Listed location", Ui.MUTED));
            TextView loc = Ui.tv(c, r.locations, 13.5f, Ui.TEXT, true);
            loc.setLineSpacing(0, 1.12f);
            details.addView(loc, topMargin(c, 4));
        }
        if (!r.details.isEmpty()) {
            details.addView(Ui.label(c, "Record details", Ui.MUTED), topMargin(c, r.locations.isEmpty() ? 0 : 10));
            TextView det = Ui.tv(c, r.details, 13.5f, Ui.TEXT_2, false);
            det.setLineSpacing(0, 1.14f);
            details.addView(det, topMargin(c, 4));
        }
        if (!r.sourceUrl.isEmpty()) {
            details.addView(linkRow(c, "Original source article  ↗",
                    (r.sourceHost.isEmpty() ? "News report" : r.sourceHost) + " — opens in your browser", r.sourceUrl));
        }
        details.addView(linkRow(c, "Full record on offenders.org.uk  ↗",
                "Opens the third-party profile in your browser", r.profileUrl()));
        TextView note = Ui.tv(c, "Third-party community record compiled from news reports. It may be outdated or wrong, and it is not a police register.", 11.5f, Ui.MUTED, false);
        note.setLineSpacing(0, 1.12f);
        details.addView(note, topMargin(c, 8));
    }

    // ---- Nigeria search ----

    private void startNgSearch() {
        if (destroyed || ngLoading) return;
        String q = ngInput.getText() == null ? "" : ngInput.getText().toString().trim().replaceAll("\\s+", " ");
        if (q.length() < 2) {
            setStatus(ngStatus, "Enter a surname or part of a name (at least 2 characters).", Ui.RED);
            try { ngInput.requestFocus(); } catch (Exception ignored) {}
            return;
        }
        if (q.length() > 100) q = q.substring(0, 100);
        hideKeyboard();
        ngQuery = q;
        ngLoading = true;
        final int seq = ++ngReq;
        final String query = q;
        ngBtn.setText("Searching…");
        setStatus(ngStatus, "Searching Nigeria's register for “" + query + "”…", Ui.MUTED);
        pool.execute(() -> {
            try {
                String html = WorldRegistry.fetchHtml(WorldRegistry.ngSearchUrl(query));
                final WorldRegistry.NgResult result = WorldRegistry.parseNg(html);
                main.post(() -> {
                    if (destroyed || seq != ngReq) return;
                    ngLoading = false;
                    ngBtn.setText("Search Nigeria register");
                    ngRecords.clear();
                    ngRecords.addAll(result.records);
                    ngTotal = result.total;
                    ngShown = 0;
                    ngResults.removeAllViews();
                    ngMore.setVisibility(View.GONE);
                    if (ngRecords.isEmpty()) {
                        setStatus(ngStatus, "No convicted cases matched “" + ngQuery + "”. Check the spelling or try part of a name.", Ui.MUTED);
                        return;
                    }
                    renderNgChunk();
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (destroyed || seq != ngReq) return;
                    ngLoading = false;
                    ngBtn.setText("Search Nigeria register");
                    setStatus(ngStatus, "Couldn't reach Nigeria's NSOD register right now. Check your connection and try again.", Ui.RED);
                });
            }
        });
    }

    private void renderNgChunk() {
        Context c = activity;
        int target = Math.min(ngRecords.size(), ngShown + NG_CHUNK);
        for (int i = ngShown; i < target; i++) {
            ngResults.addView(ngCard(ngRecords.get(i)));
        }
        ngShown = target;
        String count = String.format(Locale.US, "%,d", Math.max(ngTotal, ngRecords.size()))
                + (ngTotal == 1 ? " convicted case" : " convicted cases")
                + " for “" + ngQuery + "” · showing " + ngShown;
        setStatus(ngStatus, count, Ui.MUTED);
        if (ngShown < ngRecords.size()) {
            ngMore.setText("Show more matches (" + ngShown + " of " + ngRecords.size() + ")");
            ngMore.setVisibility(View.VISIBLE);
        } else {
            ngMore.setVisibility(View.GONE);
        }
    }

    private View ngCard(final WorldRegistry.NgRecord r) {
        final Context c = activity;
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(c, 15), Ui.dp(c, 14), Ui.dp(c, 15), Ui.dp(c, 13));
        card.setBackground(Ui.ripple(c, Ui.CARD, 0x3314B8A6, 16, Ui.LINE, 1));
        card.setClickable(true);
        card.setFocusable(true);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.bottomMargin = Ui.dp(c, 10);
        card.setLayoutParams(cp);

        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);

        ImageView photo = new ImageView(c);
        photo.setContentDescription(r.photoUrl.isEmpty() ? "No photo listed" : "Photo of " + r.name);
        PhotoLoader.get(c).bind(photo, r.photoUrl, 12);
        LinearLayout.LayoutParams php = new LinearLayout.LayoutParams(Ui.dp(c, 70), Ui.dp(c, 82));
        php.rightMargin = Ui.dp(c, 12);
        row.addView(photo, php);

        LinearLayout info = new LinearLayout(c);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.bold(c, r.name, 17, Ui.TEXT);
        name.setLineSpacing(0, 1.05f);
        info.addView(name);

        if (!r.offence.isEmpty()) {
            TextView off = Ui.tv(c, r.offence, 13, Ui.TEAL_DARK, true);
            off.setLineSpacing(0, 1.1f);
            info.addView(off, topMargin(c, 3));
        }
        if (!r.court.isEmpty()) {
            TextView ct = Ui.tv(c, r.court, 12.5f, Ui.TEXT_2, false);
            ct.setLineSpacing(0, 1.1f);
            info.addView(ct, topMargin(c, 3));
        }
        if (!r.sentence.isEmpty()) {
            TextView sn = Ui.tv(c, "Sentence: " + r.sentence, 12.5f, Ui.MUTED, false);
            sn.setLineSpacing(0, 1.1f);
            info.addView(sn, topMargin(c, 3));
        }
        final TextView toggle = Ui.tv(c, "View details  ›", 13.5f, Ui.TEAL, true);
        info.addView(toggle, topMargin(c, 6));
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final LinearLayout details = new LinearLayout(c);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setVisibility(View.GONE);
        final boolean[] built = {false};
        card.setOnClickListener(v -> {
            if (!built[0]) {
                buildNgDetails(c, details, r);
                built[0] = true;
            }
            boolean show = details.getVisibility() != View.VISIBLE;
            details.setVisibility(show ? View.VISIBLE : View.GONE);
            toggle.setText(show ? "Hide details  ˅" : "View details  ›");
        });
        card.addView(details, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.setContentDescription("Nigeria record for " + r.name + ". Tap for details.");
        return card;
    }

    private void buildNgDetails(Context c, LinearLayout details, WorldRegistry.NgRecord r) {
        details.addView(Ui.divider(c), topMargin(c, 12));
        for (String[] kv : r.rows) {
            LinearLayout block = new LinearLayout(c);
            block.setOrientation(LinearLayout.VERTICAL);
            block.addView(Ui.label(c, kv[0], Ui.MUTED));
            TextView v = Ui.tv(c, kv[1], 13.5f, Ui.TEXT, false);
            v.setLineSpacing(0, 1.14f);
            block.addView(v, topMargin(c, 2));
            details.addView(block, topMargin(c, 8));
        }
        if (r.photoUrl.isEmpty()) {
            TextView np = Ui.tv(c, "No photo is listed for this case on the official register.", 12, Ui.MUTED, false);
            details.addView(np, topMargin(c, 10));
        }
        details.addView(linkRow(c, "Search this name on the official NSOD register  ↗",
                "nsod.naptip.gov.ng — opens in your browser", r.detailUrl()));
        TextView note = Ui.tv(c, "Official NAPTIP data, shown as listed. Convicted cases only; verify on the official register. In an emergency in Nigeria, call 112 or 199.", 11.5f, Ui.MUTED, false);
        note.setLineSpacing(0, 1.12f);
        details.addView(note, topMargin(c, 8));
    }

    // ---- UI helpers ----

    private LinearLayout card(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16));
        card.setBackground(Ui.roundStroke(c, Ui.CARD, Ui.LINE, 16, 1));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = Ui.dp(c, 12);
        card.setLayoutParams(p);
        return card;
    }

    private static LinearLayout.LayoutParams topMargin(Context c, int dp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(c, dp);
        return p;
    }

    private TextView chip(Context c, String text) {
        TextView t = Ui.tv(c, text, 13, Ui.TEXT_2, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(c, 16), Ui.dp(c, 8), Ui.dp(c, 16), Ui.dp(c, 8));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    private TextView subHead(Context c, String text) {
        TextView t = Ui.label(c, text, Ui.TEAL_DARK);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(c, 16);
        t.setLayoutParams(p);
        return t;
    }

    private View linkRow(Context c, String title, String desc, String url) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
        row.setBackground(Ui.ripple(c, Ui.FIELD, 0x3314B8A6, 10, Ui.LINE, 1));
        TextView t = Ui.tv(c, title, 14, Ui.TEAL_DARK, true);
        t.setLineSpacing(0, 1.1f);
        row.addView(t);
        if (desc != null && !desc.isEmpty()) {
            TextView d = Ui.tv(c, desc, 12, Ui.MUTED, false);
            d.setLineSpacing(0, 1.12f);
            row.addView(d, topMargin(c, 3));
        }
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(title + ". Opens in your browser.");
        row.setOnClickListener(v -> Ui.openUrl(activity, url));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(c, 8);
        row.setLayoutParams(p);
        return row;
    }

    private static void setStatus(TextView t, String text, int color) {
        t.setText(text);
        t.setTextColor(color);
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            View f = activity.getCurrentFocus();
            if (imm != null && f != null) imm.hideSoftInputFromWindow(f.getWindowToken(), 0);
        } catch (Exception ignored) {}
    }
}
