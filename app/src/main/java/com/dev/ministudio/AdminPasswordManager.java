package com.dev.ministudio;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import org.json.JSONObject;

public class AdminPasswordManager {

    private static final String PREFS_NAME = "aegis_admin_security";
    private static final String KEY_PIN_HASH = "admin_quick_pin_hash";

    private final Activity activity;
    private final WebView webView;
    private View panelView;

    public AdminPasswordManager(Activity activity, WebView webView) {
        this.activity = activity;
        this.webView = webView;
    }

    public boolean isShowing() {
        return panelView != null && panelView.getParent() != null && panelView.getVisibility() == View.VISIBLE;
    }

    public void closePanel() {
        if (panelView != null) {
            ViewGroup parent = (ViewGroup) panelView.getParent();
            if (parent != null) {
                parent.removeView(panelView);
            }
            panelView = null;
        }
    }

    public void showFullScreenPanel() {
        closePanel();
        ViewGroup rootParent = activity.findViewById(android.R.id.content);
        if (rootParent == null) return;

        View view = LayoutInflater.from(activity).inflate(R.layout.panel_admin_password_fullscreen, rootParent, false);
        panelView = view;
        rootParent.addView(view);

        Button btnBack = view.findViewById(R.id.btnClosePasswordPanel);
        EditText edtNewPassword = view.findViewById(R.id.edtNewAdminPassword);
        Button btnUpdateAuthPw = view.findViewById(R.id.btnUpdateAdminPassword);
        EditText edtLocalPin = view.findViewById(R.id.edtLocalAdminPin);
        Button btnSavePin = view.findViewById(R.id.btnSaveLocalPin);

        if (btnBack != null) btnBack.setOnClickListener(v -> closePanel());

        if (btnUpdateAuthPw != null) {
            btnUpdateAuthPw.setOnClickListener(v -> {
                String pw = edtNewPassword != null ? edtNewPassword.getText().toString().trim() : "";
                if (pw.length() < 6) {
                    Toast.makeText(activity, "รหัสผ่านต้องมีอย่างน้อย 6 ตัวอักษร", Toast.LENGTH_SHORT).show();
                    return;
                }
                updateSupabasePassword(pw, edtNewPassword);
            });
        }

        if (btnSavePin != null) {
            btnSavePin.setOnClickListener(v -> {
                String pin = edtLocalPin != null ? edtLocalPin.getText().toString().trim() : "";
                if (pin.length() < 4) {
                    Toast.makeText(activity, "กรุณาระบุอย่างน้อย 4 ตัวอักษร", Toast.LENGTH_SHORT).show();
                    return;
                }
                SharedPreferences prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                prefs.edit().putString(KEY_PIN_HASH, Integer.toHexString(pin.hashCode())).apply();
                if (edtLocalPin != null) edtLocalPin.setText("");
                Toast.makeText(activity, "บันทึกรหัสผ่านในเครื่องเรียบร้อยแล้ว", Toast.LENGTH_SHORT).show();
            });
        }
    }

    private void updateSupabasePassword(String newPassword, EditText input) {
        try {
            JSONObject body = new JSONObject();
            body.put("password", newPassword);

            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/auth/v1/user",
                    "PUT",
                    body,
                    null,
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                        if (err != null) {
                            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + err.getMessage(), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (status >= 200 && status < 300) {
                            if (input != null) input.setText("");
                            Toast.makeText(activity, "เปลี่ยนรหัสผ่าน Supabase Auth สำเร็จแล้ว", Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(activity, "เปลี่ยนรหัสผ่านไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp), Toast.LENGTH_LONG).show();
                        }
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }
}
