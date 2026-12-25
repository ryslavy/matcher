package com.ryslavy.matcher.radio;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Locale;

/**
 * Loopback-only ({@code 127.0.0.1}) ICY stream demuxing proxy.
 * Opens the upstream internet radio with {@code Icy-MetaData: 1}, strips inline ICY metadata frames
 * on the fly (emitting live {@code StreamTitle} song updates), and feeds clean raw audio bytes into
 * Android's built-in {@link android.media.MediaPlayer} without opening a duplicate upstream stream.
 */
final class IcyStreamProxy {

    interface MetadataListener {
        void onMetadata(String artist, String title, String rawTitle);
    }

    private final String upstreamUrl;
    private final MetadataListener listener;
    private final String token;
    private volatile boolean stopped;
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile HttpURLConnection activeUpstream;
    private volatile Socket activeClient;

    IcyStreamProxy(String upstreamUrl, MetadataListener listener) {
        this.upstreamUrl = upstreamUrl;
        this.listener = listener;
        byte[] rnd = new byte[12];
        new SecureRandom().nextBytes(rnd);
        StringBuilder sb = new StringBuilder(24);
        for (byte b : rnd) sb.append(String.format(Locale.US, "%02x", b & 0xFF));
        this.token = sb.toString();
    }

    String start() throws IOException {
        serverSocket = new ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"));
        int port = serverSocket.getLocalPort();
        acceptThread = new Thread(this::acceptLoop, "radio-icy-proxy");
        acceptThread.setDaemon(true);
        acceptThread.start();
        return "http://127.0.0.1:" + port + "/s/" + token;
    }

    void stop() {
        stopped = true;
        try { if (serverSocket != null) serverSocket.close(); } catch (Exception ignored) { }
        try { if (activeClient != null) activeClient.close(); } catch (Exception ignored) { }
        HttpURLConnection u = activeUpstream;
        activeUpstream = null;
        if (u != null) {
            try { u.disconnect(); } catch (Exception ignored) { }
        }
    }

    private void acceptLoop() {
        while (!stopped) {
            Socket client = null;
            try {
                client = serverSocket.accept();
                if (stopped) {
                    client.close();
                    break;
                }
                activeClient = client;
                handleClient(client);
            } catch (Exception ignored) {
                if (stopped) break;
            } finally {
                if (client != null) {
                    try { client.close(); } catch (Exception ignored) { }
                }
                if (activeClient == client) activeClient = null;
            }
        }
    }

    private void handleClient(Socket client) throws IOException {
        client.setSoTimeout(15_000);
        InputStream cIn = client.getInputStream();
        String requestLine = readLine(cIn);
        if (requestLine == null || !requestLine.contains("/s/" + token)) return;
        // Drain remaining HTTP request headers
        String h;
        while ((h = readLine(cIn)) != null && !h.isEmpty()) {
            // ignore
        }

        HttpURLConnection conn = StreamResolver.openFollowingRedirects(upstreamUrl, true, 15_000);
        activeUpstream = conn;
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                writeStatus(client.getOutputStream(), "HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n");
                return;
            }
            String contentType = conn.getContentType();
            if (contentType != null) {
                contentType = contentType.replace("\r", "").replace("\n", "").trim();
            }
            if (contentType == null || contentType.isEmpty()) {
                contentType = "audio/mpeg";
            }
            int metaInt = parsePositiveInt(conn.getHeaderField("icy-metaint"));
            String icyName = conn.getHeaderField("icy-name");

            OutputStream cOut = new BufferedOutputStream(client.getOutputStream(), 16384);
            String respHeaders = "HTTP/1.1 200 OK\r\n"
                    + "Content-Type: " + contentType + "\r\n"
                    + "Cache-Control: no-cache\r\n"
                    + "Connection: close\r\n\r\n";
            cOut.write(respHeaders.getBytes(StandardCharsets.US_ASCII));
            cOut.flush();

