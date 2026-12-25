package com.buddyapps.safecircle;

import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.net.URLEncoder;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** News headlines via Google News RSS, plus paths to court-record and web searches in the browser. */
final class ResearchTab implements MainActivity.TabPage {
    private static final int SHOW_ARTICLES = 15;

    private final MainActivity activity;
    private final ScrollView scroll;
    private final EditText nameInput;
    private final EditText locInput;
    private final TextView newsBtn;
    private final TextView statusText;
    private final LinearLayout articlesHolder;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newSingleThreadExecutor();

    private boolean destroyed;
    private boolean loading;
    private int seq;
    private String lastQuery = "";

    ResearchTab(MainActivity activity) {
        this.activity = activity;
        Context c = activity;

        scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setClipToPadding(false);

        LinearLayout content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 24));
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Form
        LinearLayout form = Ui.card(c, 16);
        form.addView(Ui.label(c, "News and court research", Ui.TEAL));
        TextView head = Ui.bold(c, "Look into news and court records", 18, Ui.TEXT);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = Ui.dp(c, 6);
        form.addView(head, hp);
        TextView blurb = Ui.tv(c, "Find recent news mentions and open public court-record searches. Research links open third-party sites in your browser.",
                13, Ui.MUTED, false);
        blurb.setLineSpacing(0, 1.12f);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = Ui.dp(c, 5);
        bp.bottomMargin = Ui.dp(c, 12);
        form.addView(blurb, bp);

        nameInput = Ui.nameInput(c, "Person's name (First Last)");
        nameInput.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        form.addView(nameInput, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        locInput = Ui.textInput(c, "City or state (optional)");
        locInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(c, 10);
        form.addView(locInput, lp);
        locInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                startNewsSearch();
                return true;
            }
            return false;
        });

        newsBtn = Ui.button(c, "Search recent news", "primary");
        LinearLayout.LayoutParams nbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nbp.topMargin = Ui.dp(c, 14);
        newsBtn.setOnClickListener(v -> startNewsSearch());
        form.addView(newsBtn, nbp);

        statusText = Ui.tv(c, "Enter a name to find recent news headlines. Add a city or state to narrow results.", 13, Ui.MUTED, false);
        statusText.setLineSpacing(0, 1.12f);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stp.topMargin = Ui.dp(c, 10);
        form.addView(statusText, stp);
        content.addView(form, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        articlesHolder = new LinearLayout(c);
        articlesHolder.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ahp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ahp.topMargin = Ui.dp(c, 12);
        content.addView(articlesHolder, ahp);

        // External links
        LinearLayout links = Ui.card(c, 16);
        LinearLayout.LayoutParams lkp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lkp.topMargin = Ui.dp(c, 12);
        links.addView(Ui.label(c, "Court records and web search", Ui.TEAL));
        TextView ldesc = Ui.tv(c, "These open the search in your browser using the name and location above. CourtListener is a free public archive of federal and state court records; some documents need a free account.",
                13, Ui.MUTED, false);
        ldesc.setLineSpacing(0, 1.12f);
        LinearLayout.LayoutParams ldp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ldp.topMargin = Ui.dp(c, 7);
        ldp.bottomMargin = Ui.dp(c, 6);
        links.addView(ldesc, ldp);

        links.addView(linkButton("CourtListener — court filings (RECAP)  ↗", () ->
                openExternal("https://www.courtlistener.com/?q=" + enc(query()) + "&type=r&order_by=score+desc"), true));
        links.addView(linkButton("CourtListener — court opinions  ↗", () ->
                openExternal("https://www.courtlistener.com/?q=" + enc(query()) + "&type=o&order_by=score+desc"), true));
        links.addView(linkButton("Google News — open news search  ↗", () ->
                openExternal("https://news.google.com/search?q=" + enc(query()) + "&hl=en-US&gl=US&ceid=US:en"), true));
        links.addView(linkButton("Google — web search  ↗", () ->
                openExternal("https://www.google.com/search?q=" + enc(query())), true));
        content.addView(links, lkp);

        // Caution
        LinearLayout caution = Ui.card(c, 16);
        LinearLayout.LayoutParams cap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cap.topMargin = Ui.dp(c, 12);
        caution.addView(Ui.label(c, "Before you rely on a result", Ui.MUTED));
        caution.addView(bullet(c, "Same-name results may be about a different person. Check age, middle name, location, and dates."));
        caution.addView(bullet(c, "A news mention or arrest is not proof of a current registry status, and an acquittal or dropped charge may not appear in later headlines."));
        caution.addView(bullet(c, "For registry details, always use the official NSOPW record. In an emergency, call 911."));
        content.addView(caution, cap);

        TextView newsNote = Ui.tv(c, "Headlines come from Google News. CourtListener and Google open in your browser; SafeCircle does not control those sites or save what you search.",
                11.5f, Ui.MUTED, false);
        newsNote.setLineSpacing(0, 1.12f);
        LinearLayout.LayoutParams nnp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nnp.topMargin = Ui.dp(c, 12);
        nnp.leftMargin = Ui.dp(c, 4);
        nnp.rightMargin = Ui.dp(c, 4);
        content.addView(newsNote, nnp);
    }

    @Override public View view() { return scroll; }
    @Override public void onShown() {}
    @Override public void onHidden() {
        try {
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            View f = activity.getCurrentFocus();
            if (imm != null && f != null) imm.hideSoftInputFromWindow(f.getWindowToken(), 0);
        } catch (Exception ignored) {}
    }
    @Override public void onEngineReady() {}
    @Override public void onEngineError(String message) {}

    private TextView bullet(Context c, String text) {
        TextView t = Ui.tv(c, "•  " + text, 13, Ui.TEXT_2, false);
        t.setLineSpacing(0, 1.14f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(c, 8);
        t.setLayoutParams(p);
        return t;
    }

    private TextView linkButton(String text, Runnable action, boolean last) {
        Context c = activity;
        TextView b = Ui.button(c, text, "secondary");
        b.setTextColor(Ui.NAVY);
        b.setTextSize(14);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(Ui.dp(c, 14), Ui.dp(c, 11), Ui.dp(c, 14), Ui.dp(c, 11));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(c, 8);
        b.setLayoutParams(p);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return "";
        }
    }

    private String cleanName() {
        return nameInput.getText() == null ? "" : nameInput.getText().toString().trim().replaceAll("\\s+", " ");
    }

    private String cleanLoc() {
        return locInput.getText() == null ? "" : locInput.getText().toString().trim().replaceAll("\\s+", " ");
    }

    private String query() {
        String n = cleanName();
        String l = cleanLoc();
        return l.isEmpty() ? n : n + " " + l;
    }

    private void openExternal(String url) {
        if (cleanName().isEmpty()) {
            showStatus("Enter a person's name first.", Ui.RED, false);
            try { nameInput.requestFocus(); } catch (Exception ignored) {}
            return;
        }
        if (query().length() > 180) {
            showStatus("That name and location are too long. Shorten them and try again.", Ui.RED, false);
            return;
        }
        Ui.openUrl(activity, url);
    }

    void prefill(String name, String location, boolean autoNews) {
        if (name != null) nameInput.setText(name);
        if (location != null) locInput.setText(location);
        if (autoNews && name != null && !name.trim().isEmpty()) {
            scroll.post(this::startNewsSearch);
        }
    }

    private void showStatus(String text, int color, boolean loadingStyle) {
        statusText.setText(text);
        statusText.setTextColor(color);
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            View f = activity.getCurrentFocus();
            if (imm != null && f != null) imm.hideSoftInputFromWindow(f.getWindowToken(), 0);
        } catch (Exception ignored) {}
    }

    private void startNewsSearch() {
        if (destroyed || loading) return;
        hideKeyboard();
        String name = cleanName();
        if (name.isEmpty()) {
            showStatus("Enter a person's name, for example \"John Smith\" or a nickname you know.", Ui.RED, false);
            return;
        }
        if (name.length() < 3) {
            showStatus("Enter at least 3 characters for the name.", Ui.RED, false);
            return;
        }
        if (name.length() > 80 || cleanLoc().length() > 80) {
            showStatus("Keep the name and location under 80 characters each.", Ui.RED, false);
            return;
        }
        String q = "\"" + name.replace("\"", "") + "\"" + (cleanLoc().isEmpty() ? "" : " " + cleanLoc());
        lastQuery = q;
        final int mySeq = ++seq;
        loading = true;
        newsBtn.setEnabled(false);
        newsBtn.setAlpha(0.68f);
        newsBtn.setText("Searching recent news…");
        articlesHolder.removeAllViews();
        showStatus("Searching recent news for " + q + "…", Ui.BLUE, true);
        pool.execute(() -> {
            List<NewsClient.Article> found = null;
            String error = null;
            try {
                found = NewsClient.search(q);
            } catch (Exception e) {
                error = e.getMessage() == null ? "Network error" : e.getMessage();
            }
            final List<NewsClient.Article> finalFound = found;
            final String finalError = error;
            handler.post(() -> {
                if (destroyed || mySeq != seq) return;
                loading = false;
                newsBtn.setEnabled(true);
                newsBtn.setAlpha(1f);
                newsBtn.setText("Search recent news");
                if (finalError != null) {
                    showStatus("Couldn't load news right now (" + finalError + "). Check your connection and try again.", Ui.RED, false);
                    return;
                }
                showArticles(finalFound == null ? new java.util.ArrayList<>() : finalFound);
            });
        });
    }

    private void showArticles(List<NewsClient.Article> articles) {
        articlesHolder.removeAllViews();
        if (articles.isEmpty()) {
            showStatus("No recent news articles were found for " + lastQuery + ". Try a shorter name or remove the city/state filter, or use the court links below.", Ui.MUTED, false);
            return;
        }
        int n = articles.size();
        showStatus(n + " recent news article" + (n == 1 ? "" : "s") + " found for " + lastQuery + ". Tap an article to open it. Same-name results may be about someone else.", Ui.TEXT_2, false);

        LinearLayout headRow = new LinearLayout(activity);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView head = Ui.label(activity, "Recent news", Ui.TEAL);
        headRow.addView(head, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView count = Ui.tv(activity, n + " found", 11.5f, Ui.MUTED, true);
        headRow.addView(count);
        LinearLayout.LayoutParams hrp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hrp.bottomMargin = Ui.dp(activity, 8);
        articlesHolder.addView(headRow, hrp);

        int show = Math.min(SHOW_ARTICLES, n);
        for (int i = 0; i < show; i++) {
            NewsClient.Article a = articles.get(i);
            articlesHolder.addView(articleCard(a), articleLp(i == show - 1 && n <= show));
        }
        if (n > show) {
            TextView more = Ui.button(activity, "View all " + n + " results on Google News  ↗", "secondary");
            more.setTextColor(Ui.NAVY);
            more.setTextSize(14);
            more.setOnClickListener(v -> Ui.openUrl(activity,
                    "https://news.google.com/search?q=" + enc(lastQuery) + "&hl=en-US&gl=US&ceid=US:en"));
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mp.bottomMargin = Ui.dp(activity, 2);
            articlesHolder.addView(more, mp);
        }
    }

    private LinearLayout.LayoutParams articleLp(boolean last) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = Ui.dp(activity, last ? 2 : 9);
        return p;
    }

    private LinearLayout articleCard(NewsClient.Article a) {
        Context c = activity;
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(c, 15), Ui.dp(c, 13), Ui.dp(c, 15), Ui.dp(c, 12));
        card.setBackground(Ui.ripple(c, Ui.CARD, 0x3314B8A6, 16, Ui.LINE, 1));
        card.setElevation(Ui.dp(c, 1));
        card.setClickable(true);
        card.setFocusable(true);

        TextView title = Ui.bold(c, a.title, 15, Ui.TEXT);
        title.setLineSpacing(0, 1.14f);
        title.setMaxLines(4);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title);

        LinearLayout metaRow = new LinearLayout(c);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mrp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrp.topMargin = Ui.dp(c, 8);
        StringBuilder meta = new StringBuilder();
        if (a.source != null && !a.source.isEmpty()) meta.append(a.source);
        if (a.date != null && !a.date.isEmpty()) {
            if (meta.length() > 0) meta.append("  ·  ");
            meta.append(a.date);
        }
        TextView metaView = Ui.tv(c, meta.toString(), 12.5f, Ui.TEAL_DARK, true);
        metaView.setSingleLine(true);
        metaView.setEllipsize(TextUtils.TruncateAt.END);
        metaRow.addView(metaView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView open = Ui.tv(c, "Read  ↗", 12.5f, Ui.TEAL, true);
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        op.leftMargin = Ui.dp(c, 8);
        metaRow.addView(open, op);
        card.addView(metaRow, mrp);

        card.setOnClickListener(v -> {
            if (a.link != null && (a.link.startsWith("https://") || a.link.startsWith("http://"))) Ui.openUrl(activity, a.link);
        });
        return card;
    }

    @Override
    public void destroy() {
        destroyed = true;
        handler.removeCallbacksAndMessages(null);
        pool.shutdownNow();
    }
}
