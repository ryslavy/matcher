package com.ryslavy.matcher.radio;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Semaphore;

/**
 * Ephemeral LAN-only HTTP editor for managing TV radio stations from a phone browser via QR code.
 * Supports adding/editing/reordering/playing stations and 1:1 CSV / M3U / PLS / ASX import & export
 * ({@code prefix;Name;URL} or {@code Name;URL} format). Protected by a per-session random
 * URL token and automatically shut down when the QR dialog closes.
 */
final class RadioQrServer {

    interface Callbacks {
        void onStationsUpdated();
        void onPlayRequested(RadioStore.Station station);
    }

    private static final int MAX_BODY_BYTES = 256 * 1024;
    private static final int MAX_CONCURRENT = 4;
    private static final long SESSION_TIMEOUT_MS = 15L * 60L * 1000L;

    private final Context appCtx;
    private final RadioStore store;
    private final Callbacks callbacks;
    private final String token;
    private final Semaphore connSlots = new Semaphore(MAX_CONCURRENT);
    private volatile boolean stopped;
    private volatile long lastActivityMs;
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private String baseUrl;

    RadioQrServer(Context context, RadioStore store, Callbacks callbacks) {
        this.appCtx = context.getApplicationContext();
        this.store = store;
        this.callbacks = callbacks;
        byte[] rnd = new byte[12];
        new SecureRandom().nextBytes(rnd);
        StringBuilder sb = new StringBuilder(24);
        for (byte b : rnd) sb.append(String.format(Locale.US, "%02x", b & 0xFF));
        this.token = sb.toString();
    }

    String start() throws IOException {
        InetAddress lanAddr = findLanAddress(appCtx);
        if (lanAddr == null) return null;
        serverSocket = new ServerSocket(0, 8, lanAddr);
        serverSocket.setSoTimeout(30_000);
        int port = serverSocket.getLocalPort();
        lastActivityMs = SystemClock.uptimeMillis();
        baseUrl = "http://" + lanAddr.getHostAddress() + ":" + port + "/?t=" + token;
        acceptThread = new Thread(this::acceptLoop, "radio-qr-server");
        acceptThread.setDaemon(true);
        acceptThread.start();
        return baseUrl;
    }

    void stop() {
        stopped = true;
        try { if (serverSocket != null) serverSocket.close(); } catch (Exception ignored) { }
    }

    private void acceptLoop() {
        while (!stopped) {
            if (SystemClock.uptimeMillis() - lastActivityMs > SESSION_TIMEOUT_MS) {
                stop();
                break;
            }
            try {
                Socket s = serverSocket.accept();
                if (stopped) {
                    s.close();
                    break;
                }
                if (!connSlots.tryAcquire()) {
                    try { s.close(); } catch (Exception ignored) { }
                    continue;
                }
                lastActivityMs = SystemClock.uptimeMillis();
                Thread worker = new Thread(() -> {
                    try {
                        handleSocket(s);
                    } finally {
                        connSlots.release();
                    }
                }, "radio-qr-req");
                worker.setDaemon(true);
                worker.start();
            } catch (java.net.SocketTimeoutException ignored) {
                // Periodically wakes up to check SESSION_TIMEOUT_MS.
            } catch (Exception ignored) {
                if (stopped) break;
            }
        }
    }

