package com.ryslavy.matcher.radio;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Persistent user station store (zero preloaded stations) plus pure-JVM multi-format
 * importer/exporter supporting semicolon/comma CSV ({@code prefix;Name;URL}),
 * 2-column CSV, M3U/M3U8, PLS, ASX, and plain URL lists.
 */
final class RadioStore {

    private static final String PREFS = "matcher_radio_store";
    private static final String KEY_STATIONS = "stations_json";
    private static final String KEY_LAST_ID = "last_station_id";
    static final int MAX_STATIONS = 500;
    private static final Pattern ASX_REF_PATTERN =
            Pattern.compile("<ref\\b[^>]*\\bhref\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern ASX_TITLE_PATTERN =
            Pattern.compile("<title>([^<]+)</title>", Pattern.CASE_INSENSITIVE);

    static final class Station {
        final String id;
        final String name;
        final String url;
        final boolean favorite;
        final String prefix;

        Station(String id, String name, String url, boolean favorite, String prefix) {
            this.id = (id == null || id.trim().isEmpty()) ? UUID.randomUUID().toString() : id.trim();
            this.name = cleanText(name, 80);
            this.url = url == null ? "" : url.trim();
            this.favorite = favorite;
            this.prefix = (prefix == null || prefix.trim().isEmpty()) ? "1" : cleanText(prefix, 16);
        }

        Station withFavorite(boolean fav) {
            return new Station(id, name, url, fav, prefix);
        }

        Station withNameAndUrl(String nextName, String nextUrl) {
            return new Station(id, nextName, nextUrl, favorite, prefix);
        }
    }

    private final SharedPreferences prefs;

    RadioStore(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    synchronized List<Station> loadAll() {
        String raw = prefs.getString(KEY_STATIONS, "[]");
        List<Station> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length() && out.size() < MAX_STATIONS; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String name = o.optString("name", "").trim();
                String url = o.optString("url", "").trim();
                if (name.isEmpty() || !isAllowedStreamUrl(url)) continue;
                out.add(new Station(
                        o.optString("id", ""),
                        name,
                        url,
                        o.optBoolean("favorite", false),
                        o.optString("prefix", "1")));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** Returns stations with pinned favorites ordered first, preserving relative order inside each group. */
    synchronized List<Station> loadOrdered() {
        List<Station> all = loadAll();
        List<Station> favs = new ArrayList<>();
        List<Station> rest = new ArrayList<>();
        for (Station s : all) {
            if (s.favorite) favs.add(s);
            else rest.add(s);
        }
        favs.addAll(rest);
        return favs;
    }

    synchronized void saveAll(List<Station> stations) {
        JSONArray arr = new JSONArray();
        int limit = Math.min(stations.size(), MAX_STATIONS);
        for (int i = 0; i < limit; i++) {
            Station s = stations.get(i);
            if (s == null || s.name.isEmpty() || !isAllowedStreamUrl(s.url)) continue;
            try {
                JSONObject o = new JSONObject();
                o.put("id", s.id);
                o.put("name", s.name);
                o.put("url", s.url);
                o.put("favorite", s.favorite);
                o.put("prefix", s.prefix);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        prefs.edit().putString(KEY_STATIONS, arr.toString()).apply();
    }

    synchronized Station add(String name, String url) {
        return add(name, url, false, "1");
    }

    synchronized Station add(String name, String url, boolean favorite, String prefix) {
        if (!isAllowedStreamUrl(url)) return null;
        String cleanName = cleanText(name, 80);
        if (cleanName.isEmpty()) cleanName = deriveNameFromUrl(url);
        List<Station> list = loadAll();
        if (list.size() >= MAX_STATIONS) return null;
        Station st = new Station(null, cleanName, url.trim(), favorite, prefix);
        list.add(st);
        saveAll(list);
        return st;
    }

    synchronized boolean update(String id, String name, String url) {
        if (id == null || !isAllowedStreamUrl(url)) return false;
        String cleanName = cleanText(name, 80);
        if (cleanName.isEmpty()) return false;
        List<Station> list = loadAll();
        for (int i = 0; i < list.size(); i++) {
            if (id.equals(list.get(i).id)) {
                list.set(i, list.get(i).withNameAndUrl(cleanName, url.trim()));
                saveAll(list);
                return true;
            }
        }
        return false;
    }

    synchronized boolean delete(String id) {
        if (id == null) return false;
        List<Station> list = loadAll();
        boolean removed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (id.equals(list.get(i).id)) {
                list.remove(i);
                removed = true;
            }
        }
        if (removed) saveAll(list);
        return removed;
    }

    synchronized boolean toggleFavorite(String id) {
        if (id == null) return false;
        List<Station> list = loadAll();
        for (int i = 0; i < list.size(); i++) {
            Station s = list.get(i);
            if (id.equals(s.id)) {
                list.set(i, s.withFavorite(!s.favorite));
                saveAll(list);
                return true;
            }
        }
        return false;
    }

    synchronized boolean move(String id, int delta) {
        if (id == null || delta == 0) return false;
        List<Station> ordered = loadOrdered();
        int idx = -1;
        for (int i = 0; i < ordered.size(); i++) {
            if (id.equals(ordered.get(i).id)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return false;
        int target = idx + delta;
        if (target < 0 || target >= ordered.size()) return false;
        // Keep favorites grouped ahead of non-favorites.
        if (ordered.get(idx).favorite != ordered.get(target).favorite) return false;
        Collections.swap(ordered, idx, target);
        saveAll(ordered);
        return true;
    }

    synchronized int importStations(List<Station> incoming, boolean replace) {
        if (incoming == null || incoming.isEmpty()) return 0;
        List<Station> base = replace ? new ArrayList<>() : loadAll();
        Map<String, Boolean> seenUrls = new LinkedHashMap<>();
        for (Station s : base) {
            seenUrls.put(normalizeUrlKey(s.url), Boolean.TRUE);
        }
        int added = 0;
        for (Station st : incoming) {
            if (base.size() >= MAX_STATIONS) break;
            if (st == null || !isAllowedStreamUrl(st.url)) continue;
            String key = normalizeUrlKey(st.url);
            if (seenUrls.containsKey(key)) continue;
            seenUrls.put(key, Boolean.TRUE);
            String name = st.name.isEmpty() ? deriveNameFromUrl(st.url) : st.name;
            base.add(new Station(null, name, st.url, st.favorite, st.prefix));
            added++;
        }
        if (replace || added > 0) {
            saveAll(base);
        }
        return added;
    }

    synchronized boolean containsUrl(String url) {
        if (url == null || url.trim().isEmpty()) return false;
        String key = normalizeUrlKey(url);
        for (Station s : loadAll()) {
            if (key.equals(normalizeUrlKey(s.url))) return true;
        }
        return false;
    }

    synchronized Station findById(String id) {
        if (id == null) return null;
        for (Station s : loadAll()) {
            if (id.equals(s.id)) return s;
        }
        return null;
    }

    String lastStationId() {
        return prefs.getString(KEY_LAST_ID, "");
    }

    void setLastStationId(String id) {
        prefs.edit().putString(KEY_LAST_ID, id == null ? "" : id).apply();
    }

    /** Strictly permits only http:// or https:// stream URLs with a non-empty host and no header-injection chars. */
    static boolean isAllowedStreamUrl(String raw) {
        if (raw == null) return false;
        String s = raw.trim();
        if (s.isEmpty() || s.length() > 2048) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c <= 0x1F || c == 0x7F) return false;
        }
        String lower = s.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false;
        try {
            URI uri = URI.create(s.replace(" ", "%20"));
            String host = uri.getHost();
            return host != null && !host.trim().isEmpty();
        } catch (Exception ignored) {
            return false;
        }
    }

    static String normalizeUrlKey(String url) {
        return url == null ? "" : url.trim().toLowerCase(Locale.ROOT);
    }

    static String cleanText(String raw, int maxLen) {
        if (raw == null) return "";
        String cleaned = raw.replace('\r', ' ').replace('\n', ' ').trim();
        if (cleaned.length() > maxLen) cleaned = cleaned.substring(0, maxLen).trim();
        return cleaned;
    }

    static String deriveNameFromUrl(String url) {
        try {
            URI uri = URI.create(url.trim().replace(" ", "%20"));
            String host = uri.getHost();
            if (host != null && !host.isEmpty()) {
                if (host.startsWith("www.")) host = host.substring(4);
                return cleanText(host, 60);
            }
        } catch (Exception ignored) {
        }
        return "Radio";
    }

    /** Exports stations in semicolon CSV format: {@code prefix;Name;URL}. */
    static String exportCsv(List<Station> stations) {
        if (stations == null || stations.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < stations.size(); i++) {
            Station s = stations.get(i);
            String prefix = s.prefix.replace(";", "").replace("\r", "").replace("\n", "").trim();
            if (prefix.isEmpty()) prefix = "1";
            String name = s.name.replace(";", ",").replace("\r", " ").replace("\n", " ").trim();
            String url = s.url.replace(";", "").replace("\r", "").replace("\n", "").trim();
            if (i > 0) sb.append('\n');
            sb.append(prefix).append(';').append(name).append(';').append(url);
        }
        return sb.toString();
    }

    /**
     * Parses stations from semicolon CSV ({@code prefix;Name;URL} or {@code Name;URL}),
     * 2-column comma CSV, M3U/M3U8, PLS, ASX, or plain newline-separated URLs.
     */
    static List<Station> parseStationsText(String raw) {
        List<Station> out = new ArrayList<>();
        if (raw == null) return out;
        String text = raw.startsWith("\uFEFF") ? raw.substring(1) : raw;
        text = text.trim();
        if (text.isEmpty()) return out;

        String lower = text.toLowerCase(Locale.ROOT);

        // 1. ASX XML playlist (<asx> ... <entry><title>...</title><ref href="..." /></entry>)
        if (lower.contains("<asx") || lower.contains("<ref ")) {
            String fallbackTitle = "";
            Matcher tm = ASX_TITLE_PATTERN.matcher(text);
            if (tm.find()) fallbackTitle = cleanText(tm.group(1), 80);
            Matcher rm = ASX_REF_PATTERN.matcher(text);
            while (rm.find() && out.size() < MAX_STATIONS) {
                String url = rm.group(1).trim();
                if (isAllowedStreamUrl(url)) {
                    out.add(new Station(null, fallbackTitle.isEmpty() ? deriveNameFromUrl(url) : fallbackTitle, url, false, "1"));
                }
            }
            if (!out.isEmpty()) return out;
        }

        // 2. PLS INI playlist ([playlist] File1=... Title1=...)
        if (lower.contains("[playlist]") || (lower.contains("file1=") && lower.contains("http"))) {
            Map<String, String> files = new LinkedHashMap<>();
            Map<String, String> titles = new LinkedHashMap<>();
            for (String line : text.split("\\r?\\n")) {
                String t = line.trim();
                int eq = t.indexOf('=');
                if (eq <= 0) continue;
                String k = t.substring(0, eq).trim().toLowerCase(Locale.ROOT);
                String v = t.substring(eq + 1).trim();
                if (k.startsWith("file")) files.put(k.substring(4), v);
                else if (k.startsWith("title")) titles.put(k.substring(5), v);
            }
            for (Map.Entry<String, String> e : files.entrySet()) {
                if (out.size() >= MAX_STATIONS) break;
                String url = e.getValue();
                if (!isAllowedStreamUrl(url)) continue;
                String title = titles.get(e.getKey());
                out.add(new Station(null,
                        (title == null || title.trim().isEmpty()) ? deriveNameFromUrl(url) : title.trim(),
                        url, false, "1"));
            }
            if (!out.isEmpty()) return out;
        }

        // 3. M3U / CSV (semicolon or comma) / plain URL lines
        String pendingExtinfTitle = null;
        for (String line : text.split("\\r?\\n")) {
            if (out.size() >= MAX_STATIONS) break;
            String t = line.trim();
            if (t.isEmpty()) continue;
            if (t.startsWith("#EXTINF")) {
                int comma = t.indexOf(',');
                if (comma >= 0 && comma + 1 < t.length()) {
                    pendingExtinfTitle = cleanText(t.substring(comma + 1), 80);
                }
                continue;
            }
            if (t.startsWith("#")) continue;

            // Semicolon CSV (prefix;Name;URL or Name;URL)
            if (t.contains(";")) {
                String[] parts = t.split(";", -1);
                if (parts.length >= 3 && isAllowedStreamUrl(parts[2])) {
                    String prefix = cleanText(parts[0], 16);
                    String name = cleanText(parts[1], 80);
                    String url = parts[2].trim();
                    out.add(new Station(null, name.isEmpty() ? deriveNameFromUrl(url) : name, url, false, prefix));
                    pendingExtinfTitle = null;
                    continue;
                }
                if (parts.length >= 2 && isAllowedStreamUrl(parts[1])) {
                    String name = cleanText(parts[0], 80);
                    String url = parts[1].trim();
                    out.add(new Station(null, name.isEmpty() ? deriveNameFromUrl(url) : name, url, false, "1"));
                    pendingExtinfTitle = null;
                    continue;
                }
            }

            // Plain URL line (from M3U or raw URL list)
            if (isAllowedStreamUrl(t)) {
                String name = (pendingExtinfTitle != null && !pendingExtinfTitle.isEmpty())
                        ? pendingExtinfTitle : deriveNameFromUrl(t);
                out.add(new Station(null, name, t, false, "1"));
                pendingExtinfTitle = null;
                continue;
            }

            // Simple 2-column comma CSV (Name,https://...)
            int lastComma = t.lastIndexOf(',');
            if (lastComma > 0 && lastComma + 1 < t.length()) {
                String maybeUrl = t.substring(lastComma + 1).trim();
                if (isAllowedStreamUrl(maybeUrl)) {
                    String maybeName = unquote(t.substring(0, lastComma).trim());
                    out.add(new Station(null, maybeName.isEmpty() ? deriveNameFromUrl(maybeUrl) : maybeName,
                            maybeUrl, false, "1"));
                    pendingExtinfTitle = null;
                }
            }
        }
        return out;
    }

    private static String unquote(String s) {
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            return s.substring(1, s.length() - 1).replace("\"\"", "\"").trim();
        }
        return s;
    }
}
