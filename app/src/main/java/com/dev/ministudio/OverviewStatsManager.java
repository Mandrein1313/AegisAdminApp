package com.dev.ministudio;

import android.app.Activity;
import android.widget.TextView;

import org.json.JSONArray;

/**
 * โหลดสถิติหน้าหลัก — ใช้ id จาก activity_main.xml ชุดใหม่
 * (tvStatMembers / tvStatOrders / tvStatPending / tvStatChat)
 *
 * ถ้า MainActivity โหลดสถิติเองอยู่แล้ว ไฟล์นี้เป็นทางเลือกสำรอง
 * ไม่บังคับต้องเรียกใช้
 */
public class OverviewStatsManager {

    private final Activity activity;
    private final android.webkit.WebView webView;

    private TextView tvMembers;
    private TextView tvOrders;
    private TextView tvPending;
    private TextView tvChat;
    private TextView tvStatus;

    public OverviewStatsManager(Activity activity, android.webkit.WebView webView) {
        this.activity = activity;
        this.webView = webView;
        bindViews();
    }

    private void bindViews() {
        if (activity == null) return;
        // id ชุดใหม่จาก activity_main.xml
        tvMembers = activity.findViewById(R.id.tvStatMembers);
        tvOrders = activity.findViewById(R.id.tvStatOrders);
        tvPending = activity.findViewById(R.id.tvStatPending);
        tvChat = activity.findViewById(R.id.tvStatChat);
        tvStatus = activity.findViewById(R.id.tvHomeStatus);
    }

    public void refresh() {
        bindViews();
        if (tvStatus != null) tvStatus.setText("กำลังโหลด...");

        getCount("/rest/v1/profiles?select=id&limit=1000", count -> {
            if (tvMembers != null) {
                tvMembers.setText(count >= 0 ? count + " บัญชี" : "—");
            }
        });

        getCount("/rest/v1/financial_transactions?select=id&limit=1000", count -> {
            if (tvOrders != null) {
                tvOrders.setText(count >= 0 ? count + " รายการ" : "—");
            }
        });

        getCount("/rest/v1/topup_requests?status=eq.pending&select=id&limit=100", count -> {
            if (tvPending != null) {
                tvPending.setText(count >= 0 ? String.valueOf(count) : "—");
            }
        });

        getCount("/rest/v1/support_threads?admin_unread=gt.0&select=id&limit=100", count -> {
            if (tvChat != null) {
                tvChat.setText(count >= 0 ? String.valueOf(count) : "—");
            }
            if (tvStatus != null) {
                tvStatus.setText("อัปเดตล่าสุดเมื่อสักครู่");
            }
        });
    }

    private interface CountCallback {
        void onCount(int count);
    }

    private void getCount(String path, CountCallback cb) {
        String url = SupabaseAdminClient.SUPABASE_URL + path;
        SupabaseAdminClient.requestAsync(activity, webView, url, "GET", null, null, (status, resp, err) ->
                activity.runOnUiThread(() -> {
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                    if (err != null || status < 200 || status >= 300 || resp == null) {
                        cb.onCount(-1);
                        return;
                    }
                    try {
                        cb.onCount(new JSONArray(resp).length());
                    } catch (Exception e) {
                        cb.onCount(-1);
                    }
                })
        );
    }
}
