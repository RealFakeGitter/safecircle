package com.buddyapps.safecircle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java parsers that pull offense and conviction details out of official state registry record
 * pages. No Android or third-party dependencies, so the same code can be tested on a desktop JVM.
 * Only pages the user explicitly opens are parsed; nothing is crawled or stored on a server.
 */
final class RecordParser {
    private static final int CI = Pattern.CASE_INSENSITIVE | Pattern.DOTALL;

    private RecordParser() {}

    // ------------------------------------------------------------------ entry point

    static RecordSummary parse(String uri, String html) {
        RecordSummary s = new RecordSummary();
        s.sourceUrl = uri == null ? "" : uri;
        String host = hostOf(s.sourceUrl);
        s.sourceHost = host;
        if (html == null) html = "";
        try {
            if (isHost(host, "sor.dps.texas.gov")) {
                parseTexas(s, html);
            } else if (isHost(host, "state.sor.gbi.ga.gov")) {
                parseGeorgia(s, html);
            } else if (isHost(host, "sor.dps.ms.gov")) {
                parseMississippi(s, html);
            } else if (isHost(host, "mspsor.com")) {
                parseMiVa(s, html, "Michigan State Police — Sex Offender Registry");
            } else if (isHost(host, "vspsor.com")) {
                parseMiVa(s, html, "Virginia State Police — Sex Offender Registry");
            } else if (isHost(host, "meganslaw.psp.pa.gov")) {
                parsePennsylvania(s, html);
            } else if (isHost(host, "sexoffender.ncsbi.gov")) {
                parseNorthCarolina(s, html);
            } else if (isHost(host, "mshp.dps.missouri.gov")) {
                parseMissouri(s, html);
            } else if (isHost(host, "sor.nebraska.gov")) {
                parseNebraska(s, html);
            } else if (isHost(host, "apps.wv.gov")) {
                parseWestVirginia(s, html);
            } else if (isHost(host, "kspsor.state.ky.us")) {
                parseKentucky(s, html);
            } else if (isHost(host, "meganslaw.ca.gov")) {
                parseCalifornia(s, html);
            } else if (isHost(host, "isp.idaho.gov")) {
                parseIdaho(s, html);
            } else if (isHost(host, "business.nh.gov")) {
                parseNewHampshire(s, html);
            } else if (isHost(host, "kbi.ks.gov")) {
                parseKansas(s, html);
            } else if (isHost(host, "sor.csosa.net")) {
                parseDistrictOfColumbia(s, html);
            } else {
                s.sourceName = host;
            }
        } catch (Exception e) {
            s.items.clear();
        }
        if (s.sourceName.isEmpty()) s.sourceName = host.isEmpty() ? "Official registry" : host;
        if (s.items.isEmpty()) {
            markUnsupported(s, html);
        } else {
            s.supported = true;
            s.reason = "";
            s.finishItems();
        }
        return s;
    }

    static String hostOf(String url) {
        if (url == null) return "";
        String u = url.trim().toLowerCase(Locale.US);
        int i = u.indexOf("://");
        if (i >= 0) u = u.substring(i + 3);
        int slash = u.indexOf('/');
        if (slash >= 0) u = u.substring(0, slash);
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        int at = u.lastIndexOf('@');
        if (at >= 0) u = u.substring(at + 1);
        int colon = u.indexOf(':');
        if (colon >= 0) u = u.substring(0, colon);
        return u;
    }

    static boolean isHost(String host, String suffix) {
        if (host == null) return false;
        host = host.toLowerCase(Locale.US);
        return host.equals(suffix) || host.endsWith("." + suffix);
    }

    private static void markUnsupported(RecordSummary s, String html) {
        s.supported = false;
        String lower = html.toLowerCase(Locale.US);
        List<String> text = lines(html);
        int textChars = 0;
        for (String l : text) textChars += l.length();
        if (html.trim().length() < 60 || (textChars < 20 && !lower.contains("captcha"))) {
            s.reason = "The registry returned an empty page for this record.";
        } else if (isScriptShell(html, lower, textChars)) {
            s.reason = "This registry builds its record pages with JavaScript in the browser, so there is no plain page to summarize.";
        } else if (containsAny(lower, "captcha", "are you a human", "recaptcha", "hcaptcha", "human verification",
                "verify you are human", "robot check", "i'm not a robot", "i am not a robot", "prove you are human")) {
            s.reason = "This registry asks for a CAPTCHA or human check before showing its records, and the app can't fill that in for you.";
        } else if (containsAny(lower, "enable js", "enable javascript", "ad blocker", "just a moment",
                "checking your browser", "cf-chl", "cf-browser-verification", "attention required", "access denied",
                "request blocked")) {
            s.reason = "This registry blocks automated page reads, so the app can't summarize the record for you.";
        } else if (containsAny(lower, "terms and conditions", "terms of use", "user agreement", "agree to the terms",
                "must read and agree", "accept the terms", "conditions of use", "before entering")
                || (lower.contains("disclaimer") && textChars < 2500)) {
            s.reason = "This registry shows a terms or disclaimer page before the record, so there is nothing to summarize yet.";
        } else {
            s.reason = "The app couldn't find offense details in the page this registry returned. Its layout may have changed, or it may be showing an agreement or search page.";
        }
    }

    private static boolean isScriptShell(String html, String lower, int textChars) {
        if (lower.contains("<app-root") || lower.contains("ng-version") || lower.contains("__next_data__")
                || lower.contains("data-reactroot") || lower.contains("id=\"root\"") || lower.contains("id='root'")
                || lower.contains("window.__") && textChars < 300) return true;
        int scripts = countOf(lower, "<script");
        return scripts > 0 && textChars < 350 && html.length() < 15000;
    }

    // ------------------------------------------------------------------ Texas (sor.dps.texas.gov)

