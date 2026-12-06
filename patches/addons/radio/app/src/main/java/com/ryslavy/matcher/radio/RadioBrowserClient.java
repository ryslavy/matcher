package com.ryslavy.matcher.radio;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Optional open-source Radio Browser API directory search (https://www.radio-browser.info).
 * Only queried on explicit user search — nothing is preloaded or fetched in the background.
 */
final class RadioBrowserClient {

    private static final String[] HOSTS = {
            "https://de1.api.radio-browser.info",
            "https://de2.api.radio-browser.info",
            "https://fi1.api.radio-browser.info"
    };
    private static final int MAX_JSON_BYTES = 512 * 1024;

    static final class SearchResult {
        final String name;
        final String streamUrl;
        final String countryCode;
        final String codec;
        final int bitrate;
        final String tags;

        SearchResult(String name, String streamUrl, String countryCode, String codec, int bitrate, String tags) {
            this.name = name;
            this.streamUrl = streamUrl;
            this.countryCode = countryCode;
            this.codec = codec;
            this.bitrate = bitrate;
            this.tags = tags;
        }

        String metaLine() {
            StringBuilder sb = new StringBuilder();
            if (!countryCode.isEmpty()) sb.append(countryCode);
            if (!codec.isEmpty()) {
                if (sb.length() > 0) sb.append(" \u00B7 ");
                sb.append(codec);
            }
            if (bitrate > 0) {
                if (sb.length() > 0) sb.append(" \u00B7 ");
                sb.append(bitrate).append(" kbps");
            }
            return sb.toString();
        }
    }

    private RadioBrowserClient() { }

    static List<SearchResult> search(String query) throws IOException {
        if (query == null || query.trim().isEmpty()) return new ArrayList<>();
        String enc = URLEncoder.encode(query.trim(), "UTF-8");
        String path = "/json/stations/search?name=" + enc
                + "&hidebroken=true&order=clickcount&reverse=true&limit=25";
        IOException lastErr = null;
        for (String host : HOSTS) {
            try {
                String raw = httpGet(host + path);
                return parseResultsJson(raw);
            } catch (IOException e) {
                lastErr = e;
            }
        }
        throw lastErr != null ? lastErr : new IOException("Radio Browser unreachable");
    }

    /** Pure-JVM JSON parser for Radio Browser station search responses (deduplicates by stream URL). */
    static List<SearchResult> parseResultsJson(String json) {
        List<SearchResult> out = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return out;
        Map<String, Boolean> seen = new LinkedHashMap<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length() && out.size() < 25; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String name = RadioStore.cleanText(o.optString("name", ""), 80);
                String url = o.optString("url_resolved", "").trim();
                if (!RadioStore.isAllowedStreamUrl(url)) {
                    url = o.optString("url", "").trim();
                }
                if (name.isEmpty() || !RadioStore.isAllowedStreamUrl(url)) continue;
                String key = RadioStore.normalizeUrlKey(url);
                if (seen.containsKey(key)) continue;
                seen.put(key, Boolean.TRUE);
                String cc = RadioStore.cleanText(o.optString("countrycode", ""), 4).toUpperCase(Locale.ROOT);
                String codec = RadioStore.cleanText(o.optString("codec", ""), 12).toUpperCase(Locale.ROOT);
                int bitrate = Math.max(0, o.optInt("bitrate", 0));
                String tags = RadioStore.cleanText(o.optString("tags", ""), 60);
                out.add(new SearchResult(name, url, cc, codec, bitrate, tags));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static String httpGet(String urlStr) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(6_000);
        conn.setReadTimeout(8_000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", StreamResolver.USER_AGENT);
        conn.setRequestProperty("Accept", "application/json");
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] chunk = new byte[4096];
                int n;
                int total = 0;
                while ((n = in.read(chunk)) > 0) {
                    total += n;
                    if (total > MAX_JSON_BYTES) throw new IOException("Response too large");
                    buf.write(chunk, 0, n);
                }
                return new String(buf.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            conn.disconnect();
        }
    }
}