            try (InputStream upIn = new BufferedInputStream(conn.getInputStream(), 16384)) {
                if (metaInt <= 0) {
                    pipePlain(upIn, cOut);
                } else {
                    pipeWithIcyDemux(upIn, cOut, metaInt, icyName);
                }
            }
        } finally {
            conn.disconnect();
            if (activeUpstream == conn) activeUpstream = null;
        }
    }

    private void pipePlain(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[8192];
        int n;
        while (!stopped && (n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            out.flush();
        }
    }

    private void pipeWithIcyDemux(InputStream in, OutputStream out, int metaInt, String fallbackStation)
            throws IOException {
        byte[] buf = new byte[8192];
        int bytesUntilMeta = metaInt;
        String lastRaw = "";
        while (!stopped) {
            int toRead = Math.min(buf.length, bytesUntilMeta);
            int n = in.read(buf, 0, toRead);
            if (n <= 0) break;
            out.write(buf, 0, n);
            out.flush();
            bytesUntilMeta -= n;
            if (bytesUntilMeta == 0) {
                int lenByte = in.read();
                if (lenByte < 0) break;
                int metaLen = lenByte * 16;
                if (metaLen > 0) {
                    byte[] meta = new byte[metaLen];
                    if (!readFully(in, meta)) break;
                    String rawMeta = decodeIcyBytes(meta);
                    String streamTitle = parseIcyStreamTitle(rawMeta);
                    if (!streamTitle.isEmpty() && !streamTitle.equals(lastRaw)) {
                        lastRaw = streamTitle;
                        if (listener != null) {
                            String[] pair = splitArtistAndTitle(streamTitle, fallbackStation);
                            listener.onMetadata(pair[0], pair[1], streamTitle);
                        }
                    }
                }
                bytesUntilMeta = metaInt;
            }
        }
    }

    private static boolean readFully(InputStream in, byte[] dst) throws IOException {
        int off = 0;
        while (off < dst.length) {
            int n = in.read(dst, off, dst.length - off);
            if (n <= 0) return false;
            off += n;
        }
        return true;
    }

    private static String decodeIcyBytes(byte[] raw) {
        int end = raw.length;
        while (end > 0 && raw[end - 1] == 0) end--;
        if (end <= 0) return "";
        String utf8 = new String(raw, 0, end, StandardCharsets.UTF_8);
        // Fall back to ISO-8859-1 if invalid UTF-8 replacement chars appear (legacy Shoutcast servers).
        if (utf8.indexOf('\uFFFD') >= 0) {
            return new String(raw, 0, end, StandardCharsets.ISO_8859_1);
        }
        return utf8;
    }

    /** Pure-JVM extractor for ICY {@code StreamTitle='...';} blocks. */
    static String parseIcyStreamTitle(String metaBlock) {
        if (metaBlock == null || metaBlock.isEmpty()) return "";
        String marker = "StreamTitle='";
        int idx = metaBlock.indexOf(marker);
        if (idx < 0) {
            String lower = metaBlock.toLowerCase(Locale.ROOT);
            idx = lower.indexOf("streamtitle='");
        }
        if (idx < 0) return "";
        int start = idx + marker.length();
        int end = metaBlock.indexOf("';", start);
        if (end < 0) end = metaBlock.indexOf('\'', start);
        if (end < 0) end = metaBlock.length();
        String title = metaBlock.substring(start, end).trim();
        if (title.equals("-") || title.equals(" - ")) return "";
        return title.length() > 160 ? title.substring(0, 160).trim() : title;
    }

    /** Splits common {@code "Artist - Track"} radio titles cleanly into {@code [artist, title]}. */
    static String[] splitArtistAndTitle(String streamTitle, String fallbackArtist) {
        String clean = streamTitle == null ? "" : streamTitle.trim();
        String fb = fallbackArtist == null ? "" : fallbackArtist.trim();
        if (clean.isEmpty()) return new String[]{fb, ""};
        int sep = clean.indexOf(" - ");
        if (sep > 0 && sep + 3 < clean.length()) {
            String a = clean.substring(0, sep).trim();
            String t = clean.substring(sep + 3).trim();
            if (!a.isEmpty() && !t.isEmpty()) {
                return new String[]{a, t};
            }
        }
        return new String[]{fb, clean};
    }

    private static int parsePositiveInt(String s) {
        if (s == null) return 0;
        try {
            int v = Integer.parseInt(s.trim());
            return Math.max(0, v);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static void writeStatus(OutputStream out, String raw) {
        try {
            out.write(raw.getBytes(StandardCharsets.US_ASCII));
            out.flush();
        } catch (IOException ignored) {
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream(128);
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            if (b != '\r') buf.write(b);
            if (buf.size() > 4096) break;
        }
        if (b == -1 && buf.size() == 0) return null;
        return new String(buf.toByteArray(), StandardCharsets.US_ASCII);
    }
}
