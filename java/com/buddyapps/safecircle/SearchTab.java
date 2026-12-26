package com.buddyapps.safecircle;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;

/** Name search against the official NSOPW search service. */
final class SearchTab implements MainActivity.TabPage {
    private static final long GATE_MS = 20_000L;

    private final MainActivity activity;
    private final LinearLayout root;
    private final ListView list;
    private final EditText firstInput;
    private final EditText lastInput;
    private final EditText cityInput;
    private final Spinner stateSpinner;
    private final TextView searchBtn;
    private final TextView errorText;
    private final View engineDot;
    private final TextView engineText;
    private final LinearLayout engineRow;
    private final LinearLayout summaryHolder;
    private final LinearLayout initialHolder;
    private final TextView summaryTitle;
    private final TextView summaryQuery;
    private final TextView summarySource;
    private final TextView summaryWarn;
    private final TextView summaryEmptyHint;
    private final TextView mapBtn;
    private final LinearLayout summaryCard;
    private final ArrayList<Registry.Person> results = new ArrayList<>();
    private final ResultAdapter adapter;

    private boolean loading;
    private boolean pendingSearch;
    private boolean engineOk;
    private String engineError = "";
    private String activeId;
    private int seq;
    private String lastQueryLabel = "";
    private String retrievedText = "";
    private static final String SAVE_FILE = "last_search.json";

