package com.dev.ministudio;

import android.webkit.WebView;

import com.dev.ministudio.auth.AdminSessionManager;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public final class SupabaseAdminClient {

    public static final String SUPABASE_URL = "https://inoiddbxkmzkzrjlzdhi.supabase.co";
    public static final String SUPABASE_ANON_KEY = "sb_publishable_d1MfmyRlZWyoOKaWKgDUUg_uVup6STz";

    public interface AccessTokenCallback {
        void onResult(String bearerToken);
    }

    public interface HttpCallback {
        void onComplete(int statusCode, String responseBody, Exception error);
    }

    private SupabaseAdminClient() {
    }

    public static void resolveBearerToken(WebView webView, AccessTokenCallback callback) {
        if (webView != null && webView.getContext() != null) {
            AdminSessionManager session = new AdminSessionManager(webView.getContext());
            String savedToken = session.getAccessToken();
            if (savedToken != null && !savedToken.trim().isEmpty()) {
                callback.onResult(savedToken.trim());
                return;
            }
        }
        if (webView == null) {
            callback.onResult(SUPABASE_ANON_KEY);
            return;
        }
        String js = "(function() {" +
                "  try {" +
                "    for (var i = 0; i < localStorage.length; i++) {" +
                "      var k = localStorage.key(i);" +
                "      if (k && k.indexOf('sb-') === 0 && k.indexOf('-auth-token') !== -1) {" +
                "        var raw = localStorage.getItem(k);" +
                "        if (raw) {" +
                "          var obj = JSON.parse(raw);" +
                "          var tok = obj.access_token || (obj.currentSession && obj.currentSession.access_token) || (obj.session && obj.session.access_token);" +
                "          if (tok) return tok;" +
                "        }" +
                "      }" +
                "    }" +
                "  } catch (e) {}" +
                "  return '';" +
                "})();";

        webView.evaluateJavascript(js, value -> {
            String token = "";
            if (value != null && !value.equals("null")) {
                token = value.replaceAll("^\"", "").replaceAll("\"$", "").trim();
            }
            callback.onResult(!token.isEmpty() ? token : SUPABASE_ANON_KEY);
        });
    }

    public static void requestAsync(
            WebView webView,
            String endpoint,
            String method,
            JSONObject jsonBody,
            String preferHeader,
            HttpCallback callback
    ) {
        resolveBearerToken(webView, bearer -> new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(endpoint);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod(method);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);
                conn.setRequestProperty("apikey", SUPABASE_ANON_KEY);
                conn.setRequestProperty(
                        "Authorization",
                        "Bearer " + (bearer != null && !bearer.isEmpty() ? bearer : SUPABASE_ANON_KEY)
                );
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("Accept", "application/json");
                if (preferHeader != null && !preferHeader.isEmpty()) {
                    conn.setRequestProperty("Prefer", preferHeader);
                }

                if (jsonBody != null && ("POST".equals(method) || "PATCH".equals(method) || "PUT".equals(method))) {
                    conn.setDoOutput(true);
                    try (OutputStream os = conn.getOutputStream()) {
                        os.write(jsonBody.toString().getBytes(StandardCharsets.UTF_8));
                    }
                }

                int status = conn.getResponseCode();
                String resp = readStream(status >= 400 ? conn.getErrorStream() : conn.getInputStream());
                callback.onComplete(status, resp, null);
            } catch (Exception e) {
                callback.onComplete(-1, "", e);
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }).start());
    }

    public static String shortError(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "ไม่ทราบสาเหตุ";
        String clean = raw.replaceAll("\\s+", " ").trim();
        return clean.length() > 120 ? clean.substring(0, 120) + "..." : clean;
    }

    private static String readStream(InputStream stream) {
        if (stream == null) return "";
        try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