    private static void parseTexas(RecordSummary s, String html) {
        s.sourceName = "Texas Department of Public Safety — Sex Offender Registry";
        int a = indexOfIgnoreCase(html, ">Offenses</h2>");
        if (a < 0) return;
        int b = indexOfIgnoreCase(html, ">Photos</h2>", a);
        if (b < 0) b = indexOfIgnoreCase(html, "Important Caveat", a);
        if (b < 0) b = html.length();
        String seg = html.substring(a, b);
        Matcher m = Pattern.compile("<h2[^>]*>([\\s\\S]*?)</h2>", CI).matcher(seg);
        List<int[]> spans = new ArrayList<>();
        List<String> heads = new ArrayList<>();
        while (m.find()) {
            spans.add(new int[]{m.start(), m.end()});
            heads.add(inline(m.group(1)));
        }
        for (int i = 0; i < spans.size(); i++) {
            String head = heads.get(i);
            if (head.toLowerCase(Locale.US).startsWith("offense")) {
                head = head.replaceFirst("(?i)^offense\\s*:?\\s*", "");
            }
            if (head.isEmpty() || head.equalsIgnoreCase("Offenses")) continue;
            int bodyStart = spans.get(i)[1];
            int bodyEnd = i + 1 < spans.size() ? spans.get(i + 1)[0] : seg.length();
            String body = seg.substring(bodyStart, bodyEnd);
            RecordSummary.Item item = new RecordSummary.Item();
            item.title = smart(head);
            String victimSex = "", victimAge = "", disposition = "", judgment = "";
            for (String[] r : rows(body)) {
                if (r.length < 2) continue;
                String label = stripColon(r[0]);
                String val = r[1];
                if (val.isEmpty()) continue;
                if (label.equalsIgnoreCase("Statute")) item.code = val;
                else if (label.equalsIgnoreCase("Victim Sex")) victimSex = val;
                else if (label.equalsIgnoreCase("Victim Age")) victimAge = val;
                else if (label.equalsIgnoreCase("Disposition Date")) disposition = val;
                else if (label.equalsIgnoreCase("Judgment")) judgment = val;
                else item.add(label, val);
            }
            s.items.add(item);
            if (!disposition.isEmpty()) item.add("Disposition date", disposition);
            String victim = joinComma(victimSex, victimAge.isEmpty() || victimAge.equalsIgnoreCase("unknown") ? "" : "age " + victimAge);
            if (!victim.isEmpty()) item.add("Victim", victim);
            if (!judgment.isEmpty()) item.add("Judgment", judgment);
        }
    }

    // ------------------------------------------------------------------ Georgia (state.sor.gbi.ga.gov)

    private static void parseGeorgia(RecordSummary s, String html) {
        s.sourceName = "Georgia Bureau of Investigation — Sex Offender Registry";
        Matcher t = Pattern.compile("<table[^>]*id=\"[^\"]*offenses[^\"]*\"[^>]*>([\\s\\S]*?)</table>", CI).matcher(html);
        if (!t.find()) return;
        for (String[] r : rows(t.group(1))) {
            if (r.length < 4) continue;
            if (r[0].equalsIgnoreCase("Counts") || r[1].toLowerCase(Locale.US).contains("conviction date")) continue;
            String counts = r[0], date = r[1], state = r[2], offense = r[3];
            RecordSummary.Item item = new RecordSummary.Item();
            item.title = smart(offense);
            if (item.title.isEmpty()) continue;
            s.items.add(item);
            String when = joinComma(date, state);
            if (!when.isEmpty()) item.add("Convicted", when);
            if (!counts.isEmpty() && !counts.equals("1")) item.add("Counts", counts);
        }
    }

    // ------------------------------------------------------------------ Mississippi (state.sor.dps.ms.gov)

    private static void parseMississippi(RecordSummary s, String html) {
        s.sourceName = "Mississippi Department of Public Safety — Sex Offender Registry";
        Matcher t = Pattern.compile("<table[^>]*id=\"[^\"]*offenses[^\"]*\"[^>]*>([\\s\\S]*?)</table>", CI).matcher(html);
        if (!t.find()) return;
        for (String[] r : rows(t.group(1))) {
            if (r.length < 4) continue;
            if (r[0].equalsIgnoreCase("Conviction Date") || r[2].equalsIgnoreCase("Offense Code")) continue;
            String date = r[0], location = r[1], code = r[2], desc = r[3];
            RecordSummary.Item item = new RecordSummary.Item();
            item.code = normalizeHyphens(code);
            // Long registry descriptions often append a legal definition after a slash; keep that as a note.
            int slash = desc.indexOf('/');
            String noteText = "";
            if (slash >= 3 && desc.length() - slash > 30) {
                noteText = desc.substring(slash + 1).trim();
                desc = desc.substring(0, slash).trim();
            }
            item.title = smart(desc);
            if (item.title.isEmpty() && item.code.isEmpty()) continue;
            s.items.add(item);
            if (!date.isEmpty()) item.add("Convicted", date);
            // The location cell holds the parish/county and state together, e.g. "East Baton Rouge LA".
            if (!location.isEmpty()) item.add("Location", smart(location));
            if (!noteText.isEmpty()) item.add("Registry note", noteText);
        }
    }

    // ------------------------------------------------------------------ Michigan / Virginia (mspsor.com, vspsor.com)

