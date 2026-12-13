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
import android.widget.EditText;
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

public class SupportChatManager {

    private static final List<String> TABLE_CANDIDATES = Arrays.asList(
            "support_messages",
            "chat_messages",
            "support_chats",
            "chat_rooms",
            "support_tickets",
            "tickets"
    );

    private final Activity activity;
    private final WebView webView;
    private View panelView;

    private String resolvedTable = null;
    private String selectedTicketOrUserId = "";
    private String selectedSubject = "";
    private LinearLayout activeListContainer = null;
    private EditText activeReplyInput = null;
    private JSONArray latestRawRows = new JSONArray();

    public SupportChatManager(Activity activity, WebView webView) {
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
        activeListContainer = null;
        activeReplyInput = null;
    }

    public void showFullScreenPanel() {
        closePanel();
        ViewGroup rootParent = activity.findViewById(android.R.id.content);
        if (rootParent == null) return;

        View view = LayoutInflater.from(activity).inflate(R.layout.panel_support_chat_fullscreen, rootParent, false);
        panelView = view;
        rootParent.addView(view);

        Button btnBack = view.findViewById(R.id.btnCloseSupportPanel);
        Button btnRefresh = view.findViewById(R.id.btnRefreshSupportRooms);
        LinearLayout listContainer = view.findViewById(R.id.supportRoomsListContainer);
        EditText edtQuickReply = view.findViewById(R.id.edtSupportQuickReply);
        Button btnSendQuick = view.findViewById(R.id.btnSendSupportQuickReply);

        activeListContainer = listContainer;
        activeReplyInput = edtQuickReply;

        if (btnBack != null) btnBack.setOnClickListener(v -> closePanel());
        if (btnRefresh != null) {
            btnRefresh.setOnClickListener(v -> {
                resolvedTable = null;
                loadRooms(listContainer);
            });
        }
        if (btnSendQuick != null) {
            btnSendQuick.setOnClickListener(v -> {
                String text = edtQuickReply != null ? edtQuickReply.getText().toString().trim() : "";
                if (text.isEmpty()) {
                    Toast.makeText(activity, "กรุณาพิมพ์ข้อความตอบกลับลูกค้า", Toast.LENGTH_SHORT).show();
                    return;
                }
                sendReplyToSelected(text, edtQuickReply, listContainer);
            });
        }

        loadRooms(listContainer);
    }

    public void showManagerDialog() {
        showFullScreenPanel();
    }

    private void loadRooms(LinearLayout container) {
        if (container == null) return;
        container.removeAllViews();
        addInfoText(container, "กำลังโหลดข้อความแชตลูกค้า...", "#94A3B8");

        if (resolvedTable != null) {
            fetchFromTable(resolvedTable, container);
            return;
        }
        tryTablesSequentially(0, container, null);
    }

    private void tryTablesSequentially(int index, LinearLayout container, String lastErr) {
        if (index >= TABLE_CANDIDATES.size()) {
            activity.runOnUiThread(() -> {
                container.removeAllViews();
                String msg = "ไม่พบตารางแชตใน Supabase (ตรวจสอบ support_messages, chat_messages, support_chats, chat_rooms, support_tickets)";
                if (lastErr != null && !lastErr.isEmpty()) {
                    msg += "\nรายละเอียด: " + lastErr;
                }
                addInfoText(container, msg, "#FCA5A5");
            });
            return;
        }

        String candidate = TABLE_CANDIDATES.get(index);
        String endpoint = SupabaseAdminClient.SUPABASE_URL + "/rest/v1/" + candidate + "?select=*&limit=100";

        SupabaseAdminClient.requestAsync(webView, endpoint, "GET", null, null, (status, resp, err) -> {
            if (err == null && status >= 200 && status < 300) {
                resolvedTable = candidate;
                activity.runOnUiThread(() -> renderRoomsResponse(candidate, resp, container));
            } else if (status == 404) {
                tryTablesSequentially(index + 1, container, SupabaseAdminClient.shortError(resp));
            } else {
                String detail = err != null ? err.getMessage() : ("HTTP " + status + ": " + SupabaseAdminClient.shortError(resp));
                tryTablesSequentially(index + 1, container, detail);
            }
        });
    }

