package com.buddyapps.safecircle;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Direct fetchers and parsers for the two non-U.S. registries shown in the World tab:
 *  - United Kingdom: offenders.org.uk, a third-party community database compiled from news reports.
 *  - Nigeria: the National Sexual Offender Database (NSOD) run by NAPTIP (official).
 * Both sites serve plain HTML over HTTPS, so no WebView is needed.
 */
final class WorldRegistry {
    static final String UK_HOST = "https://offenders.org.uk";
    static final String NG_HOST = "https://nsod.naptip.gov.ng";
    private static final String UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    private static final int MAX_BYTES = 6 * 1024 * 1024;

    private WorldRegistry() {}

    static final class UkRecord {
        String id = "", name = "", age = "", gender = "", city = "", date = "", summary = "";
        String photoUrl = "", sourceUrl = "", sourceHost = "", locations = "", details = "";
        String profileUrl() { return id.isEmpty() ? UK_HOST + "/" : UK_HOST + "/offender?id=" + id; }
    }

    static final class UkPage {
        int total = 0, page = 1, pages = 0;
        final ArrayList<UkRecord> records = new ArrayList<>();
    }

    static final class NgRecord {
        String name = "", photoUrl = "", offence = "", court = "", sentence = "";
        final List<String[]> rows = new ArrayList<>(); // label, value (already filtered/ordered)
        String detailUrl() {
            return NG_HOST + "/convicts?nameQuery=" + java.net.URLEncoder.encode(name) + "&prosecutionStateQuery=";
        }
    }

    static final class NgResult {
        int total = 0;
        final ArrayList<NgRecord> records = new ArrayList<>();
    }

    static String ukSearchUrl(String query, String sex, int page) {
        String q;
        try { q = java.net.URLEncoder.encode(query, "UTF-8"); } catch (Exception e) { q = query; }
        String s = (sex == null) ? "" : sex;
        return UK_HOST + "/?search=" + q + "&sex=" + s + "&page=" + Math.max(1, page);
    }

    static String ngSearchUrl(String query) {
        String q;
        try { q = java.net.URLEncoder.encode(query, "UTF-8"); } catch (Exception e) { q = query; }
        return NG_HOST + "/convicts?nameQuery=" + q + "&prosecutionStateQuery=";
    }

    // ---- Network ----