    private static void parseMiVa(RecordSummary s, String html, String source) {
        s.sourceName = source;
        int a = indexOfIgnoreCase(html, "id=\"offenses\"");
        if (a < 0) a = indexOfIgnoreCase(html, "id=\"convictions\"");
        if (a < 0) {
            int c = indexOfIgnoreCase(html, "Date Convicted:");
            if (c < 0) return;
            int card = lastIndexOfIgnoreCase(html, "<div class=\"card", c);
            a = Math.max(0, card);
        }
        int nextTab = indexOfIgnoreCase(html, "tab-pane", a + 12);
        int b = html.length();
        if (nextTab > 0) {
            int div = lastIndexOfIgnoreCase(html, "<div", nextTab);
            if (div > a) b = div;
        }
        String seg = html.substring(a, b);
        Matcher card = Pattern.compile("<div class=\"card-header[^\"]*\">\\s*<span>([\\s\\S]*?)</span>", CI).matcher(seg);
        List<int[]> spans = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        while (card.find()) {
            spans.add(new int[]{card.start(), card.end()});
            titles.add(inline(card.group(1)));
        }
        Pattern pair = Pattern.compile(
                "<div class=\"col text-(?:right|end)\">\\s*([\\s\\S]*?)\\s*</div>\\s*<div class=\"col (?:font-weight-bold|fw-bold)\">\\s*([\\s\\S]*?)\\s*</div>", CI);
        for (int i = 0; i < spans.size(); i++) {
            int bodyStart = spans.get(i)[1];
            int bodyEnd = i + 1 < spans.size() ? spans.get(i + 1)[0] : seg.length();
            String body = seg.substring(bodyStart, bodyEnd);
            RecordSummary.Item item = new RecordSummary.Item();
            String title = titles.get(i);
            Matcher dash = Pattern.compile("^([0-9A-Za-z.\\-]+)\\s+-\\s+(.+)$").matcher(title);
            if (dash.matches()) {
                item.code = dash.group(1).trim();
                item.title = smart(dash.group(2));
            } else {
                item.title = smart(title);
            }
            Matcher pm = pair.matcher(body);
            while (pm.find()) {
                String label = stripColon(inline(pm.group(1)));
                String val = inline(pm.group(2));
                if (label.isEmpty() || val.isEmpty()) continue;
                String rowLabel = miVaLabel(label);
                if (rowLabel == null) continue;
                if (label.equalsIgnoreCase("Counts") && val.equals("1")) continue;
                if (label.equalsIgnoreCase("Attempted") && val.equalsIgnoreCase("No")) continue;
                item.add(rowLabel, val);
            }
            if (!item.title.isEmpty() || !item.code.isEmpty()) s.items.add(item);
        }
    }

    private static String miVaLabel(String label) {
        String l = label.toLowerCase(Locale.US);
        if (l.equals("date convicted")) return "Convicted";
        if (l.equals("conviction state")) return "Conviction state";
        if (l.equals("county")) return "County";
        if (l.equals("court")) return "Court";
        if (l.equals("court case number")) return "Case no.";
        if (l.equals("counts")) return "Counts";
        if (l.equals("attempted")) return "Attempted";
        if (l.equals("victim age")) return "Victim age";
        if (l.equals("offense date") || l.equals("date of offense")) return "Offense date";
        if (l.equals("details")) return null;
        return label;
    }

    // ------------------------------------------------------------------ Pennsylvania (meganslaw.psp.pa.gov)

    private static void parsePennsylvania(RecordSummary s, String html) {
        s.sourceName = "Pennsylvania State Police — Megan's Law Public Website";
        String primary = "", offenderType = "", tier = "", registered = "", updated = "";
        Matcher dl = Pattern.compile("<dt[^>]*>\\s*([\\s\\S]*?)\\s*</dt>\\s*<dd[^>]*>([\\s\\S]*?)</dd>", CI).matcher(html);
        while (dl.find()) {
            String label = inline(dl.group(1));
            String val = inline(dl.group(2));
            if (val.isEmpty()) continue;
            String l = label.toLowerCase(Locale.US);
            if (l.equals("primary offense")) primary = val;
            else if (l.equals("offender type")) offenderType = val;
            else if (l.equals("tier")) tier = val;
            else if (l.equals("registration start")) registered = val;
            else if (l.equals("last updated")) updated = val;
        }
        if (!tier.isEmpty()) {
            s.classification = tier.toLowerCase(Locale.US).startsWith("tier") ? smart(tier) : "Tier " + tier;
        } else if (!offenderType.isEmpty()) {
            s.classification = smart(offenderType);
        }
        if (primary.isEmpty()) return;
        RecordSummary.Item item = new RecordSummary.Item();
        String[] ct = splitCodeTitle(primary);
        item.code = ct[0];
        item.title = smart(ct[1]);
        if (!registered.isEmpty()) item.add("Registered", registered);
        if (!updated.isEmpty()) item.add("Record updated", updated);
        s.items.add(item);
    }

    /** Parses the separate "Offenses" tab page that Pennsylvania links from the main record. */
    static List<RecordSummary.Item> parsePennsylvaniaOffenses(String html) {
        List<RecordSummary.Item> out = new ArrayList<>();
        if (html == null) return out;
        Matcher cell = Pattern.compile(
                "<span class=\"gridTxtLbl[^\"]*\">\\s*([\\s\\S]*?)\\s*</span>\\s*<span class=\"gridDataItem[^\"]*\">\\s*([\\s\\S]*?)\\s*</span>", CI).matcher(html);
        RecordSummary.Item cur = null;
        while (cell.find()) {
            String label = stripColon(inline(cell.group(1)));
            String val = inline(cell.group(2));
            if (label.equalsIgnoreCase("Offense")) {
                cur = new RecordSummary.Item();
                String[] ct = splitCodeTitle(val);
                cur.code = ct[0];
                cur.title = smart(ct[1]);
                out.add(cur);
            } else if (cur != null && !val.isEmpty()) {
                String l = label.toLowerCase(Locale.US);
                if (l.equals("offense date")) cur.add("Offense date", val);
                else if (l.equals("conviction date")) cur.add("Convicted", val);
                else if (l.equals("is victim minor")) cur.add("Victim minor", val.replaceAll("\\*+$", "").trim());
                else if (!label.isEmpty()) cur.add(label, val);
            }
        }
        return out;
    }

    static String findPennsylvaniaOffensesUrl(String html) {
        if (html == null) return null;
        Matcher m = Pattern.compile("href=\"(/OffenderDetails/Offenses/\\d+)\"", CI).matcher(html);
        if (m.find()) return "https://www.meganslaw.psp.pa.gov" + m.group(1);
        return null;
    }

    private static String[] splitCodeTitle(String value) {
        String v = value == null ? "" : value.trim();
        Matcher m = Pattern.compile("^([0-9A-Za-z.\\-]+)\\s*[-\\u2010-\\u2015]\\s*(.+)$").matcher(v);
        if (m.matches()) return new String[]{m.group(1).trim(), m.group(2).trim()};
        return new String[]{"", v};
    }

