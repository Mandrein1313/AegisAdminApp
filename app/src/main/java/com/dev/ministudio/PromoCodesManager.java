package com.dev.ministudio;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.text.InputType;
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

    private final Activity activity;
    private final WebView webView;

    public PromoCodesManager(Activity activity, WebView webView) {
        this.activity = activity;
        this.webView = webView;
    }

    public void showManagerDialog() {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);

        TextView tvInfo = new TextView(activity);
        tvInfo.setText("สร้างโค้ดลงตาราง promo_codes และดูรายการโค้ดล่าสุด");
        tvInfo.setTextSize(12f);
        root.addView(tvInfo);

        Button btnCreate = new Button(activity);
        btnCreate.setText("+ สร้างโค้ดเครดิตใหม่");
        LinearLayout.LayoutParams lpCreate = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpCreate.topMargin = dp(10);
        btnCreate.setLayoutParams(lpCreate);
        root.addView(btnCreate);

        Button btnRefresh = new Button(activity);
        btnRefresh.setText("รีเฟรชรายการโค้ด");
        LinearLayout.LayoutParams lpRef = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpRef.topMargin = dp(6);
        root.addView(btnRefresh);

        LinearLayout listContainer = new LinearLayout(activity);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lpList = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpList.topMargin = dp(12);
        listContainer.setLayoutParams(lpList);

        TextView tvLoading = new TextView(activity);
        tvLoading.setText("กำลังโหลดรายการโค้ด...");
        listContainer.addView(tvLoading);
        root.addView(listContainer);

        ScrollView scrollView = new ScrollView(activity);
        scrollView.addView(root);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("โค้ดเครดิต / โปรโมชั่น")
                .setView(scrollView)
                .setPositiveButton("ปิด", null)
                .create();

        btnCreate.setOnClickListener(v -> showCreateDialog(listContainer));
        btnRefresh.setOnClickListener(v -> loadPromoCodes(listContainer));

        dialog.show();
        loadPromoCodes(listContainer);
    }

    private void showCreateDialog(LinearLayout targetListContainer) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        form.setPadding(pad, pad, pad, pad);

        EditText edtCode = new EditText(activity);
        edtCode.setHint("รหัสโค้ด (เว้นว่างเพื่อสุ่ม เช่น SVPN-ABC123)");
        edtCode.setInputType(InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        form.addView(edtCode);

        Button btnRandom = new Button(activity);
        btnRandom.setText("สุ่มรหัสโค้ดอัตโนมัติ");
        btnRandom.setOnClickListener(v -> edtCode.setText(generateRandomCode()));
        form.addView(btnRandom);

        EditText edtAmount = new EditText(activity);
        edtAmount.setHint("จำนวนเครดิต (บาท)");
        edtAmount.setText("100");
        edtAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        form.addView(edtAmount);

        EditText edtMaxUses = new EditText(activity);
        edtMaxUses.setHint("จำกัดจำนวนครั้งที่ใช้ได้");
        edtMaxUses.setText("1");
        edtMaxUses.setInputType(InputType.TYPE_CLASS_NUMBER);
        form.addView(edtMaxUses);

        EditText edtTargetEmail = new EditText(activity);
        edtTargetEmail.setHint("เจาะจงอีเมลลูกค้า (เว้นว่าง = ทั่วไป)");
        edtTargetEmail.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        form.addView(edtTargetEmail);

        EditText edtNote = new EditText(activity);
        edtNote.setHint("หมายเหตุ (เช่น ชดเชยเติมเครดิตไม่เข้า)");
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
            LinearLayout listContainer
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
                        if (err != null) {
                            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + err.getMessage(), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (status >= 200 && status < 300) {
                            copyToClipboard(code);
                            Toast.makeText(activity, "สร้างโค้ด " + code + " สำเร็จ (คัดลอกโค้ดแล้ว)", Toast.LENGTH_LONG).show();
                            if (listContainer != null) {
                                loadPromoCodes(listContainer);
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

    private void loadPromoCodes(LinearLayout listContainer) {
        if (listContainer == null) return;
        listContainer.removeAllViews();
        TextView tvLoading = new TextView(activity);
        tvLoading.setText("กำลังโหลดรายการโค้ด...");
        listContainer.addView(tvLoading);

        SupabaseAdminClient.requestAsync(
                webView,
                SupabaseAdminClient.SUPABASE_URL + "/rest/v1/promo_codes?select=*&order=created_at.desc&limit=30",
                "GET",
                null,
                null,
                (status, resp, err) -> activity.runOnUiThread(() -> {
                    listContainer.removeAllViews();
                    if (err != null) {
                        TextView tvErr = new TextView(activity);
                        tvErr.setText("เกิดข้อผิดพลาด: " + err.getMessage());
                        listContainer.addView(tvErr);
                        return;
                    }
                    if (status < 200 || status >= 300) {
                        TextView tvErr = new TextView(activity);
                        tvErr.setText("โหลดรายการโค้ดไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp));
                        listContainer.addView(tvErr);
                        return;
                    }

                    try {
                        JSONArray arr = new JSONArray(resp);
                        List<JSONObject> items = new ArrayList<>();
                        for (int i = 0; i < arr.length(); i++) {
                            items.add(arr.getJSONObject(i));
                        }

                        if (items.isEmpty()) {
                            TextView tvEmpty = new TextView(activity);
                            tvEmpty.setText("ยังไม่มีโค้ดในระบบ");
                            listContainer.addView(tvEmpty);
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
                            int p = dp(10);
                            card.setPadding(p, p, p, p);
                            card.setBackgroundColor(Color.parseColor("#161E31"));
                            LinearLayout.LayoutParams lpCard = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            lpCard.bottomMargin = dp(8);
                            card.setLayoutParams(lpCard);

                            TextView tvTitle = new TextView(activity);
                            tvTitle.setText(code + "  •  ฿" + amount + "  (" + usedCount + "/" + maxUses + ")" + (disabled ? " [ปิดใช้งาน]" : " [ใช้งานได้]"));
                            tvTitle.setTextColor(disabled ? Color.parseColor("#FCA5A5") : Color.parseColor("#6EE7B7"));
                            card.addView(tvTitle);

                            TextView tvSub = new TextView(activity);
                            tvSub.setText("สิทธิ์: " + targetEmail + (note.isEmpty() ? "" : " | " + note));
                            tvSub.setTextSize(12f);
                            tvSub.setTextColor(Color.parseColor("#CBD5E1"));
                            card.addView(tvSub);

                            LinearLayout actions = new LinearLayout(activity);
                            actions.setOrientation(LinearLayout.HORIZONTAL);
                            LinearLayout.LayoutParams lpAct = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            lpAct.topMargin = dp(6);
                            actions.setLayoutParams(lpAct);

                            Button btnCopy = new Button(activity);
                            btnCopy.setText("คัดลอก");
                            btnCopy.setOnClickListener(v -> {
                                copyToClipboard(code);
                                Toast.makeText(activity, "คัดลอกโค้ด " + code + " แล้ว", Toast.LENGTH_SHORT).show();
                            });
                            actions.addView(btnCopy);

                            Button btnToggle = new Button(activity);
                            btnToggle.setText(disabled ? "เปิดใช้" : "ปิดใช้");
                            btnToggle.setOnClickListener(v -> toggleDisabled(code, !disabled, listContainer));
                            actions.addView(btnToggle);

                            Button btnDel = new Button(activity);
                            btnDel.setText("ลบ");
                            btnDel.setOnClickListener(v -> deleteCode(code, listContainer));
                            actions.addView(btnDel);

                            card.addView(actions);
                            listContainer.addView(card);
                        }
                    } catch (Exception e) {
                        TextView tvErr = new TextView(activity);
                        tvErr.setText("เกิดข้อผิดพลาดในการอ่านข้อมูล: " + e.getMessage());
                        listContainer.addView(tvErr);
                    }
                })
        );
    }

    private void toggleDisabled(String code, boolean nextDisabled, LinearLayout listContainer) {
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
                        if (err != null) {
                            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + err.getMessage(), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (status >= 200 && status < 300) {
                            Toast.makeText(activity, (nextDisabled ? "ปิดใช้งาน " : "เปิดใช้งาน ") + code + " แล้ว", Toast.LENGTH_SHORT).show();
                            loadPromoCodes(listContainer);
                        } else {
                            Toast.makeText(activity, "อัปเดตสถานะไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp), Toast.LENGTH_LONG).show();
                        }
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void deleteCode(String code, LinearLayout listContainer) {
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
                                    if (err != null) {
                                        Toast.makeText(activity, "เกิดข้อผิดพลาด: " + err.getMessage(), Toast.LENGTH_SHORT).show();
                                        return;
                                    }
                                    if (status >= 200 && status < 300) {
                                        Toast.makeText(activity, "ลบโค้ด " + code + " แล้ว", Toast.LENGTH_SHORT).show();
                                        loadPromoCodes(listContainer);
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