    private void handleSocket(Socket socket) {
        try (Socket s = socket) {
            s.setSoTimeout(10_000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();

            String reqLine = readLine(in);
            if (reqLine == null) return;
            String[] parts = reqLine.split(" ");
            if (parts.length < 2) return;
            String method = parts[0].trim();
            String fullPath = parts[1].trim();

            int contentLen = 0;
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                int colon = line.indexOf(':');
                if (colon > 0) {
                    String k = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                    if ("content-length".equals(k)) {
                        try { contentLen = Integer.parseInt(line.substring(colon + 1).trim()); }
                        catch (NumberFormatException ignored) { }
                    }
                }
            }

            String path = fullPath;
            String query = "";
            int qIdx = fullPath.indexOf('?');
            if (qIdx >= 0) {
                path = fullPath.substring(0, qIdx);
                query = fullPath.substring(qIdx + 1);
            }
            if (!queryHasValidToken(query)) {
                sendResponse(out, 403, "text/plain; charset=utf-8", "Forbidden");
                return;
            }

            String body = "";
            if ("POST".equalsIgnoreCase(method) && contentLen > 0) {
                if (contentLen > MAX_BODY_BYTES) {
                    sendResponse(out, 413, "application/json; charset=utf-8", "{\"error\":\"Payload too large\"}");
                    return;
                }
                byte[] raw = readExact(in, contentLen);
                body = new String(raw, StandardCharsets.UTF_8);
            }

            if ("GET".equalsIgnoreCase(method) && "/".equals(path)) {
                sendResponse(out, 200, "text/html; charset=utf-8", buildHtmlPage());
                return;
            }
            if ("GET".equalsIgnoreCase(method) && "/api/stations".equals(path)) {
                sendResponse(out, 200, "application/json; charset=utf-8", stationsJson());
                return;
            }
            if ("GET".equalsIgnoreCase(method) && "/api/export.csv".equals(path)) {
                String csv = RadioStore.exportCsv(store.loadOrdered());
                sendResponse(out, 200, "text/csv; charset=utf-8", csv);
                return;
            }
            if ("POST".equalsIgnoreCase(method) && "/api/add".equals(path)) {
                JSONObject req = new JSONObject(body);
                String name = req.optString("name", "").trim();
                String url = req.optString("url", "").trim();
                if (!RadioStore.isAllowedStreamUrl(url)) {
                    sendResponse(out, 400, "application/json; charset=utf-8", "{\"error\":\"Invalid http(s):// stream URL\"}");
                    return;
                }
                RadioStore.Station added = store.add(name, url);
                if (added == null) {
                    sendResponse(out, 400, "application/json; charset=utf-8", "{\"error\":\"Could not save station\"}");
                    return;
                }
                if (callbacks != null) callbacks.onStationsUpdated();
                sendResponse(out, 200, "application/json; charset=utf-8", stationsJson());
                return;
            }
            if ("POST".equalsIgnoreCase(method) && "/api/import".equals(path)) {
                JSONObject req = new JSONObject(body);
                String text = req.optString("text", "");
                boolean replace = req.optBoolean("replace", false);
                List<RadioStore.Station> parsed = RadioStore.parseStationsText(text);
                if (parsed.isEmpty()) {
                    sendResponse(out, 400, "application/json; charset=utf-8", "{\"error\":\"No valid http(s):// streams found\"}");
                    return;
                }
                int count = store.importStations(parsed, replace);
                if (callbacks != null) callbacks.onStationsUpdated();
                JSONObject resp = new JSONObject();
                resp.put("imported", count);
                resp.put("stations", new JSONArray(stationsArrayJson()));
                sendResponse(out, 200, "application/json; charset=utf-8", resp.toString());
                return;
            }
            if ("POST".equalsIgnoreCase(method) && "/api/action".equals(path)) {
                JSONObject req = new JSONObject(body);
                String op = req.optString("op", "");
                String id = req.optString("id", "");
                if ("delete".equals(op)) {
                    store.delete(id);
                    if (callbacks != null) callbacks.onStationsUpdated();
                } else if ("fav".equals(op)) {
                    store.toggleFavorite(id);
                    if (callbacks != null) callbacks.onStationsUpdated();
                } else if ("up".equals(op)) {
                    store.move(id, -1);
                    if (callbacks != null) callbacks.onStationsUpdated();
                } else if ("down".equals(op)) {
                    store.move(id, +1);
                    if (callbacks != null) callbacks.onStationsUpdated();
                } else if ("play".equals(op)) {
                    RadioStore.Station st = store.findById(id);
                    if (st != null && callbacks != null) callbacks.onPlayRequested(st);
                }
                sendResponse(out, 200, "application/json; charset=utf-8", stationsJson());
                return;
            }
            sendResponse(out, 404, "text/plain; charset=utf-8", "Not found");
        } catch (Exception ignored) {
        }
    }