    // ------------------------------------------------------------------ North Carolina (sexoffender.ncsbi.gov)

    private static void parseNorthCarolina(RecordSummary s, String html) {
        s.sourceName = "North Carolina State Bureau of Investigation — Sex Offender Registry";
        List<String> ls = lines(html);
        int start = indexOfLineIgnoreCase(ls, "Conviction Information");
        if (start < 0) return;
        RecordSummary.Item cur = null;
        String label = null;
        for (int i = start + 1; i < ls.size(); i++) {
            String l = ls.get(i);
            if (l.equalsIgnoreCase("Note")) break;
            if (l.matches("(?i)^Offense\\s+\\d+$")) {
                cur = new RecordSummary.Item();
                s.items.add(cur);
                label = null;
                continue;
            }
            if (cur == null) continue;
            if (l.endsWith(":") && l.length() <= 48) {
                label = stripColon(l);
                continue;
            }
            if (label == null) continue;
            String val = l;
            String lab = label;
            label = null;
            boolean none = isEmptyValue(val);
            if (lab.equalsIgnoreCase("Statute")) cur.code = val;
            else if (lab.equalsIgnoreCase("Description")) cur.title = smart(val);
            else if (lab.equalsIgnoreCase("Conviction Date")) {
                if (!none) cur.add("Convicted", val);
            } else if (lab.equalsIgnoreCase("Offense Date")) {
                if (!none) cur.add("Offense date", val);
            } else if (lab.equalsIgnoreCase("County - State")) {
                if (!none) cur.add("County", smart(val));
            } else if (lab.equalsIgnoreCase("Release Date")) {
                if (!none) cur.add("Released", val);
            } else if (lab.equalsIgnoreCase("Probation")) {
                if (!none) cur.add("Probation", val);
            } else if (lab.equalsIgnoreCase("Confinement")) {
                if (!none) cur.add("Confinement", val);
            } else if (lab.equalsIgnoreCase("Victim's Age")) {
                if (!none) cur.add("Victim age", val);
            } else if (lab.equalsIgnoreCase("Offender's Age")) {
                if (!none) cur.add("Offender age at conviction", val);
            } else if (lab.equalsIgnoreCase("Out-of-State Statute")) {
                if (!none) cur.add("Out-of-state statute", val);
            } else if (lab.equalsIgnoreCase("Out-of-State Description")) {
                if (!none) cur.add("Out-of-state offense", smart(val));
            }
        }
    }

    // ------------------------------------------------------------------ Missouri (mshp.dps.missouri.gov)

    private static void parseMissouri(RecordSummary s, String html) {
        s.sourceName = "Missouri State Highway Patrol — Sex Offender Registry";
        List<String> ls = lines(html);
        for (int i = 0; i + 1 < ls.size(); i++) {
            if (ls.get(i).equalsIgnoreCase("Tier Level")) {
                for (int j = i + 1; j < Math.min(ls.size(), i + 5); j++) {
                    String v = ls.get(j);
                    if (v.matches("^[0-9]+$")) {
                        s.classification = "Tier " + v;
                        break;
                    }
                    if (v.toLowerCase(Locale.US).startsWith("tier")) {
                        s.classification = smart(v);
                        break;
                    }
                    if (v.equals("]") || v.equals("-->") || v.matches("^\\[.*")) continue;
                }
                break;
            }
        }
        int start = indexOfLineIgnoreCase(ls, "Most Recent Offense");
        if (start < 0) return;
        RecordSummary.Item item = null;
        String label = null;
        for (int i = start + 1; i < ls.size(); i++) {
            String l = ls.get(i);
            if (l.equalsIgnoreCase("Physical Description") || l.equalsIgnoreCase("Home Address")) break;
            if (l.endsWith(":") && l.length() <= 48) {
                String cand = stripColon(l);
                if (isMoLabel(cand)) {
                    label = cand;
                    continue;
                }
            }
            if (label == null) continue;
            if (l.equals("*") || l.equals(",") || l.equals("]") || l.equals("-->") || l.equalsIgnoreCase("More Information")
                    || l.toLowerCase(Locale.US).startsWith("this link reflects")) continue;
            String lab = label;
            label = null;
            if (lab.equalsIgnoreCase("Offense")) {
                item = new RecordSummary.Item();
                item.title = smart(l);
                s.items.add(item);
            } else if (item != null) {
                if (lab.equalsIgnoreCase("Date")) item.add("Offense date", l);
                else if (lab.equalsIgnoreCase("Offender Age at Time of Offense")) item.add("Age at offense", l);
                else if (lab.equalsIgnoreCase("Victim Gender/Age")) item.add("Victim (gender/age)", l);
                else if (lab.equalsIgnoreCase("Offense City/State")) item.add("Offense location", l);
                else item.add(lab, l);
            }
        }
        if (item != null) s.note = "Most recent offense listed on the registry record.";
    }

    private static boolean isMoLabel(String cand) {
        String l = cand.toLowerCase(Locale.US);
        return l.equals("offense") || l.equals("date") || l.equals("offender age at time of offense")
                || l.equals("victim gender/age") || l.equals("offense city/state");
    }

    // ------------------------------------------------------------------ Nebraska (sor.nebraska.gov)

    private static void parseNebraska(RecordSummary s, String html) {
        s.sourceName = "Nebraska State Patrol — Sex Offender Registry";
        int a = indexOfIgnoreCase(html, "Sex Crime Conviction");
        if (a < 0) return;
        int b = indexOfIgnoreCase(html, "This public notification", a);
        if (b < 0) b = html.length();
        String seg = html.substring(a, Math.min(html.length(), Math.max(b, a + 50)));
        Matcher m = Pattern.compile("<div class=\"info_line\">\\s*<span>([\\s\\S]*?)</span>([\\s\\S]*?)</div>", CI).matcher(seg);
        RecordSummary.Item cur = null;
        while (m.find()) {
            String label = stripColon(inline(m.group(1)));
            String val = inline(m.group(2));
            if (label.isEmpty() || val.isEmpty()) continue;
            if (label.equalsIgnoreCase("Crime")) {
                cur = new RecordSummary.Item();
                cur.title = smart(val);
                s.items.add(cur);
            } else if (cur != null) {
                String l = label.toLowerCase(Locale.US);
                if (l.equals("statute number(s)") || l.equals("statute number") || l.equals("statute")) cur.code = val;
                else if (l.equals("conviction date")) cur.add("Convicted", val);
                else if (l.equals("jurisdiction")) cur.add("County / jurisdiction", val);
                else if (l.equals("court")) cur.add("Court", val);
                else if (l.equals("place of crime")) cur.add("Place of crime", val);
                else if (l.equals("victim of crime")) cur.add("Victim", val);
                else cur.add(label, val);
            }
        }
    }

