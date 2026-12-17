package com.dev.ministudio;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class UsersManager {

    private final Activity activity;
    private final WebView webView;
    private View panelView;

    private static final List<String> CREDIT_COLUMN_CANDIDATES = Arrays.asList(
            "credits", "balance", "credit_balance", "wallet_balance", "credit", "points"
    );
    private static final List<String> NAME_COLUMN_CANDIDATES = Arrays.asList(
            "full_name", "name", "username", "display_name"
    );
    private static final List<String> BAN_COLUMN_CANDIDATES = Arrays.asList(
            "is_banned", "banned", "is_suspended"
    );

    private String resolvedCreditCol = null;
    private String resolvedNameCol = null;
    private String resolvedBanCol = null;

    public UsersManager(Activity activity, WebView webView) {
        this.activity = activity;
        this.webView = webView;
    }

    public boolean isShowing() {
        return panelView != null && panelView.getParent() != null && panelView.getVisibility() == View.VISIBLE;
    }

    public void markSeenAndClose() {
        markMembersSeenNow();
        closePanel();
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

    private void markMembersSeenNow() {
        activity.getSharedPreferences("aegis_admin_prefs", android.content.Context.MODE_PRIVATE)
                .edit()
                .putLong(PREF_MEMBERS_SEEN, System.currentTimeMillis())
                .apply();
    }

    public void showFullScreenPanel() {
        closePanel();
        ViewGroup rootParent = activity.findViewById(android.R.id.content);
        if (rootParent == null) return;

        View view = LayoutInflater.from(activity).inflate(R.layout.panel_users_fullscreen, rootParent, false);
        panelView = view;
        rootParent.addView(view);

        Button btnBack = view.findViewById(R.id.btnCloseUsersPanel);
        EditText edtSearch = view.findViewById(R.id.edtUserSearch);
        Button btnSearch = view.findViewById(R.id.btnUserSearch);
        Button btnReset = view.findViewById(R.id.btnUserReset);
        LinearLayout listContainer = view.findViewById(R.id.usersListContainer);

        if (btnBack != null) btnBack.setOnClickListener(v -> markSeenAndClose());
        if (btnSearch != null) {
            btnSearch.setOnClickListener(v -> loadUsers(
                    edtSearch != null ? edtSearch.getText().toString().trim() : "",
                    listContainer
            ));
        }
        if (btnReset != null) {
            btnReset.setOnClickListener(v -> {
                if (edtSearch != null) edtSearch.setText("");
                loadUsers("", listContainer);
            });
        }

        loadUsers("", listContainer);
    }

    private void loadUsers(String query, LinearLayout container) {
        if (container == null) return;
        container.removeAllViews();
        addInfoText(container, "กำลังโหลดรายชื่อสมาชิก...", "#94A3B8");

        String endpoint = SupabaseAdminClient.SUPABASE_URL
                + "/rest/v1/profiles?select=*&order=created_at.desc&limit=80";

        if (!query.isEmpty()) {
            try {
                String q = URLEncoder.encode("*" + query + "*", "UTF-8");
                if (resolvedNameCol != null && !resolvedNameCol.isEmpty()) {
                    endpoint += "&or=(email.ilike." + q + "," + resolvedNameCol + ".ilike." + q + ")";
                } else {
                    endpoint += "&email.ilike." + q;
                }
            } catch (Exception ignored) {
            }
        }

        SupabaseAdminClient.requestAsync(webView, endpoint, "GET", null, null, (status, resp, err) ->
                activity.runOnUiThread(() -> {
                    container.removeAllViews();
                    if (err != null) {
                        addInfoText(container, "เกิดข้อผิดพลาด: " + err.getMessage(), "#FCA5A5");
                        return;
                    }
                    if (status < 200 || status >= 300) {
                        addInfoText(container, "โหลดข้อมูลสมาชิกไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp), "#FCA5A5");
                        return;
                    }

                    try {
                        JSONArray arr = new JSONArray(resp);
                        List<JSONObject> users = new ArrayList<>();
                        for (int i = 0; i < arr.length(); i++) {
                            users.add(arr.getJSONObject(i));
                        }

                        if (users.isEmpty()) {
                            addInfoText(container, "ไม่พบข้อมูลสมาชิก", "#94A3B8");
                            return;
                        }

                        detectColumns(users.get(0));

                        addSectionLabel(container, "รายชื่อสมาชิก (" + users.size() + ")");

                        for (JSONObject u : users) {
                            String id = u.optString("id", u.optString("user_id", ""));
                            String email = u.optString("email", "-");
                            String fullName = resolvedNameCol != null ? u.optString(resolvedNameCol, "") : "";
                            double credits = resolvedCreditCol != null ? u.optDouble(resolvedCreditCol, 0.0) : 0.0;
                            String role = u.optString("role", "user");
                            boolean banned = resolvedBanCol != null && u.optBoolean(resolvedBanCol, false);
                            String createdAt = u.optString("created_at", "");
                            boolean isNewToday = isNewUnseenMember(createdAt);

                            LinearLayout card = new LinearLayout(activity);
                            card.setOrientation(LinearLayout.VERTICAL);
                            int p = dp(12);
                            card.setPadding(p, p, p, p);
                            card.setBackground(createCardBg("#0F172A", banned ? "#7F1D1D" : (isNewToday ? "#1D4ED8" : "#1E293B"), 10f));
                            LinearLayout.LayoutParams lpCard = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            lpCard.bottomMargin = dp(10);
                            card.setLayoutParams(lpCard);

                            // Top row: Name (email) + status pill on right
                            LinearLayout topRow = new LinearLayout(activity);
                            topRow.setOrientation(LinearLayout.HORIZONTAL);
                            topRow.setGravity(Gravity.CENTER_VERTICAL);
                            topRow.setLayoutParams(new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

                            String displayName = !fullName.isEmpty() ? fullName + " (" + email + ")" : email;
                            TextView tvTitle = new TextView(activity);
                            tvTitle.setText(displayName);
                            tvTitle.setTextSize(14f);
                            tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);
                            tvTitle.setTextColor(banned ? Color.parseColor("#FCA5A5") : Color.WHITE);
                            LinearLayout.LayoutParams lpTitle = new LinearLayout.LayoutParams(
                                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                            tvTitle.setLayoutParams(lpTitle);
                            topRow.addView(tvTitle);

                            if (isNewToday) {
                                TextView tvNew = new TextView(activity);
                                tvNew.setText("ใหม่");
                                tvNew.setTextSize(11f);
                                tvNew.setTypeface(tvNew.getTypeface(), Typeface.BOLD);
                                tvNew.setTextColor(Color.parseColor("#FEF3C7"));
                                tvNew.setPadding(dp(8), dp(3), dp(8), dp(3));
                                GradientDrawable newBg = new GradientDrawable();
                                newBg.setCornerRadius(dp(20));
                                newBg.setColor(Color.parseColor("#D97706"));
                                tvNew.setBackground(newBg);
                                LinearLayout.LayoutParams lpNew = new LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                                lpNew.rightMargin = dp(6);
                                tvNew.setLayoutParams(lpNew);
                                topRow.addView(tvNew);
                            }

                            TextView tvRoleBadge = new TextView(activity);
                            tvRoleBadge.setText(banned ? "ระงับบัญชี" : role);
                            tvRoleBadge.setTextSize(11f);
                            tvRoleBadge.setTypeface(tvRoleBadge.getTypeface(), Typeface.BOLD);
                            tvRoleBadge.setTextColor(banned ? Color.parseColor("#F87171") : Color.parseColor("#38BDF8"));
                            topRow.addView(tvRoleBadge);
                            card.addView(topRow);

                            // Balance / credit summary line
                            TextView tvMeta = new TextView(activity);
                            String amtFormatted = String.format(Locale.US, "%.2f", credits);
                            String colPrefix = (resolvedCreditCol != null && !"credits".equals(resolvedCreditCol))
                                    ? resolvedCreditCol + ": " : "";
                            tvMeta.setText(colPrefix + "฿" + amtFormatted + "  •  Role: " + role);
                            tvMeta.setTextSize(12f);
                            tvMeta.setTypeface(tvMeta.getTypeface(), Typeface.BOLD);
                            tvMeta.setTextColor(Color.parseColor("#34D399"));
                            LinearLayout.LayoutParams lpMeta = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            lpMeta.topMargin = dp(4);
                            tvMeta.setLayoutParams(lpMeta);
                            card.addView(tvMeta);

                            if (!createdAt.isEmpty()) {
                                TextView tvJoined = new TextView(activity);
                                String day = createdAt.length() >= 10 ? createdAt.substring(0, 10) : createdAt;
                                tvJoined.setText((isNewToday ? "🆕 สมัครวันนี้ · " : "สมัครเมื่อ ") + day);
                                tvJoined.setTextSize(11f);
                                tvJoined.setTextColor(isNewToday ? Color.parseColor("#FBBF24") : Color.parseColor("#64748B"));
                                LinearLayout.LayoutParams lpJ = new LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                                lpJ.topMargin = dp(2);
                                tvJoined.setLayoutParams(lpJ);
                                card.addView(tvJoined);
                            }

                            // User ID helper line
                            if (!id.isEmpty()) {
                                TextView tvId = new TextView(activity);
                                tvId.setText("UID: " + id);
                                tvId.setTextSize(11f);
                                tvId.setTextColor(Color.parseColor("#64748B"));
                                LinearLayout.LayoutParams lpId = new LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                                lpId.topMargin = dp(2);
                                tvId.setLayoutParams(lpId);
                                card.addView(tvId);
                            }

                            // Actions row
                            LinearLayout actions = new LinearLayout(activity);
                            actions.setOrientation(LinearLayout.HORIZONTAL);
                            actions.setGravity(Gravity.CENTER_VERTICAL);
                            LinearLayout.LayoutParams lpAct = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            lpAct.topMargin = dp(10);
                            actions.setLayoutParams(lpAct);

                            if (resolvedCreditCol != null) {
                                Button btnCredit = createActionButton("เติม/ปรับเครดิต", "#1D4ED8", "#DBEAFE", "#3B82F6", 0);
                                btnCredit.setOnClickListener(v -> showAdjustCreditDialog(id, email, credits, query, container));
                                actions.addView(btnCredit);
                            }

                            if (!id.isEmpty()) {
                                Button btnCopyUid = createActionButton("คัดลอก UID", "#1E293B", "#CBD5E1", "#334155", 8);
                                btnCopyUid.setOnClickListener(v -> copyUid(id));
                                actions.addView(btnCopyUid);
                            }

                            if (resolvedBanCol != null) {
                                Button btnBan = createActionButton(
                                        banned ? "ปลดระงับ" : "ระงับ",
                                        banned ? "#065F46" : "#7F1D1D",
                                        banned ? "#A7F3D0" : "#FECACA",
                                        "#334155",
                                        8
                                );
                                btnBan.setOnClickListener(v -> toggleBan(id, email, !banned, query, container));
                                actions.addView(btnBan);
                            }

                            if (actions.getChildCount() > 0) {
                                card.addView(actions);
                            }
                            container.addView(card);
                        }
                    } catch (Exception e) {
                        addInfoText(container, "อ่านข้อมูลสมาชิกไม่สำเร็จ: " + e.getMessage(), "#FCA5A5");
                    }
                })
        );
    }

    private Button createActionButton(String text, String bgHex, String textHex, String strokeHex, int leftMarginDp) {
        Button btn = new Button(activity);
        btn.setText(text);
        btn.setTextSize(11f);
        btn.setAllCaps(false);
        btn.setTextColor(Color.parseColor(textHex));
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        int hPad = dp(10);
        int vPad = dp(6);
        btn.setPadding(hPad, vPad, hPad, vPad);
        btn.setBackground(createCardBg(bgHex, strokeHex, 6f));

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

    private void copyUid(String uid) {
        ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("UID", uid));
            Toast.makeText(activity, "คัดลอก UID แล้ว", Toast.LENGTH_SHORT).show();
        }
    }

    private void detectColumns(JSONObject sample) {
        if (sample == null) return;
        for (String c : CREDIT_COLUMN_CANDIDATES) {
            if (sample.has(c)) {
                resolvedCreditCol = c;
                break;
            }
        }
        for (String c : NAME_COLUMN_CANDIDATES) {
            if (sample.has(c)) {
                resolvedNameCol = c;
                break;
            }
        }
        for (String c : BAN_COLUMN_CANDIDATES) {
            if (sample.has(c)) {
                resolvedBanCol = c;
                break;
            }
        }
    }

    private void showAdjustCreditDialog(
            String userId,
            String email,
            double currentCredits,
            String currentQuery,
            LinearLayout listContainer
    ) {
        if (resolvedCreditCol == null) {
            Toast.makeText(activity, "ไม่พบคอลัมน์เครดิตในตาราง profiles", Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        form.setPadding(pad, pad, pad, pad);

        TextView tvCur = new TextView(activity);
        tvCur.setText("บัญชี: " + email + "\nยอดเครดิตปัจจุบัน: ฿" + String.format(Locale.US, "%.2f", currentCredits));
        form.addView(tvCur);

        EditText edtDelta = new EditText(activity);
        edtDelta.setHint("ยอดที่ต้องการเพิ่ม/ลด (เช่น 100 หรือ -50)");
        edtDelta.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        form.addView(edtDelta);

        new AlertDialog.Builder(activity)
                .setTitle("เติม / ปรับเครดิตสมาชิก")
                .setView(form)
                .setPositiveButton("บันทึก", (d, w) -> {
                    try {
                        double delta = Double.parseDouble(edtDelta.getText().toString().trim());
                        double nextCredits = Math.max(0.0, currentCredits + delta);
                        adminAdjustBalance(
                                userId,
                                nextCredits,
                                "admin adjust via app",
                                "อัปเดตเครดิตเป็น ฿" + String.format(Locale.US, "%.2f", nextCredits) + " แล้ว",
                                currentQuery,
                                listContainer
                        );
                    } catch (Exception e) {
                        Toast.makeText(activity, "กรุณาระบุตัวเลขที่ถูกต้อง", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("ยกเลิก", null)
                .show();
    }

    private void toggleBan(String userId, String email, boolean nextBanned, String currentQuery, LinearLayout listContainer) {
        if (resolvedBanCol == null) return;
        adminSetSuspended(
                userId,
                nextBanned,
                (nextBanned ? "ระงับบัญชี " : "ปลดระงับบัญชี ") + email + " แล้ว",
                currentQuery,
                listContainer
        );
    }

    private void updateProfileField(
            String userId,
            String column,
            Object value,
            String successMsg,
            String currentQuery,
            LinearLayout listContainer
    ) {
        try {
            String encodedId = URLEncoder.encode(userId, "UTF-8");
            JSONObject body = new JSONObject();
            body.put(column, value);

            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/profiles?id=eq." + encodedId,
                    "PATCH",
                    body,
                    "return=representation",
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                        if (err != null) {
                            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + err.getMessage(), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (status >= 200 && status < 300) {
                            Toast.makeText(activity, successMsg, Toast.LENGTH_SHORT).show();
                            loadUsers(currentQuery, listContainer);
                        } else {
                            Toast.makeText(activity, "อัปเดตไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp), Toast.LENGTH_LONG).show();
                        }
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void addInfoText(LinearLayout container, String text, String colorHex) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(Color.parseColor(colorHex));
        container.addView(tv);
    }

    private int dp(int value) {
        return Math.max(1, Math.round(value * activity.getResources().getDisplayMetrics().density));
    }

    private static final String PREF_MEMBERS_SEEN = "members_list_seen_at_ms";

    /** สมัครวันนี้ และยังไม่เคยเปิดหน้ารายชื่อหลังสมัคร (ตามเวลาที่เปิดดูล่าสุด) */
    private boolean isNewUnseenMember(String iso) {
        if (iso == null || iso.isEmpty()) return false;
        long createdMs = parseIsoToMs(iso);
        if (createdMs <= 0) return false;
        // ต้องเป็นวันนี้ (UTC)
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        fmt.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        String today = fmt.format(new java.util.Date());
        String day = iso.length() >= 10 ? iso.substring(0, 10) : iso;
        if (!day.equals(today)) return false;
        long seenAt = activity.getSharedPreferences("aegis_admin_prefs", android.content.Context.MODE_PRIVATE)
                .getLong(PREF_MEMBERS_SEEN, 0L);
        return createdMs > seenAt;
    }

    private long parseIsoToMs(String iso) {
        if (iso == null || iso.isEmpty()) return 0L;
        try {
            String s = iso.trim();
            if (s.endsWith("Z")) s = s.substring(0, s.length() - 1) + "+0000";
            else if (s.length() > 6 && (s.charAt(s.length() - 6) == '+' || s.charAt(s.length() - 6) == '-')) {
                s = s.substring(0, s.length() - 3) + s.substring(s.length() - 2);
            }
            int tPos = s.indexOf('T');
            if (tPos > 0) {
                int dot = s.indexOf('.', tPos);
                if (dot > 0) {
                    int end = dot + 1;
                    while (end < s.length() && Character.isDigit(s.charAt(end))) end++;
                    String frac = s.substring(dot + 1, end);
                    if (frac.length() > 3) s = s.substring(0, dot + 1) + frac.substring(0, 3) + s.substring(end);
                    else if (frac.length() < 3) {
                        StringBuilder fb = new StringBuilder(frac);
                        while (fb.length() < 3) fb.append('0');
                        s = s.substring(0, dot + 1) + fb + s.substring(end);
                    }
                }
            }
            java.text.SimpleDateFormat[] formats = new java.text.SimpleDateFormat[] {
                    new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", java.util.Locale.US),
                    new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", java.util.Locale.US),
                    new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US),
                    new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            };
            for (java.text.SimpleDateFormat f : formats) {
                f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                try { return f.parse(s).getTime(); } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return 0L;
    }


    private void adminAdjustBalance(
            String userId,
            double newBalance,
            String note,
            String successMsg,
            String currentQuery,
            LinearLayout listContainer
    ) {
        try {
            JSONObject body = new JSONObject();
            body.put("p_user_id", userId);
            body.put("p_new_balance", newBalance);
            body.put("p_note", note == null ? JSONObject.NULL : note);
            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/rpc/admin_adjust_balance",
                    "POST",
                    body,
                    null,
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                        if (err != null) {
                            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + err.getMessage(), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (status < 200 || status >= 300) {
                            Toast.makeText(activity, "ปรับเครดิตไม่สำเร็จ (HTTP " + status + "): "
                                    + SupabaseAdminClient.shortError(resp), Toast.LENGTH_LONG).show();
                            return;
                        }
                        try {
                            JSONObject r = new JSONObject(resp);
                            if (!r.optBoolean("ok", false)) {
                                Toast.makeText(activity, r.optString("message", "ปรับเครดิตไม่สำเร็จ"), Toast.LENGTH_LONG).show();
                                return;
                            }
                        } catch (Exception ignored) {
                        }
                        Toast.makeText(activity, successMsg, Toast.LENGTH_SHORT).show();
                        loadUsers(currentQuery, listContainer);
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void adminSetSuspended(
            String userId,
            boolean suspended,
            String successMsg,
            String currentQuery,
            LinearLayout listContainer
    ) {
        try {
            JSONObject body = new JSONObject();
            body.put("p_user_id", userId);
            body.put("p_suspended", suspended);
            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/rpc/admin_set_suspended",
                    "POST",
                    body,
                    null,
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                        if (err != null) {
                            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + err.getMessage(), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (status < 200 || status >= 300) {
                            Toast.makeText(activity, "อัปเดตไม่สำเร็จ (HTTP " + status + "): "
                                    + SupabaseAdminClient.shortError(resp), Toast.LENGTH_LONG).show();
                            return;
                        }
                        try {
                            JSONObject r = new JSONObject(resp);
                            if (!r.optBoolean("ok", true) && r.has("message")) {
                                Toast.makeText(activity, r.optString("message", "ไม่สำเร็จ"), Toast.LENGTH_LONG).show();
                                return;
                            }
                        } catch (Exception ignored) {
                        }
                        Toast.makeText(activity, successMsg, Toast.LENGTH_SHORT).show();
                        loadUsers(currentQuery, listContainer);
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

}
