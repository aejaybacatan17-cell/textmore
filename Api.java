package ph.edu.ngmnhs.textmore;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Talks to textmore-api.php on the school website. Also passes the free host's "browser check". */
final class Api {
    private static final String UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36";
    private static String cookie = "";
    private static int lastCode = 0;

    private Api() {}

    static String baseUrl(String s) {
        s = s == null ? "" : s.trim();
        if (s.isEmpty()) return "";
        if (!s.startsWith("http")) s = "https://" + s;
        int q = s.indexOf("textmore-api.php");
        if (q > 0) s = s.substring(0, q);
        if (!s.endsWith("/")) s += "/";
        return s;
    }

    private static String request(String method, String url, String key, String body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", "application/json,text/html;q=0.8,*/*;q=0.5");
            c.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            if (!cookie.isEmpty()) c.setRequestProperty("Cookie", "__test=" + cookie);
            if (key != null) c.setRequestProperty("X-API-Key", key);
            if (body != null) {
                byte[] data = body.getBytes("UTF-8");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                c.setFixedLengthStreamingMode(data.length);
                OutputStream os = c.getOutputStream();
                os.write(data);
                os.close();
            }
            lastCode = c.getResponseCode();
            InputStream is = lastCode >= 400 ? c.getErrorStream() : c.getInputStream();
            if (is == null) return "";
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0 && bo.size() < 2000000) bo.write(buf, 0, n);
            is.close();
            return bo.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    /** The host's check page hides a tiny AES puzzle; solving it gives the cookie. */
    private static String solve(String html) {
        try {
            Matcher m = Pattern.compile("toNumbers\\(\"([0-9a-fA-F]+)\"\\)").matcher(html);
            List<byte[]> v = new ArrayList<byte[]>();
            while (m.find()) v.add(hex(m.group(1)));
            if (v.size() < 3 || v.get(0).length != 16 || v.get(1).length != 16 || v.get(2).length % 16 != 0) return "";
            Cipher ci = Cipher.getInstance("AES/CBC/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, new SecretKeySpec(v.get(0), "AES"), new IvParameterSpec(v.get(1)));
            byte[] out = ci.doFinal(v.get(2));
            StringBuilder sb = new StringBuilder();
            for (byte b : out) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static byte[] hex(String s) {
        byte[] r = new byte[s.length() / 2];
        for (int i = 0; i < r.length; i++) r[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return r;
    }

    /** POST one JSON action to textmore-api.php and return the JSON answer. */
    static JSONObject call(String base, String key, JSONObject req) throws Exception {
        String url = baseUrl(base) + "textmore-api.php";
        if (url.equals("textmore-api.php")) throw new IOException("Type the website address first.");
        String last = "";
        for (int i = 0; i < 3; i++) {
            String t = request("POST", url, key, req.toString());
            String s = t.trim();
            if (s.startsWith("{")) return new JSONObject(s);
            last = s;
            String c = s.contains("toNumbers(") ? solve(s) : "";
            if (c.isEmpty() && i == 0) {                 // open the page like a browser would, then try again
                String g = request("GET", url, null, null);
                c = g.contains("toNumbers(") ? solve(g) : "";
            }
            if (c.isEmpty()) break;
            cookie = c;
        }
        String snip = last.replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim();
        if (snip.length() > 110) snip = snip.substring(0, 110);
        throw new IOException("The website sent a web page, not data (HTTP " + lastCode + "): " + snip);
    }
}
