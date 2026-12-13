package com.dev.ministudio;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class ConnectionLogsManager {

    private final Activity activity;
    private final WebView webView;
    private View panelView;

    public ConnectionLogsManager(Activity activity, WebView webView) {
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

        View view = LayoutInflater.from(activity).inflate(R.layout.panel_connection_logs_fullscreen, rootParent, false);
        panelView = view;
        rootParent.addView(view);

        Button btnBack = view.findViewById(R.id.btnCloseLogsPanel);
        Button btnRefresh = view.findViewById(R.id.btnRefreshLogs);
        LinearLayout listContainer = view.findViewById(R.id.logsListContainer);

        if (btnBack != null) btnBack.setOnClickListener(v -> closePanel());
        if (btnRefresh != null) btnRefresh.setOnClickListener(v -> loadLogs(listContainer));

        loadLogs(listContainer);
    }

    private void loadLogs(LinearLayout container) {
        if (container == null) return;
        container.removeAllViews();
        addText(container, "กำลังโหลด Connection Logs...", "#94A3B8", 13f);

        String endpoint = SupabaseAdminClient.SUPABASE_URL
                + "/rest/v1/connection_logs?select=*&limit=50";

        SupabaseAdminClient.requestAsync(webView, endpoint, "GET", null, null, (status, resp, err) ->
                activity.runOnUiThread(() -> {
                    container.removeAllViews();
                    if (err != null) {
                        addText(container, "เกิดข้อผิดพลาด: " + err.getMessage(), "#FCA5A5", 13f);
                        return;
                    }
                    if (status < 200 || status >= 300) {
                        addText(container, "โหลด Connection Logs ไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp), "#FCA5A5", 13f);
                        return;
                    }

                    try {
                        JSONArray arr = new JSONArray(resp);
                        List<JSONObject> logs = new ArrayList<>();
                        for (int i = 0; i < arr.length(); i++) {
                            logs.add(arr.getJSONObject(i));
                        }

                        if (logs.isEmpty()) {
                            addText(container, "ยังไม่มีบันทึกการเชื่อมต่อ", "#94A3B8", 13f);
                            return;
                        }

                        addSectionLabel(container, "รายการเชื่อมต่อล่าสุด (" + logs.size() + ")");

                        for (JSONObject row : logs) {
                            String user = firstNonEmpty(row, "user_email", "email", "user_id", "-");
                            String eventType = firstNonEmpty(row, "event_type", "action", "event", "status", "connection");
                            String serverInfo = firstNonEmpty(row, "server_name", "server", "node", "region", "ip_address", "");
                            String timeVal = firstNonEmpty(row, "created_at", "timestamp", "logged_at", "time", "");

                            boolean isError = eventType.toLowerCase().contains("fail")
                                    || eventType.toLowerCase().contains("error")
                                    || eventType.toLowerCase().contains("disconnect");

                            LinearLayout card = new LinearLayout(activity);
                            card.setOrientation(LinearLayout.VERTICAL);
                            int p = dp(12);
                            card.setPadding(p, p, p, p);
                            card.setBackground(createCardBg("#0F172A", isError ? "#7F1D1D" : "#1E293B", 10f));
                            LinearLayout.LayoutParams lpCard = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            lpCard.bottomMargin = dp(10);
                            card.setLayoutParams(lpCard);

                            LinearLayout topRow = new LinearLayout(activity);
                            topRow.setOrientation(LinearLayout.HORIZONTAL);
                            topRow.setGravity(Gravity.CENTER_VERTICAL);
                            topRow.setLayoutParams(new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

                            TextView tvTitle = new TextView(activity);
                            tvTitle.setText(user);
                            tvTitle.setTextSize(14f);
                            tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);
                            tvTitle.setTextColor(Color.WHITE);
                            LinearLayout.LayoutParams lpTitle = new LinearLayout.LayoutParams(
                                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                            tvTitle.setLayoutParams(lpTitle);
                            topRow.addView(tvTitle);

                            TextView tvBadge = new TextView(activity);
                            tvBadge.setText(eventType);
                            tvBadge.setTextSize(11f);
                            tvBadge.setTypeface(tvBadge.getTypeface(), Typeface.BOLD);
                            tvBadge.setTextColor(isError ? Color.parseColor("#F87171") : Color.parseColor("#34D399"));
                            topRow.addView(tvBadge);
                            card.addView(topRow);

                            if (!serverInfo.isEmpty()) {
                                TextView tvServer = new TextView(activity);
                                tvServer.setText("เซิร์ฟเวอร์ / IP: " + serverInfo);
                                tvServer.setTextSize(12f);
                                tvServer.setTextColor(Color.parseColor("#CBD5E1"));
                                LinearLayout.LayoutParams lpSrv = new LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                                lpSrv.topMargin = dp(4);
                                tvServer.setLayoutParams(lpSrv);
                                card.addView(tvServer);
                            }

                            if (!timeVal.isEmpty()) {
                                TextView tvTime = new TextView(activity);
                                tvTime.setText("เวลา: " + timeVal);
                                tvTime.setTextSize(11f);
                                tvTime.setTextColor(Color.parseColor("#64748B"));
                                LinearLayout.LayoutParams lpTime = new LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                                lpTime.topMargin = dp(3);
                                tvTime.setLayoutParams(lpTime);
                                card.addView(tvTime);
                            }

                            container.addView(card);
                        }
                    } catch (Exception e) {
                        addText(container, "อ่านข้อมูล Logs ไม่สำเร็จ: " + e.getMessage(), "#FCA5A5", 13f);
                    }
                })
        );
    }

    private void addSectionLabel(LinearLayout container, String title) {
        TextView tv = new TextView(activity);
        tv.setText(title);
        tv.setTextSize(12f);
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        tv.setTextColor(Color.parseColor("#CBD5E1"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        tv.setLayoutParams(lp);
        container.addView(tv);
    }

    private GradientDrawable createCardBg(String fillHex, String strokeHex, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(fillHex));
        gd.setStroke(dp(1), Color.parseColor(strokeHex));
        gd.setCornerRadius(dp((int) radiusDp));
        return gd;
    }

    private String firstNonEmpty(JSONObject obj, String... keys) {
        if (obj == null || keys == null) return "";
        for (int i = 0; i < keys.length; i++) {
            String k = keys[i];
            if (i == keys.length - 1 && !obj.has(k)) {
                return k;
            }
            if (obj.has(k) && !obj.isNull(k)) {
                String val = obj.optString(k, "").trim();
                if (!val.isEmpty() && !"null".equalsIgnoreCase(val)) {
                    return val;
                }
            }
        }
        return "";
    }

    private void addText(LinearLayout container, String text, String colorHex, float sizeSp) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextSize(sizeSp);
        tv.setTextColor(Color.parseColor(colorHex));
        container.addView(tv);
    }

    private int dp(int value) {
        return Math.max(1, Math.round(value * activity.getResources().getDisplayMetrics().density));
    }
}