    // ------------------------------------------------------------------ West Virginia (apps.wv.gov)

    private static void parseWestVirginia(RecordSummary s, String html) {
        s.sourceName = "West Virginia State Police — Sex Offender Registry";
        List<String> ls = lines(html);
        int start = indexOfLineIgnoreCase(ls, "Offense(s)");
        if (start < 0) return;
        List<String[]> pending = new ArrayList<>();
        for (int i = start + 1; i < ls.size(); i++) {
            String l = ls.get(i);
            if (l.toLowerCase(Locale.US).startsWith("last modified")) break;
            int c = l.indexOf(':');
            if (c <= 0 || c > 32) continue;
            String lab = l.substring(0, c).trim();
            String val = l.substring(c + 1).trim();
            if (!lab.matches("[A-Za-z /]+") || val.isEmpty()) continue;
            if (lab.equalsIgnoreCase("Conviction Date")) pending.add(new String[]{"Convicted", val});
            else if (lab.equalsIgnoreCase("Victim Relation")) pending.add(new String[]{"Victim relation", smart(val)});
            else if (lab.equalsIgnoreCase("Victim Sex")) pending.add(new String[]{"Victim sex", smart(val)});
            else if (lab.equalsIgnoreCase("Victim Age")) pending.add(new String[]{"Victim age", val});
            else if (lab.equalsIgnoreCase("Offense")) {
                RecordSummary.Item it = new RecordSummary.Item();
                it.title = cleanCourtText(val);
                for (String[] r : pending) it.add(r[0], r[1]);
                pending = new ArrayList<>();
                s.items.add(it);
            }
        }
    }

    // ------------------------------------------------------------------ Kentucky (kspsor.state.ky.us)

    private static void parseKentucky(RecordSummary s, String html) {
        s.sourceName = "Kentucky State Police — Sex Offender Registry";
        int a = indexOfIgnoreCase(html, "Offenses requiring registration");
        if (a < 0) return;
        int t = indexOfIgnoreCase(html, "<table", a);
        if (t < 0) return;
        int te = indexOfIgnoreCase(html, "</table>", t);
        if (te < 0) return;
        for (String[] r : rows(html.substring(t, te))) {
            if (r.length < 5) continue;
            if (r[0].equalsIgnoreCase("Code")) continue;
            RecordSummary.Item it = new RecordSummary.Item();
            it.code = r[0];
            it.title = smart(r[2]);
            if (it.title.isEmpty() && it.code.isEmpty()) continue;
            s.items.add(it);
            if (!r[1].isEmpty() && !r[1].equals("1")) it.add("Counts", r[1]);
            String place = joinComma(smart(r[3]), r[4]);
            if (!place.isEmpty()) it.add("County", place);
        }
    }

    // ------------------------------------------------------------------ California (meganslaw.ca.gov)

    private static void parseCalifornia(RecordSummary s, String html) {
        s.sourceName = "California Department of Justice — Megan's Law";
        int a = indexOfIgnoreCase(html, ">Offenses</h2>");
        if (a < 0) return;
        int b = html.length();
        int nextH2 = indexOfIgnoreCase(html, "<h2", a + 12);
        int foot = indexOfIgnoreCase(html, "<footer", a);
        if (nextH2 > 0) b = Math.min(b, nextH2);
        if (foot > 0) b = Math.min(b, foot);
        String seg = html.substring(a, b);
        Matcher m = Pattern.compile(
                "<div class=\"col-6 col-lg-5 font-weight-bold\">\\s*([\\s\\S]*?)\\s*</div>\\s*<div class=\"col-6 col-lg-7\">\\s*([\\s\\S]*?)\\s*</div>", CI).matcher(seg);
        RecordSummary.Item cur = null;
        while (m.find()) {
            String label = stripColon(inline(m.group(1)));
            String val = inline(m.group(2));
            if (label.equalsIgnoreCase("Offense Code")) {
                cur = new RecordSummary.Item();
                cur.code = val;
                s.items.add(cur);
            } else if (cur != null && !val.isEmpty()) {
                if (label.equalsIgnoreCase("Description")) cur.title = smart(val);
                else if (label.equalsIgnoreCase("Year of Last Conviction")) {
                    if (!isEmptyValue(val)) cur.add("Last convicted", val);
                } else if (label.equalsIgnoreCase("Year of Last Release")) {
                    if (!isEmptyValue(val)) cur.add("Last released", val);
                }
            } else if (cur == null && !val.isEmpty() && label.equalsIgnoreCase("Description")) {
                cur = new RecordSummary.Item();
                cur.title = smart(val);
                s.items.add(cur);
            }
        }
    }

    // ------------------------------------------------------------------ Idaho (apps.isp.idaho.gov)

    private static void parseIdaho(RecordSummary s, String html) {
        s.sourceName = "Idaho State Police — Sex Offender Registry";
        int a = indexOfIgnoreCase(html, "Offenses Requiring Registration");
        if (a < 0) return;
        int b = indexOfIgnoreCase(html, "Return</a> to Search", a);
        if (b < 0) b = indexOfIgnoreCase(html, "warn_tbl", a);
        if (b < 0) b = html.length();
        String seg = html.substring(a, Math.max(a, b));
        Matcher m = Pattern.compile("<tr[^>]*background:\\s*white[^>]*>([\\s\\S]*?)</tr>", CI).matcher(seg);
        while (m.find()) {
            List<String> cells = cells(m.group(1));
            if (cells.size() < 4) continue;
            RecordSummary.Item it = new RecordSummary.Item();
            it.code = normalizeHyphens(cells.get(0));
            it.title = smart(cells.get(1));
            if (it.title.isEmpty() && it.code.isEmpty()) continue;
            s.items.add(it);
            if (!cells.get(2).isEmpty()) it.add("Conviction date", cells.get(2));
            if (!cells.get(3).isEmpty()) it.add("Place of conviction", smart(cells.get(3)));
        }
    }