    private void fetchFromTable(String tableName, LinearLayout container) {
        String endpoint = SupabaseAdminClient.SUPABASE_URL + "/rest/v1/" + tableName + "?select=*&limit=100";
        SupabaseAdminClient.requestAsync(webView, endpoint, "GET", null, null, (status, resp, err) ->
                activity.runOnUiThread(() -> {
                    if (err != null) {
                        container.removeAllViews();
                        addInfoText(container, "เกิดข้อผิดพลาด: " + err.getMessage(), "#FCA5A5");
                        return;
                    }
                    if (status < 200 || status >= 300) {
                        container.removeAllViews();
                        addInfoText(container, "โหลดแชตไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp), "#FCA5A5");
                        return;
                    }
                    renderRoomsResponse(tableName, resp, container);
                })
        );
    }

    private void renderRoomsResponse(String tableName, String resp, LinearLayout container) {
        container.removeAllViews();
        try {
            JSONArray arr = new JSONArray(resp);
            latestRawRows = arr;

            if (arr.length() == 0) {
                addInfoText(container, "ยังไม่มีข้อความแชตจากลูกค้าในตาราง " + tableName, "#94A3B8");
                return;
            }

            // Group rows by room/ticket/user if multiple messages exist per customer
            Map<String, List<JSONObject>> grouped = new HashMap<>();
            List<String> keysOrder = new ArrayList<>();

            for (int i = 0; i < arr.length(); i++) {
                JSONObject row = arr.getJSONObject(i);
                String groupKey = firstNonEmpty(row, "ticket_id", "room_id", "conversation_id", "user_id", "user_email", "email", "");
                if (groupKey.isEmpty()) {
                    groupKey = "row_" + i;
                }
                if (!grouped.containsKey(groupKey)) {
                    grouped.put(groupKey, new ArrayList<>());
                    keysOrder.add(groupKey);
                }
                grouped.get(groupKey).add(row);
            }

            if (selectedTicketOrUserId.isEmpty() && !keysOrder.isEmpty()) {
                selectedTicketOrUserId = keysOrder.get(0);
            }

            addSectionLabel(container, "ลูกค้า / ห้องแชต (" + keysOrder.size() + ") • เลือกห้องเพื่อตอบกลับ");

            for (String key : keysOrder) {
                List<JSONObject> msgs = grouped.get(key);
                JSONObject latest = msgs.get(msgs.size() - 1);

                String subject = firstNonEmpty(latest, "subject", "title", "user_email", "email", "user_id", key);
                String statusText = firstNonEmpty(latest, "status", "state", "open");
                String sender = firstNonEmpty(latest, "sender", "sender_role", "role", "");
                String msgText = firstNonEmpty(latest, "message", "body", "content", "last_message", "(ไม่มีข้อความ)");
                String timeVal = firstNonEmpty(latest, "created_at", "updated_at", "timestamp", "");

                boolean isSelected = key.equals(selectedTicketOrUserId);
                if (isSelected) {
                    selectedSubject = subject;
                }

                LinearLayout card = new LinearLayout(activity);
                card.setOrientation(LinearLayout.VERTICAL);
                int p = dp(12);
                card.setPadding(p, p, p, p);
                card.setBackground(createCardBg(
                        isSelected ? "#172554" : "#0F172A",
                        isSelected ? "#3B82F6" : "#1E293B",
                        10f
                ));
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
                tvTitle.setText(subject + (msgs.size() > 1 ? " (" + msgs.size() + " ข้อความ)" : ""));
                tvTitle.setTextSize(14f);
                tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);
                tvTitle.setTextColor(Color.WHITE);
                LinearLayout.LayoutParams lpTitle = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                tvTitle.setLayoutParams(lpTitle);
                topRow.addView(tvTitle);

                TextView tvBadge = new TextView(activity);
                tvBadge.setText(isSelected ? "กำลังเลือก" : statusText);
                tvBadge.setTextSize(11f);
                tvBadge.setTypeface(tvBadge.getTypeface(), Typeface.BOLD);
                tvBadge.setTextColor(isSelected ? Color.parseColor("#60A5FA") : Color.parseColor("#34D399"));
                topRow.addView(tvBadge);
                card.addView(topRow);

                // Show recent messages in this thread so admin sees what customer sent
                int startIdx = Math.max(0, msgs.size() - 4);
                for (int m = startIdx; m < msgs.size(); m++) {
                    JSONObject item = msgs.get(m);
                    String who = firstNonEmpty(item, "sender", "sender_role", "role", "ลูกค้า");
                    boolean isAdminMsg = "admin".equalsIgnoreCase(who) || "staff".equalsIgnoreCase(who) || "assistant".equalsIgnoreCase(who);
                    String bodyStr = firstNonEmpty(item, "message", "body", "content", "last_message", "");
                    String atStr = firstNonEmpty(item, "created_at", "timestamp", "");

                    TextView bubble = new TextView(activity);
                    String prefix = isAdminMsg ? "แอดมิน: " : "ลูกค้า: ";
                    bubble.setText(prefix + bodyStr + (!atStr.isEmpty() ? "\n" + atStr : ""));
                    bubble.setTextSize(12.5f);
                    bubble.setTextColor(isAdminMsg ? Color.parseColor("#A7F3D0") : Color.parseColor("#F8FAFC"));
                    int bp = dp(8);
                    bubble.setPadding(bp, bp, bp, bp);
                    bubble.setBackground(createCardBg(
                            isAdminMsg ? "#064E3B" : "#1E293B",
                            isAdminMsg ? "#059669" : "#334155",
                            8f
                    ));
                    LinearLayout.LayoutParams lpBubble = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    lpBubble.topMargin = dp(6);
                    bubble.setLayoutParams(lpBubble);
                    card.addView(bubble);
                }

                card.setOnClickListener(v -> {
                    selectedTicketOrUserId = key;
                    selectedSubject = subject;
                    if (activeReplyInput != null) {
                        activeReplyInput.setHint("ตอบกลับ " + subject + "...");
                    }
                    renderRoomsResponse(tableName, resp, container);
                });

                container.addView(card);
            }

            if (activeReplyInput != null && !selectedSubject.isEmpty()) {
                activeReplyInput.setHint("ตอบกลับ " + selectedSubject + "...");
            }
        } catch (Exception e) {
            addInfoText(container, "อ่านข้อความแชตไม่สำเร็จ: " + e.getMessage(), "#FCA5A5");
        }
    }

