package com.dev.ministudio;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class TopupsManager {

    private final Activity activity;
    private final WebView webView;
    private View panelView;

    private static final List<String> CREDIT_COLUMN_CANDIDATES = Arrays.asList(
            "credits", "balance", "credit_balance", "wallet_balance", "credit", "points"
    );
    private String resolvedCreditCol = null;

    public TopupsManager(Activity activity, WebView webView) {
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

        View view = LayoutInflater.from(activity).inflate(R.layout.panel_topups_fullscreen, rootParent, false);
        panelView = view;
        rootParent.addView(view);

        Button btnBack = view.findViewById(R.id.btnCloseTopupsPanel);
        Button btnRefresh = view.findViewById(R.id.btnRefreshTopups);
        LinearLayout listContainer = view.findViewById(R.id.topupsListContainer);

        if (btnBack != null) btnBack.setOnClickListener(v -> closePanel());
        if (btnRefresh != null) {
            btnRefresh.setText("รีเฟรชรายการ");
            btnRefresh.setOnClickListener(v -> loadTopups(listContainer));
        }

        loadTopups(listContainer);
    }

    private void loadTopups(LinearLayout container) {
        if (container == null) return;
        container.removeAllViews();
        addText(container, "กำลังโหลดรายการคำขอเติมเงิน...", "#94A3B8", 13f);

        String endpoint = SupabaseAdminClient.SUPABASE_URL
                + "/rest/v1/topup_requests?select=*&limit=50";

        SupabaseAdminClient.requestAsync(webView, endpoint, "GET", null, null, (status, resp, err) ->
                activity.runOnUiThread(() -> {
                    container.removeAllViews();
                    if (err != null) {
                        addText(container, "เกิดข้อผิดพลาด: " + err.getMessage(), "#FCA5A5", 13f);
                        return;
                    }
                    if (status < 200 || status >= 300) {
                        addText(container, "โหลดคำขอเติมเงินไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp), "#FCA5A5", 13f);
                        return;
                    }

                    try {
                        JSONArray arr = new JSONArray(resp);
                        List<JSONObject> items = new ArrayList<>();
                        for (int i = 0; i < arr.length(); i++) {
                            items.add(arr.getJSONObject(i));
                        }

                        if (items.isEmpty()) {
                            addText(container, "ยังไม่มีคำขอเติมเงินในระบบ", "#94A3B8", 13f);
                            return;
                        }

                        Map<String, String> emailByUserId = new HashMap<>();
                        loadProfilesEmailMap(emailByUserId, () -> renderTopupsList(items, emailByUserId, container));
                    } catch (Exception e) {
                        addText(container, "อ่านข้อมูลคำขอไม่สำเร็จ: " + e.getMessage(), "#FCA5A5", 13f);
                    }
                })
        );
    }

    private void loadProfilesEmailMap(Map<String, String> outMap, Runnable onDone) {
        String url = SupabaseAdminClient.SUPABASE_URL + "/rest/v1/profiles?select=*&limit=100";
        SupabaseAdminClient.requestAsync(webView, url, "GET", null, null, (status, resp, err) ->
                activity.runOnUiThread(() -> {
                    if (err == null && status >= 200 && status < 300 && resp != null) {
                        try {
                            JSONArray arr = new JSONArray(resp);
                            for (int i = 0; i < arr.length(); i++) {
                                JSONObject p = arr.getJSONObject(i);
                                String uid = p.optString("id", p.optString("user_id", ""));
                                String email = p.optString("email", "");
                                if (!uid.isEmpty() && !email.isEmpty()) {
                                    outMap.put(uid, email);
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }
                    onDone.run();
                })
        );
    }

    private void renderTopupsList(List<JSONObject> items, Map<String, String> emailByUserId, LinearLayout container) {
        container.removeAllViews();

        List<JSONObject> pendingList = new ArrayList<>();
        List<JSONObject> historyList = new ArrayList<>();

        for (JSONObject row : items) {
            String st = row.optString("status", "pending").toLowerCase();
            if ("pending".equals(st)) {
                pendingList.add(row);
            } else {
                historyList.add(row);
            }
        }

        addSectionTitle(container, "รอตรวจสอบ (" + pendingList.size() + ")", "#E2E8F0", 0);
        if (pendingList.isEmpty()) {
            addText(container, "ไม่มีรายการรอตรวจสอบ", "#64748B", 12f);
        } else {
            for (int i = 0; i < pendingList.size(); i++) {
                JSONObject row = pendingList.get(i);
                int displayNum = items.size() - items.indexOf(row);
                container.addView(buildTopupCard(row, displayNum, true, emailByUserId, container));
            }
        }

        addSectionTitle(container, "ประวัติล่าสุด", "#94A3B8", 12);
        if (historyList.isEmpty()) {
            addText(container, "ยังไม่มีประวัติรายการ", "#64748B", 12f);
        } else {
            for (JSONObject row : historyList) {
                int displayNum = items.size() - items.indexOf(row);
                container.addView(buildTopupCard(row, displayNum, false, emailByUserId, container));
            }
        }
    }

    private View buildTopupCard(
            JSONObject row,
            int seqNo,
            boolean isPending,
            Map<String, String> emailByUserId,
            LinearLayout container
    ) {
        String id = row.optString("id", "");
        String userId = row.optString("user_id", "");
        String email = row.optString("user_email", row.optString("email", emailByUserId.getOrDefault(userId, userId)));
        double amount = row.optDouble("amount", row.optDouble("price", 0.0));
        String method = firstNonEmpty(row, "method", "payment_method", "channel", "provider", "PromptPay");
        String st = row.optString("status", "pending").toLowerCase();
        String refCode = firstNonEmpty(row, "ref_code", "reference", "ref_no", "slip_ref", "tx_ref", "");
        String note = firstNonEmpty(row, "note", "remark", "reason", "");
        String createdAt = firstNonEmpty(row, "created_at", "");

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        int p = dp(12);
        card.setPadding(p, p, p, p);
        card.setBackground(createCardBg("#0F172A", isPending ? "#1E3A5F" : "#1E293B", 10f));
        LinearLayout.LayoutParams lpCard = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpCard.bottomMargin = dp(10);
        card.setLayoutParams(lpCard);

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView tvMain = new TextView(activity);
        tvMain.setText("#" + seqNo + " • ฿" + String.format(java.util.Locale.US, "%.2f", amount) + " • " + method);
        tvMain.setTextSize(14f);
        tvMain.setTypeface(tvMain.getTypeface(), android.graphics.Typeface.BOLD);
        tvMain.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams lpMain = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tvMain.setLayoutParams(lpMain);
        topRow.addView(tvMain);

        TextView tvBadge = new TextView(activity);
        String statusText;
        int statusColor;
        if ("approved".equals(st)) {
            statusText = "อนุมัติแล้ว";
            statusColor = Color.parseColor("#34D399");
        } else if ("rejected".equals(st)) {
            statusText = "ปฏิเสธ";
            statusColor = Color.parseColor("#F87171");
        } else {
            statusText = "รอตรวจสอบ";
            statusColor = Color.parseColor("#FBBF24");
        }
        tvBadge.setText(statusText);
        tvBadge.setTextSize(11f);
        tvBadge.setTypeface(tvBadge.getTypeface(), android.graphics.Typeface.BOLD);
        tvBadge.setTextColor(statusColor);
        topRow.addView(tvBadge);
        card.addView(topRow);

        TextView tvEmail = new TextView(activity);
        tvEmail.setText(email);
        tvEmail.setTextSize(12f);
        tvEmail.setTextColor(Color.parseColor("#94A3B8"));
        LinearLayout.LayoutParams lpEmail = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpEmail.topMargin = dp(2);
        tvEmail.setLayoutParams(lpEmail);
        card.addView(tvEmail);

        if (!createdAt.isEmpty()) {
            TextView tvTime = new TextView(activity);
            tvTime.setText("ส่งเมื่อ " + createdAt);
            tvTime.setTextSize(11f);
            tvTime.setTextColor(Color.parseColor("#64748B"));
            LinearLayout.LayoutParams lpTime = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpTime.topMargin = dp(2);
            tvTime.setLayoutParams(lpTime);
            card.addView(tvTime);
        }

        if (!refCode.isEmpty()) {
            TextView tvRef = new TextView(activity);
            tvRef.setText("อ้างอิง: " + refCode);
            tvRef.setTextSize(11f);
            tvRef.setTextColor(Color.parseColor("#94A3B8"));
            LinearLayout.LayoutParams lpRef = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpRef.topMargin = dp(2);
            tvRef.setLayoutParams(lpRef);
            card.addView(tvRef);
        }

        if (!note.isEmpty()) {
            TextView tvNote = new TextView(activity);
            tvNote.setText("หมายเหตุ: " + note);
            tvNote.setTextSize(11f);
            tvNote.setTextColor(Color.parseColor("#CBD5E1"));
            LinearLayout.LayoutParams lpNote = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpNote.topMargin = dp(2);
            tvNote.setLayoutParams(lpNote);
            card.addView(tvNote);
        }

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lpBtnRow = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpBtnRow.topMargin = dp(8);
        btnRow.setLayoutParams(lpBtnRow);

        Button btnCopy = createSmallButton("คัดลอกเลขอ้างอิง", "#1E293B", "#CBD5E1", 0);
        String copyValue = !refCode.isEmpty() ? refCode : id;
        btnCopy.setOnClickListener(v -> copyToClipboard("เลขอ้างอิง", copyValue));
        btnRow.addView(btnCopy);

        if (isPending) {
            Button btnApprove = createSmallButton("อนุมัติ", "#065F46", "#A7F3D0", 8);
            btnApprove.setOnClickListener(v -> updateTopupStatus(id, userId, amount, "approved", container));
            btnRow.addView(btnApprove);

            Button btnReject = createSmallButton("ปฏิเสธ", "#7F1D1D", "#FECACA", 8);
            btnReject.setOnClickListener(v -> updateTopupStatus(id, userId, amount, "rejected", container));
            btnRow.addView(btnReject);
        }

        card.addView(btnRow);
        return card;
    }

    private Button createSmallButton(String text, String bgHex, String textHex, int leftMarginDp) {
        Button btn = new Button(activity);
        btn.setText(text);
        btn.setTextSize(11f);
        btn.setTextColor(Color.parseColor(textHex));
        btn.setAllCaps(false);
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        int hPad = dp(10);
        int vPad = dp(5);
        btn.setPadding(hPad, vPad, hPad, vPad);
        btn.setBackground(createCardBg(bgHex, "#334155", 6f));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(leftMarginDp);
        btn.setLayoutParams(lp);
        return btn;
    }

    private GradientDrawable createCardBg(String fillHex, String strokeHex, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(fillHex));
        gd.setStroke(dp(1), Color.parseColor(strokeHex));
        gd.setCornerRadius(dp((int) radiusDp));
        return gd;
    }

    private void addSectionTitle(LinearLayout container, String title, String colorHex, int topMarginDp) {
        TextView tv = new TextView(activity);
        tv.setText(title);
        tv.setTextSize(12f);
        tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        tv.setTextColor(Color.parseColor(colorHex));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topMarginDp);
        lp.bottomMargin = dp(6);
        tv.setLayoutParams(lp);
        container.addView(tv);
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

    private void copyToClipboard(String label, String text) {
        if (text == null || text.isEmpty()) {
            Toast.makeText(activity, "ไม่มีข้อมูลให้คัดลอก", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            Toast.makeText(activity, "คัดลอกแล้ว: " + text, Toast.LENGTH_SHORT).show();
        }
    }

    private void updateTopupStatus(String topupId, String userId, double amount, String nextStatus, LinearLayout container) {
        try {
            String encodedId = URLEncoder.encode(topupId, "UTF-8");
            JSONObject body = new JSONObject();
            body.put("status", nextStatus);

            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/topup_requests?id=eq." + encodedId,
                    "PATCH",
                    body,
                    "return=representation",
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                        if (err != null) {
                            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + err.getMessage(), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (status >= 200 && status < 300) {
                            if ("approved".equals(nextStatus) && !userId.isEmpty() && amount > 0) {
                                creditUserBalance(userId, amount, container);
                            } else {
                                Toast.makeText(activity, "อัปเดตสถานะเป็น " + nextStatus + " แล้ว", Toast.LENGTH_SHORT).show();
                                loadTopups(container);
                            }
                        } else if (status == 401 || status == 403) {
                            Toast.makeText(
                                    activity,
                                    "อัปเดตไม่สำเร็จ (HTTP " + status + "): ต้องล็อกอินแอดมินก่อนหรือตั้งสิทธิ์ RLS / RPC บน Supabase ครับ",
                                    Toast.LENGTH_LONG
                            ).show();
                        } else {
                            Toast.makeText(activity, "อัปเดตสถานะไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp), Toast.LENGTH_LONG).show();
                        }
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void creditUserBalance(String userId, double amount, LinearLayout container) {
        try {
            String encodedUserId = URLEncoder.encode(userId, "UTF-8");
            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/profiles?select=*&id=eq." + encodedUserId,
                    "GET",
                    null,
                    null,
                    (status, resp, err) -> {
                        if (err != null || status < 200 || status >= 300) {
                            activity.runOnUiThread(() -> {
                                Toast.makeText(activity, "อนุมัติแล้ว แต่ดึงข้อมูลโปรไฟล์ไม่ได้ (HTTP " + status + ")", Toast.LENGTH_LONG).show();
                                loadTopups(container);
                            });
                            return;
                        }
                        try {
                            JSONArray arr = new JSONArray(resp);
                            if (arr.length() == 0) {
                                activity.runOnUiThread(() -> loadTopups(container));
                                return;
                            }
                            JSONObject profile = arr.getJSONObject(0);
                            if (resolvedCreditCol == null) {
                                for (String c : CREDIT_COLUMN_CANDIDATES) {
                                    if (profile.has(c)) {
                                        resolvedCreditCol = c;
                                        break;
                                    }
                                }
                            }
                            if (resolvedCreditCol == null) {
                                activity.runOnUiThread(() -> {
                                    Toast.makeText(activity, "อนุมัติแล้ว แต่ไม่พบคอลัมน์เครดิตใน profiles", Toast.LENGTH_LONG).show();
                                    loadTopups(container);
                                });
                                return;
                            }

                            double current = profile.optDouble(resolvedCreditCol, 0.0);
                            JSONObject patch = new JSONObject();
                            patch.put(resolvedCreditCol, current + amount);

                            SupabaseAdminClient.requestAsync(
                                    webView,
                                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/profiles?id=eq." + encodedUserId,
                                    "PATCH",
                                    patch,
                                    "return=representation",
                                    (s2, r2, e2) -> activity.runOnUiThread(() -> {
                                        if (e2 == null && s2 >= 200 && s2 < 300) {
                                            Toast.makeText(activity, "อนุมัติและเติมเครดิต (" + resolvedCreditCol + ") +฿" + amount + " สำเร็จ", Toast.LENGTH_LONG).show();
                                        } else {
                                            Toast.makeText(activity, "อนุมัติแล้ว แต่เติมเครดิตไม่สำเร็จ (HTTP " + s2 + "): " + SupabaseAdminClient.shortError(r2), Toast.LENGTH_LONG).show();
                                        }
                                        loadTopups(container);
                                    })
                            );
                        } catch (Exception ex) {
                            activity.runOnUiThread(() -> loadTopups(container));
                        }
                    }
            );
        } catch (Exception e) {
            loadTopups(container);
        }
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