    static String fetchHtml(String url) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
            conn.setRequestProperty("Accept-Language", "en-GB,en;q=0.9");
            conn.setRequestProperty("Accept-Encoding", "gzip");
            conn.setRequestProperty("Cache-Control", "no-cache");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            InputStream in = conn.getInputStream();
            String enc = conn.getContentEncoding();
            if (enc != null && enc.toLowerCase().contains("gzip")) in = new GZIPInputStream(in);
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream(128 * 1024);
                byte[] buf = new byte[16 * 1024];
                int n, total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_BYTES) throw new IOException("Response too large");
                    out.write(buf, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            } finally {
                try { in.close(); } catch (Exception ignored) {}
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    // ---- UK: offenders.org.uk ----

    static UkPage parseUk(String html) {
        UkPage page = new UkPage();
        if (html == null) return page;
        Matcher tm = Pattern.compile("hero-copy\">\\s*([\\d,]+)\\s*records?\\s*match").matcher(html);
        boolean foundTotal = tm.find();
        if (!foundTotal) {
            tm = Pattern.compile("([\\d,]+)\\s*records?\\s*match").matcher(html);
            foundTotal = tm.find();
        }
        if (foundTotal) page.total = parseInt(tm.group(1));
        Matcher pm = Pattern.compile("visually-hidden\">Page </span>\\s*(\\d+).*?of</span>\\s*(\\d+)", Pattern.DOTALL).matcher(html);
        if (pm.find()) {
            page.page = parseInt(pm.group(1));
            page.pages = parseInt(pm.group(2));
        } else if (page.total > 0) {
            page.page = 1;
            page.pages = 1;
        }

        ArrayList<Integer> starts = new ArrayList<>();
        Matcher cm = Pattern.compile("<div class=\"card mb-4 directory-offender-card").matcher(html);
        while (cm.find()) starts.add(cm.start());
        for (int i = 0; i < starts.size(); i++) {
            int s = starts.get(i);
            int e = (i + 1 < starts.size()) ? starts.get(i + 1) : html.length();
            UkRecord r = parseUkCard(html.substring(s, e));
            if (r != null && !r.name.isEmpty()) page.records.add(r);
        }
        if (page.records.isEmpty() && page.total > 0) page.total = 0;
        return page;
    }

    private static UkRecord parseUkCard(String seg) {
        UkRecord r = new UkRecord();
        int mid = seg.indexOf("class=\"fade modal directory-record-modal\"");
        String card = mid > 0 ? seg.substring(0, mid) : seg;
        String modal = mid > 0 ? seg.substring(mid) : "";

        r.id = first(card, "offender\\?id=(\\d+)", 1);
        if (r.id.isEmpty()) r.id = first(modal, "id=\"var(\\d+)\"", 1);
        r.name = unescape(first(card, "<h3 class=\"directory-card-name\">(.*?)</h3>", 1)).trim();
        r.age = unescape(first(card, "directory-card-age-value\">(.*?)</span>", 1)).trim();
        r.summary = stripTags(first(card, "<p class=\"card-text\">(.*?)</p>", 1));
        String photo = first(card, "data-src=\"([^\"]+)\"", 1);
        if (photo.isEmpty()) photo = first(card, "<img[^>]+src=\"([^\"]+)\"", 1);
        r.photoUrl = absolute(UK_HOST, photo);
        r.city = unescape(first(card, "<a href=\"\\?city=[^\"]*\" class=\"directory-card-chip\">(.*?)</a>", 1)).trim();
        r.date = first(card, "class=\"directory-card-chip\">(\\d{4}-\\d{2}-\\d{2})<", 1);
        if (r.date.isEmpty()) r.date = first(card, "\\?search=(\\d{4}-\\d{2}-\\d{2})", 1);
        String sex = first(card, "title=\"(Male|Female)\"", 1);
        if (sex.isEmpty()) {
            if (card.contains("fa-venus")) sex = "Female";
            else if (card.contains("fa-mars")) sex = "Male";
        }
        r.gender = sex;
        r.sourceUrl = unescape(first(card, "class=\"directory-card-source\" href=\"([^\"]+)\"", 1));
        r.sourceHost = unescape(first(card, "directory-card-source-host\">(.*?)</span>", 1)).trim();

        if (!modal.isEmpty()) {
            String locHtml = first(modal, "<aside class=\"directory-record-locations[^\"]*\"[^>]*>(.*?)</aside>", 1);
            r.locations = dropHeading(stripTags(locHtml), "Locations");
            String detHtml = first(modal, "<article class=\"directory-record-description[^\"]*\"[^>]*>(.*?)</article>", 1);
            String det = dropHeading(stripTags(detHtml), "Record details");
            if (det.length() > 1800) {
                det = det.substring(0, 1800).trim();
                int cut = Math.max(det.lastIndexOf(". "), det.lastIndexOf("\n"));
                if (cut > 900) det = det.substring(0, cut + 1).trim();
                det = det + "…\n\nOpen the full record below to read the rest.";
            }
            r.details = det;
            String msrc = unescape(first(modal, "<div class=\"modal-footer directory-record-footer[^\"]*\"[^>]*>(.*?)</div>", 1));
            if (!msrc.isEmpty()) {
                if (r.sourceUrl.isEmpty()) r.sourceUrl = first(msrc, "href=\"(https?://[^\"]+)\"", 1);
                if (r.sourceUrl.isEmpty()) r.sourceUrl = unescape(first(modal, "<a class=\"btn btn-outline-primary\" href=\"(https?://[^\"]+)\"", 1));
            }
        }
        return r;
    }

    // ---- Nigeria: NAPTIP NSOD ----

    static NgResult parseNg(String html) {
        NgResult res = new NgResult();
        if (html == null) return res;
        Matcher tm = Pattern.compile("<h2>\\s*([\\d,]+)\\s+results?\\s*</h2>").matcher(html);
        if (tm.find()) {
            res.total = parseInt(tm.group(1));
        } else {
            Matcher t2 = Pattern.compile("([\\d,]+)\\s+results?").matcher(html);
            if (t2.find()) res.total = parseInt(t2.group(1));
        }
        Matcher cm = Pattern.compile("data-info='([^']*)'").matcher(html);
        while (cm.find()) {
            String json = unescape(cm.group(1));
            try {
                JSONObject obj = new JSONObject(json);
                NgRecord r = new NgRecord();
                r.name = obj.optString("name", "").trim();
                Object ph = obj.opt("photo");
                r.photoUrl = (ph instanceof String) ? (String) ph : "";
                JSONObject rows = obj.optJSONObject("rows");
                LinkedHashMap<String, String> map = new LinkedHashMap<>();
                if (rows != null) {
                    Iterator<String> it = rows.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        Object v = rows.opt(k);
                        String val = (v == null || v == JSONObject.NULL) ? "" : String.valueOf(v).trim();
                        if (!val.isEmpty()) map.put(k, val);
                    }
                }
                r.offence = mapValue(map, "Offence");
                r.court = mapValue(map, "Court");
                r.sentence = mapValue(map, "Sentence");
                String[] order = {"Sex", "Nationality", "Alias", "Address", "Offence", "Judgement", "Court", "Sentence"};
                for (String k : order) {
                    String v = map.remove(k);
                    if (v != null && !v.isEmpty()) r.rows.add(new String[]{k, v});
                }
                for (Map.Entry<String, String> en : map.entrySet()) {
                    // Contact numbers are left out on purpose: they are not needed for a safety lookup and invite misuse.
                    if ("Phone".equalsIgnoreCase(en.getKey())) continue;
                    r.rows.add(new String[]{en.getKey(), en.getValue()});
                }
                if (!r.name.isEmpty()) res.records.add(r);
            } catch (Exception ignored) {}
        }
        if (res.records.isEmpty()) res.total = 0;
        return res;
    }

    private static String mapValue(Map<String, String> m, String key) {
        String v = m.get(key);
        return v == null ? "" : v;
    }

    // ---- Text helpers ----

    private static int parseInt(String s) {
        try { return Integer.parseInt(s.replace(",", "").trim()); } catch (Exception e) { return 0; }
    }

    private static String first(String s, String regex, int group) {
        if (s == null || s.isEmpty()) return "";
        try {
            Matcher m = Pattern.compile(regex, Pattern.DOTALL).matcher(s);
            if (m.find() && m.groupCount() >= group && m.group(group) != null) return m.group(group);
        } catch (Exception ignored) {}
        return "";
    }

    private static String absolute(String host, String url) {
        if (url == null || url.isEmpty()) return "";
        String u = unescape(url).trim();
        if (u.startsWith("//")) return "https:" + u;
        if (u.startsWith("/")) return host + u;
        return u;
    }

    private static String dropHeading(String text, String heading) {
        if (text == null) return "";
        String t = text.trim();
        if (t.startsWith(heading)) {
            t = t.substring(heading.length()).trim();
            while (t.startsWith(":")) t = t.substring(1).trim();
        }
        return t;
    }

    static String stripTags(String s) {
        if (s == null) return "";
        String t = s.replaceAll("(?is)<script.*?</script>", " ")
                .replaceAll("(?is)<style.*?</style>", " ")
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</p\\s*>", "\n\n")
                .replaceAll("(?i)</div\\s*>", "\n")
                .replaceAll("(?i)</li\\s*>", "\n")
                .replaceAll("<[^>]+>", " ");
        t = unescape(t);
        t = t.replace("\r", "");
        t = t.replaceAll("[ \\t\\f\\u00A0]+", " ");
        t = t.replaceAll(" *\\n *", "\n");
        t = t.replaceAll("\\n{3,}", "\n\n");
        return t.trim();
    }

    static String unescape(String s) {
        if (s == null) return "";
        if (s.indexOf('&') < 0) return s;
        String t = s;
        try {
            Matcher m = Pattern.compile("&#(x?)([0-9a-fA-F]{1,6});").matcher(t);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                int cp = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16);
                if (cp <= 0 || cp > 0x10FFFF) cp = '?';
                m.appendReplacement(sb, Matcher.quoteReplacement(new String(Character.toChars(cp))));
            }
            m.appendTail(sb);
            t = sb.toString();
        } catch (Exception ignored) {}
        t = t.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'")
                .replace("&middot;", "·").replace("&hellip;", "…").replace("&rsaquo;", "›")
                .replace("&lsquo;", "‘").replace("&rsquo;", "’").replace("&ldquo;", "“").replace("&rdquo;", "”")
                .replace("&ndash;", "–").replace("&mdash;", "—").replace("&pound;", "£");
        return t;
    }
}
