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

import com.dev.ministudio.auth.AdminSessionManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Live Support admin UI — uses support_threads + support_messages schema
 * and send_support_message RPC (see support-chat.sql).
 */
public class SupportChatManager {

    private final Activity activity;
    private final WebView webView;
    private View panelView;

    private long selectedThreadId = -1;
    private String selectedLabel = "";
    private LinearLayout activeListContainer = null;
    private EditText activeReplyInput = null;

    private final Map<String, String> emailByUserId = new HashMap<>();
    private JSONArray latestThreads = new JSONArray();
    private final Map<Long, JSONArray> messagesByThread = new HashMap<>();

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
            btnRefresh.setOnClickListener(v -> loadThreads(listContainer));
        }
        if (btnSendQuick != null) {
            btnSendQuick.setOnClickListener(v -> {
                String text = edtQuickReply != null ? edtQuickReply.getText().toString().trim() : "";
                if (text.isEmpty()) {
                    Toast.makeText(activity, "กรุณาพิมพ์ข้อความตอบกลับลูกค้า", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (selectedThreadId <= 0) {
                    Toast.makeText(activity, "เลือกห้องแชตก่อนส่งข้อความ", Toast.LENGTH_SHORT).show();
                    return;
                }
                sendReply(selectedThreadId, text, edtQuickReply, listContainer);
            });
        }

        loadThreads(listContainer);
    }

    public void showManagerDialog() {
        showFullScreenPanel();
    }

    private void loadThreads(LinearLayout container) {
        if (container == null) return;
        container.removeAllViews();
        addInfoText(container, "กำลังโหลดห้องแชต...", "#94A3B8");

        // Prefetch profile emails for labels
        String profilesUrl = SupabaseAdminClient.SUPABASE_URL + "/rest/v1/profiles?select=id,email&limit=200";
        SupabaseAdminClient.requestAsync(webView, profilesUrl, "GET", null, null, (ps, pr, pe) -> {
            emailByUserId.clear();
            if (pe == null && ps >= 200 && ps < 300 && pr != null) {
                try {
                    JSONArray arr = new JSONArray(pr);
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject p = arr.getJSONObject(i);
                        String id = p.optString("id", "");
                        String email = p.optString("email", "");
                        if (!id.isEmpty() && !email.isEmpty()) {
                            emailByUserId.put(id, email);
                        }
                    }
                } catch (Exception ignored) {
                }
            }

            String threadsUrl = SupabaseAdminClient.SUPABASE_URL
                    + "/rest/v1/support_threads?select=*&order=last_message_at.desc&limit=50";
            SupabaseAdminClient.requestAsync(webView, threadsUrl, "GET", null, null, (status, resp, err) ->
                    activity.runOnUiThread(() -> {
                        container.removeAllViews();
                        if (err != null) {
                            addInfoText(container, "เกิดข้อผิดพลาด: " + err.getMessage(), "#FCA5A5");
                            return;
                        }
                        if (status < 200 || status >= 300) {
                            addInfoText(container,
                                    "โหลดห้องแชตไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp),
                                    "#FCA5A5");
                            return;
                        }
                        try {
                            latestThreads = new JSONArray(resp);
                            if (latestThreads.length() == 0) {
                                addInfoText(container, "ยังไม่มีห้องแชตจากลูกค้า", "#94A3B8");
                                return;
                            }
                            if (selectedThreadId <= 0) {
                                selectedThreadId = latestThreads.getJSONObject(0).optLong("id", -1);
                            }
                            // Load messages for selected thread, then render
                            loadMessagesThenRender(container);
                        } catch (Exception e) {
                            addInfoText(container, "อ่านข้อมูลห้องแชตไม่สำเร็จ: " + e.getMessage(), "#FCA5A5");
                        }
                    })
            );
        });
    }

    private void loadMessagesThenRender(LinearLayout container) {
        if (selectedThreadId <= 0) {
            renderThreadList(container);
            return;
        }
        String url = SupabaseAdminClient.SUPABASE_URL
                + "/rest/v1/support_messages?thread_id=eq." + selectedThreadId
                + "&select=*&order=created_at.asc&limit=100";
        SupabaseAdminClient.requestAsync(webView, url, "GET", null, null, (status, resp, err) ->
                activity.runOnUiThread(() -> {
                    if (err == null && status >= 200 && status < 300 && resp != null) {
                        try {
                            messagesByThread.put(selectedThreadId, new JSONArray(resp));
                        } catch (Exception ignored) {
                            messagesByThread.put(selectedThreadId, new JSONArray());
                        }
                    } else {
                        messagesByThread.put(selectedThreadId, new JSONArray());
                    }
                    // mark admin read (best-effort)
                    markAdminRead(selectedThreadId);
                    renderThreadList(container);
                })
        );
    }

    private void markAdminRead(long threadId) {
        if (threadId <= 0) return;
        try {
            JSONObject body = new JSONObject();
            body.put("p_thread_id", threadId);
            body.put("p_as_admin", true);
            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/rpc/mark_support_read",
                    "POST",
                    body,
                    null,
                    (s, r, e) -> { /* ignore */ }
            );
        } catch (Exception ignored) {
        }
    }

    private void renderThreadList(LinearLayout container) {
        container.removeAllViews();
        try {
            addSectionLabel(container, "ลูกค้า / ห้องแชต (" + latestThreads.length() + ") • เลือกห้องเพื่อตอบกลับ");

            for (int i = 0; i < latestThreads.length(); i++) {
                JSONObject thread = latestThreads.getJSONObject(i);
                long threadId = thread.optLong("id", -1);
                String userId = thread.optString("user_id", "");
                String email = emailByUserId.getOrDefault(userId, userId.isEmpty() ? ("#" + threadId) : userId);
                String status = thread.optString("status", "open");
                String preview = thread.optString("last_message_preview", "");
                String lastAt = thread.optString("last_message_at", "");
                int adminUnread = thread.optInt("admin_unread", 0);

                boolean isSelected = threadId == selectedThreadId;
                if (isSelected) {
                    selectedLabel = email;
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

                TextView tvTitle = new TextView(activity);
                String title = email;
                if (adminUnread > 0) {
                    title = "(" + adminUnread + ") " + title;
                }
                tvTitle.setText(title);
                tvTitle.setTextSize(13f);
                tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);
                tvTitle.setTextColor(Color.WHITE);
                LinearLayout.LayoutParams lpTitle = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                tvTitle.setLayoutParams(lpTitle);
                topRow.addView(tvTitle);

                TextView tvStatus = new TextView(activity);
                tvStatus.setText(status);
                tvStatus.setTextSize(11f);
                tvStatus.setTextColor(Color.parseColor("#94A3B8"));
                topRow.addView(tvStatus);
                card.addView(topRow);

                if (!preview.isEmpty()) {
                    TextView tvPrev = new TextView(activity);
                    tvPrev.setText(preview);
                    tvPrev.setTextSize(12f);
                    tvPrev.setTextColor(Color.parseColor("#CBD5E1"));
                    LinearLayout.LayoutParams lpPrev = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    lpPrev.topMargin = dp(4);
                    tvPrev.setLayoutParams(lpPrev);
                    card.addView(tvPrev);
                }

                if (!lastAt.isEmpty()) {
                    TextView tvTime = new TextView(activity);
                    tvTime.setText(lastAt);
                    tvTime.setTextSize(11f);
                    tvTime.setTextColor(Color.parseColor("#64748B"));
                    LinearLayout.LayoutParams lpTime = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    lpTime.topMargin = dp(2);
                    tvTime.setLayoutParams(lpTime);
                    card.addView(tvTime);
                }

                // Show recent messages when selected
                if (isSelected) {
                    JSONArray msgs = messagesByThread.get(selectedThreadId);
                    if (msgs != null && msgs.length() > 0) {
                        int start = Math.max(0, msgs.length() - 8);
                        for (int m = start; m < msgs.length(); m++) {
                            JSONObject msg = msgs.getJSONObject(m);
                            String role = msg.optString("sender_role", "customer");
                            String body = msg.optString("body", "");
                            String created = msg.optString("created_at", "");
                            boolean isAdmin = "admin".equalsIgnoreCase(role);

                            TextView bubble = new TextView(activity);
                            bubble.setText((isAdmin ? "แอดมิน: " : "ลูกค้า: ") + body
                                    + (created.isEmpty() ? "" : "\n" + created));
                            bubble.setTextSize(12f);
                            bubble.setTextColor(Color.WHITE);
                            int bp = dp(8);
                            bubble.setPadding(bp, bp, bp, bp);
                            bubble.setBackground(createCardBg(
                                    isAdmin ? "#065F46" : "#1E293B",
                                    isAdmin ? "#10B981" : "#334155",
                                    8f
                            ));
                            LinearLayout.LayoutParams lpBubble = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            lpBubble.topMargin = dp(6);
                            bubble.setLayoutParams(lpBubble);
                            card.addView(bubble);
                        }
                    } else {
                        TextView empty = new TextView(activity);
                        empty.setText("ยังไม่มีข้อความในห้องนี้");
                        empty.setTextSize(12f);
                        empty.setTextColor(Color.parseColor("#64748B"));
                        LinearLayout.LayoutParams lpEmpty = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        lpEmpty.topMargin = dp(6);
                        empty.setLayoutParams(lpEmpty);
                        card.addView(empty);
                    }
                }

                final long tid = threadId;
                final String label = email;
                card.setOnClickListener(v -> {
                    selectedThreadId = tid;
                    selectedLabel = label;
                    if (activeReplyInput != null) {
                        activeReplyInput.setHint("ตอบกลับ " + label + "...");
                    }
                    loadMessagesThenRender(container);
                });

                container.addView(card);
            }

            if (activeReplyInput != null && !selectedLabel.isEmpty()) {
                activeReplyInput.setHint("ตอบกลับ " + selectedLabel + "...");
            }
        } catch (Exception e) {
            addInfoText(container, "แสดงห้องแชตไม่สำเร็จ: " + e.getMessage(), "#FCA5A5");
        }
    }

    private void sendReply(long threadId, String message, EditText inputField, LinearLayout container) {
        try {
            JSONObject body = new JSONObject();
            body.put("p_thread_id", threadId);
            body.put("p_body", message);
            body.put("p_image_url", JSONObject.NULL);

            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/rpc/send_support_message",
                    "POST",
                    body,
                    null,
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                        if (err != null) {
                            Toast.makeText(activity, "ส่งข้อความไม่สำเร็จ: " + err.getMessage(), Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (status == 401 || status == 403) {
                            Toast.makeText(activity,
                                    "ไม่มีสิทธิ์ส่งข้อความ (HTTP " + status + "): ต้องล็อกอิน admin",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (status < 200 || status >= 300) {
                            Toast.makeText(activity,
                                    "ส่งข้อความไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        try {
                            JSONObject result = new JSONObject(resp);
                            if (!result.optBoolean("ok", true) && result.has("message")) {
                                Toast.makeText(activity, result.optString("message", "ส่งไม่สำเร็จ"), Toast.LENGTH_LONG).show();
                                return;
                            }
                        } catch (Exception ignored) {
                        }
                        if (inputField != null) inputField.setText("");
                        Toast.makeText(activity, "ส่งข้อความตอบกลับแล้ว", Toast.LENGTH_SHORT).show();
                        loadThreads(container);
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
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

    private void addInfoText(LinearLayout container, String text, String colorHex) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextSize(13f);
        tv.setTextColor(Color.parseColor(colorHex));
        container.addView(tv);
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
