package com.buddyapps.safecircle;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Reads recent article headlines from Google News RSS for a name query. No API key is needed. */
final class NewsClient {
    static final class Article {
        String title = "";
        String link = "";
        String source = "";
        String date = "";
    }

    private NewsClient() {}

    static List<Article> search(String query) throws Exception {
        String url = "https://news.google.com/rss/search?q=" + URLEncoder.encode(query, "UTF-8")
                + "&hl=en-US&gl=US&ceid=US:en";
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36");
            conn.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, */*");
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("News service returned " + code);
            InputStream in = conn.getInputStream();
            StringBuilder sb = new StringBuilder();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                sb.append(new String(buf, 0, n, "UTF-8"));
                if (sb.length() > 2_000_000) break;
            }
            in.close();
            return parse(sb.toString());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static List<Article> parse(String xml) throws Exception {
        List<Article> out = new ArrayList<>();
        XmlPullParser p = Xml.newPullParser();
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        p.setInput(new StringReader(xml));
        Article cur = null;
        String tag = null;
        int event = p.getEventType();
        while (event != XmlPullParser.END_DOCUMENT && out.size() < 25) {
            if (event == XmlPullParser.START_TAG) {
                tag = p.getName();
                if ("item".equals(tag)) cur = new Article();
            } else if (event == XmlPullParser.TEXT && cur != null && tag != null) {
                String text = p.getText();
                if (text == null) text = "";
                if ("title".equals(tag)) cur.title += text;
                else if ("link".equals(tag)) cur.link += text;
                else if ("pubDate".equals(tag)) cur.date += text;
                else if ("source".equals(tag)) cur.source += text;
            } else if (event == XmlPullParser.END_TAG) {
                String end = p.getName();
                if ("item".equals(end) && cur != null) {
                    cur.title = cleanTitle(cur.title, cur.source);
                    cur.date = formatDate(cur.date);
                    if (!cur.title.isEmpty() && cur.link.startsWith("http")) out.add(cur);
                    cur = null;
                }
                tag = null;
            }
            event = p.next();
        }
        return out;
    }

    private static String cleanTitle(String title, String source) {
        title = title == null ? "" : title.trim();
        source = source == null ? "" : source.trim();
        if (!source.isEmpty() && title.endsWith(" - " + source)) {
            title = title.substring(0, title.length() - (" - " + source).length()).trim();
        }
        return title;
    }

    private static String formatDate(String raw) {
        if (raw == null) return "";
        raw = raw.trim();
        try {
            SimpleDateFormat in = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
            Date d = in.parse(raw);
            if (d != null) return new SimpleDateFormat("MMM d, yyyy", Locale.US).format(d);
        } catch (Exception ignored) {}
        return raw;
    }
}
