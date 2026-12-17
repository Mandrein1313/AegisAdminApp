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
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Live Support admin UI
 * - ห้องแชต: รายชื่อกระชับ (อีเมล + ข้อความล่าสุด + เวลา)
 * - บทสนทนา: แสดงเฉพาะห้องที่เลือก เรียงเก่า→ใหม่ แยกฟองลูกค้า/แอดมิน
 */
public class SupportChatManager {

    private final Activity activity;
    private final WebView webView;
    private View panelView;

    private long selectedThreadId = -1;
    private final java.util.Map<Long, Long> locallyReadAtMs = new java.util.HashMap<>();
    private String selectedLabel = "";
    private LinearLayout activeListContainer = null;
    private EditText activeReplyInput = null;
    private String pendingImageDataUrl = null;
    public static final int REQ_PICK_SUPPORT_IMAGE = 9911;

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
            if (parent != null) parent.removeView(panelView);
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
        Button btnBackList = view.findViewById(R.id.btnBackToSupportList);
        Button btnRefreshChat = view.findViewById(R.id.btnRefreshSupportChat);
        LinearLayout listContainer = view.findViewById(R.id.supportRoomsListContainer);
        LinearLayout chatMessages = view.findViewById(R.id.supportChatMessagesContainer);
        EditText edtQuickReply = view.findViewById(R.id.edtSupportQuickReply);
        Button btnSendQuick = view.findViewById(R.id.btnSendSupportQuickReply);
        Button btnAttach = view.findViewById(R.id.btnAttachSupportImage);

        activeListContainer = listContainer;
        activeReplyInput = edtQuickReply;
        pendingImageDataUrl = null;
        selectedThreadId = -1;
        selectedLabel = "";
        showListPane();

        if (btnBack != null) btnBack.setOnClickListener(v -> closePanel());
        if (btnRefresh != null) btnRefresh.setOnClickListener(v -> loadThreads(listContainer));
        if (btnBackList != null) btnBackList.setOnClickListener(v -> {
            long was = selectedThreadId;
            if (was > 0) {
                locallyReadAtMs.put(was, System.currentTimeMillis());
                markAdminRead(was);
            }
            selectedThreadId = -1;
            selectedLabel = "";
            showListPane();
            loadThreads(listContainer);
        });
        if (btnRefreshChat != null) btnRefreshChat.setOnClickListener(v -> {
            if (selectedThreadId > 0) loadMessagesThenRender(listContainer);
        });
        if (btnAttach != null) {
            btnAttach.setOnClickListener(v -> {
                if (selectedThreadId <= 0) {
                    Toast.makeText(activity, "เปิดห้องแชทก่อน", Toast.LENGTH_SHORT).show();
                    return;
                }
                pickSupportImage();
            });
        }
        if (btnSendQuick != null) {
            btnSendQuick.setOnClickListener(v -> {
                if (selectedThreadId <= 0) {
                    Toast.makeText(activity, "เปิดห้องแชทก่อน", Toast.LENGTH_SHORT).show();
                    return;
                }
                String text = edtQuickReply != null && edtQuickReply.getText() != null
                        ? edtQuickReply.getText().toString().trim() : "";
                String img = pendingImageDataUrl;
                if (text.isEmpty() && (img == null || img.isEmpty())) {
                    Toast.makeText(activity, "พิมพ์ข้อความหรือแนบรูปก่อนส่ง", Toast.LENGTH_SHORT).show();
                    return;
                }
                sendReply(selectedThreadId, text, img, edtQuickReply, listContainer);
            });
        }