    private boolean queryHasValidToken(String query) {
        if (query == null || query.isEmpty()) return false;
        for (String kv : query.split("&")) {
            int eq = kv.indexOf('=');
            if (eq > 0 && "t".equals(kv.substring(0, eq))) {
                return token.equals(kv.substring(eq + 1));
            }
        }
        return false;
    }

    private String stationsArrayJson() {
        List<RadioStore.Station> list = store.loadOrdered();
        JSONArray arr = new JSONArray();
        for (RadioStore.Station s : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", s.id);
                o.put("name", s.name);
                o.put("url", s.url);
                o.put("favorite", s.favorite);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        return arr.toString();
    }

    private String stationsJson() {
        try {
            JSONObject root = new JSONObject();
            root.put("stations", new JSONArray(stationsArrayJson()));
            root.put("csv", RadioStore.exportCsv(store.loadOrdered()));
            return root.toString();
        } catch (Exception e) {
            return "{\"stations\":[],\"csv\":\"\"}";
        }
    }

    private String buildHtmlPage() {
        String title = escapeHtml(appCtx.getString(R.string.app_name));
        return "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>Matcher " + title + "</title>"
                + "<style>"
                + ":root{color-scheme:dark;--bg:#0b1020;--card:rgba(255,255,255,.06);--b:rgba(255,255,255,.12);--acc:#f43f5e;--sky:#38bdf8;--txt:#f8fafc;--mut:#94a3b8;}"
                + "*{box-sizing:border-box;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;}"
                + "body{margin:0;background:radial-gradient(circle at top,#28122b 0%,#0b1020 58%);color:var(--txt);min-height:100vh;padding:18px;}"
                + ".wrap{max-width:680px;margin:0 auto;}"
                + "h1{margin:0 0 4px;font-size:24px;display:flex;align-items:center;gap:10px;}"
                + ".sub{margin:0 0 18px;color:var(--mut);font-size:13px;}"
                + ".card{background:var(--card);border:1px solid var(--b);border-radius:18px;padding:16px;margin-bottom:14px;backdrop-filter:blur(16px);}"
                + "h2{margin:0 0 12px;font-size:15px;text-transform:uppercase;letter-spacing:.06em;color:#cbd5e1;}"
                + "label{display:block;font-size:12px;color:var(--mut);margin:8px 0 4px;}"
                + "input,textarea{width:100%;padding:11px 12px;border-radius:12px;border:1px solid var(--b);background:rgba(0,0,0,.32);color:var(--txt);font-size:15px;outline:none;}"
                + "input:focus,textarea:focus{border-color:var(--sky);}"
                + "textarea{min-height:110px;font-family:ui-monospace,monospace;font-size:12.5px;resize:vertical;}"
                + ".row{display:flex;gap:8px;flex-wrap:wrap;margin-top:12px;align-items:center;}"
                + "button{border:0;border-radius:12px;padding:10px 15px;font-size:14px;font-weight:600;cursor:pointer;background:rgba(255,255,255,.12);color:var(--txt);}"
                + "button.primary{background:linear-gradient(135deg,#f43f5e,#e11d48);color:#fff;}"
                + "button.sky{background:linear-gradient(135deg,#38bdf8,#0284c7);color:#fff;}"
                + "button.sm{padding:6px 10px;font-size:12.5px;border-radius:9px;}"
                + "button.del{background:rgba(239,68,68,.22);color:#fca5a5;}"
                + ".st{display:flex;align-items:center;gap:10px;padding:10px 12px;border-radius:12px;background:rgba(255,255,255,.04);border:1px solid rgba(255,255,255,.07);margin-bottom:8px;}"
                + ".st-info{flex:1;min-width:0;}"
                + ".st-name{font-weight:600;font-size:15px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;}"
                + ".st-url{font-size:12px;color:var(--mut);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;}"
                + ".msg{padding:10px 12px;border-radius:12px;margin-bottom:12px;font-size:13.5px;display:none;background:rgba(56,189,248,.18);border:1px solid rgba(56,189,248,.35);}"
                + ".msg.err{background:rgba(239,68,68,.2);border-color:rgba(239,68,68,.4);}"
                + ".chk{display:flex;align-items:center;gap:6px;font-size:13px;color:var(--mut);}"
                + ".chk input{width:auto;margin:0;}"
                + "</style></head><body><div class=\"wrap\">"
                + "<h1>Matcher " + title + "</h1>"
                + "<p class=\"sub\">Add custom MP3, AAC, HLS, or Icecast streams, or import/export CSV, M3U, PLS, and ASX playlists.</p>"
                + "<div id=\"msg\" class=\"msg\"></div>"
                + "<div class=\"card\"><h2>Add Station</h2>"
                + "<label>Station name</label><input id=\"stName\" placeholder=\"e.g. Radio Wave\" maxlength=\"80\">"
                + "<label>Stream URL (http:// or https://)</label><input id=\"stUrl\" type=\"url\" placeholder=\"https://stream.example.com/live.mp3\">"
                + "<div class=\"row\"><button class=\"primary\" onclick=\"addStation()\">+ Save Station</button></div></div>"
                + "<div class=\"card\"><h2>Import / Export (CSV, M3U, PLS, ASX)</h2>"
                + "<label>Paste lines (1;Name;URL · Name;URL · #EXTINF M3U · PLS · or raw URLs)</label>"
                + "<textarea id=\"impText\" placeholder=\"1;Evropa 2;https://ice.actve.net/fm-evropa2-128\"></textarea>"
                + "<div class=\"row\">"
                + "<input type=\"file\" id=\"impFile\" accept=\".csv,.m3u,.m3u8,.pls,.asx,.txt\" style=\"width:auto;padding:7px;font-size:12.5px\">"
                + "<label class=\"chk\"><input type=\"checkbox\" id=\"impReplace\"> Replace existing list</label>"
                + "</div><div class=\"row\">"
                + "<button class=\"sky\" onclick=\"doImport()\">Import Playlist</button>"
                + "<button onclick=\"copyCsv()\">Copy CSV</button>"
                + "<button onclick=\"downloadCsv()\">Download CSV</button>"
                + "</div></div>"
                + "<div class=\"card\"><h2>Saved Stations (<span id=\"stCount\">0</span>)</h2><div id=\"stList\"></div></div>"
                + "</div><script>"
                + "const T='" + token + "';let lastCsv='';"
                + "function toast(t,err){const m=document.getElementById('msg');m.textContent=t;m.className='msg'+(err?' err':'');m.style.display='block';setTimeout(()=>m.style.display='none',4000);}"
                + "async function api(p,body){const opt=body?{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}:{};const r=await fetch(p+'?t='+T,opt);const j=await r.json();if(!r.ok)throw new Error(j.error||'Error');return j;}"
                + "function render(d){lastCsv=d.csv||'';const arr=d.stations||[];document.getElementById('stCount').textContent=arr.length;"
                + "const el=document.getElementById('stList');if(!arr.length){el.innerHTML='<div class=\"sub\">No stations saved yet.</div>';return;}"
                + "el.innerHTML='';arr.forEach(s=>{const row=document.createElement('div');row.className='st';"
                + "const info=document.createElement('div');info.className='st-info';"
                + "const nm=document.createElement('div');nm.className='st-name';nm.textContent=(s.favorite?'\\u2605 ':'')+s.name;"
                + "const ur=document.createElement('div');ur.className='st-url';ur.textContent=s.url;"
                + "info.appendChild(nm);info.appendChild(ur);row.appendChild(info);"
                + "const mk=(txt,cls,op)=>{const b=document.createElement('button');b.className='sm '+cls;b.textContent=txt;b.onclick=()=>act(op,s.id);return b;};"
                + "row.appendChild(mk('\\u25B6','primary','play'));row.appendChild(mk(s.favorite?'\\u2605':'\\u2606','','fav'));"
                + "row.appendChild(mk('\\u2191','','up'));row.appendChild(mk('\\u2193','','down'));row.appendChild(mk('\\u2715','del','delete'));"
                + "el.appendChild(row);});}"
                + "async function load(){try{render(await api('/api/stations'));}catch(e){toast(e.message,true);}}"
                + "async function addStation(){const n=document.getElementById('stName').value.trim(),u=document.getElementById('stUrl').value.trim();"
                + "if(!u){toast('Enter a stream URL',true);return;}try{render(await api('/api/add',{name:n,url:u}));document.getElementById('stName').value='';document.getElementById('stUrl').value='';toast('Station saved to TV');}catch(e){toast(e.message,true);}}"
                + "async function doImport(){const tx=document.getElementById('impText').value,rep=document.getElementById('impReplace').checked;"
                + "try{const d=await api('/api/import',{text:tx,replace:rep});render({stations:d.stations,csv:lastCsv});await load();document.getElementById('impText').value='';toast('Imported '+d.imported+' stations');}catch(e){toast(e.message,true);}}"
                + "async function act(op,id){try{render(await api('/api/action',{op,id}));if(op==='play')toast('Playing on TV');}catch(e){toast(e.message,true);}}"
                + "async function copyCsv(){try{await navigator.clipboard.writeText(lastCsv);toast('CSV copied');}catch(e){toast('Nothing to copy',true);}}"
                + "function downloadCsv(){const b=new Blob([lastCsv],{type:'text/csv;charset=utf-8'});const a=document.createElement('a');a.href=URL.createObjectURL(b);a.download='radio_stations.csv';a.click();}"
                + "document.getElementById('impFile').addEventListener('change',e=>{const f=e.target.files[0];if(!f)return;const r=new FileReader();r.onload=ev=>document.getElementById('impText').value=ev.target.result;r.readAsText(f);});"
                + "load();</script></body></html>";
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static void sendResponse(OutputStream out, int code, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String reason = code == 200 ? "OK" : code == 400 ? "Bad Request" : code == 403 ? "Forbidden"
                : code == 413 ? "Payload Too Large" : "Not Found";
        String headers = "HTTP/1.1 " + code + " " + reason + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.US_ASCII));
        out.write(bytes);
        out.flush();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream(128);
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            if (b != '\r') buf.write(b);
            if (buf.size() > 8192) break;
        }
        if (b == -1 && buf.size() == 0) return null;
        return new String(buf.toByteArray(), StandardCharsets.US_ASCII);
    }

    private static byte[] readExact(InputStream in, int len) throws IOException {
        byte[] dst = new byte[len];
        int off = 0;
        while (off < len) {
            int n = in.read(dst, off, len - off);
            if (n <= 0) break;
            off += n;
        }
        if (off == len) return dst;
        byte[] trimmed = new byte[off];
        System.arraycopy(dst, 0, trimmed, 0, off);
        return trimmed;
    }

    static InetAddress findLanAddress(Context ctx) {
        if (ctx != null) {
            try {
                ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
                if (cm != null) {
                    for (Network net : cm.getAllNetworks()) {
                        NetworkCapabilities caps = cm.getNetworkCapabilities(net);
                        if (caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
                        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                                && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue;
                        LinkProperties lp = cm.getLinkProperties(net);
                        if (lp == null) continue;
                        for (LinkAddress la : lp.getLinkAddresses()) {
                            InetAddress a = la.getAddress();
                            if (a instanceof Inet4Address && !a.isLoopbackAddress() && a.isSiteLocalAddress()) {
                                return a;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            InetAddress fallback = null;
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface nif = ifaces.nextElement();
                if (!nif.isUp() || nif.isLoopback() || nif.isVirtual()) continue;
                String name = nif.getName() != null ? nif.getName().toLowerCase(Locale.ROOT) : "";
                if (name.startsWith("tun") || name.startsWith("tap") || name.startsWith("wg")
                        || name.startsWith("ppp") || name.contains("vpn")) continue;
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        if (addr.isSiteLocalAddress()) return addr;
                        if (fallback == null) fallback = addr;
                    }
                }
            }
            return fallback;
        } catch (Exception ignored) {
            return null;
        }
    }

    static String findLanIpv4() {
        InetAddress addr = findLanAddress(null);
        return addr != null ? addr.getHostAddress() : null;
    }
}