    // ------------------------------------------------------------------ New Hampshire (business.nh.gov)

    private static void parseNewHampshire(RecordSummary s, String html) {
        s.sourceName = "New Hampshire State Police — Sex Offender Registry";
        int a = indexOfIgnoreCase(html, "Qualifying Offense(s):");
        if (a < 0) return;
        int tdStart = indexOfIgnoreCase(html, "<br", a);
        int tdEnd = indexOfIgnoreCase(html, "</td>", a);
        if (tdEnd < 0) tdEnd = indexOfIgnoreCase(html, "</tr>", a);
        if (tdEnd < 0) tdEnd = Math.min(html.length(), a + 6000);
        if (tdStart > 0 && tdStart < tdEnd) {
            String seg = html.substring(tdStart, tdEnd);
            String[] entries = seg.split("(?i)<br\\s*/?>");
            for (String e : entries) {
                String code = "", rest = e;
                Matcher am = Pattern.compile("<a[^>]*>([\\s\\S]*?)</a>", CI).matcher(e);
                if (am.find()) {
                    code = inline(am.group(1));
                    rest = e.substring(0, am.start()) + " " + e.substring(am.end());
                }
                String title = smart(inline(rest));
                if (title.isEmpty() && code.isEmpty()) continue;
                RecordSummary.Item it = new RecordSummary.Item();
                it.group = "Qualifying offense";
                it.code = code;
                it.title = title;
                s.items.add(it);
            }
        }
        int h = indexOfIgnoreCase(html, "lblHistory", a);
        if (h > 0) {
            int gt = html.indexOf('>', h);
            int he = indexOfIgnoreCase(html, "</span>", gt);
            if (gt > 0 && he > gt) {
                String seg = html.substring(gt + 1, he);
                for (String e : seg.split("(?i)<br\\s*/?>")) {
                    String txt = inline(e);
                    if (txt.isEmpty()) continue;
                    String[] parts = txt.split("(?i)Conviction Date:");
                    String title = parts[0].trim();
                    while (title.endsWith(":") || title.endsWith(",")) title = title.substring(0, title.length() - 1).trim();
                    String date = parts.length > 1 ? parts[1].trim() : "";
                    if (title.isEmpty()) continue;
                    RecordSummary.Item it = new RecordSummary.Item();
                    it.group = "Other criminal history";
                    it.title = title;
                    s.items.add(it);
                    if (!date.isEmpty()) it.add("Convicted", date);
                }
            }
        }
        if (!s.items.isEmpty()) s.note = "Criminal history entries are other convictions the registry lists, not necessarily qualifying offenses.";
    }

    // ------------------------------------------------------------------ Kansas (www.kbi.ks.gov)

    private static void parseKansas(RecordSummary s, String html) {
        s.sourceName = "Kansas Bureau of Investigation — Registered Offender Registry";
        Matcher t = Pattern.compile("<table[^>]*id=\"[^\"]*_offenses\"[^>]*>([\\s\\S]*?)</table>", CI).matcher(html);
        if (!t.find()) return;
        for (String[] r : rows(t.group(1))) {
            if (r.length < 12) continue;
            if (r[0].equalsIgnoreCase("Offense Date") || r[2].equalsIgnoreCase("Statute")) continue;
            RecordSummary.Item it = new RecordSummary.Item();
            it.title = smart(r[5]);
            it.code = normalizeHyphens(r[2]);
            if (it.title.isEmpty() && it.code.isEmpty()) continue;
            s.items.add(it);
            if (!r[0].isEmpty()) it.add("Offense date", r[0]);
            if (!r[1].isEmpty()) it.add("Convicted", r[1]);
            if (!r[3].isEmpty()) it.add("Class", smart(r[3]));
            if (!r[4].isEmpty()) it.add("Attempt / conspiracy / solicitation", smart(r[4]));
            StringBuilder place = new StringBuilder();
            for (int k = 6; k <= 8; k++) {
                if (r[k].isEmpty()) continue;
                if (place.length() > 0) place.append(", ");
                place.append(smart(r[k]));
            }
            if (place.length() > 0) it.add("Place", place.toString());
            String age = r[10].trim();
            String sex = r[11].trim();
            if (!age.isEmpty() || !sex.isEmpty()) {
                if (!age.isEmpty() && !sex.isEmpty()) it.add("Victim", smart(sex) + ", age " + age);
                else if (!age.isEmpty()) it.add("Victim", "Age " + age);
                else it.add("Victim", smart(sex));
            }
        }
    }

    // ------------------------------------------------------------------ Washington, D.C. (sor.csosa.net)

