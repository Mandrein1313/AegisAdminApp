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

/**
 * Connection logs panel — reads public.connection_logs
 * columns: user_email, status, protocol, client_ip_port, server_ip_port, start_time, end_time, traffic_summary
 */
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

        // Order newest first; select known schema columns
        String endpoint = SupabaseAdminClient.SUPABASE_URL
                + "/rest/v1/connection_logs"
                + "?select=id,session_id,user_id,user_email,auth_method,start_time,end_time,"
                + "client_ip_port,server_ip_port,protocol,traffic_summary,status"
                + "&order=start_time.desc"
                + "&limit=50";

        SupabaseAdminClient.requestAsync(activity, webView, endpoint, "GET", null, null, (status, resp, err) ->
                activity.runOnUiThread(() -> {
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                    container.removeAllViews();
                    if (err != null) {
                        addText(container, "เกิดข้อผิดพลาด: " + err.getMessage(), "#FCA5A5", 13f);
                        return;
                    }
                    if (status < 200 || status >= 300) {
                        addText(container,
                                "โหลด Connection Logs ไม่สำเร็จ (HTTP " + status + "): "
                                        + SupabaseAdminClient.shortError(resp),
                                "#FCA5A5", 13f);
                        if (status == 401 || status == 403) {
                            addText(container,
                                    "\nต้องล็อกอินด้วยบัญชี admin และมี policy ให้ admin อ่าน connection_logs",
                                    "#FCA5A5", 12f);
                        }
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
                            addText(container,
                                    "\nตาราง connection_logs ว่าง — บันทึกจะขึ้นเมื่อลูกค้าเชื่อมต่อ VPN และ client เขียน log เข้า Supabase",
                                    "#64748B", 12f);
                            return;
                        }

                        addSectionLabel(container, "รายการเชื่อมต่อล่าสุด (" + logs.size() + ")");

                        for (JSONObject row : logs) {
                            String user = firstNonEmpty(row, "user_email", "email", "user_id", "-");
                            String eventStatus = firstNonEmpty(row, "status", "CONNECTED");
                            String protocol = firstNonEmpty(row, "protocol", "");
                            String client = firstNonEmpty(row, "client_ip_port", "");
                            String server = firstNonEmpty(row, "server_ip_port", "");
                            String start = firstNonEmpty(row, "start_time", "created_at", "");
                            String end = firstNonEmpty(row, "end_time", "");
                            String traffic = firstNonEmpty(row, "traffic_summary", "");
                            String authMethod = firstNonEmpty(row, "auth_method", "");

                            boolean isError = eventStatus.toLowerCase().contains("fail")
                                    || eventStatus.toLowerCase().contains("error")
                                    || eventStatus.toLowerCase().contains("disconnect");

                            LinearLayout card = new LinearLayout(activity);
                            card.setOrientation(LinearLayout.VERTICAL);
                            int pad = dp(12);
                            card.setPadding(pad, pad, pad, pad);
                            card.setBackground(createCardBg("#0F172A", isError ? "#7F1D1D" : "#1E293B", 10f));
                            LinearLayout.LayoutParams lpCard = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            lpCard.bottomMargin = dp(10);
                            card.setLayoutParams(lpCard);

                            LinearLayout topRow = new LinearLayout(activity);
                            topRow.setOrientation(LinearLayout.HORIZONTAL);
                            topRow.setGravity(Gravity.CENTER_VERTICAL);

                            TextView tvUser = new TextView(activity);
                            tvUser.setText(user);
                            tvUser.setTextSize(13f);
                            tvUser.setTypeface(tvUser.getTypeface(), Typeface.BOLD);
                            tvUser.setTextColor(Color.WHITE);
                            LinearLayout.LayoutParams lpUser = new LinearLayout.LayoutParams(
                                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                            tvUser.setLayoutParams(lpUser);
                            topRow.addView(tvUser);

                            TextView tvStatus = new TextView(activity);
                            tvStatus.setText(eventStatus);
                            tvStatus.setTextSize(11f);
                            tvStatus.setTypeface(tvStatus.getTypeface(), Typeface.BOLD);
                            tvStatus.setTextColor(Color.parseColor(isError ? "#F87171" : "#34D399"));
                            topRow.addView(tvStatus);
                            card.addView(topRow);

                            StringBuilder meta = new StringBuilder();
                            if (!protocol.isEmpty()) meta.append(protocol);
                            if (!authMethod.isEmpty()) {
                                if (meta.length() > 0) meta.append(" • ");
                                meta.append(authMethod);
                            }
                            if (!client.isEmpty()) {
                                if (meta.length() > 0) meta.append("\n");
                                meta.append("Client: ").append(client);
                            }
                            if (!server.isEmpty()) {
                                if (meta.length() > 0) meta.append("\n");
                                meta.append("Server: ").append(server);
                            }
                            if (!start.isEmpty()) {
                                if (meta.length() > 0) meta.append("\n");
                                meta.append("เริ่ม: ").append(start);
                            }
                            if (!end.isEmpty()) {
                                meta.append("\nจบ: ").append(end);
                            }
                            if (!traffic.isEmpty()) {
                                meta.append("\nทราฟฟิก: ").append(traffic);
                            }

                            if (meta.length() > 0) {
                                TextView tvMeta = new TextView(activity);
                                tvMeta.setText(meta.toString());
                                tvMeta.setTextSize(11f);
                                tvMeta.setTextColor(Color.parseColor("#94A3B8"));
                                LinearLayout.LayoutParams lpMeta = new LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                                lpMeta.topMargin = dp(4);
                                tvMeta.setLayoutParams(lpMeta);
                                card.addView(tvMeta);
                            }

                            container.addView(card);
                        }
                    } catch (Exception e) {
                        addText(container, "อ่าน Connection Logs ไม่สำเร็จ: " + e.getMessage(), "#FCA5A5", 13f);
                    }
                })
        );
    }

    private void addSectionLabel(LinearLayout container, String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextSize(12f);
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        tv.setTextColor(Color.parseColor("#E2E8F0"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        tv.setLayoutParams(lp);
        container.addView(tv);
    }

    private void addText(LinearLayout container, String text, String colorHex, float sizeSp) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextSize(sizeSp);
        tv.setTextColor(Color.parseColor(colorHex));
        container.addView(tv);
    }

    private String firstNonEmpty(JSONObject obj, String... keys) {
        if (obj == null || keys == null) return "";
        for (String k : keys) {
            if (obj.has(k) && !obj.isNull(k)) {
                String val = obj.optString(k, "").trim();
                if (!val.isEmpty() && !"null".equalsIgnoreCase(val)) {
                    return val;
                }
            }
        }
        // last key as literal fallback only if it doesn't look like a column name request
        return "";
    }

    private GradientDrawable createCardBg(String fillHex, String strokeHex, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(fillHex));
        gd.setStroke(dp(1), Color.parseColor(strokeHex));
        gd.setCornerRadius(dp((int) radiusDp));
        return gd;
    }

    private int dp(int value) {
        return Math.max(1, Math.round(value * activity.getResources().getDisplayMetrics().density));
    }
}
