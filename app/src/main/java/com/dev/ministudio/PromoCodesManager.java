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
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

public class PromoCodesManager {

    private static final String BG_SCREEN = "#0B1120";
    private static final String BG_HEADER = "#000000";
    private static final String BG_SURFACE = "#111827";
    private static final String BG_CARD = "#161E31";
    private static final String BG_INPUT = "#1E293B";
    private static final String BORDER_SUBTLE = "#1E293B";
    private static final String TEXT_PRIMARY = "#F8FAFC";
    private static final String TEXT_SECONDARY = "#94A3B8";
    private static final String ACCENT_BLUE = "#2563EB";
    private static final String ACCENT_GREEN = "#10B981";
    private static final String ACCENT_RED = "#DC2626";
    private static final String ACCENT_AMBER = "#D97706";

    private final Activity activity;
    private final WebView webView;
    private View panelView;
    private LinearLayout listContainer;

    public PromoCodesManager(Activity activity, WebView webView) {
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
            listContainer = null;
        }
    }

    public void showManagerDialog() {
        showFullScreenPanel();
    }

    public void showFullScreenPanel() {
        closePanel();
        ViewGroup rootParent = activity.findViewById(android.R.id.content);
        if (rootParent == null) return;

        try {
            View inflated = LayoutInflater.from(activity).inflate(R.layout.panel_logs_fullscreen, rootParent, false);
            if (inflated != null) {
                ViewGroup group = (ViewGroup) inflated;
                group.removeAllViews();
                LinearLayout screen = buildScreenContent();
                group.addView(screen);
                panelView = group;
                rootParent.addView(group);
                loadPromoCodes(listContainer);
                return;
            }
        } catch (Exception ignored) {
        }

        LinearLayout fallback = buildScreenContent();
        panelView = fallback;
        rootParent.addView(fallback);
        loadPromoCodes(listContainer);
    }

    private LinearLayout buildScreenContent() {
        LinearLayout root = new LinearLayout(activity);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor(BG_SCREEN));
        root.setClickable(true);
        root.setFocusable(true);

        // Top Bar
        LinearLayout topBar = new LinearLayout(activity);
        topBar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(56)
        ));
        topBar.setBackgroundColor(Color.parseColor(BG_HEADER));
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setPadding(dp(12), 0, dp(12), 0);

        Button btnBack = createActionButton("← กลับ", BG_INPUT, TEXT_PRIMARY, 13f);
        btnBack.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(40)
        ));
        btnBack.setOnClickListener(v -> closePanel());
        topBar.addView(btnBack);

        LinearLayout titleBox = new LinearLayout(activity);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lpTitleBox = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lpTitleBox.leftMargin = dp(12);
        lpTitleBox.rightMargin = dp(8);
        titleBox.setLayoutParams(lpTitleBox);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText("โค้ดเครดิต / โปรโมชั่น");
        tvTitle.setTextColor(Color.parseColor(TEXT_PRIMARY));
        tvTitle.setTextSize(16f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        titleBox.addView(tvTitle);

        TextView tvSub = new TextView(activity);
        tvSub.setText("จัดการตาราง promo_codes");
        tvSub.setTextColor(Color.parseColor(TEXT_SECONDARY));
        tvSub.setTextSize(11f);
        titleBox.addView(tvSub);

        topBar.addView(titleBox);

        Button btnRefresh = createActionButton("รีเฟรช", ACCENT_BLUE, TEXT_PRIMARY, 12f);
        btnRefresh.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(40)
        ));
        btnRefresh.setOnClickListener(v -> loadPromoCodes(listContainer));
        topBar.addView(btnRefresh);

        root.addView(topBar);

        // Action Bar Section
        LinearLayout actionHeader = new LinearLayout(activity);
        actionHeader.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        actionHeader.setOrientation(LinearLayout.VERTICAL);
        actionHeader.setBackgroundColor(Color.parseColor(BG_SURFACE));
        actionHeader.setPadding(dp(12), dp(12), dp(12), dp(12));

        TextView tvHint = new TextView(activity);
        tvHint.setText("สร้างโค้ดลงตาราง promo_codes และดูรายการโค้ดล่าสุด");
        tvHint.setTextColor(Color.parseColor(TEXT_SECONDARY));
        tvHint.setTextSize(12f);
        actionHeader.addView(tvHint);

        Button btnCreate = createActionButton("+ สร้างโค้ดเครดิตใหม่", ACCENT_GREEN, "#042F2E", 14f);
        btnCreate.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lpCreate = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(44)
        );
        lpCreate.topMargin = dp(10);
        btnCreate.setLayoutParams(lpCreate);
        btnCreate.setOnClickListener(v -> showCreateDialog(listContainer));
        actionHeader.addView(btnCreate);

        root.addView(actionHeader);

        // Scrollable List
        ScrollView scrollView = new ScrollView(activity);
        scrollView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
        ));
        scrollView.setFillViewport(true);

        listContainer = new LinearLayout(activity);
        listContainer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(dp(12), dp(12), dp(12), dp(24));

        TextView tvLoading = new TextView(activity);
        tvLoading.setText("กำลังโหลดรายการโค้ด...");
        tvLoading.setTextColor(Color.parseColor(TEXT_SECONDARY));
        listContainer.addView(tvLoading);

        scrollView.addView(listContainer);
        root.addView(scrollView);

        return root;
    }

    private void showCreateDialog(LinearLayout targetListContainer) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        form.setPadding(pad, pad, pad, pad);
        form.setBackgroundColor(Color.parseColor(BG_SURFACE));

        EditText edtCode = createStyledInput("รหัสโค้ด (เว้นว่างเพื่อสุ่ม เช่น SVPN-ABC123)", InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        form.addView(edtCode);

        Button btnRandom = createActionButton("สุ่มรหัสโค้ดอัตโนมัติ", BG_INPUT, TEXT_PRIMARY, 13f);
        LinearLayout.LayoutParams lpRand = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        lpRand.topMargin = dp(8);
        btnRandom.setLayoutParams(lpRand);
        btnRandom.setOnClickListener(v -> edtCode.setText(generateRandomCode()));
        form.addView(btnRandom);

        EditText edtAmount = createStyledInput("จำนวนเครดิต (บาท)", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        edtAmount.setText("100");
        addTopMargin(edtAmount, dp(10));
        form.addView(edtAmount);

        EditText edtMaxUses = createStyledInput("จำกัดจำนวนครั้งที่ใช้ได้", InputType.TYPE_CLASS_NUMBER);
        edtMaxUses.setText("1");
        addTopMargin(edtMaxUses, dp(8));
        form.addView(edtMaxUses);

        EditText edtTargetEmail = createStyledInput("เจาะจงอีเมลลูกค้า (เว้นว่าง = ทั่วไป)", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        addTopMargin(edtTargetEmail, dp(8));
        form.addView(edtTargetEmail);

        EditText edtNote = createStyledInput("หมายเหตุ (เช่น ชดเชยเติมเครดิตไม่เข้า)", InputType.TYPE_CLASS_TEXT);
        addTopMargin(edtNote, dp(8));
        form.addView(edtNote);

        new AlertDialog.Builder(activity)
                .setTitle("สร้างโค้ดเครดิตใหม่")
                .setView(form)
                .setPositiveButton("สร้างโค้ด", (d, w) -> {
                    String code = edtCode.getText().toString().trim().toUpperCase().replaceAll("[^A-Z0-9_-]", "");
                    if (code.isEmpty()) {
                        code = generateRandomCode();
                    }

                    double amount = 0;
                    try {
                        amount = Double.parseDouble(edtAmount.getText().toString().trim());
                    } catch (Exception ignored) {
                    }
                    if (amount <= 0) {
                        Toast.makeText(activity, "กรุณาระบุจำนวนเครดิตมากกว่า 0", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    int maxUses = 1;
                    try {
                        maxUses = Math.max(1, Integer.parseInt(edtMaxUses.getText().toString().trim()));
                    } catch (Exception ignored) {
                    }

                    String targetEmail = edtTargetEmail.getText().toString().trim().toLowerCase();
                    String note = edtNote.getText().toString().trim();
                    if (note.isEmpty()) {
                        note = targetEmail.isEmpty() ? "โค้ดโปรโมชั่น" : "ชดเชยเติมเครดิตไม่เข้า";
                    }

                    createPromoCode(code, amount, maxUses, targetEmail.isEmpty() ? null : targetEmail, note, targetListContainer);
                })
                .setNegativeButton("ยกเลิก", null)
                .show();
    }

    private String generateRandomCode() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder("SVPN-");
        for (int i = 0; i < 6; i++) {
            sb.append(chars.charAt(random.nextInt(chars.length())));
        }
        return sb.toString();
    }

    private void createPromoCode(
            String code,
            double amount,
            int maxUses,
            String targetEmail,
            String note,
            LinearLayout targetListContainer
    ) {
        try {
            JSONObject body = new JSONObject();
            body.put("code", code);
            body.put("amount", amount);
            body.put("max_uses", maxUses);
            body.put("target_email", targetEmail != null ? targetEmail : JSONObject.NULL);
            body.put("note", note);
            body.put("used_by", new JSONArray());
            body.put("disabled", false);

            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/promo_codes?on_conflict=code",
                    "POST",
                    body,
                    "resolution=merge-duplicates,return=representation",
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                        if (err != null) {
                            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + err.getMessage(), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (status >= 200 && status < 300) {
                            copyToClipboard(code);
                            Toast.makeText(activity, "สร้างโค้ด " + code + " สำเร็จ (คัดลอกโค้ดแล้ว)", Toast.LENGTH_LONG).show();
                            if (targetListContainer != null) {
                                loadPromoCodes(targetListContainer);
                            }
                        } else {
                            Toast.makeText(activity, "สร้างโค้ดไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp), Toast.LENGTH_LONG).show();
                        }
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void loadPromoCodes(LinearLayout targetListContainer) {
        if (targetListContainer == null) return;
        targetListContainer.removeAllViews();

        TextView tvLoading = new TextView(activity);
        tvLoading.setText("กำลังโหลดรายการโค้ด...");
        tvLoading.setTextColor(Color.parseColor(TEXT_SECONDARY));
        tvLoading.setPadding(dp(4), dp(8), dp(4), dp(8));
        targetListContainer.addView(tvLoading);

        SupabaseAdminClient.requestAsync(
                webView,
                SupabaseAdminClient.SUPABASE_URL + "/rest/v1/promo_codes?select=*&order=created_at.desc&limit=30",
                "GET",
                null,
                null,
                (status, resp, err) -> activity.runOnUiThread(() -> {
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                    targetListContainer.removeAllViews();
                    if (err != null) {
                        addStatusMessage(targetListContainer, "เกิดข้อผิดพลาด: " + err.getMessage(), "#FCA5A5");
                        return;
                    }
                    if (status < 200 || status >= 300) {
                        addStatusMessage(targetListContainer,
                                "โหลดรายการโค้ดไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp),
                                "#FCA5A5");
                        return;
                    }

                    try {
                        JSONArray arr = new JSONArray(resp);
                        List<JSONObject> items = new ArrayList<>();
                        for (int i = 0; i < arr.length(); i++) {
                            items.add(arr.getJSONObject(i));
                        }

                        if (items.isEmpty()) {
                            addStatusMessage(targetListContainer, "ยังไม่มีโค้ดในระบบ", TEXT_SECONDARY);
                            return;
                        }

                        for (JSONObject row : items) {
                            String code = row.optString("code", "");
                            double amount = row.optDouble("amount", 0);
                            int maxUses = row.optInt("max_uses", 1);
                            JSONArray usedBy = row.optJSONArray("used_by");
                            int usedCount = usedBy != null ? usedBy.length() : 0;
                            String targetEmail = row.isNull("target_email") ? "ทั่วไป" : row.optString("target_email", "ทั่วไป");
                            String note = row.optString("note", "");
                            boolean disabled = row.optBoolean("disabled", false);

                            LinearLayout card = new LinearLayout(activity);
                            card.setOrientation(LinearLayout.VERTICAL);
                            int p = dp(12);
                            card.setPadding(p, p, p, p);
                            card.setBackground(createCardBackground(disabled));
                            LinearLayout.LayoutParams lpCard = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT
                            );
                            lpCard.bottomMargin = dp(10);
                            card.setLayoutParams(lpCard);

                            TextView tvCodeTitle = new TextView(activity);
                            tvCodeTitle.setText(code + "  •  ฿" + amount + "  (" + usedCount + "/" + maxUses + ")");
                            tvCodeTitle.setTextColor(Color.parseColor(TEXT_PRIMARY));
                            tvCodeTitle.setTextSize(15f);
                            tvCodeTitle.setTypeface(null, Typeface.BOLD);
                            card.addView(tvCodeTitle);

                            TextView tvBadge = new TextView(activity);
                            tvBadge.setText(disabled ? "ปิดใช้งานอยู่" : "พร้อมใช้งาน");
                            tvBadge.setTextColor(Color.parseColor(disabled ? "#FCA5A5" : "#6EE7B7"));
                            tvBadge.setTextSize(11f);
                            tvBadge.setTypeface(null, Typeface.BOLD);
                            LinearLayout.LayoutParams lpBadge = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.WRAP_CONTENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT
                            );
                            lpBadge.topMargin = dp(4);
                            tvBadge.setLayoutParams(lpBadge);
                            card.addView(tvBadge);

                            TextView tvSub = new TextView(activity);
                            tvSub.setText("สิทธิ์: " + targetEmail + (note.isEmpty() ? "" : "\nหมายเหตุ: " + note));
                            tvSub.setTextSize(12f);
                            tvSub.setTextColor(Color.parseColor("#CBD5E1"));
                            LinearLayout.LayoutParams lpSub = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT
                            );
                            lpSub.topMargin = dp(6);
                            tvSub.setLayoutParams(lpSub);
                            card.addView(tvSub);

                            LinearLayout actions = new LinearLayout(activity);
                            actions.setOrientation(LinearLayout.HORIZONTAL);
                            LinearLayout.LayoutParams lpAct = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT
                            );
                            lpAct.topMargin = dp(10);
                            actions.setLayoutParams(lpAct);

                            Button btnCopy = createActionButton("คัดลอก", BG_INPUT, TEXT_PRIMARY, 12f);
                            LinearLayout.LayoutParams lpCopy = new LinearLayout.LayoutParams(0, dp(38), 1f);
                            lpCopy.rightMargin = dp(6);
                            btnCopy.setLayoutParams(lpCopy);
                            btnCopy.setOnClickListener(v -> {
                                copyToClipboard(code);
                                Toast.makeText(activity, "คัดลอกโค้ด " + code + " แล้ว", Toast.LENGTH_SHORT).show();
                            });
                            actions.addView(btnCopy);

                            Button btnToggle = createActionButton(
                                    disabled ? "เปิดใช้" : "ปิดใช้",
                                    disabled ? ACCENT_BLUE : ACCENT_AMBER,
                                    TEXT_PRIMARY,
                                    12f
                            );
                            LinearLayout.LayoutParams lpToggle = new LinearLayout.LayoutParams(0, dp(38), 1f);
                            lpToggle.leftMargin = dp(3);
                            lpToggle.rightMargin = dp(3);
                            btnToggle.setLayoutParams(lpToggle);
                            btnToggle.setOnClickListener(v -> toggleDisabled(code, !disabled, targetListContainer));
                            actions.addView(btnToggle);

                            Button btnDel = createActionButton("ลบ", ACCENT_RED, TEXT_PRIMARY, 12f);
                            LinearLayout.LayoutParams lpDel = new LinearLayout.LayoutParams(0, dp(38), 1f);
                            lpDel.leftMargin = dp(6);
                            btnDel.setLayoutParams(lpDel);
                            btnDel.setOnClickListener(v -> deleteCode(code, targetListContainer));
                            actions.addView(btnDel);

                            card.addView(actions);
                            targetListContainer.addView(card);
                        }
                    } catch (Exception e) {
                        addStatusMessage(targetListContainer, "เกิดข้อผิดพลาดในการอ่านข้อมูล: " + e.getMessage(), "#FCA5A5");
                    }
                })
        );
    }

    private void toggleDisabled(String code, boolean nextDisabled, LinearLayout targetListContainer) {
        try {
            String encodedCode = URLEncoder.encode(code, "UTF-8");
            JSONObject body = new JSONObject();
            body.put("disabled", nextDisabled);

            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/promo_codes?code=eq." + encodedCode,
                    "PATCH",
                    body,
                    "return=representation",
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                        if (err != null) {
                            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + err.getMessage(), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (status >= 200 && status < 300) {
                            Toast.makeText(activity, (nextDisabled ? "ปิดใช้งาน " : "เปิดใช้งาน ") + code + " แล้ว", Toast.LENGTH_SHORT).show();
                            loadPromoCodes(targetListContainer);
                        } else {
                            Toast.makeText(activity, "อัปเดตสถานะไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp), Toast.LENGTH_LONG).show();
                        }
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void deleteCode(String code, LinearLayout targetListContainer) {
        new AlertDialog.Builder(activity)
                .setTitle("ยืนยันการลบโค้ด")
                .setMessage("ต้องการลบโค้ด " + code + " ใช่หรือไม่?")
                .setPositiveButton("ลบ", (d, w) -> {
                    try {
                        String encodedCode = URLEncoder.encode(code, "UTF-8");
                        SupabaseAdminClient.requestAsync(
                                webView,
                                SupabaseAdminClient.SUPABASE_URL + "/rest/v1/promo_codes?code=eq." + encodedCode,
                                "DELETE",
                                null,
                                null,
                                (status, resp, err) -> activity.runOnUiThread(() -> {
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                                    if (err != null) {
                                        Toast.makeText(activity, "เกิดข้อผิดพลาด: " + err.getMessage(), Toast.LENGTH_SHORT).show();
                                        return;
                                    }
                                    if (status >= 200 && status < 300) {
                                        Toast.makeText(activity, "ลบโค้ด " + code + " แล้ว", Toast.LENGTH_SHORT).show();
                                        loadPromoCodes(targetListContainer);
                                    } else {
                                        Toast.makeText(activity, "ลบโค้ดไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp), Toast.LENGTH_LONG).show();
                                    }
                                })
                        );
                    } catch (Exception e) {
                        Toast.makeText(activity, "เกิดข้อผิดพลาด: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("ยกเลิก", null)
                .show();
    }

    private EditText createStyledInput(String hint, int inputType) {
        EditText editText = new EditText(activity);
        editText.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        editText.setHint(hint);
        editText.setInputType(inputType);
        editText.setTextColor(Color.parseColor(TEXT_PRIMARY));
        editText.setHintTextColor(Color.parseColor(TEXT_SECONDARY));
        editText.setTextSize(14f);
        editText.setPadding(dp(12), 0, dp(12), 0);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(BG_INPUT));
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), Color.parseColor(BORDER_SUBTLE));
        editText.setBackground(bg);
        return editText;
    }

    private Button createActionButton(String text, String bgHex, String textHex, float textSizeSp) {
        Button button = new Button(activity);
        button.setText(text);
        button.setTextColor(Color.parseColor(textHex));
        button.setTextSize(textSizeSp);
        button.setAllCaps(false);
        button.setPadding(dp(10), 0, dp(10), 0);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(dp(10));
        button.setBackground(bg);
        return button;
    }

    private GradientDrawable createCardBackground(boolean disabled) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(BG_CARD));
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), Color.parseColor(disabled ? "#7F1D1D" : BORDER_SUBTLE));
        return bg;
    }

    private void addTopMargin(View view, int topPx) {
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) lp).topMargin = topPx;
            view.setLayoutParams(lp);
        }
    }

    private void addStatusMessage(LinearLayout container, String message, String colorHex) {
        TextView tv = new TextView(activity);
        tv.setText(message);
        tv.setTextColor(Color.parseColor(colorHex));
        tv.setTextSize(13f);
        tv.setPadding(dp(4), dp(8), dp(4), dp(8));
        container.addView(tv);
    }

    private void copyToClipboard(String text) {
        ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("promo_code", text));
        }
    }

    private int dp(int value) {
        return Math.max(1, Math.round(value * activity.getResources().getDisplayMetrics().density));
    }
}
