package dev.tawwar.helper;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/**
 * Drives a Chromium browser on the tablet through its DevTools socket (the same channel
 * "chrome://inspect" uses). Only shell/root may open that socket, which is why this lives
 * in the helper. Pages are read and clicked by their real text, not by screenshots.
 */
final class Web {
    static String sockName = null;   // e.g. "chrome_devtools_remote" or "com.chrome.beta_devtools_remote"
    private static int msgId = 1;

    /** Picks the DevTools socket: an explicit one, else Chrome Beta's, else any Chrome one. */
    static String socket(JSONObject q) throws Exception {
        if (q.has("sock")) return q.getString("sock");
        if (sockName != null) return sockName;
        String unix = Engine.sh("grep -a devtools_remote /proc/net/unix", 5000);
        String best = null;
        for (String line : unix.split("\n")) {
            int at = line.indexOf('@');
            if (at < 0) continue;
            String name = line.substring(at + 1).trim();
            if (name.contains("beta")) { best = name; break; }
            if (best == null && name.startsWith("chrome")) best = name;
        }
        if (best == null) throw new IllegalStateException("no browser DevTools socket found; open the browser first");
        return best;
    }

    static LocalSocket open(String name) throws Exception {
        LocalSocket s = new LocalSocket();
        s.connect(new LocalSocketAddress(name));
        s.setSoTimeout(30000);
        return s;
    }