    private void sendReplyToSelected(String message, EditText inputField, LinearLayout container) {
        String table = resolvedTable != null ? resolvedTable : "support_messages";

        try {
            JSONObject sample = latestRawRows.length() > 0 ? latestRawRows.getJSONObject(0) : null;
            String msgCol = "message";
            if (sample != null) {
                if (sample.has("message")) msgCol = "message";
                else if (sample.has("body")) msgCol = "body";
                else if (sample.has("content")) msgCol = "content";
                else if (sample.has("last_message")) msgCol = "last_message";
            }

            JSONObject body = new JSONObject();
            body.put(msgCol, message);

            if (sample != null) {
                if (sample.has("sender")) body.put("sender", "admin");
                if (sample.has("sender_role")) body.put("sender_role", "admin");
                if (sample.has("role")) body.put("role", "admin");
                if (sample.has("ticket_id") && !selectedTicketOrUserId.isEmpty() && !selectedTicketOrUserId.startsWith("row_")) {
                    body.put("ticket_id", selectedTicketOrUserId);
                } else if (sample.has("room_id") && !selectedTicketOrUserId.isEmpty() && !selectedTicketOrUserId.startsWith("row_")) {
                    body.put("room_id", selectedTicketOrUserId);
                } else if (sample.has("user_id") && !selectedTicketOrUserId.isEmpty() && !selectedTicketOrUserId.startsWith("row_")) {
                    body.put("user_id", selectedTicketOrUserId);
                }
            }

            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/" + table,
                    "POST",
                    body,
                    "return=representation",
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                        if (err != null) {
                            Toast.makeText(activity, "ส่งข้อความไม่สำเร็จ: " + err.getMessage(), Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (status >= 200 && status < 300) {
                            if (inputField != null) inputField.setText("");
                            Toast.makeText(activity, "ส่งข้อความตอบกลับแล้ว", Toast.LENGTH_SHORT).show();
                            loadRooms(container);
                        } else {
                            Toast.makeText(activity, "ส่งข้อความไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp), Toast.LENGTH_LONG).show();
                        }
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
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

    private void addInfoText(LinearLayout container, String text, String colorHex) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(Color.parseColor(colorHex));
        container.addView(tv);
    }

    private int dp(int value) {
        return Math.max(1, Math.round(value * activity.getResources().getDisplayMetrics().density));
    }
}