    private static void parseDistrictOfColumbia(RecordSummary s, String html) {
        s.sourceName = "D.C. Metropolitan Police Department — Sex Offender Registry";
        // Each table cell is one line such as "Date of Conviction: 11/30/1982".
        List<String> ls = lines(html);
        int a = -1;
        for (int i = 0; i < ls.size(); i++) {
            if (ls.get(i).toLowerCase(Locale.US).startsWith("offense of conviction")) { a = i; break; }
        }
        if (a < 0) return;
        RecordSummary.Item it = null;
        for (int i = a; i < ls.size(); i++) {
            String l = ls.get(i);
            String low = l.toLowerCase(Locale.US);
            if (i > a && (low.startsWith("date of registration") || low.startsWith("date of last verification")
                    || low.startsWith("wanted?") || low.startsWith("there are"))) break;
            String label, val;
            int q = l.indexOf('?');
            if (q > 0 && q < 40) {
                label = l.substring(0, q + 1).trim();
                val = l.substring(q + 1).trim();
            } else {
                int c = l.indexOf(':');
                if (c <= 0 || c > 40) {
                    // The offense name sometimes lands on its own line right after the label.
                    if (it != null && it.title.isEmpty() && i > a) {
                        String t = l.replaceAll("(?i)\\(List of Crimes\\)", "").trim();
                        if (!t.isEmpty()) it.title = smart(t);
                    }
                    continue;
                }
                label = l.substring(0, c).trim();
                val = l.substring(c + 1).trim();
            }
            val = val.replaceAll("(?i)\\(List of Crimes\\)", "").trim();
            if (label.equalsIgnoreCase("Offense of Conviction")) {
                if (it == null) {
                    it = new RecordSummary.Item();
                    s.items.add(it);
                }
                if (!val.isEmpty()) it.title = smart(val);
            } else if (it != null && !val.isEmpty()) {
                if (label.equalsIgnoreCase("Date of Conviction")) it.add("Convicted", val);
                else if (label.equalsIgnoreCase("Case No.")) it.add("Case no.", val);
                else if (label.equalsIgnoreCase("Place of Conviction")) it.add("Place", val);
                else if (label.equalsIgnoreCase("Class of Offense")) it.add("Class", val);
                else if (label.equalsIgnoreCase("Age of Victim")) it.add("Victim age", val);
                else if (label.equalsIgnoreCase("Was Victim a Stranger?")) it.add("Stranger?", val);
            }
        }
    }

    // ------------------------------------------------------------------ HTML helpers

    static final Pattern SCRIPT_STYLE = Pattern.compile("<(script|style|noscript|svg|template)\\b[^>]*>[\\s\\S]*?</\\1\\s*>", CI);
    static final Pattern COMMENT = Pattern.compile("<!--[\\s\\S]*?-->");
    static final Pattern TAGS = Pattern.compile("<[^>]+>");
    static final Pattern BLOCK_BREAK = Pattern.compile("(?i)<br\\s*/?>|</(?:p|div|li|tr|td|th|h[1-6]|table|ul|ol|section|header|footer)\\s*>");
    static final Pattern WS = Pattern.compile("[\\s\\u00A0\\u2007\\u202F\\u2009\\u200B]+");

    static String removeNoise(String html) {
        if (html == null) return "";
        String s = COMMENT.matcher(html).replaceAll(" ");
        s = SCRIPT_STYLE.matcher(s).replaceAll(" ");
        return s;
    }

    /** Single-line plain text of an HTML fragment. */
    static String inline(String html) {
        if (html == null) return "";
        String s = removeNoise(html);
        s = BLOCK_BREAK.matcher(s).replaceAll(" ");
        s = TAGS.matcher(s).replaceAll(" ");
        s = decode(s);
        s = WS.matcher(s).replaceAll(" ");
        return s.trim();
    }

    /** Plain text split into non-empty lines at block-level boundaries. */
    static List<String> lines(String html) {
        List<String> out = new ArrayList<>();
        if (html == null) return out;
        String s = removeNoise(html);
        s = BLOCK_BREAK.matcher(s).replaceAll("\n");
        s = TAGS.matcher(s).replaceAll(" ");
        s = decode(s);
        int start = 0, n = s.length();
        while (start <= n) {
            int nl = s.indexOf('\n', start);
            if (nl < 0) nl = n;
            String line = WS.matcher(s.substring(start, nl)).replaceAll(" ").trim();
            if (!line.isEmpty()) out.add(line);
            start = nl + 1;
        }
        return out;
    }

    /** Table rows (<tr>) as arrays of cell text (both <td> and <th>). */
    static List<String[]> rows(String fragment) {
        List<String[]> out = new ArrayList<>();
        if (fragment == null) return out;
        Matcher tr = Pattern.compile("<tr[^>]*>([\\s\\S]*?)</tr>", CI).matcher(fragment);
        while (tr.find()) {
            List<String> cs = cells(tr.group(1));
            if (!cs.isEmpty()) out.add(cs.toArray(new String[0]));
        }
        return out;
    }

    static List<String> cells(String trInner) {
        List<String> cs = new ArrayList<>();
        Matcher td = Pattern.compile("<t[dh][^>]*>([\\s\\S]*?)</t[dh]>", CI).matcher(trInner);
        while (td.find()) cs.add(inline(td.group(1)));
        return cs;
    }