    SearchTab(MainActivity activity) {
        this.activity = activity;
        Context c = activity;

        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        list = new ListView(c);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dp(c, 16));
        list.setBackgroundColor(Ui.BG);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setCacheColorHint(Color.TRANSPARENT);
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- Header ----
        LinearLayout headerBox = new LinearLayout(c);
        headerBox.setOrientation(LinearLayout.VERTICAL);
        headerBox.setPadding(Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 2));

        LinearLayout form = Ui.card(c, 16);
        TextView label = Ui.label(c, "Official NSOPW search", Ui.TEAL);
        form.addView(label);
        TextView heading = Ui.bold(c, "Search the national registry", 18, Ui.TEXT);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = Ui.dp(c, 6);
        form.addView(heading, hp);
        TextView blurb = Ui.tv(c, "Look up names in the U.S. Department of Justice public registry. Results come directly from the official NSOPW service.", 13, Ui.MUTED, false);
        blurb.setLineSpacing(0, 1.12f);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = Ui.dp(c, 5);
        bp.bottomMargin = Ui.dp(c, 12);
        form.addView(blurb, bp);

        LinearLayout nameRow = new LinearLayout(c);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        firstInput = Ui.nameInput(c, "First name");
        firstInput.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        lastInput = Ui.nameInput(c, "Last name");
        lastInput.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        flp.rightMargin = Ui.dp(c, 5);
        nameRow.addView(firstInput, flp);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        llp.leftMargin = Ui.dp(c, 5);
        nameRow.addView(lastInput, llp);
        form.addView(nameRow);

        cityInput = Ui.textInput(c, "City (optional)");
        cityInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = Ui.dp(c, 10);
        form.addView(cityInput, cp);

        stateSpinner = new Spinner(c);
        stateSpinner.setBackground(Ui.roundStroke(c, Ui.FIELD, Ui.LINE_2, 10, 1));
        stateSpinner.setPadding(Ui.dp(c, 8), 0, Ui.dp(c, 4), 0);
        ArrayAdapter<String> stateAdapter = new StateAdapter(c);
        stateSpinner.setAdapter(stateAdapter);
        try {
            stateSpinner.setPopupBackgroundDrawable(Ui.roundStroke(c, Ui.CARD, Ui.LINE_2, 12, 1));
        } catch (Exception ignored) {}
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 48));
        sp.topMargin = Ui.dp(c, 10);
        form.addView(stateSpinner, sp);

        searchBtn = Ui.button(c, "Search registry", "primary");
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbp.topMargin = Ui.dp(c, 14);
        searchBtn.setOnClickListener(v -> onSearchClicked());
        form.addView(searchBtn, sbp);

        errorText = Ui.tv(c, "", 13, Ui.RED, false);
        errorText.setVisibility(View.GONE);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ep.topMargin = Ui.dp(c, 9);
        errorText.setLineSpacing(0, 1.12f);
        form.addView(errorText, ep);

        engineRow = new LinearLayout(c);
        engineRow.setOrientation(LinearLayout.HORIZONTAL);
        engineRow.setGravity(Gravity.CENTER_VERTICAL);
        engineRow.setPadding(0, Ui.dp(c, 10), 0, 0);
        engineRow.setClickable(true);
        engineDot = new View(c);
        engineRow.addView(engineDot, new LinearLayout.LayoutParams(Ui.dp(c, 8), Ui.dp(c, 8)));
        engineText = Ui.tv(c, "Connecting to the official NSOPW service…", 12, Ui.MUTED, false);
        LinearLayout.LayoutParams etp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        etp.leftMargin = Ui.dp(c, 7);
        engineRow.addView(engineText, etp);
        engineRow.setOnClickListener(v -> {
            if (!engineOk) {
                engineError = "";
                setEngineText("Reconnecting to NSOPW…", Ui.MUTED, Ui.LINE_2);
                activity.retryEngine();
            }
        });
        form.addView(engineRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        headerBox.addView(form, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Summary (shown after a search)
        summaryHolder = new LinearLayout(c);
        summaryHolder.setOrientation(LinearLayout.VERTICAL);
        summaryHolder.setVisibility(View.GONE);
        summaryCard = Ui.card(c, 16);
        summaryTitle = Ui.bold(c, "", 18, Ui.TEXT);
        summaryCard.addView(summaryTitle);
        summaryQuery = Ui.tv(c, "", 13.5f, Ui.TEXT_2, true);
        LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qp.topMargin = Ui.dp(c, 5);
        summaryCard.addView(summaryQuery, qp);
        summarySource = Ui.tv(c, "", 12, Ui.MUTED, false);
        LinearLayout.LayoutParams srcp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srcp.topMargin = Ui.dp(c, 4);
        summaryCard.addView(summarySource, srcp);
        summaryWarn = Ui.tv(c, "", 12.5f, Ui.AMBER, false);
        summaryWarn.setLineSpacing(0, 1.12f);
        summaryWarn.setBackground(Ui.roundStroke(c, Ui.AMBER_BG, Ui.AMBER_LINE, 10, 1));
        summaryWarn.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = Ui.dp(c, 10);
        summaryCard.addView(summaryWarn, wp);
        summaryEmptyHint = Ui.tv(c, "", 13, Ui.TEXT_2, false);
        summaryEmptyHint.setLineSpacing(0, 1.14f);
        LinearLayout.LayoutParams ehp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ehp.topMargin = Ui.dp(c, 10);
        summaryCard.addView(summaryEmptyHint, ehp);
        mapBtn = Ui.button(c, "Map results with coordinates", "secondary");
        LinearLayout.LayoutParams mbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mbp.topMargin = Ui.dp(c, 12);
        mapBtn.setOnClickListener(v -> openMappedResults());
        summaryCard.addView(mapBtn, mbp);
        summaryHolder.addView(summaryCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        headerBox.addView(summaryHolder, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Initial guidance (shown before first search)
        initialHolder = new LinearLayout(c);
        initialHolder.setOrientation(LinearLayout.VERTICAL);
        LinearLayout howCard = Ui.card(c, 16);
        howCard.addView(Ui.label(c, "What you can do", Ui.TEAL));
        howCard.addView(step(c, "1", "Search by name", "Enter a first and last name, and optionally a city or state to narrow the list."));
        howCard.addView(step(c, "2", "Open a result", "See registered locations, aliases, and a link to the official registry record."));
        howCard.addView(step(c, "3", "Map and research", "View mapped results, check nearby areas, and look up news or court records."));
        LinearLayout.LayoutParams hcp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hcp.topMargin = Ui.dp(c, 12);
        initialHolder.addView(howCard, hcp);
        LinearLayout tip = Ui.notice(c, Ui.AMBER_BG, Ui.AMBER_LINE, Ui.AMBER,
                "Same-name matches are common. Use age, middle name, and location to tell people apart. Registry data can be delayed, incomplete, or wrong — verify at the official source, and never use it to harass or threaten anyone.");
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = Ui.dp(c, 12);
        initialHolder.addView(tip, tp);
        headerBox.addView(initialHolder, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        list.addHeaderView(headerBox, null, false);

        adapter = new ResultAdapter();
        list.setAdapter(adapter);
        updateEngineUi();

        cityInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                onSearchClicked();
                return true;
            }
            return false;
        });

        restoreLastSearch();
    }

    // ---- Last search persistence (local only: lets results survive closing or backgrounding the app) ----

    private void restoreLastSearch() {
        try {
            java.io.File f = new java.io.File(activity.getFilesDir(), SAVE_FILE);
            if (!f.exists() || f.length() == 0 || f.length() > 4_000_000) return;
            byte[] buf = new byte[(int) f.length()];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                int off = 0;
                while (off < buf.length) {
                    int r = in.read(buf, off, buf.length - off);
                    if (r < 0) break;
                    off += r;
                }
            } finally {
                try { in.close(); } catch (Exception ignored) {}
            }
            JSONObject o = new JSONObject(new String(buf, "UTF-8"));
            String first = o.optString("first", "");
            String last = o.optString("last", "");
            String city = o.optString("city", "");
            int state = o.optInt("state", 0);
            String query = o.optString("query", "");
            String retrieved = o.optString("retrieved", "");
            String warning = o.optString("warning", "");
            if (query.isEmpty() || first.isEmpty() || last.isEmpty()) return;
            if (state < 0 || state >= Registry.STATE_CODES.length) state = 0;
            ArrayList<Registry.Person> people = new ArrayList<>();
            JSONArray arr = o.optJSONArray("people");
            if (arr != null) {
                for (int i = 0; i < arr.length() && i < Registry.MAX_RESULTS; i++) {
                    JSONObject po = arr.optJSONObject(i);
                    if (po == null) continue;
                    try { people.add(Registry.Person.fromJson(po)); } catch (Exception ignored) {}
                }
            }
            firstInput.setText(first);
            lastInput.setText(last);
            cityInput.setText(city);
            stateSpinner.setSelection(state);
            lastQueryLabel = query;
            results.clear();
            results.addAll(people);
            showSummary(query, retrieved, warning);
        } catch (Exception ignored) {
            // A corrupt or outdated save file is simply ignored.
        }
    }

    private void saveLastSearch(String warning) {
        try {
            JSONObject o = new JSONObject();
            o.put("first", clean(firstInput));
            o.put("last", clean(lastInput));
            o.put("city", clean(cityInput));
            int state = stateSpinner.getSelectedItemPosition();
            o.put("state", Math.max(0, state));
            o.put("query", lastQueryLabel);
            o.put("retrieved", retrievedText);
            o.put("warning", warning == null ? "" : warning);
            JSONArray arr = new JSONArray();
            for (Registry.Person p : results) arr.put(p.toJson());
            o.put("people", arr);
            byte[] data = o.toString().getBytes("UTF-8");
            java.io.File dir = activity.getFilesDir();
            java.io.File tmp = new java.io.File(dir, SAVE_FILE + ".tmp");
            java.io.File dst = new java.io.File(dir, SAVE_FILE);
            java.io.FileOutputStream out = new java.io.FileOutputStream(tmp);
            try {
                out.write(data);
            } finally {
                try { out.close(); } catch (Exception ignored) {}
            }
            if (!tmp.renameTo(dst)) {
                // Some file systems refuse to rename over an existing file.
                if (dst.exists()) dst.delete();
                if (!tmp.renameTo(dst)) tmp.delete();
            }
        } catch (Exception ignored) {
            // Saving is a convenience only; never let it interrupt a search.
        }
    }

    /** Shows the result summary card for the current results and last query text. */
    private void showSummary(String queryLabel, String retrieved, String warning) {
        adapter.notifyDataSetChanged();
        initialHolder.setVisibility(View.GONE);
        summaryHolder.setVisibility(View.VISIBLE);

        int n = results.size();
        int geocoded = 0;
        for (Registry.Person p : results) if (p.hasGeo()) geocoded++;
        if (n == 0) {
            summaryTitle.setText("No matches found");
        } else {
            summaryTitle.setText(n + (n == 1 ? " possible match" : " possible matches"));
        }
        summaryQuery.setText(queryLabel);
        summarySource.setText(retrieved == null || retrieved.isEmpty()
                ? "Official NSOPW data"
                : "Official NSOPW data  ·  retrieved " + retrieved);

        if (warning != null && !warning.trim().isEmpty()) {
            summaryWarn.setText(warning.trim());
            summaryWarn.setVisibility(View.VISIBLE);
        } else {
            summaryWarn.setVisibility(View.GONE);
        }

        if (n == 0) {
            summaryEmptyHint.setText("Check the spelling, try a nickname or middle name in the first-name field, or remove the city or state filter. Some registries may be temporarily unavailable.");
            summaryEmptyHint.setVisibility(View.VISIBLE);
        } else {
            summaryEmptyHint.setVisibility(View.GONE);
        }

        if (geocoded > 0) {
            mapBtn.setText("Map " + geocoded + (geocoded == 1 ? " result" : " results") + " with coordinates");
            mapBtn.setVisibility(View.VISIBLE);
        } else {
            mapBtn.setVisibility(View.GONE);
        }
    }

    @Override public View view() { return root; }

    @Override public void onShown() {
        updateEngineUi();
    }

    @Override public void onHidden() {
        hideKeyboard();
    }

    @Override public void onEngineReady() {
        engineOk = true;
        engineError = "";
        updateEngineUi();
        if (pendingSearch && loading) {
            pendingSearch = false;
            beginCall();
        }
    }

    @Override public void onEngineError(String message) {
        engineOk = false;
        engineError = message == null ? "Couldn't connect to NSOPW." : message;
        updateEngineUi();
    }

    private LinearLayout step(Context c, String num, String title, String body) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = Ui.dp(c, 11);
        TextView n = Ui.tv(c, num, 13, Ui.TEAL_DARK, true);
        n.setGravity(Gravity.CENTER);
        n.setBackground(Ui.round(c, Ui.TEAL_LIGHT, 14));
        row.addView(n, new LinearLayout.LayoutParams(Ui.dp(c, 26), Ui.dp(c, 26)));
        LinearLayout text = new LinearLayout(c);
        text.setOrientation(LinearLayout.VERTICAL);
        text.addView(Ui.bold(c, title, 14, Ui.TEXT));
        TextView b = Ui.tv(c, body, 12.5f, Ui.MUTED, false);
        b.setLineSpacing(0, 1.1f);
        LinearLayout.LayoutParams btp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btp.topMargin = Ui.dp(c, 2);
        text.addView(b, btp);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(c, 10);
        row.addView(text, tlp);
        return row;
    }

    private void setEngineText(String text, int textColor, int dotColor) {
        engineText.setText(text);
        engineText.setTextColor(textColor);
        engineDot.setBackground(Ui.round(activity, dotColor, 4));
    }

    private void updateEngineUi() {
        if (engineOk) {
            setEngineText("Connected to the official NSOPW service", Ui.GREEN, Ui.GREEN);
        } else if (!engineError.isEmpty()) {
            setEngineText("Can't reach NSOPW. Tap here to retry.", Ui.RED, Ui.RED);
        } else {
            setEngineText("Connecting to the official NSOPW service…", Ui.MUTED, Ui.LINE_2);
        }
    }

    private void showError(String msg) {
        errorText.setText(msg);
        errorText.setVisibility(View.VISIBLE);
    }

    private void clearError() {
        errorText.setVisibility(View.GONE);
    }

    private void setLoading(boolean value) {
        loading = value;
        searchBtn.setEnabled(!value);
        searchBtn.setAlpha(value ? 0.68f : 1f);
        searchBtn.setText(value ? (pendingSearch ? "Waiting for NSOPW connection…" : "Searching the registry…") : "Search registry");
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            View f = activity.getCurrentFocus();
            if (imm != null && f != null) imm.hideSoftInputFromWindow(f.getWindowToken(), 0);
        } catch (Exception ignored) {}
    }

    private static String clean(EditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim().replaceAll("\\s+", " ");
    }

    private void onSearchClicked() {
        if (loading) return;
        clearError();
        hideKeyboard();
        String first = clean(firstInput);
        String last = clean(lastInput);
        String city = clean(cityInput);
        if (first.isEmpty() || last.isEmpty()) {
            showError("Enter both a first and last name. If you only know part of the name, try a common spelling or nickname.");
            return;
        }
        if (first.length() + last.length() < 3) {
            showError("Enter at least 3 letters in the name.");
            return;
        }
        if (first.length() > 50 || last.length() > 50 || city.length() > 50) {
            showError("First name, last name, and city can each be at most 50 characters.");
            return;
        }
        int statePos = stateSpinner.getSelectedItemPosition();
        if (statePos < 0 || statePos >= Registry.STATE_CODES.length) statePos = 0;
        String stateCode = Registry.STATE_CODES[statePos];
        StringBuilder q = new StringBuilder();
        q.append(first).append(' ').append(last);
        if (!city.isEmpty()) q.append(" · ").append(Registry.titleCase(city));
        if (!stateCode.isEmpty()) q.append(" · ").append(Registry.stateName(stateCode));
        lastQueryLabel = q.toString();

        setLoading(true);
        if (!activity.isEngineReady()) {
            pendingSearch = true;
            searchBtn.setText("Waiting for NSOPW connection…");
            if (engineError.isEmpty()) {
                setEngineText("Connecting to the official NSOPW service…", Ui.MUTED, Ui.LINE_2);
            }
            return;
        }
        pendingSearch = false;
        beginCall();
    }

    private void beginCall() {
        String first = clean(firstInput);
        String last = clean(lastInput);
        String city = clean(cityInput);
        int statePos = stateSpinner.getSelectedItemPosition();
        if (statePos < 0 || statePos >= Registry.STATE_CODES.length) statePos = 0;
        String stateCode = Registry.STATE_CODES[statePos];

        long wait = ApiClock.remainingMs(activity, GATE_MS);
        if (wait > 0) {
            setLoading(false);
            showError("Please wait " + ((wait + 999) / 1000) + " seconds. The official registry limits how often it can be searched.");
            return;
        }
        try {
            JSONObject body = new JSONObject();
            body.put("firstName", first);
            body.put("lastName", last);
            if (!city.isEmpty()) body.put("city", city);
            JSONArray jur = new JSONArray();
            if (!stateCode.isEmpty()) jur.put(stateCode);
            body.put("jurisdictions", jur);
            body.put("clientIp", "");
            ApiClock.tryAcquire(activity, GATE_MS);
            seq++;
            activeId = "search-" + seq;
            setLoading(true);
            searchBtn.setText("Searching the registry…");
            if (!activity.callEngine(activeId, body)) {
                activeId = null;
                setLoading(false);
                pendingSearch = false;
                activity.engineFailed("The connection to NSOPW was interrupted.");
                showError("The connection to NSOPW was interrupted. Tap the connection status to retry, then search again.");
            }
        } catch (Exception e) {
            setLoading(false);
            showError("Couldn't start the search. Try again.");
        }
    }

    public void onResult(String id, int httpStatus, String body) {
        if (activeId == null || !activeId.equals(id)) return;
        activeId = null;
        setLoading(false);

        Registry.Result result;
        try {
            result = Registry.parseSearch(body, null, null);
        } catch (Exception e) {
            String m = e.getMessage() == null ? "" : e.getMessage();
            if (httpStatus == 429 || m.contains("429") || m.contains("slow down")) {
                showError(Registry.errorForStatus(429));
            } else if (m.startsWith("The registry") || m.startsWith("NSOPW") || m.startsWith("Enter both")
                    || m.startsWith("One of") || m.startsWith("That state") || m.startsWith("The search") || m.startsWith("That state")) {
                showError(m);
            } else if (httpStatus >= 500) {
                showError("NSOPW is having trouble right now (" + httpStatus + "). Try again shortly.");
            } else {
                showError("Couldn't get results from NSOPW. Check your connection and try again. If it keeps happening, tap the connection status to reconnect.");
            }
            return;
        }

        results.clear();
        results.addAll(result.people);
        retrievedText = Ui.today() + " at " + Ui.nowTime();
        String warning = result.warningText == null ? "" : result.warningText.trim();
        showSummary(lastQueryLabel, retrievedText, warning);
        saveLastSearch(warning);
        list.setSelection(0);
    }

    private void openMappedResults() {
        ArrayList<Registry.Person> mapped = new ArrayList<>();
        for (Registry.Person p : results) if (p.hasGeo()) mapped.add(p);
        if (mapped.isEmpty()) {
            Ui.toast(activity, "None of these results include map coordinates.");
            return;
        }
        activity.openMapForResults(mapped);
    }

    @Override
    public void destroy() {
        results.clear();
    }

    static String jurisdictionLabel(String jur) {
        if (jur == null || jur.isEmpty()) return "Jurisdiction not listed";
        String name = Registry.stateName(jur);
        if (name == null || name.isEmpty() || name.equalsIgnoreCase(jur)) return jur;
        return name + " (" + jur + ")";
    }

    // ---- Adapters ----

    private final class StateAdapter extends ArrayAdapter<String> {
        StateAdapter(Context c) {
            super(c, android.R.layout.simple_spinner_item, Registry.STATE_NAMES);
        }

        private TextView make(String text, int paddingV) {
            TextView t = Ui.tv(activity, text, 15, Ui.TEXT, false);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setPadding(Ui.dp(activity, 6), Ui.dp(activity, paddingV), Ui.dp(activity, 6), Ui.dp(activity, paddingV));
            return t;
        }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            return make(getItem(position), 12);
        }

        @Override public View getDropDownView(int position, View convertView, ViewGroup parent) {
            TextView t = make(getItem(position), 12);
            t.setBackgroundColor(Ui.CARD);
            return t;
        }
    }

    private final class ResultAdapter extends BaseAdapter {
        @Override public int getCount() { return results.size(); }
        @Override public Object getItem(int position) { return results.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final Registry.Person p = results.get(position);
            Context c = activity;

            LinearLayout wrap = new LinearLayout(c);
            wrap.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 14), Ui.dp(c, 10));

            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(Ui.dp(c, 15), Ui.dp(c, 14), Ui.dp(c, 15), Ui.dp(c, 13));
            card.setBackground(Ui.ripple(c, Ui.CARD, 0x3314B8A6, 16, Ui.LINE, 1));
            card.setElevation(Ui.dp(c, 1));
            card.setClickable(true);
            card.setFocusable(true);

            LinearLayout mainRow = new LinearLayout(c);
            mainRow.setOrientation(LinearLayout.HORIZONTAL);
            mainRow.setGravity(Gravity.TOP);

            ImageView photo = new ImageView(c);
            photo.setContentDescription(p.imageUri.isEmpty()
                    ? "No official registry photo available"
                    : "Official registry photo of " + p.displayName());
            PhotoLoader.get(c).bind(photo, p.imageUri, 12);
            LinearLayout.LayoutParams php = new LinearLayout.LayoutParams(Ui.dp(c, 70), Ui.dp(c, 82));
            php.rightMargin = Ui.dp(c, 12);
            mainRow.addView(photo, php);

            LinearLayout infoCol = new LinearLayout(c);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            TextView name = Ui.bold(c, p.displayName(), 17, Ui.TEXT);
            name.setLineSpacing(0, 1.05f);
            infoCol.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            String meta = p.ageLabel() + "  ·  " + p.genderLabel() + "  ·  " + jurisdictionLabel(p.jur);
            TextView metaView = Ui.tv(c, meta, 12.5f, Ui.TEXT_2, true);
            metaView.setLineSpacing(0, 1.1f);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mp.topMargin = Ui.dp(c, 5);
            infoCol.addView(metaView, mp);

            if (p.absconder) {
                TextView badge = Ui.tv(c, "ABSCONDED", 10.5f, Ui.RED, true);
                badge.setLetterSpacing(0.06f);
                badge.setBackground(Ui.round(c, Ui.RED_BG, 20));
                badge.setPadding(Ui.dp(c, 8), Ui.dp(c, 4), Ui.dp(c, 8), Ui.dp(c, 4));
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bp.topMargin = Ui.dp(c, 7);
                infoCol.addView(badge, bp);
            }
            mainRow.addView(infoCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(mainRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // Location
            Registry.Loc loc = p.primaryLocation();
            LinearLayout locRow = new LinearLayout(c);
            locRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lrp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lrp.topMargin = Ui.dp(c, 11);
            View pin = new View(c);
            pin.setBackground(Ui.round(c, Ui.TEAL, 5));
            LinearLayout.LayoutParams pinp = new LinearLayout.LayoutParams(Ui.dp(c, 7), Ui.dp(c, 7));
            pinp.topMargin = Ui.dp(c, 5);
            pinp.rightMargin = Ui.dp(c, 8);
            locRow.addView(pin, pinp);
            String locText;
            if (loc == null) {
                locText = "No registered location listed";
            } else {
                StringBuilder sb = new StringBuilder();
                if (!loc.isResidence()) sb.append(loc.typeLabel()).append("  ·  ");
                if (!loc.line1().isEmpty()) sb.append(loc.line1());
                if (!loc.line2().isEmpty()) {
                    if (sb.length() > 0 && !sb.toString().endsWith("  ·  ")) sb.append(", ");
                    sb.append(loc.line2());
                }
                if (sb.length() == 0) sb.append("Location details not listed");
                locText = sb.toString();
            }
            TextView locView = Ui.tv(c, locText, 13.5f, Ui.TEXT_2, false);
            locView.setLineSpacing(0, 1.12f);
            locRow.addView(locView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(locRow, lrp);

            if (p.aliasCount > 0 && !p.aliases.isEmpty()) {
                StringBuilder al = new StringBuilder("Also known as: ");
                int show = Math.min(2, p.aliases.size());
                for (int i = 0; i < show; i++) {
                    if (i > 0) al.append("; ");
                    al.append(p.aliases.get(i));
                }
                if (p.aliasCount > show) al.append("  +").append(p.aliasCount - show).append(" more");
                TextView alias = Ui.tv(c, al.toString(), 12, Ui.MUTED, false);
                alias.setSingleLine(true);
                alias.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                alp.topMargin = Ui.dp(c, 6);
                card.addView(alias, alp);
            }

            LinearLayout bottom = new LinearLayout(c);
            bottom.setOrientation(LinearLayout.HORIZONTAL);
            bottom.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams btp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            btp.topMargin = Ui.dp(c, 10);
            String locInfo;
            if (p.locations.size() > 1) locInfo = p.locations.size() + " registered locations";
            else if (loc != null && loc.hasGeo()) locInfo = "Map coordinates available";
            else locInfo = "";
            TextView info = Ui.tv(c, locInfo, 11.5f, Ui.MUTED, false);
            bottom.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView more = Ui.tv(c, "View details  ›", 13.5f, Ui.TEAL, true);
            bottom.addView(more);
            card.addView(bottom, btp);

            card.setOnClickListener(v -> activity.openDetail(p, null));
            wrap.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            wrap.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return wrap;
        }
    }
}