        loadThreads(listContainer);
    }

    private void showListPane() {
        if (panelView == null) return;
        View list = panelView.findViewById(R.id.supportListPane);
        View chat = panelView.findViewById(R.id.supportChatPane);
        if (list != null) list.setVisibility(View.VISIBLE);
        if (chat != null) chat.setVisibility(View.GONE);
    }

    private void showChatPane(String title) {
        if (panelView == null) return;
        View list = panelView.findViewById(R.id.supportListPane);
        View chat = panelView.findViewById(R.id.supportChatPane);
        if (list != null) list.setVisibility(View.GONE);
        if (chat != null) chat.setVisibility(View.VISIBLE);
        TextView tv = panelView.findViewById(R.id.tvSupportChatTitle);
        if (tv != null) tv.setText(title == null || title.isEmpty() ? "ห้องแชท" : title);
    }

    public void showManagerDialog() {
        showFullScreenPanel();
    }

    private void loadThreads(LinearLayout container) {
        if (container == null) return;
        container.removeAllViews();
        addInfoText(container, "กำลังโหลดห้องแชต...", "#94A3B8");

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
                        if (!id.isEmpty() && !email.isEmpty()) emailByUserId.put(id, email);
                    }
                } catch (Exception ignored) {
                }
            }

            String threadsUrl = SupabaseAdminClient.SUPABASE_URL
                    + "/rest/v1/support_threads?select=*,support_messages(sender_role,created_at)&support_messages.order=created_at.desc&support_messages.limit=1&order=last_message_at.desc&limit=50";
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
                                // sync badge = 0
                                if (activity instanceof MainActivity) {
                                    ((MainActivity) activity).refreshChatBadgeOnly();
                                }
                                return;
                            }
                            // โหมดรายชื่อ: ไม่เลือกห้องอัตโนมัติ และไม่ mark อ่าน
                            // เปิดห้องเมื่อผู้ใช้กดการ์ดเท่านั้น
                            if (selectedThreadId > 0) {
                                loadMessagesThenRender(container);
                            } else {
                                renderAll(container);
                                // sync จุดแดงกับรายชื่อที่เห็นจริง
                                syncNavBadgeFromList();
                            }
                        } catch (Exception e) {
                            addInfoText(container, "อ่านข้อมูลห้องแชตไม่สำเร็จ: " + e.getMessage(), "#FCA5A5");
                        }
                    })
            );
        });
    }

    private void loadMessagesThenRender(LinearLayout container) {
        if (selectedThreadId <= 0) {
            renderAll(container);
            return;
        }
        String url = SupabaseAdminClient.SUPABASE_URL
                + "/rest/v1/support_messages?thread_id=eq." + selectedThreadId
                + "&select=*&order=created_at.asc&limit=200";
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
                    markAdminRead(selectedThreadId);
                    renderAll(container);
                })
        );
    }

    private void markAdminRead(long threadId) {
        if (threadId <= 0) return;
        try {
            locallyReadAtMs.put(threadId, System.currentTimeMillis());
            // เคลียร์ unread ในหน่วยความจำทันที เพื่อ UI รายชื่อ
            if (latestThreads != null) {
                for (int i = 0; i < latestThreads.length(); i++) {
                    try {
                        JSONObject th = latestThreads.getJSONObject(i);
                        if (th.optLong("id", -1) == threadId) {
                            th.put("admin_unread", 0);
                            break;
                        }
                    } catch (Exception ignored) {
                    }
                }
            }
            JSONObject body = new JSONObject();
            body.put("p_thread_id", threadId);
            body.put("p_as_admin", true);
            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/rpc/mark_support_read",
                    "POST", body, null,
                    (s, r, e) -> activity.runOnUiThread(() -> {
                        // รีเฟรชจุดแดงแถบเมนู
                        if (activity instanceof MainActivity) {
                            ((MainActivity) activity).refreshChatBadgeOnly();
                        }
                    })
            );
        } catch (Exception ignored) {
        }
    }

    private void renderAll(LinearLayout container) {
        if (container == null) return;
        // ถ้าอยู่ในโหมดห้องแชท → วาดข้อความใน chat pane
        if (selectedThreadId > 0 && panelView != null) {
            View chatPane = panelView.findViewById(R.id.supportChatPane);
            if (chatPane != null && chatPane.getVisibility() == View.VISIBLE) {
                LinearLayout msgBox = panelView.findViewById(R.id.supportChatMessagesContainer);
                if (msgBox != null) {
                    try {
                        renderSelectedConversation(msgBox);
                    } catch (Exception e) {
                        msgBox.removeAllViews();
                        addInfoText(msgBox, "แสดงแชทไม่ได้: " + e.getMessage(), "#FCA5A5");
                    }
                }
                return;
            }
        }

        container.removeAllViews();
        if (latestThreads == null || latestThreads.length() == 0) {
            addInfoText(container, "ยังไม่มีห้องแชทจากลูกค้า", "#94A3B8");
            return;
        }

        addSectionLabel(container, "รายชื่อลูกค้า (" + latestThreads.length() + ")", 4);

        // เรียงห้องที่มีข้อความยังไม่อ่านขึ้นก่อน
        java.util.List<JSONObject> ordered = new java.util.ArrayList<>();
        for (int i = 0; i < latestThreads.length(); i++) {
            try { ordered.add(latestThreads.getJSONObject(i)); } catch (Exception ignored) {}
        }
        java.util.Collections.sort(ordered, (a, b) -> {
            int ua = a.optInt("admin_unread", 0);
            int ub = b.optInt("admin_unread", 0);
            if (ua > 0 && ub <= 0) return -1;
            if (ua <= 0 && ub > 0) return 1;
            return 0;
        });

        for (int i = 0; i < ordered.size(); i++) {
            try {
                JSONObject thread = ordered.get(i);
                long threadId = thread.optLong("id", -1);
                if (threadId <= 0) continue;

                String userId = thread.optString("user_id", "");
                String email = emailByUserId.containsKey(userId) ? emailByUserId.get(userId) : userId;
                if (email == null || email.isEmpty()) email = "ลูกค้า #" + threadId;
                String preview = thread.optString("last_message_preview", "");
                if (preview == null || preview.isEmpty()) preview = "แตะเพื่อเปิดแชท";
                String lastAt = formatTime(thread.optString("last_message_at", ""));
                String status = thread.optString("status", "open");
                int adminUnread = thread.optInt("admin_unread", 0);
                String lastRole = "";
                long lastMsgMs = 0L;
                try {
                    JSONArray msgs = thread.optJSONArray("support_messages");
                    if (msgs != null && msgs.length() > 0) {
                        JSONObject last = msgs.getJSONObject(0);
                        lastRole = last.optString("sender_role", "");
                        lastMsgMs = parseIsoToMs(last.optString("created_at", ""));
                    }
                } catch (Exception ignored) {
                }
                boolean lastFromCustomer = "customer".equalsIgnoreCase(lastRole) || "user".equalsIgnoreCase(lastRole);
                boolean lastFromAdmin = "admin".equalsIgnoreCase(lastRole) || "system".equalsIgnoreCase(lastRole);
                // ข้อความล่าสุดมาจากลูกค้า → ยังไม่อ่าน
                if (adminUnread <= 0 && lastFromCustomer) {
                    adminUnread = Math.max(1, adminUnread);
                }
                if (lastFromAdmin) {
                    adminUnread = 0;
                }
                // เคยอ่านแล้ว แต่มีข้อความลูกค้าใหม่หลังเวลาที่อ่าน → แสดงใหม่
                Long readAt = locallyReadAtMs.get(threadId);
                if (readAt != null) {
                    if (lastFromCustomer && lastMsgMs > readAt) {
                        locallyReadAtMs.remove(threadId);
                        adminUnread = Math.max(1, adminUnread);
                    } else if (!lastFromCustomer) {
                        adminUnread = 0;
                    } else {
                        // อ่านแล้ว และยังไม่มีข้อความใหม่
                        adminUnread = 0;
                    }
                }

                LinearLayout card = new LinearLayout(activity);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                int pad = dp(12);
                card.setPadding(pad, pad, pad, pad);
                card.setBackground(createCardBg("#111827", adminUnread > 0 ? "#D97706" : "#1E293B", 14f));
                LinearLayout.LayoutParams lpCard = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lpCard.bottomMargin = dp(8);
                card.setLayoutParams(lpCard);

                // avatar circle
                TextView av = new TextView(activity);
                String initial = email.length() > 0 ? email.substring(0, 1).toUpperCase() : "?";
                av.setText(initial);
                av.setGravity(Gravity.CENTER);
                av.setTextColor(Color.WHITE);
                av.setTextSize(16f);
                av.setTypeface(av.getTypeface(), Typeface.BOLD);
                GradientDrawable avBg = new GradientDrawable();
                avBg.setShape(GradientDrawable.OVAL);
                avBg.setColor(Color.parseColor("#2563EB"));
                av.setBackground(avBg);
                LinearLayout.LayoutParams lpAv = new LinearLayout.LayoutParams(dp(44), dp(44));
                lpAv.rightMargin = dp(12);
                av.setLayoutParams(lpAv);
                // จุดแดง unread
                if (adminUnread > 0) {
                    FrameLayout avWrap = new FrameLayout(activity);
                    avWrap.setLayoutParams(lpAv);
                    av.setLayoutParams(new FrameLayout.LayoutParams(dp(44), dp(44)));
                    avWrap.addView(av);
                    TextView dot = new TextView(activity);
                    dot.setText(adminUnread > 99 ? "99+" : String.valueOf(adminUnread));
                    dot.setTextSize(9f);
                    dot.setTextColor(Color.WHITE);
                    dot.setGravity(Gravity.CENTER);
                    GradientDrawable red = new GradientDrawable();
                    red.setShape(GradientDrawable.OVAL);
                    red.setColor(Color.parseColor("#EF4444"));
                    dot.setBackground(red);
                    FrameLayout.LayoutParams lpDot = new FrameLayout.LayoutParams(dp(18), dp(18));
                    lpDot.gravity = Gravity.TOP | Gravity.END;
                    dot.setLayoutParams(lpDot);
                    avWrap.addView(dot);
                    card.addView(avWrap);
                } else {
                    card.addView(av);
                }

                LinearLayout mid = new LinearLayout(activity);
                mid.setOrientation(LinearLayout.VERTICAL);
                mid.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                LinearLayout titleRow = new LinearLayout(activity);
                titleRow.setOrientation(LinearLayout.HORIZONTAL);
                titleRow.setGravity(Gravity.CENTER_VERTICAL);

                TextView tvTitle = new TextView(activity);
                tvTitle.setText(email);
                tvTitle.setTextColor(Color.WHITE);
                tvTitle.setTextSize(14f);
                tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);
                LinearLayout.LayoutParams lpTitle = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                tvTitle.setLayoutParams(lpTitle);
                titleRow.addView(tvTitle);

                if (adminUnread > 0) {
                    TextView tvNew = new TextView(activity);
                    tvNew.setText("ใหม่ " + (adminUnread > 99 ? "99+" : String.valueOf(adminUnread)));
                    tvNew.setTextSize(11f);
                    tvNew.setTypeface(tvNew.getTypeface(), Typeface.BOLD);
                    tvNew.setTextColor(Color.parseColor("#FEF3C7"));
                    tvNew.setPadding(dp(8), dp(3), dp(8), dp(3));
                    GradientDrawable newBg = new GradientDrawable();
                    newBg.setCornerRadius(dp(20));
                    newBg.setColor(Color.parseColor("#D97706"));
                    tvNew.setBackground(newBg);
                    titleRow.addView(tvNew);
                }
                mid.addView(titleRow);

                TextView tvPrev = new TextView(activity);
                tvPrev.setText(adminUnread > 0 ? ("• " + truncate(preview, 48)) : truncate(preview, 48));
                tvPrev.setTextColor(adminUnread > 0 ? Color.parseColor("#FDE68A") : Color.parseColor("#94A3B8"));
                tvPrev.setTextSize(12f);
                if (adminUnread > 0) tvPrev.setTypeface(tvPrev.getTypeface(), Typeface.BOLD);
                mid.addView(tvPrev);

                card.addView(mid);

                LinearLayout right = new LinearLayout(activity);
                right.setOrientation(LinearLayout.VERTICAL);
                right.setGravity(Gravity.END);

                if (!lastAt.isEmpty()) {
                    TextView tvTime = new TextView(activity);
                    tvTime.setText(lastAt);
                    tvTime.setTextSize(10f);
                    tvTime.setTextColor(Color.parseColor("#64748B"));
                    right.addView(tvTime);
                }
                TextView tvSt = new TextView(activity);
                tvSt.setText(status);
                tvSt.setTextSize(10f);
                tvSt.setTextColor(Color.parseColor("#34D399"));
                right.addView(tvSt);
                card.addView(right);

                final long tid = threadId;
                final String label = email;
                card.setOnClickListener(v -> {
                    selectedThreadId = tid;
                    selectedLabel = label;
                    showChatPane(label);
                    messagesByThread.remove(tid);
                    loadMessagesThenRender(container);
                });

                TextView btnDelRoom = new TextView(activity);
                btnDelRoom.setText("ลบห้อง");
                btnDelRoom.setTextSize(11f);
                btnDelRoom.setTextColor(Color.parseColor("#FCA5A5"));
                LinearLayout.LayoutParams lpDel = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lpDel.topMargin = dp(4);
                btnDelRoom.setLayoutParams(lpDel);
                btnDelRoom.setOnClickListener(v -> confirmDeleteThread(tid, label, container));
                right.addView(btnDelRoom);

                container.addView(card);
            } catch (Exception ignored) {
            }
        }
    }

    private void renderSelectedConversation(LinearLayout container) throws Exception {
        container.removeAllViews();
        // หา thread ที่เลือก
        JSONObject selected = null;
        for (int i = 0; i < latestThreads.length(); i++) {
            if (latestThreads.getJSONObject(i).optLong("id", -1) == selectedThreadId) {
                selected = latestThreads.getJSONObject(i);
                break;
            }
        }

        String email = selectedLabel;
        if (selected != null) {
            String uid = selected.optString("user_id", "");
            email = emailByUserId.getOrDefault(uid, email.isEmpty() ? uid : email);
            selectedLabel = email;
        }

        addSectionLabel(container, "กำลังคุยกับ: " + (email.isEmpty() ? "-" : email), 0);

        LinearLayout chatBox = new LinearLayout(activity);
        chatBox.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(10);
        chatBox.setPadding(pad, pad, pad, pad);
        chatBox.setBackground(createCardBg("#020617", "#1E293B", 10f));
        LinearLayout.LayoutParams lpBox = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpBox.bottomMargin = dp(12);
        chatBox.setLayoutParams(lpBox);

        JSONArray msgs = messagesByThread.get(selectedThreadId);
        if (msgs == null || msgs.length() == 0) {
            TextView empty = new TextView(activity);
            empty.setText("ยังไม่มีข้อความในห้องนี้\nเลือกห้องด้านล่าง หรือพิมพ์ตอบกลับด้านล่าง");
            empty.setTextSize(12f);
            empty.setTextColor(Color.parseColor("#64748B"));
            empty.setGravity(Gravity.CENTER);
            chatBox.addView(empty);
            container.addView(chatBox);
            return;
        }

        // แสดงข้อความเก่า → ใหม่ (ล่าสุดอยู่ล่าง)
        // จำกัด 30 ข้อความล่าสุด ถ้ายาวมาก
        int start = Math.max(0, msgs.length() - 30);
        if (start > 0) {
            TextView more = new TextView(activity);
            more.setText("… ข้อความเก่ากว่านี้ถูกซ่อน (" + start + " ข้อความ) …");
            more.setTextSize(11f);
            more.setTextColor(Color.parseColor("#64748B"));
            more.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lpMore = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpMore.bottomMargin = dp(8);
            more.setLayoutParams(lpMore);
            chatBox.addView(more);
        }

        for (int m = start; m < msgs.length(); m++) {
            JSONObject msg = msgs.getJSONObject(m);
            String role = msg.optString("sender_role", "customer");
            String body = msg.optString("body", "");
            String created = formatTime(msg.optString("created_at", ""));
            boolean isAdmin = "admin".equalsIgnoreCase(role);
            boolean isSystem = "system".equalsIgnoreCase(role);

            // แถวจัดซ้าย/ขวา
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(isAdmin ? Gravity.END : Gravity.START);
            LinearLayout.LayoutParams lpRow = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpRow.topMargin = dp(6);
            row.setLayoutParams(lpRow);

            LinearLayout bubble = new LinearLayout(activity);
            bubble.setOrientation(LinearLayout.VERTICAL);
            int bp = dp(10);
            bubble.setPadding(bp, bp, bp, bp);

            String fill;
            String stroke;
            if (isSystem) {
                fill = "#1E293B";
                stroke = "#475569";
            } else if (isAdmin) {
                fill = "#065F46";
                stroke = "#10B981";
            } else {
                fill = "#1E3A5F";
                stroke = "#3B82F6";
            }
            bubble.setBackground(createCardBg(fill, stroke, 10f));

            LinearLayout.LayoutParams lpBubble = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            // จำกัดความกว้างประมาณ 85%
            lpBubble.width = 0;
            // ใช้ weight ผ่าน wrapper — ง่ายกว่า: max width ด้วย layout weight trick
            bubble.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            // override: wrap content with max
            LinearLayout.LayoutParams lpB = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpB.width = (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.78f);
            bubble.setLayoutParams(lpB);

            TextView tvRole = new TextView(activity);
            if (isSystem) {
                tvRole.setText("ระบบ");
            } else if (isAdmin) {
                tvRole.setText("คุณ (แอดมิน)");
            } else {
                tvRole.setText("ลูกค้า");
            }
            tvRole.setTextSize(10f);
            tvRole.setTypeface(tvRole.getTypeface(), Typeface.BOLD);
            tvRole.setTextColor(Color.parseColor("#E2E8F0"));
            bubble.addView(tvRole);

            String imageUrl = msg.optString("image_url", "");
            if (imageUrl == null || "null".equalsIgnoreCase(imageUrl)) imageUrl = "";
            long msgId = msg.optLong("id", 0);

            boolean hasText = body != null && !body.trim().isEmpty()
                    && !"[รูปภาพ]".equals(body.trim())
                    && !"[image]".equalsIgnoreCase(body.trim());
            if (hasText) {
                TextView tvBody = new TextView(activity);
                tvBody.setText(body);
                tvBody.setTextSize(13f);
                tvBody.setTextColor(Color.WHITE);
                LinearLayout.LayoutParams lpBody = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lpBody.topMargin = dp(2);
                tvBody.setLayoutParams(lpBody);
                bubble.addView(tvBody);
            }

            if (!imageUrl.isEmpty()) {
                ImageView iv = new ImageView(activity);
                iv.setAdjustViewBounds(true);
                iv.setMaxHeight(dp(220));
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                LinearLayout.LayoutParams lpImg = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lpImg.topMargin = dp(6);
                iv.setLayoutParams(lpImg);
                iv.setBackgroundColor(Color.parseColor("#0F172A"));
                bubble.addView(iv);
                loadChatImage(iv, imageUrl);

                TextView tvOpen = new TextView(activity);
                tvOpen.setText("แตะรูปเพื่อเปิด");
                tvOpen.setTextSize(10f);
                tvOpen.setTextColor(Color.parseColor("#93C5FD"));
                bubble.addView(tvOpen);
                final String openUrl = imageUrl;
                iv.setOnClickListener(v -> openImageFull(openUrl));
            } else if (!hasText) {
                TextView tvBody = new TextView(activity);
                tvBody.setText(body == null || body.isEmpty() ? "(ไม่มีข้อความ)" : body);
                tvBody.setTextSize(13f);
                tvBody.setTextColor(Color.parseColor("#94A3B8"));
                bubble.addView(tvBody);
            }

            // แก้ไข/ลบ ได้เฉพาะข้อความของแอดมินเท่านั้น (ข้อความลูกค้าแตะไม่ได้)
            if (msgId > 0 && isAdmin) {
                LinearLayout act = new LinearLayout(activity);
                act.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams lpAct = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lpAct.topMargin = dp(6);
                act.setLayoutParams(lpAct);

                TextView btnEdit = new TextView(activity);
                btnEdit.setText("แก้ไข");
                btnEdit.setTextSize(11f);
                btnEdit.setTextColor(Color.parseColor("#FDE68A"));
                btnEdit.setPadding(0, 0, dp(14), 0);
                final long editId = msgId;
                final String editBody = body;
                btnEdit.setOnClickListener(v -> promptEditMessage(editId, editBody, container));
                act.addView(btnEdit);

                TextView btnDel = new TextView(activity);
                btnDel.setText("ลบ");
                btnDel.setTextSize(11f);
                btnDel.setTextColor(Color.parseColor("#FCA5A5"));
                final long delId = msgId;
                btnDel.setOnClickListener(v -> confirmDeleteMessage(delId, container));
                act.addView(btnDel);

                bubble.addView(act);
            }

            if (!created.isEmpty()) {
                TextView tvTime = new TextView(activity);
                tvTime.setText(created);
                tvTime.setTextSize(10f);
                tvTime.setTextColor(Color.parseColor("#94A3B8"));
                tvTime.setGravity(isAdmin ? Gravity.END : Gravity.START);
                LinearLayout.LayoutParams lpTime = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lpTime.topMargin = dp(4);
                tvTime.setLayoutParams(lpTime);
                bubble.addView(tvTime);
            }

            row.addView(bubble);
            chatBox.addView(row);
        }

        // ป้ายบอกข้อความล่าสุด
        TextView footer = new TextView(activity);
        footer.setText("↑ เก่า   ·   ใหม่ล่าสุดด้านล่าง ↓");
        footer.setTextSize(10f);
        footer.setTextColor(Color.parseColor("#475569"));
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpFoot = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpFoot.topMargin = dp(8);
        footer.setLayoutParams(lpFoot);
        chatBox.addView(footer);

        container.addView(chatBox);
    }

    private void sendReply(long threadId, String message, String imageUrl, EditText inputField, LinearLayout container) {
        try {
            JSONObject body = new JSONObject();
            body.put("p_thread_id", threadId);
            String msg = message == null ? "" : message.trim();
            if (msg.isEmpty() && imageUrl != null && !imageUrl.isEmpty()) {
                msg = "[รูปภาพ]";
            }
            body.put("p_body", msg);
            if (imageUrl != null && !imageUrl.isEmpty()) {
                body.put("p_image_url", imageUrl);
            } else {
                body.put("p_image_url", JSONObject.NULL);
            }

            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/rpc/send_support_message",
                    "POST", body, null,
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                        if (err != null) {
                            Toast.makeText(activity, "ส่งข้อความไม่สำเร็จ: " + err.getMessage(), Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (status == 401 || status == 403) {
                            Toast.makeText(activity, "ไม่มีสิทธิ์ส่งข้อความ — ล็อกอิน admin ใหม่", Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (status < 200 || status >= 300) {
                            Toast.makeText(activity,
                                    "ส่งไม่สำเร็จ (HTTP " + status + "): " + SupabaseAdminClient.shortError(resp),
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
                        pendingImageDataUrl = null;
                        if (panelView != null) {
                            Button btnAttach = panelView.findViewById(R.id.btnAttachSupportImage);
                            if (btnAttach != null) btnAttach.setText("＋รูป");
                            android.widget.EditText edt = panelView.findViewById(R.id.edtSupportQuickReply);
                            if (edt != null) edt.setHint("พิมพ์ข้อความ...");
                        }
                        Toast.makeText(activity, "ส่งแล้ว", Toast.LENGTH_SHORT).show();
                        // อยู่ห้องเดิม รีเฟรชข้อความ
                        messagesByThread.remove(threadId);
                        loadMessagesThenRender(container);
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, "เกิดข้อผิดพลาด: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    // ---- helpers ----

    private String formatTime(String iso) {
        if (iso == null || iso.isEmpty()) return "";
        try {
            String s = iso.trim();
            // รองรับ 2026-12-13T10:28:32.040305+00:00 และ Z
            if (s.endsWith("Z")) s = s.substring(0, s.length() - 1) + "+00:00";
            // ตัดเศษวินาทียาวเกิน
            int dot = s.indexOf('.');
            int plus = s.lastIndexOf('+');
            int minus = s.lastIndexOf('-');
            int tz = Math.max(plus, minus > 10 ? minus : -1);
            if (dot > 0 && tz > dot) {
                s = s.substring(0, Math.min(dot + 4, tz)) + s.substring(tz);
            }
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US);
            Date d = null;
            try {
                d = in.parse(s);
            } catch (Exception e1) {
                SimpleDateFormat in2 = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
                d = in2.parse(s);
            }
            if (d == null) return iso;
            SimpleDateFormat out = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault());
            out.setTimeZone(TimeZone.getDefault());
            return out.format(d);
        } catch (Exception e) {
            // fallback: ตัดให้สั้น
            if (iso.length() >= 16) return iso.substring(0, 16).replace('T', ' ');
            return iso;
        }
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        s = s.replace('\n', ' ').trim();
        if (s.length() <= max) return s;
        return s.substring(0, max - 1) + "…";
    }

    private void addSectionLabel(LinearLayout container, String text, int topMarginDp) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextSize(12f);
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        tv.setTextColor(Color.parseColor("#E2E8F0"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topMarginDp);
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

    private void loadChatImage(ImageView iv, String url) {
        new Thread(() -> {
            try {
                Bitmap bmp = null;
                if (url != null && url.startsWith("data:image")) {
                    int comma = url.indexOf(',');
                    if (comma > 0) {
                        String b64 = url.substring(comma + 1);
                        byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
                        bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    }
                } else if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                    java.net.URL u = new java.net.URL(url);
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) u.openConnection();
                    c.setConnectTimeout(12000);
                    c.setReadTimeout(15000);
                    c.connect();
                    try (java.io.InputStream in = c.getInputStream()) {
                        bmp = BitmapFactory.decodeStream(in);
                    } finally {
                        c.disconnect();
                    }
                }
                final Bitmap out = bmp;
                activity.runOnUiThread(() -> {
                    if (out != null) iv.setImageBitmap(out);
                });
            } catch (Exception e) {
                activity.runOnUiThread(() ->
                        Toast.makeText(activity, "โหลดรูปไม่สำเร็จ", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void openImageFull(String url) {
        try {
            if (url == null || url.startsWith("data:")) {
                Toast.makeText(activity, "แสดงรูปในแชทแล้ว", Toast.LENGTH_SHORT).show();
                return;
            }
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW);
            i.setData(android.net.Uri.parse(url));
            activity.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(activity, "เปิดรูปไม่ได้", Toast.LENGTH_SHORT).show();
        }
    }

    private void promptEditMessage(long messageId, String currentBody, LinearLayout container) {
        final android.widget.EditText input = new android.widget.EditText(activity);
        input.setText(currentBody == null ? "" : currentBody);
        input.setHint("ข้อความใหม่");
        int pad = dp(16);
        input.setPadding(pad, pad, pad, pad);
        new android.app.AlertDialog.Builder(activity)
                .setTitle("แก้ไขข้อความ")
                .setView(input)
                .setPositiveButton("บันทึก", (d, w) -> {
                    String text = input.getText() != null ? input.getText().toString().trim() : "";
                    if (text.isEmpty()) {
                        Toast.makeText(activity, "ข้อความว่างไม่ได้", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    editSupportMessage(messageId, text, container);
                })
                .setNegativeButton("ยกเลิก", null)
                .show();
    }

    private void editSupportMessage(long messageId, String newBody, LinearLayout container) {
        try {
            JSONObject body = new JSONObject();
            body.put("p_message_id", messageId);
            body.put("p_body", newBody);
            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/rpc/admin_edit_support_message",
                    "POST", body, null,
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                        if (err != null || status < 200 || status >= 300) {
                            Toast.makeText(activity, "แก้ไขไม่สำเร็จ: " +
                                    (err != null ? err.getMessage() : SupabaseAdminClient.shortError(resp)),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        try {
                            JSONObject r = new JSONObject(resp);
                            if (!r.optBoolean("ok", false)) {
                                Toast.makeText(activity, r.optString("message", "ไม่สำเร็จ"), Toast.LENGTH_LONG).show();
                                return;
                            }
                        } catch (Exception ignored) {}
                        Toast.makeText(activity, "แก้ไขแล้ว", Toast.LENGTH_SHORT).show();
                        messagesByThread.remove(selectedThreadId);
                        loadMessagesThenRender(container);
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmDeleteMessage(long messageId, LinearLayout container) {
        new android.app.AlertDialog.Builder(activity)
                .setTitle("ลบข้อความ")
                .setMessage("ลบข้อความนี้ถาวรหรือไม่?")
                .setPositiveButton("ลบ", (d, w) -> deleteSupportMessage(messageId, container))
                .setNegativeButton("ยกเลิก", null)
                .show();
    }

    private void deleteSupportMessage(long messageId, LinearLayout container) {
        try {
            JSONObject body = new JSONObject();
            body.put("p_message_id", messageId);
            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/rpc/admin_delete_support_message",
                    "POST", body, null,
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                        if (err != null || status < 200 || status >= 300) {
                            Toast.makeText(activity, "ลบไม่สำเร็จ: " +
                                    (err != null ? err.getMessage() : SupabaseAdminClient.shortError(resp)),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        try {
                            JSONObject r = new JSONObject(resp);
                            if (!r.optBoolean("ok", false)) {
                                Toast.makeText(activity, r.optString("message", "ไม่สำเร็จ"), Toast.LENGTH_LONG).show();
                                return;
                            }
                        } catch (Exception ignored) {}
                        Toast.makeText(activity, "ลบข้อความแล้ว", Toast.LENGTH_SHORT).show();
                        messagesByThread.remove(selectedThreadId);
                        loadMessagesThenRender(container);
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }



    private void pickSupportImage() {
        try {
            // เรียกผ่าน MainActivity launcher (Android ใหม่รองรับดีกว่า startActivityForResult)
            if (activity instanceof MainActivity) {
                ((MainActivity) activity).launchSupportImagePicker();
                return;
            }
            android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_GET_CONTENT);
            intent.setType("image/*");
            intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);
            intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivityForResult(
                    android.content.Intent.createChooser(intent, "เลือกรูปส่งลูกค้า"),
                    REQ_PICK_SUPPORT_IMAGE);
        } catch (Exception e) {
            Toast.makeText(activity, "เปิดแกลเลอรีไม่ได้: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    public void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        if (requestCode != REQ_PICK_SUPPORT_IMAGE) return;
        if (resultCode != android.app.Activity.RESULT_OK || data == null || data.getData() == null) {
            Toast.makeText(activity, "ไม่ได้เลือกรูป", Toast.LENGTH_SHORT).show();
            return;
        }
        handlePickedImageUri(data.getData());
    }

    /** เรียกจาก MainActivity หลังเลือกรูปสำเร็จ */
    public void handlePickedImageUri(android.net.Uri uri) {
        if (uri == null) {
            Toast.makeText(activity, "ไม่ได้เลือกรูป", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(activity, "กำลังเตรียมรูป...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                try {
                    activity.getContentResolver().takePersistableUriPermission(
                            uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {
                }
                String dataUrl = compressUriToJpegDataUrl(uri, 1024, 0.70f);
                if (dataUrl == null || dataUrl.isEmpty()) {
                    dataUrl = compressUriToJpegDataUrl(uri, 800, 0.55f);
                }
                if (dataUrl == null || dataUrl.isEmpty()) {
                    activity.runOnUiThread(() -> Toast.makeText(activity, "อ่านรูปไม่สำเร็จ", Toast.LENGTH_LONG).show());
                    return;
                }
                // จำกัดขนาด payload ~700KB base64
                if (dataUrl.length() > 700000) {
                    dataUrl = compressUriToJpegDataUrl(uri, 640, 0.45f);
                }
                if (dataUrl == null || dataUrl.length() > 900000) {
                    activity.runOnUiThread(() -> Toast.makeText(activity, "รูปใหญ่เกินไป กรุณาเลือกรูปที่เล็กกว่า", Toast.LENGTH_LONG).show());
                    return;
                }
                final String finalUrl = dataUrl;
                activity.runOnUiThread(() -> {
                    pendingImageDataUrl = finalUrl;
                    Toast.makeText(activity, "✓ แนบรูปแล้ว กดส่งได้เลย", Toast.LENGTH_LONG).show();
                    if (panelView != null) {
                        Button btnAttach = panelView.findViewById(R.id.btnAttachSupportImage);
                        if (btnAttach != null) btnAttach.setText("✓ รูป");
                        android.widget.EditText edt = panelView.findViewById(R.id.edtSupportQuickReply);
                        if (edt != null) {
                            String hint = edt.getHint() != null ? edt.getHint().toString() : "";
                            edt.setHint("มีรูปแนบแล้ว — กดส่ง หรือพิมพ์ข้อความประกอบ");
                        }
                    }
                });
            } catch (Exception e) {
                activity.runOnUiThread(() ->
                        Toast.makeText(activity, "เตรียมรูปไม่สำเร็จ: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private String compressUriToJpegDataUrl(android.net.Uri uri, int maxSide, float quality) throws Exception {
        java.io.InputStream in = activity.getContentResolver().openInputStream(uri);
        if (in == null) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeStream(in, null, bounds);
        in.close();

        int w = Math.max(1, bounds.outWidth);
        int h = Math.max(1, bounds.outHeight);
        int sample = 1;
        while (Math.max(w / sample, h / sample) > maxSide * 2) sample *= 2;

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        in = activity.getContentResolver().openInputStream(uri);
        Bitmap src = BitmapFactory.decodeStream(in, null, opts);
        if (in != null) in.close();
        if (src == null) return null;

        int sw = src.getWidth();
        int sh = src.getHeight();
        float scale = Math.min(1f, maxSide / (float) Math.max(sw, sh));
        int nw = Math.max(1, Math.round(sw * scale));
        int nh = Math.max(1, Math.round(sh * scale));
        Bitmap scaled = (nw == sw && nh == sh) ? src : Bitmap.createScaledBitmap(src, nw, nh, true);
        if (scaled != src) src.recycle();

        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        scaled.compress(Bitmap.CompressFormat.JPEG, Math.round(quality * 100), bos);
        scaled.recycle();
        String b64 = Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
        return "data:image/jpeg;base64," + b64;
    }



    private void confirmDeleteThread(long threadId, String label, LinearLayout container) {
        new android.app.AlertDialog.Builder(activity)
                .setTitle("ลบห้องแชท")
                .setMessage("ลบห้องของ " + (label == null ? "" : label) + " ออกจากรายชื่อหรือไม่?\nข้อความทั้งหมดในห้องจะถูกลบ")
                .setPositiveButton("ลบห้อง", (d, w) -> deleteSupportThread(threadId, container))
                .setNegativeButton("ยกเลิก", null)
                .show();
    }

    private void deleteSupportThread(long threadId, LinearLayout container) {
        try {
            JSONObject body = new JSONObject();
            body.put("p_thread_id", threadId);
            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/rpc/admin_delete_support_thread",
                    "POST",
                    body,
                    null,
                    (status, resp, err) -> activity.runOnUiThread(() -> {
                        if (err != null || status < 200 || status >= 300) {
                            Toast.makeText(activity, "ลบห้องไม่สำเร็จ: " +
                                    (err != null ? err.getMessage() : SupabaseAdminClient.shortError(resp)),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        try {
                            JSONObject r = new JSONObject(resp);
                            if (!r.optBoolean("ok", false)) {
                                Toast.makeText(activity, r.optString("message", "ไม่สำเร็จ"), Toast.LENGTH_LONG).show();
                                return;
                            }
                        } catch (Exception ignored) {
                        }
                        Toast.makeText(activity, "ลบห้องแล้ว", Toast.LENGTH_SHORT).show();
                        if (selectedThreadId == threadId) {
                            selectedThreadId = -1;
                            selectedLabel = "";
                            showListPane();
                        }
                        messagesByThread.remove(threadId);
                        loadThreads(container);
                    })
            );
        } catch (Exception e) {
            Toast.makeText(activity, e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }



    /** นับห้องที่แสดงว่ายังไม่อ่าน แล้วอัปเดตจุดแดงแถบเมนูให้ตรงกับรายชื่อ */
    private void syncNavBadgeFromList() {
        if (!(activity instanceof MainActivity) || latestThreads == null) return;
        int rooms = 0;
        int msgs = 0;
        try {
            for (int i = 0; i < latestThreads.length(); i++) {
                JSONObject thread = latestThreads.getJSONObject(i);
                long threadId = thread.optLong("id", -1);
                int adminUnread = thread.optInt("admin_unread", 0);
                String lastRole = "";
                long lastMsgMs = 0L;
                try {
                    JSONArray msgsArr = thread.optJSONArray("support_messages");
                    if (msgsArr != null && msgsArr.length() > 0) {
                        JSONObject last = msgsArr.getJSONObject(0);
                        lastRole = last.optString("sender_role", "");
                        lastMsgMs = parseIsoToMs(last.optString("created_at", ""));
                    }
                } catch (Exception ignored) {
                }
                boolean lastFromCustomer = "customer".equalsIgnoreCase(lastRole) || "user".equalsIgnoreCase(lastRole);
                boolean lastFromAdmin = "admin".equalsIgnoreCase(lastRole) || "system".equalsIgnoreCase(lastRole);
                if (adminUnread <= 0 && lastFromCustomer) adminUnread = 1;
                if (lastFromAdmin) adminUnread = 0;
                Long readAt = locallyReadAtMs.get(threadId);
                if (readAt != null) {
                    if (lastFromCustomer && lastMsgMs > readAt) {
                        adminUnread = Math.max(1, adminUnread);
                    } else {
                        adminUnread = 0;
                    }
                }
                if (adminUnread > 0) {
                    rooms++;
                    msgs += adminUnread;
                }
            }
        } catch (Exception ignored) {
        }
        MainActivity ma = (MainActivity) activity;
        ma.updateChatNavBadgePublic(rooms);
        ma.updateChatNavBadgeCountPublic(msgs);
    }

    private long parseIsoToMs(String iso) {
        if (iso == null || iso.isEmpty()) return 0L;
        try {
            String s = iso.trim();
            if (s.endsWith("Z")) {
                s = s.substring(0, s.length() - 1) + "+0000";
            } else if (s.length() > 6 && (s.charAt(s.length() - 6) == '+' || s.charAt(s.length() - 6) == '-')) {
                s = s.substring(0, s.length() - 3) + s.substring(s.length() - 2);
            }
            int tPos = s.indexOf('T');
            if (tPos > 0) {
                int dot = s.indexOf('.', tPos);
                if (dot > 0) {
                    int end = dot + 1;
                    while (end < s.length() && Character.isDigit(s.charAt(end))) end++;
                    String frac = s.substring(dot + 1, end);
                    if (frac.length() > 3) {
                        s = s.substring(0, dot + 1) + frac.substring(0, 3) + s.substring(end);
                    } else if (frac.length() < 3) {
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
            for (java.text.SimpleDateFormat fmt : formats) {
                fmt.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                try {
                    return fmt.parse(s).getTime();
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
        return 0L;
    }

}