    static String decode(String s) {
        if (s == null) return "";
        if (s.indexOf('&') < 0) return s;
        StringBuilder sb = new StringBuilder(s.length());
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '&') {
                int semi = s.indexOf(';', i + 1);
                if (semi > i + 1 && semi - i <= 12) {
                    String ent = s.substring(i + 1, semi);
                    String rep = entity(ent);
                    if (rep != null) {
                        sb.append(rep);
                        i = semi + 1;
                        continue;
                    }
                }
            }
            sb.append(c);
            i++;
        }
        return sb.toString();
    }

    private static String entity(String ent) {
        if (ent.startsWith("#")) {
            try {
                int cp;
                if (ent.length() > 1 && (ent.charAt(1) == 'x' || ent.charAt(1) == 'X')) cp = Integer.parseInt(ent.substring(2), 16);
                else cp = Integer.parseInt(ent.substring(1));
                if (cp <= 0 || cp > 0x10FFFF) return "";
                return new String(Character.toChars(cp));
            } catch (Exception e) {
                return null;
            }
        }
        switch (ent.toLowerCase(Locale.US)) {
            case "amp": return "&";
            case "lt": return "<";
            case "gt": return ">";
            case "quot": return "\"";
            case "apos": return "'";
            case "nbsp": return " ";
            case "ndash": return "\u2013";
            case "mdash": return "\u2014";
            case "hellip": return "\u2026";
            case "rsquo": case "lsquo": case "sbquo": return "'";
            case "ldquo": case "rdquo": case "bdquo": return "\"";
            case "bull": return "\u2022";
            case "middot": return "\u00B7";
            case "copy": return "\u00A9";
            case "reg": return "\u00AE";
            case "trade": return "\u2122";
            case "deg": return "\u00B0";
            case "eacute": return "\u00E9";
            case "egrave": return "\u00E8";
            case "ntilde": return "\u00F1";
            case "frac12": return "\u00BD";
            case "ensp": case "emsp": case "thinsp": return " ";
            default: return null;
        }
    }

    // ------------------------------------------------------------------ text helpers

    static String stripColon(String s) {
        if (s == null) return "";
        s = s.trim();
        while (s.endsWith(":") || s.endsWith("\u00A0")) s = s.substring(0, s.length() - 1).trim();
        return s;
    }

    static String normalizeHyphens(String s) {
        if (s == null) return "";
        return s.replace('\u2010', '-').replace('\u2011', '-').replace('\u2012', '-').replace('\u2013', '-').replace('\u2014', '-').trim();
    }

    static boolean isEmptyValue(String v) {
        if (v == null) return true;
        String l = v.trim().toLowerCase(Locale.US);
        return l.isEmpty() || l.equals("none") || l.equals("none reported") || l.equals("n/a") || l.equals("unknown")
                || l.equals("-") || l.equals("--") || l.equals("---");
    }

    static String joinComma(String a, String b) {
        a = a == null ? "" : a.trim();
        b = b == null ? "" : b.trim();
        if (a.isEmpty()) return b;
        if (b.isEmpty()) return a;
        return a + ", " + b;
    }

    private static final String[] SMALL_WORDS = {
            "of", "in", "on", "at", "to", "for", "and", "or", "a", "an", "the", "with", "by", "from", "as", "per", "via",
            "under", "is", "it", "be", "not", "if", "into", "onto", "than", "that", "this", "over", "upon"
    };
    private static final String[] KEEP_UPPER = {"CPC", "HIV", "US", "USA", "DC", "FBI", "DNA", "II", "III", "IV"};

    /**
     * Makes ALL-CAPS registry text easier to read ("AGGRAVATED SEXUAL ASSAULT" -> "Aggravated Sexual
     * Assault"). Mixed-case text is returned as-is.
     */
    static String smart(String s) {
        if (s == null) return "";
        s = normalizeHyphens(s).replaceAll("\\s+", " ").trim();
        s = s.replaceAll("([A-Za-z])\\(", "$1 (");
        if (s.isEmpty()) return s;
        boolean hasLower = false, hasUpper = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLowerCase(c)) hasLower = true;
            else if (Character.isUpperCase(c)) hasUpper = true;
        }
        if (hasLower || !hasUpper) return s;
        String[] words = s.split(" ");
        StringBuilder sb = new StringBuilder();
        boolean prevHasDigit = false;
        for (int i = 0; i < words.length; i++) {
            String w = words[i];
            if (w.isEmpty()) continue;
            boolean keep = false;
            for (String k : KEEP_UPPER) if (w.equals(k)) keep = true;
            boolean hasDigit = false;
            for (int j = 0; j < w.length(); j++) if (Character.isDigit(w.charAt(j))) hasDigit = true;
            boolean allLetters = w.length() > 0;
            for (int j = 0; j < w.length(); j++) if (!Character.isLetter(w.charAt(j))) allLetters = false;
            boolean small = false;
            if (i > 0) {
                for (String sw : SMALL_WORDS) {
                    if (!w.equalsIgnoreCase(sw)) continue;
                    // "A" after a number/section belongs to a code ("CPC 288 A"), not an article.
                    if (w.equalsIgnoreCase("a") && prevHasDigit) continue;
                    small = true;
                }
            }
            String out;
            if (keep) out = w;
            else if (small) out = w.toLowerCase(Locale.US);
            else if (allLetters && w.length() <= 2) out = w;
            else if (hasDigit) {
                Matcher ord = Pattern.compile("^(\\d+)(ST|ND|RD|TH)$", CI).matcher(w);
                out = ord.matches() ? ord.group(1) + ord.group(2).toLowerCase(Locale.US) : w;
            } else out = titleWord(w);
            if (sb.length() > 0) sb.append(' ');
            sb.append(out);
            prevHasDigit = hasDigit;
        }
        return sb.toString();
    }

    private static String titleWord(String w) {
        StringBuilder sb = new StringBuilder();
        boolean cap = true;
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            if (Character.isLetter(c)) {
                sb.append(cap ? Character.toUpperCase(c) : Character.toLowerCase(c));
                cap = false;
            } else {
                sb.append(c);
                cap = (c == '/' || c == '(' || c == '-');
            }
        }
        return sb.toString();
    }

    /** Keeps narrative court text as published, only tidying whitespace and stray caps words. */
    static String cleanCourtText(String s) {
        if (s == null) return "";
        return s.replaceAll("\\s+", " ").trim();
    }

    static int indexOfIgnoreCase(String haystack, String needle) {
        return indexOfIgnoreCase(haystack, needle, 0);
    }

    static int indexOfIgnoreCase(String haystack, String needle, int from) {
        if (haystack == null || needle == null) return -1;
        int max = haystack.length() - needle.length();
        for (int i = Math.max(0, from); i <= max; i++) {
            if (haystack.regionMatches(true, i, needle, 0, needle.length())) return i;
        }
        return -1;
    }

    static int lastIndexOfIgnoreCase(String haystack, String needle, int from) {
        if (haystack == null || needle == null) return -1;
        int i = haystack.length() - needle.length();
        if (from >= 0) i = Math.min(i, from);
        for (; i >= 0; i--) {
            if (haystack.regionMatches(true, i, needle, 0, needle.length())) return i;
        }
        return -1;
    }

    static int indexOfLineIgnoreCase(List<String> ls, String text) {
        for (int i = 0; i < ls.size(); i++) if (ls.get(i).equalsIgnoreCase(text)) return i;
        return -1;
    }

    static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) if (haystack.contains(n)) return true;
        return false;
    }

    private static int countOf(String haystack, String needle) {
        int count = 0, i = 0;
        while ((i = haystack.indexOf(needle, i)) >= 0) {
            count++;
            i += needle.length();
        }
        return count;
    }
}