    /** Plain HTTP request on the DevTools socket. */
    static String http(String sock, String method, String path) throws Exception {
        LocalSocket s = open(sock);
        try {
            OutputStream os = s.getOutputStream();
            os.write((method + " " + path + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            os.flush();
            InputStream in = s.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) {
                bo.write(b, 0, n);
                String sofar = bo.toString("UTF-8");
                int hdr = sofar.indexOf("\r\n\r\n");
                if (hdr > 0) {
                    String head = sofar.substring(0, hdr).toLowerCase();
                    int cl = head.indexOf("content-length:");
                    if (cl >= 0) {
                        int len = Integer.parseInt(head.substring(cl + 15).split("\r\n")[0].trim());
                        byte[] all = bo.toByteArray();
                        int bodyStart = sofar.substring(0, hdr + 4).getBytes(StandardCharsets.UTF_8).length;
                        if (all.length - bodyStart >= len) break;
                    }
                }
            }
            String all = bo.toString("UTF-8");
            int hdr = all.indexOf("\r\n\r\n");
            return hdr >= 0 ? all.substring(hdr + 4) : all;
        } finally {
            s.close();
        }
    }

    static JSONArray pages(String sock) throws Exception {
        JSONArray all = new JSONArray(http(sock, "GET", "/json/list"));
        JSONArray out = new JSONArray();
        for (int i = 0; i < all.length(); i++) {
            JSONObject t = all.getJSONObject(i);
            if ("page".equals(t.optString("type"))) out.put(t);
        }
        return out;
    }

    /** The tab to act on: "tab" = an id or a piece of its url/title; otherwise the first page listed. */
    static JSONObject pickTab(String sock, JSONObject q) throws Exception {
        JSONArray ps = pages(sock);
        if (ps.length() == 0) throw new IllegalStateException("no open tabs");
        String want = q.optString("tab", "");
        if (want.isEmpty()) return ps.getJSONObject(0);
        for (int i = 0; i < ps.length(); i++) {
            JSONObject t = ps.getJSONObject(i);
            if (t.optString("id").equals(want) || t.optString("url").contains(want) || t.optString("title").contains(want)) return t;
        }
        throw new IllegalStateException("no tab matches " + want);
    }

    // ---------------------------------------------------------------- WebSocket session

    static final class Session implements AutoCloseable {
        final LocalSocket s;
        final InputStream in;
        final OutputStream os;
        final SecureRandom rnd = new SecureRandom();

        Session(String sock, String wsPath) throws Exception {
            s = open(sock);
            s.setSoTimeout(60000);
            in = s.getInputStream();
            os = s.getOutputStream();
            byte[] key = new byte[16];
            rnd.nextBytes(key);
            String k = Base64.encodeToString(key, Base64.NO_WRAP);
            os.write(("GET " + wsPath + " HTTP/1.1\r\nHost: localhost\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Key: " + k + "\r\nSec-WebSocket-Version: 13\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            os.flush();
            // read the handshake reply up to the blank line
            StringBuilder sb = new StringBuilder();
            int c, state = 0;
            while ((c = in.read()) >= 0) {
                sb.append((char) c);
                if ((state == 0 || state == 2) && c == '\r') state++;
                else if ((state == 1 || state == 3) && c == '\n') { state++; if (state == 4) break; }
                else state = 0;
            }
            if (!sb.toString().contains(" 101")) throw new IllegalStateException("DevTools refused: " + sb);
        }

        void send(String text) throws Exception {
            byte[] p = text.getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream f = new ByteArrayOutputStream();
            f.write(0x81);
            if (p.length < 126) f.write(0x80 | p.length);
            else if (p.length < 65536) { f.write(0x80 | 126); f.write(p.length >> 8); f.write(p.length & 0xff); }
            else { f.write(0x80 | 127); for (int i = 7; i >= 0; i--) f.write((int) ((long) p.length >> (8 * i)) & 0xff); }
            byte[] mask = new byte[4];
            rnd.nextBytes(mask);
            f.write(mask);
            for (int i = 0; i < p.length; i++) f.write(p[i] ^ mask[i & 3]);
            os.write(f.toByteArray());
            os.flush();
        }

        private int rd() throws Exception {
            int c = in.read();
            if (c < 0) throw new IllegalStateException("DevTools closed the connection");
            return c;
        }

        String receive() throws Exception {
            ByteArrayOutputStream msg = new ByteArrayOutputStream();
            while (true) {
                int b0 = rd(), b1 = rd();
                int op = b0 & 0x0f;
                long len = b1 & 0x7f;
                if (len == 126) len = (rd() << 8) | rd();
                else if (len == 127) { len = 0; for (int i = 0; i < 8; i++) len = (len << 8) | rd(); }
                byte[] mask = null;
                if ((b1 & 0x80) != 0) { mask = new byte[4]; for (int i = 0; i < 4; i++) mask[i] = (byte) rd(); }
                byte[] data = new byte[(int) len];
                int off = 0;
                while (off < len) {
                    int n = in.read(data, off, (int) len - off);
                    if (n < 0) throw new IllegalStateException("DevTools closed mid-frame");
                    off += n;
                }
                if (mask != null) for (int i = 0; i < data.length; i++) data[i] ^= mask[i & 3];
                if (op == 9) { // ping -> pong
                    continue;
                }
                if (op == 8) throw new IllegalStateException("DevTools closed");
                msg.write(data);
                if ((b0 & 0x80) != 0 && (op == 1 || op == 0)) return msg.toString("UTF-8");
            }
        }

        JSONObject call(String method, JSONObject params) throws Exception {
            int id = msgId++;
            send(new JSONObject().put("id", id).put("method", method).put("params", params == null ? new JSONObject() : params).toString());
            long until = System.currentTimeMillis() + 60000;
            while (System.currentTimeMillis() < until) {
                JSONObject m = new JSONObject(receive());
                if (m.optInt("id", -1) == id) {
                    if (m.has("error")) throw new IllegalStateException(method + ": " + m.getJSONObject("error").optString("message"));
                    return m.optJSONObject("result");
                }
            }
            throw new IllegalStateException(method + ": no reply");
        }

        Object eval(String js) throws Exception {
            JSONObject r = call("Runtime.evaluate", new JSONObject().put("expression", js)
                    .put("returnByValue", true).put("awaitPromise", true).put("userGesture", true));
            if (r.has("exceptionDetails")) {
                JSONObject ex = r.getJSONObject("exceptionDetails");
                JSONObject e2 = ex.optJSONObject("exception");
                throw new IllegalStateException("page error: " + (e2 != null ? e2.optString("description") : ex.optString("text")));
            }
            JSONObject res = r.optJSONObject("result");
            return res == null ? null : res.opt("value");
        }

        void mouseClick(double x, double y) throws Exception {
            for (String t : new String[]{"mouseMoved", "mousePressed", "mouseReleased"}) {
                JSONObject p = new JSONObject().put("type", t).put("x", x).put("y", y).put("button", "left").put("clickCount", 1);
                if (t.equals("mouseMoved")) p.put("button", "none");
                call("Input.dispatchMouseEvent", p);
            }
        }

        void key(String key, int modifiers) throws Exception {
            String code = key.length() == 1 ? "Key" + key.toUpperCase() : key;
            int vk = keyCode(key);
            JSONObject down = new JSONObject().put("type", "keyDown").put("key", key).put("code", code)
                    .put("windowsVirtualKeyCode", vk).put("modifiers", modifiers);
            if (key.equals("Enter")) down.put("text", "\r");
            call("Input.dispatchKeyEvent", down);
            call("Input.dispatchKeyEvent", new JSONObject().put("type", "keyUp").put("key", key).put("code", code)
                    .put("windowsVirtualKeyCode", vk).put("modifiers", modifiers));
        }

        @Override public void close() { try { s.close(); } catch (Exception ignored) {} }
    }

    static int keyCode(String k) {
        switch (k) {
            case "Enter": return 13;
            case "Tab": return 9;
            case "Escape": return 27;
            case "Backspace": return 8;
            case "Delete": return 46;
            case "ArrowDown": return 40;
            case "ArrowUp": return 38;
            case "ArrowLeft": return 37;
            case "ArrowRight": return 39;
            default: return k.length() == 1 ? Character.toUpperCase(k.charAt(0)) : 0;
        }
    }

    static Session session(JSONObject q) throws Exception {
        String sock = socket(q);
        JSONObject tab = pickTab(sock, q);
        String ws = tab.optString("webSocketDebuggerUrl");
        if (ws.isEmpty()) ws = "/devtools/page/" + tab.getString("id");
        int p = ws.indexOf("/devtools/");
        return new Session(sock, ws.substring(p));
    }

    // ---------------------------------------------------------------- page helpers (run inside the page)

    /** Lists visible interactive elements, numbering them with data-tw so they can be clicked by number. */
    static final String LIST_JS = "(()=>{const sel='a,button,input,textarea,select,[role=button],[role=link],[role=tab],[role=menuitem],[role=option],[role=checkbox],[role=switch],[role=combobox],[contenteditable=true],label,summary,[onclick],[tabindex]';"
            + "const out=[];let i=0;document.querySelectorAll('[data-tw]').forEach(e=>e.removeAttribute('data-tw'));"
            + "for(const e of document.querySelectorAll(sel)){const r=e.getBoundingClientRect();if(r.width<2||r.height<2)continue;"
            + "if(r.bottom<0||r.top>innerHeight*3)continue;const st=getComputedStyle(e);if(st.visibility==='hidden'||st.display==='none')continue;"
            + "e.setAttribute('data-tw',String(i));let t=(e.innerText||e.value||e.getAttribute('aria-label')||e.getAttribute('placeholder')||e.title||'').replace(/\\s+/g,' ').trim();"
            + "if(t.length>90)t=t.slice(0,87)+'...';const tag=e.tagName.toLowerCase()+(e.type?':'+e.type:'');"
            + "const extra=[];if(e.placeholder)extra.push('hint=\"'+e.placeholder+'\"');if(e.checked)extra.push('checked');if(e.disabled||e.getAttribute('aria-disabled')==='true')extra.push('disabled');"
            + "if(r.top>innerHeight)extra.push('below');"
            + "out.push(i+' '+tag+' \"'+t+'\" '+extra.join(' '));i++;if(i>=400)break;}"
            + "return location.href+'\\n'+document.title+'\\n'+out.join('\\n');})()";

    /** Finds an element by data-tw number, CSS selector, or visible text; returns its centre after scrolling to it. */
    static String findJs(JSONObject q) throws Exception {
        String byI = q.has("i") ? "document.querySelector('[data-tw=\"'+" + q.getInt("i") + "+'\"]')" : "null";
        String sel = JSONObject.quote(q.optString("selector", ""));
        String text = JSONObject.quote(q.optString("text", "").toLowerCase());
        return "(()=>{let e=" + byI + ";const sel=" + sel + ",t=" + text + ";"
                + "if(!e&&sel)e=document.querySelector(sel);"
                + "if(!e&&t){const c=[...document.querySelectorAll('a,button,input,textarea,select,[role],label,summary,[onclick],[tabindex],span,div,li,td,p,h1,h2,h3')];"
                + "const vis=x=>{const r=x.getBoundingClientRect();return r.width>1&&r.height>1};"
                + "const txt=x=>((x.innerText||x.value||'')+' '+(x.getAttribute('aria-label')||'')+' '+(x.getAttribute('placeholder')||'')).replace(/\\s+/g,' ').trim().toLowerCase();"
                + "e=c.find(x=>vis(x)&&txt(x)===t)||c.filter(x=>vis(x)&&txt(x).includes(t)).sort((a,b)=>txt(a).length-txt(b).length)[0]||null;}"
                + "if(!e)return null;e.scrollIntoView({block:'center',inline:'center'});const r=e.getBoundingClientRect();"
                + "return {x:r.left+r.width/2,y:r.top+r.height/2,tag:e.tagName,text:(e.innerText||e.value||e.getAttribute('aria-label')||'').slice(0,80)};})()";
    }

    static JSONObject exec(String cmd, JSONObject q, JSONObject r) throws Exception {
        String sock = socket(q);
        switch (cmd) {
            case "web.tabs": {
                JSONArray ps = pages(sock);
                JSONArray out = new JSONArray();
                for (int i = 0; i < ps.length(); i++) {
                    JSONObject t = ps.getJSONObject(i);
                    out.put(new JSONObject().put("id", t.optString("id")).put("title", t.optString("title")).put("url", t.optString("url")));
                }
                return r.put("sock", sock).put("tabs", out);
            }
            case "web.open": {
                String url = q.getString("url");
                String res = http(sock, "PUT", "/json/new?" + url);
                return r.put("tab", new JSONObject(res));
            }
            case "web.close": {
                JSONObject tab = pickTab(sock, q);
                http(sock, "GET", "/json/close/" + tab.getString("id"));
                return r;
            }
        }
        try (Session s = session(q)) {
            switch (cmd) {
                case "web.go":
                    s.call("Page.navigate", new JSONObject().put("url", q.getString("url")));
                    waitLoad(s, q.optLong("timeout", 20000));
                    return r.put("url", s.eval("location.href"));
                case "web.eval":
                    return r.put("value", s.eval(q.getString("js")));
                case "web.text": {
                    Object v = s.eval("(document.body?document.body.innerText:'')");
                    String t = v == null ? "" : v.toString();
                    int max = q.optInt("max", 60000);
                    return r.put("out", t.length() > max ? t.substring(0, max) : t).put("url", s.eval("location.href"));
                }
                case "web.elements":
                    return r.put("out", String.valueOf(s.eval(LIST_JS)));
                case "web.click": {
                    Object f = s.eval(findJs(q));
                    if (!(f instanceof JSONObject)) throw new IllegalStateException("not found on page: " + q);
                    JSONObject e = (JSONObject) f;
                    Thread.sleep(150);
                    Object again = s.eval(findJs(q)); // position after scrolling
                    if (again instanceof JSONObject) e = (JSONObject) again;
                    s.mouseClick(e.getDouble("x"), e.getDouble("y"));
                    return r.put("clicked", e.optString("text")).put("tag", e.optString("tag"));
                }
                case "web.type": {
                    JSONObject into = q.optJSONObject("into");
                    if (into != null) {
                        Object f = s.eval(findJs(into));
                        if (!(f instanceof JSONObject)) throw new IllegalStateException("field not found: " + into);
                        JSONObject e = (JSONObject) f;
                        s.mouseClick(e.getDouble("x"), e.getDouble("y"));
                        Thread.sleep(150);
                    }
                    if (q.optBoolean("replace", true)) {
                        s.key("a", 2); // Ctrl+A inside the focused field
                        s.key("Delete", 0);
                    }
                    s.call("Input.insertText", new JSONObject().put("text", q.optString("text")));
                    if (q.optBoolean("enter")) s.key("Enter", 0);
                    return r;
                }
                case "web.key":
                    s.key(q.getString("key"), q.optInt("modifiers", 0));
                    return r;
                case "web.wait": {
                    long until = System.currentTimeMillis() + q.optLong("timeout", 15000);
                    String t = q.optString("text").toLowerCase();
                    boolean gone = q.optBoolean("gone");
                    while (true) {
                        Object v = s.eval("(document.body?document.body.innerText:'').toLowerCase()");
                        boolean has = v != null && v.toString().contains(t);
                        if (has != gone) return r;
                        if (System.currentTimeMillis() > until) return r.put("ok", false).put("error", "timeout waiting for " + t);
                        Thread.sleep(400);
                    }
                }
                default:
                    return r.put("ok", false).put("error", "unknown web cmd " + cmd);
            }
        }
    }

    static void waitLoad(Session s, long timeout) throws Exception {
        long until = System.currentTimeMillis() + timeout;
        Thread.sleep(300);
        while (System.currentTimeMillis() < until) {
            Object st = s.eval("document.readyState");
            if ("complete".equals(st)) return;
            Thread.sleep(300);
        }
    }

    private Web() {}
}
