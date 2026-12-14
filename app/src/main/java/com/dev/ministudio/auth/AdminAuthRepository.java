package com.dev.ministudio.auth;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AdminAuthRepository {

    public interface AuthCallback {
        void onSuccess(String accessToken, String refreshToken, String userId, String email, String fullName);
        void onError(String message);
    }

    public interface SimpleCallback {
        void onSuccess(String message);
        void onError(String message);
    }

    private final String supabaseUrl;
    private final String supabaseAnonKey;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public AdminAuthRepository(String supabaseUrl, String supabaseAnonKey) {
        this.supabaseUrl = supabaseUrl.endsWith("/")
                ? supabaseUrl.substring(0, supabaseUrl.length() - 1)
                : supabaseUrl;
        this.supabaseAnonKey = supabaseAnonKey;
    }

    public void loginAdmin(String email, String password, AuthCallback callback) {
        executor.execute(() -> {
            try {
                URL authUrl = new URL(supabaseUrl + "/auth/v1/token?grant_type=password");
                HttpURLConnection authConn = (HttpURLConnection) authUrl.openConnection();
                authConn.setRequestMethod("POST");
                authConn.setRequestProperty("apikey", supabaseAnonKey);
                authConn.setRequestProperty("Content-Type", "application/json");
                authConn.setDoOutput(true);
                authConn.setConnectTimeout(15000);
                authConn.setReadTimeout(15000);

                JSONObject payload = new JSONObject();
                payload.put("email", email.trim().toLowerCase());
                payload.put("password", password);

                try (OutputStream os = authConn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int authCode = authConn.getResponseCode();
                String authBody = readResponse(authCode >= 200 && authCode < 300
                        ? authConn.getInputStream()
                        : authConn.getErrorStream());

                if (authCode < 200 || authCode >= 300) {
                    callback.onError("อีเมลหรือรหัสผ่านไม่ถูกต้อง");
                    return;
                }

                JSONObject authJson = new JSONObject(authBody);
                String accessToken = authJson.optString("access_token", "");
                String refreshToken = authJson.optString("refresh_token", "");
                JSONObject userObj = authJson.optJSONObject("user");
                String userId = userObj != null ? userObj.optString("id", "") : "";

                if (accessToken.isEmpty() || userId.isEmpty()) {
                    callback.onError("ไม่สามารถรับข้อมูลยืนยันตัวตนได้");
                    return;
                }

                URL profileUrl = new URL(supabaseUrl + "/rest/v1/profiles?id=eq." + userId + "&select=id,email,full_name,role,suspended");
                HttpURLConnection profileConn = (HttpURLConnection) profileUrl.openConnection();
                profileConn.setRequestMethod("GET");
                profileConn.setRequestProperty("apikey", supabaseAnonKey);
                profileConn.setRequestProperty("Authorization", "Bearer " + accessToken);
                profileConn.setRequestProperty("Accept", "application/json");
                profileConn.setConnectTimeout(15000);
                profileConn.setReadTimeout(15000);

                int profileCode = profileConn.getResponseCode();
                String profileBody = readResponse(profileCode >= 200 && profileCode < 300
                        ? profileConn.getInputStream()
                        : profileConn.getErrorStream());

                if (profileCode < 200 || profileCode >= 300) {
                    callback.onError("ไม่สามารถตรวจสอบสิทธิ์ผู้ดูแลระบบได้");
                    return;
                }

                JSONArray arr = new JSONArray(profileBody);
                if (arr.length() == 0) {
                    callback.onError("ไม่พบข้อมูลโปรไฟล์ในระบบ");
                    return;
                }

                JSONObject profile = arr.getJSONObject(0);
                String role = profile.optString("role", "customer");
                boolean suspended = profile.optBoolean("suspended", false);
                String fullName = profile.optString("full_name", "Admin");

                if (suspended) {
                    callback.onError("บัญชีนี้ถูกระงับการใช้งาน");
                    return;
                }

                if (!"admin".equalsIgnoreCase(role)) {
                    callback.onError("ปฏิเสธการเข้าถึง: บัญชีนี้ไม่มีสิทธิ์ผู้ดูแลระบบ (Admin)");
                    return;
                }

                callback.onSuccess(accessToken, refreshToken, userId, email.trim().toLowerCase(), fullName);

            } catch (Exception e) {
                callback.onError("เกิดข้อผิดพลาดในการเชื่อมต่อ: " + e.getMessage());
            }
        });
    }

    public void sendPasswordReset(String email, SimpleCallback callback) {
        executor.execute(() -> {
            try {
                URL recoverUrl = new URL(supabaseUrl + "/auth/v1/recover");
                HttpURLConnection conn = (HttpURLConnection) recoverUrl.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("apikey", supabaseAnonKey);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);

                JSONObject payload = new JSONObject();
                payload.put("email", email.trim().toLowerCase());

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }

                int code = conn.getResponseCode();
                if (code >= 200 && code < 300) {
                    callback.onSuccess("ส่งลิงก์รีเซ็ตรหัสผ่านไปยังอีเมล " + email.trim().toLowerCase() + " แล้ว");
                } else {
                    callback.onError("ไม่สามารถส่งลิงก์รีเซ็ตรหัสผ่านได้ (HTTP " + code + ")");
                }
            } catch (Exception e) {
                callback.onError("เกิดข้อผิดพลาดในการส่งลิงก์: " + e.getMessage());
            }
        });
    }

    private String readResponse(InputStream is) throws Exception {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }
}
