package com.buddyapps.safecircle;

import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;

import javax.net.ssl.SSLException;

/**
 * Fetches the official record page a person chose to view, one request at a time, and asks
 * RecordParser to summarize offense details from it. Only user-initiated visits happen here: no
 * crawling, no background prefetching, and only a small in-memory cache of recently viewed pages.
 */
final class RecordFetcher {
    interface Callback {
        /** Either summary != null (parse result, possibly unsupported) or error != null. */
        void onDone(RecordSummary summary, String error);
    }

    private static final String UA = "Mozilla/5.0 (Linux; Android 15; Pixel 8 Pro) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    private static final int MAX_BYTES = 3_000_000;
    private static final int MAX_REDIRECTS = 4;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LinkedHashMap<String, RecordSummary> CACHE =
            new LinkedHashMap<String, RecordSummary>(8, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, RecordSummary> eldest) {
                    return size() > 8;
                }
            };

    private RecordFetcher() {}

    static void fetch(final String rawUri, final Callback cb) {
        final String url = Registry.normalizeUri(rawUri);
        if (url.isEmpty() || !(url.startsWith("https://") || url.startsWith("http://"))) {
            MAIN.post(() -> cb.onDone(null, "This result doesn't include a link to an official state record. You can search NSOPW.gov directly."));
            return;
        }
        synchronized (CACHE) {
            RecordSummary cached = CACHE.get(url);
            if (cached != null) {
                MAIN.post(() -> cb.onDone(cached, null));
                return;
            }
        }
        WORKER.execute(() -> {
            RecordSummary out = null;
            String error = null;
            try {
                Page page = get(url);
                String body = page.body == null ? "" : page.body;
                if (page.status != 200) {
                    // Many registries send a bot-check page with a non-200 status; let the parser name it.
                    RecordSummary probe = RecordParser.parse(page.url != null ? page.url : url, body);
                    if (!probe.supported) {
                        out = probe;
                    } else if (probe.hasItems()) {
                        out = probe;
                    } else {
                        error = "The registry answered with HTTP " + page.status + ". It may be busy or limiting requests — try again in a bit.";
                    }
                } else {
                    String finalUrl = page.url != null ? page.url : url;
                    out = RecordParser.parse(finalUrl, body);
                    out.sourceUrl = url;
                    if (out.sourceHost.isEmpty()) out.sourceHost = RecordParser.hostOf(finalUrl);
                    // Pennsylvania keeps the detailed conviction list on a separate "Offenses" tab.
                    if (out.supported && RecordParser.isHost(RecordParser.hostOf(finalUrl), "meganslaw.psp.pa.gov")) {
                        String offUrl = RecordParser.findPennsylvaniaOffensesUrl(body);
                        if (offUrl != null) {
                            try {
                                Page p2 = get(offUrl);
                                if (p2.status == 200) {
                                    List<RecordSummary.Item> items = RecordParser.parsePennsylvaniaOffenses(p2.body);
                                    if (!items.isEmpty()) {
                                        out.items.clear();
                                        out.items.addAll(items);
                                        out.note = "";
                                        out.finishItems();
                                    }
                                }
                            } catch (Exception ignored) {
                                // Keep the primary offense parsed from the main page.
                            }
                        }
                    }
                }
            } catch (SocketTimeoutException e) {
                error = "The registry took too long to answer. It may be busy — try again in a moment.";
            } catch (UnknownHostException e) {
                error = "Couldn't find the registry's web address. Check your internet connection.";
            } catch (SSLException e) {
                error = "A secure connection to the registry couldn't be made. Try opening the official record in your browser.";
            } catch (Exception e) {
                error = "Couldn't reach the state registry to read this record. Check your connection and try again.";
            }
            final RecordSummary fOut = out;
            final String fError = error;
            if (fOut != null && fError == null) {
                synchronized (CACHE) { CACHE.put(url, fOut); }
            }
            MAIN.post(() -> cb.onDone(fOut, fError));
        });
    }

    private static final class Page {
        int status;
        String body = "";
        String url;
    }

    private static Page get(String startUrl) throws Exception {
        String current = startUrl;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(12_000);
            c.setReadTimeout(18_000);
            c.setRequestMethod("GET");
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
            c.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            c.setRequestProperty("Accept-Encoding", "gzip");
            c.setRequestProperty("Cache-Control", "no-cache");
            c.setUseCaches(false);
            int code;
            try {
                code = c.getResponseCode();
            } catch (Exception e) {
                c.disconnect();
                throw e;
            }
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null || loc.trim().isEmpty()) throw new java.io.IOException("Redirect without location");
                String next = new URL(new URL(current), loc.trim()).toString();
                // Never silently downgrade to plain http, and re-apply our http-only host policy.
                next = Registry.normalizeUri(next);
                current = next;
                continue;
            }
            Page p = new Page();
            p.status = code;
            p.url = current;
            InputStream raw = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (raw != null) {
                String enc = c.getContentEncoding();
                InputStream in = raw;
                if (enc != null && enc.toLowerCase(Locale.US).contains("gzip")) in = new GZIPInputStream(raw);
                try {
                    p.body = readLimited(in);
                } finally {
                    try { in.close(); } catch (Exception ignored) {}
                }
            }
            c.disconnect();
            return p;
        }
        throw new java.io.IOException("Too many redirects");
    }

    private static String readLimited(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            int room = MAX_BYTES - out.size();
            if (room <= 0) break;
            out.write(buf, 0, Math.min(n, room));
        }
        return new String(out.toByteArray(), "UTF-8");
    }
}
