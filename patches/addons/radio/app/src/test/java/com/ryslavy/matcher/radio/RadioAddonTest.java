package com.ryslavy.matcher.radio;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

/**
 * Pure-JVM unit tests for Matcher Radio's URL security guard, multi-format playlist/CSV importer
 * (semicolon/comma CSV, M3U, PLS, ASX), HLS vs playlist resolver, ICY StreamTitle extractor,
 * and Radio Browser JSON parser.
 */
public class RadioAddonTest {

    @Test
    public void urlGuardAllowsHttpAndHttpsAndRejectsDangerousSchemes() {
        assertTrue(RadioStore.isAllowedStreamUrl("https://ice.actve.net/fm-evropa2-128"));
        assertTrue(RadioStore.isAllowedStreamUrl("http://icecast1.play.cz/kiss128.mp3"));
        assertFalse(RadioStore.isAllowedStreamUrl("file:///etc/passwd"));
        assertFalse(RadioStore.isAllowedStreamUrl("javascript:alert(1)"));
        assertFalse(RadioStore.isAllowedStreamUrl("ftp://example.com/stream.mp3"));
        assertFalse(RadioStore.isAllowedStreamUrl("https://example.com/a\r\nX-Injected: 1"));
        assertFalse(RadioStore.isAllowedStreamUrl(""));
        assertFalse(RadioStore.isAllowedStreamUrl(null));
    }

    @Test
    public void parsesSemicolonCsvAndRoundTripsCleanly() {
        String csv = "\uFEFF1;Evropa 2;https://ice.actve.net/fm-evropa2-128\n"
                + "2;Radio Wave;https://rozhlas.stream/wave_mp3_128.mp3\n"
                + "Jazz FM;http://jazz.example.org/live.aac\n"
                + "Bad Entry;file:///local/bad.mp3\n";
        List<RadioStore.Station> parsed = RadioStore.parseStationsText(csv);
        assertEquals(3, parsed.size());
        assertEquals("1", parsed.get(0).prefix);
        assertEquals("Evropa 2", parsed.get(0).name);
        assertEquals("https://ice.actve.net/fm-evropa2-128", parsed.get(0).url);
        assertEquals("2", parsed.get(1).prefix);
        assertEquals("Radio Wave", parsed.get(1).name);
        assertEquals("Jazz FM", parsed.get(2).name);

        String exported = RadioStore.exportCsv(parsed);
        assertTrue(exported.startsWith("1;Evropa 2;https://ice.actve.net/fm-evropa2-128\n"));
        List<RadioStore.Station> reparsed = RadioStore.parseStationsText(exported);
        assertEquals(3, reparsed.size());
        assertEquals(parsed.get(2).url, reparsed.get(2).url);
    }

    @Test
    public void parsesM3uPlsAsxAndPlainUrlLists() {
        String m3u = "#EXTM3U\n#EXTINF:-1,Chillhop Radio\nhttps://stream.chill.example/live.mp3\n"
                + "https://bare.example.org/aac\n";
        List<RadioStore.Station> m3uList = RadioStore.parseStationsText(m3u);
        assertEquals(2, m3uList.size());
        assertEquals("Chillhop Radio", m3uList.get(0).name);
        assertEquals("bare.example.org", m3uList.get(1).name);

        String pls = "[playlist]\nNumberOfEntries=1\nFile1=http://pls.example.org:8000/stream\nTitle1=Classic Rock\n";
        List<RadioStore.Station> plsList = RadioStore.parseStationsText(pls);
        assertEquals(1, plsList.size());
        assertEquals("Classic Rock", plsList.get(0).name);
        assertEquals("http://pls.example.org:8000/stream", plsList.get(0).url);

        String asx = "<asx version=\"3.0\"><entry><title>Public Radio</title>"
                + "<ref href=\"https://asx.example.org/stream.mp3\" /></entry></asx>";
        List<RadioStore.Station> asxList = RadioStore.parseStationsText(asx);
        assertEquals(1, asxList.size());
        assertEquals("Public Radio", asxList.get(0).name);
        assertEquals("https://asx.example.org/stream.mp3", asxList.get(0).url);
    }

    @Test
    public void streamResolverDistinguishesHlsFromStaticPlaylists() {
        assertTrue(StreamResolver.isHlsUrl("https://cdn.example.com/live/master.m3u8?token=abc"));
        assertFalse(StreamResolver.isHlsUrl("https://cdn.example.com/listen.m3u"));
        assertTrue(StreamResolver.isPlaylistExtension("https://cdn.example.com/listen.pls"));
        assertTrue(StreamResolver.isPlaylistExtension("https://cdn.example.com/listen.m3u?x=1"));
        assertFalse(StreamResolver.isPlaylistExtension("https://cdn.example.com/live.m3u8"));
        assertEquals("https://direct.example.org/stream.mp3",
                StreamResolver.resolvePlaylistText("#EXTM3U\nhttps://direct.example.org/stream.mp3\n"));
    }

    @Test
    public void icyMetadataExtractsAndSplitsArtistAndTrack() {
        String raw = "StreamTitle='Daft Punk - Get Lucky';StreamUrl='https://example.com';";
        String title = IcyStreamProxy.parseIcyStreamTitle(raw);
        assertEquals("Daft Punk - Get Lucky", title);
        String[] pair = IcyStreamProxy.splitArtistAndTitle(title, "Radio Wave");
        assertEquals("Daft Punk", pair[0]);
        assertEquals("Get Lucky", pair[1]);

        String[] single = IcyStreamProxy.splitArtistAndTitle("Morning News Bulletin", "Radio Wave");
        assertEquals("Radio Wave", single[0]);
        assertEquals("Morning News Bulletin", single[1]);
        assertEquals("", IcyStreamProxy.parseIcyStreamTitle("StreamTitle='-';"));
    }

    @Test
    public void radioBrowserParserDeduplicatesAndFiltersInvalidStreams() {
        String json = "["
                + "{\"name\":\"BBC Radio 1\",\"url_resolved\":\"https://bbc.example/r1.m3u8\",\"countrycode\":\"gb\",\"codec\":\"aac\",\"bitrate\":128,\"tags\":\"pop\"},"
                + "{\"name\":\"BBC Radio 1 Dup\",\"url_resolved\":\"https://bbc.example/r1.m3u8\",\"countrycode\":\"gb\",\"codec\":\"aac\",\"bitrate\":128},"
                + "{\"name\":\"Bad Station\",\"url_resolved\":\"file:///bad\",\"url\":\"javascript:void(0)\"},"
                + "{\"name\":\"Fallback Url\",\"url_resolved\":\"\",\"url\":\"http://fallback.example/live.mp3\",\"countrycode\":\"cz\",\"codec\":\"mp3\",\"bitrate\":192}"
                + "]";
        List<RadioBrowserClient.SearchResult> res = RadioBrowserClient.parseResultsJson(json);
        assertEquals(2, res.size());
        assertEquals("BBC Radio 1", res.get(0).name);
        assertEquals("GB \u00B7 AAC \u00B7 128 kbps", res.get(0).metaLine());
        assertEquals("http://fallback.example/live.mp3", res.get(1).streamUrl);
        assertEquals("CZ \u00B7 MP3 \u00B7 192 kbps", res.get(1).metaLine());
    }
}
