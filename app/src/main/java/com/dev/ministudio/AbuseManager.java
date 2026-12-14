package com.dev.ministudio;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * ดึงรายงานผู้กระทำผิด + แสดงไดอะล็อก + แบน IP / เครื่อง
 */
public class AbuseManager {

    private final Activity activity;
    private final WebView webView;
    private boolean dialogShowing = false;

    public AbuseManager(Activity activity, WebView webView) {
        this.activity = activity;
        this.webView = webView;
    }

    public void checkOpenReports() {
        String url = SupabaseAdminClient.SUPABASE_URL
                + "/rest/v1/abuse_reports?status=eq.open&select=*&order=created_at.desc&limit=5";
        SupabaseAdminClient.requestAsync(webView, url, "GET", null, null, (status, resp, err) ->
                activity.runOnUiThread(() -> {
                    if (err != null || status < 200 || status >= 300 || resp == null) return;
                    try {
                        JSONArray arr = new JSONArray(resp);
                        if (arr.length() == 0 || dialogShowing) return;
                        showReportDialog(arr.getJSONObject(0));
                    } catch (Exception ignored) {
                    }
                }));
    }

    public void showReportDialog(JSONObject report) {
        if (report == null || dialogShowing || activity.isFinishing()) return;
        dialogShowing = true;

        String reportId = report.optString("id", "");
        String email = report.optString("email", "-");
        String ip = report.optString("ip_address", "");
        String deviceId = report.optString("device_id", "");
        String type = report.optString("violation_type", "-");
        String details = report.optString("details", "");
        String created = report.optString("created_at", "");

        // Root card
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(18);
        card.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#0F172A"));
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), Color.parseColor("#1E293B"));
        card.setBackground(bg);

        // Header
        LinearLayout header = row();
        TextView icon = new TextView(activity);
        icon.setText("⚠");
        icon.setTextSize(22f);
        header.addView(icon);

        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lpT = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpT.leftMargin = dp(10);
        titles.setLayoutParams(lpT);

        TextView title = label("พบผู้กระทำผิดกฎ", "#F8FAFC", 16, true);
        TextView sub = label("ระบบตรวจจับ · SecureVPN Admin", "#64748B", 11, false);
        titles.addView(title);
        titles.addView(sub);
        header.addView(titles);
        card.addView(header);

        card.addView(spacer(12));
        card.addView(infoBox("ประเภท", type, "#FBBF24"));
        card.addView(spacer(8));
        card.addView(infoBox("อีเมล", email.isEmpty() ? "-" : email, "#E2E8F0"));
        if (ip != null && !ip.isEmpty()) {
            card.addView(spacer(8));
            card.addView(infoBox("IP Address", ip, "#38BDF8"));
        }
        if (deviceId != null && !deviceId.isEmpty()) {
            card.addView(spacer(8));
            String shortDev = deviceId.length() > 24 ? deviceId.substring(0, 24) + "…" : deviceId;
            card.addView(infoBox("Device ID", shortDev, "#A78BFA"));
        }
        if (details != null && !details.isEmpty()) {
            card.addView(spacer(8));
            card.addView(infoBox("รายละเอียด", details, "#94A3B8"));
        }
        if (created != null && !created.isEmpty()) {
            card.addView(spacer(6));
            card.addView(label("เวลา: " + created, "#475569", 11, false));
        }

        card.addView(spacer(16));

        // Buttons
        LinearLayout actions = row();
        Button btnClose = actionBtn("ปิด", "#1E293B", "#CBD5E1");
        Button btnBlockIp = actionBtn("ระงับ IP", "#9A3412", "#FED7AA");
        Button btnBlockAll = actionBtn("แบน IP+เครื่อง", "#7F1D1D", "#FECACA");

        LinearLayout.LayoutParams lpBtn = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpBtn.rightMargin = dp(6);
        btnClose.setLayoutParams(lpBtn);
        LinearLayout.LayoutParams lpBtn2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpBtn2.rightMargin = dp(6);
        btnBlockIp.setLayoutParams(lpBtn2);
        LinearLayout.LayoutParams lpBtn3 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        btnBlockAll.setLayoutParams(lpBtn3);

        actions.addView(btnClose);
        if (ip != null && !ip.isEmpty()) actions.addView(btnBlockIp);
        actions.addView(btnBlockAll);
        card.addView(actions);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setView(card)
                .setCancelable(true)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        btnClose.setOnClickListener(v -> {
            dismissReport(reportId);
            dialog.dismiss();
        });
        btnBlockIp.setOnClickListener(v -> {
            blockOffender(ip, null, "แบน IP จากรายงาน #" + reportId, reportId);
            dialog.dismiss();
        });
        btnBlockAll.setOnClickListener(v -> {
            blockOffender(ip, deviceId, "แบน IP+เครื่อง จากรายงาน #" + reportId, reportId);
            dialog.dismiss();
        });

        dialog.setOnDismissListener(d -> dialogShowing = false);
        dialog.show();
    }

    private void blockOffender(String ip, String deviceId, String reason, String reportId) {
        try {
            JSONObject body = new JSONObject();
            if (ip != null && !ip.trim().isEmpty()) body.put("p_ip", ip.trim());
            else body.put("p_ip", JSONObject.NULL);
            if (deviceId != null && !deviceId.trim().isEmpty()) body.put("p_device_id", deviceId.trim());
            else body.put("p_device_id", JSONObject.NULL);
            body.put("p_reason", reason);
            if (reportId != null && !reportId.isEmpty()) body.put("p_report_id", reportId);
            else body.put("p_report_id", JSONObject.NULL);

            SupabaseAdminClient.requestAsync(webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/rpc/admin_block_offender",
                    "POST", body, null,
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                        if (err != null) {
                            Toast.makeText(activity, "แบนไม่สำเร็จ: " + err.getMessage(), Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (status < 200 || status >= 300) {
                            Toast.makeText(activity, "HTTP " + status + ": " + SupabaseAdminClient.shortError(resp), Toast.LENGTH_LONG).show();
                            return;
                        }
                        try {
                            JSONObject r = new JSONObject(resp);
                            if (!r.optBoolean("ok", false)) {
                                Toast.makeText(activity, r.optString("message", "ไม่สำเร็จ"), Toast.LENGTH_LONG).show();
                                return;
                            }
                            String msg = "ระงับแล้ว";
                            if (r.optBoolean("ip_blocked")) msg += " · IP";
                            if (r.optBoolean("device_blocked")) msg += " · เครื่อง";
                            Toast.makeText(activity, msg, Toast.LENGTH_LONG).show();
                        } catch (Exception e) {
                            Toast.makeText(activity, "ดำเนินการแล้ว", Toast.LENGTH_SHORT).show();
                        }
                    }));
        } catch (Exception e) {
            Toast.makeText(activity, "ผิดพลาด: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void dismissReport(String reportId) {
        if (reportId == null || reportId.isEmpty()) return;
        // soft dismiss via PATCH status
        try {
            JSONObject body = new JSONObject();
            body.put("status", "dismissed");
            SupabaseAdminClient.requestAsync(webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/abuse_reports?id=eq." + reportId,
                    "PATCH", body, "return=minimal",
                    (s, r, e) -> { /* ignore */ });
        } catch (Exception ignored) {
        }
    }

    // ---- UI helpers ----

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(activity);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private View spacer(int hDp) {
        View v = new View(activity);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(hDp)));
        return v;
    }

    private TextView label(String text, String color, float size, boolean bold) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(Color.parseColor(color));
        tv.setTextSize(size);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private LinearLayout infoBox(String label, String value, String valueColor) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(10);
        box.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1E293B"));
        bg.setCornerRadius(dp(10));
        box.setBackground(bg);
        box.addView(label(label, "#64748B", 11, false));
        TextView v = label(value, valueColor, 13, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(2);
        v.setLayoutParams(lp);
        box.addView(v);
        return box;
    }

    private Button actionBtn(String text, String bgHex, String fgHex) {
        Button b = new Button(activity);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12f);
        b.setTextColor(Color.parseColor(fgHex));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(8), dp(10), dp(8), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(dp(10));
        b.setBackground(bg);
        return b;
    }

    private int dp(int v) {
        return Math.max(1, Math.round(v * activity.getResources().getDisplayMetrics().density));
    }
}
