package com.ryslavy.matcher.radio;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Resolves playlist URLs (.m3u, .pls, .asx) to a direct playable audio stream URL while keeping
 * adaptive HLS playlists (.m3u8) intact for Android's native HLS player.
 */
final class StreamResolver {

    private static final int MAX_PLAYLIST_BYTES = 64 * 1024;
    private static final int MAX_REDIRECTS = 5;
    static final String USER_AGENT = "MatcherRadio/1.0 (+https://github.com/ryslavy/matcher)";

    static final class ResolvedStream {
        final String url;
        final boolean hls;

        ResolvedStream(String url, boolean hls) {
            this.url = url;
            this.hls = hls;
        }
    }

    private StreamResolver() { }

    static boolean isHlsUrl(String url) {
        if (url == null) return false;
        String path = stripQueryAndFragment(url).toLowerCase(Locale.ROOT);
        return path.endsWith(".m3u8");
    }

    static boolean isPlaylistExtension(String url) {
        if (url == null) return false;
        String path = stripQueryAndFragment(url).toLowerCase(Locale.ROOT);
        return path.endsWith(".m3u") || path.endsWith(".pls") || path.endsWith(".asx") || path.endsWith(".ram");
    }

    private static String stripQueryAndFragment(String url) {
        String s = url.trim();
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int h = s.indexOf('#');
        if (h >= 0) s = s.substring(0, h);
        return s;
    }

    static String resolvePlaylistText(String text) {
        List<RadioStore.Station> parsed = RadioStore.parseStationsText(text);
        for (RadioStore.Station st : parsed) {
            if (RadioStore.isAllowedStreamUrl(st.url)) return st.url;
        }
        return "";
    }

    static ResolvedStream resolve(String rawUrl) {
        if (!RadioStore.isAllowedStreamUrl(rawUrl)) return new ResolvedStream("", false);
        String url = rawUrl.trim();
        if (isHlsUrl(url)) return new ResolvedStream(url, true);
        if (!isPlaylistExtension(url)) return new ResolvedStream(url, false);
        try {
            String body = fetchSmallText(url);
            if (body != null && !body.isEmpty()) {
                // If an .m3u file is actually an HLS manifest (#EXT-X-TARGETDURATION / #EXT-X-STREAM-INF), play natively!
                String upper = body.toUpperCase(Locale.ROOT);
                if (upper.contains("#EXT-X-TARGETDURATION") || upper.contains("#EXT-X-STREAM-INF")) {
                    return new ResolvedStream(url, true);
                }
                String extracted = resolvePlaylistText(body);
                if (!extracted.isEmpty()) {
                    return new ResolvedStream(extracted, isHlsUrl(extracted));
                }
            }
        } catch (Exception ignored) {
        }
        return new ResolvedStream(url, false);
    }

    static HttpURLConnection openFollowingRedirects(String urlStr, boolean requestIcyMeta, int readTimeoutMs)
            throws IOException {
        String current = urlStr;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (!RadioStore.isAllowedStreamUrl(current)) {
                throw new IOException("Disallowed redirect URL");
            }
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(8_000);
            conn.setReadTimeout(readTimeoutMs);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept", "*/*");
            if (requestIcyMeta) {
                conn.setRequestProperty("Icy-MetaData", "1");
            }
            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.trim().isEmpty()) throw new IOException("Empty redirect");
                current = new URL(new URL(current), loc.trim()).toString();
                continue;
            }
            return conn;
        }
        throw new IOException("Too many redirects");
    }

    private static String fetchSmallText(String url) throws IOException {
        HttpURLConnection conn = openFollowingRedirects(url, false, 8_000);
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return "";
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] chunk = new byte[4096];
                int n;
                int total = 0;
                while ((n = in.read(chunk)) > 0) {
                    total += n;
                    if (total > MAX_PLAYLIST_BYTES) break;
                    buf.write(chunk, 0, n);
                }
                return new String(buf.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            conn.disconnect();
        }
    }
}
