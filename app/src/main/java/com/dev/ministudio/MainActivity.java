package com.dev.ministudio;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.SubMenu;
import android.view.View;
import android.view.Window;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;

import com.dev.ministudio.auth.AdminLoginActivity;
import com.dev.ministudio.auth.AdminSessionManager;
import com.google.android.material.navigation.NavigationView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends AppCompatActivity {

    private static final String PUBLIC_WEB_URL = "https://mandrein1313.github.io/aegisvpn-web/";

    private DrawerLayout drawerLayout;
    private NavigationView navView;
    private WebView webView;

    private TextView tvHomeEmail;
    private TextView tvHomeStatus;
    private TextView tvStatMembers;
    private TextView tvStatOrders;
    private TextView tvStatPending;
    private TextView tvStatChat;
    private TextView tvPendingSectionTitle;
    private LinearLayout homePendingList;

    private UsersManager usersManager;
    private TopupsManager topupsManager;
    private SupportChatManager supportChatManager;
    private ActivityResultLauncher<String> supportImagePicker;
    private PromoCodesManager promoCodesManager;
    private ConnectionLogsManager connectionLogsManager;
    private AdminPasswordManager adminPasswordManager;
    private AdminSessionManager sessionManager;
    private AbuseManager abuseManager;
    private final Handler autoRefreshHandler = new Handler(Looper.getMainLooper());
    private static final long AUTO_REFRESH_MS = 30_000L;
    private final Runnable autoRefreshRunnable = new Runnable() {
        @Override public void run() {
            if (isFinishing()) return;
            if (!anyPanelShowing()) {
                refreshHomeStats();
                if (abuseManager != null) abuseManager.checkOpenReports();
            }
            autoRefreshHandler.postDelayed(this, AUTO_REFRESH_MS);
        }
    };

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sessionManager = new AdminSessionManager(this);
        if (!sessionManager.isLoggedIn()) {
            logoutToLoginScreen();
            return;
        }

        setContentView(R.layout.activity_main);

        Window window = getWindow();
        if (window != null) {
            window.setStatusBarColor(Color.parseColor("#070B14"));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                View decor = window.getDecorView();
                decor.setSystemUiVisibility(decor.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            }
        }

        drawerLayout = findViewById(R.id.drawerLayout);
        navView = findViewById(R.id.navView);
        webView = findViewById(R.id.adminWebView);

        tvHomeEmail = findViewById(R.id.tvHomeEmail);
        tvHomeStatus = findViewById(R.id.tvHomeStatus);
        tvStatMembers = findViewById(R.id.tvStatMembers);
        tvStatOrders = findViewById(R.id.tvStatOrders);
        tvStatPending = findViewById(R.id.tvStatPending);
        tvStatChat = findViewById(R.id.tvStatChat);
        tvPendingSectionTitle = findViewById(R.id.tvPendingSectionTitle);
        homePendingList = findViewById(R.id.homePendingList);

        // Header badge
        TextView badge = findViewById(R.id.tvAdminBadge);
        if (badge != null) badge.setBackground(pillBg("#F59E0B", 20f));

        ImageButton btnDrawer = findViewById(R.id.btnOpenDrawer);
        if (btnDrawer != null) {
            btnDrawer.setImageDrawable(createHamburgerIcon(Color.WHITE));
            btnDrawer.setOnClickListener(v -> {
                if (drawerLayout == null) return;
                if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    drawerLayout.closeDrawer(GravityCompat.START);
                } else {
                    drawerLayout.openDrawer(GravityCompat.START);
                }
            });
        }

        if (webView != null) {
            webView.getSettings().setJavaScriptEnabled(true);
        }

        usersManager = new UsersManager(this, webView);
        topupsManager = new TopupsManager(this, webView);
        supportChatManager = new SupportChatManager(this, webView);
        supportImagePicker = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (supportChatManager != null) {
                        supportChatManager.handlePickedImageUri(uri);
                    }
                }
        );
        promoCodesManager = new PromoCodesManager(this, webView);
        connectionLogsManager = new ConnectionLogsManager(this, webView);
        adminPasswordManager = new AdminPasswordManager(this, webView);
        abuseManager = new AbuseManager(this, webView);

        if (tvHomeEmail != null) {
            String email = sessionManager.getEmail();
            tvHomeEmail.setText(email != null ? email : "");
        }

        setupHomeUi();
        setupBottomNav();
        setupNavigationDrawer();
        applyRoundedStyles();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (drawerLayout != null && drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    drawerLayout.closeDrawer(GravityCompat.START);
                    return;
                }
                if (anyPanelShowing()) {
                    closeAllFullScreenPanels();
                    highlightBottomNav(0);
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });

        refreshHomeStats();
        if (abuseManager != null) abuseManager.checkOpenReports();
    }


    private void setupBottomNav() {
        // Admin shortcuts on bottom bar only
        setClick(R.id.navHome, () -> {
            closeAllFullScreenPanels();
            highlightBottomNav(0);
            refreshHomeStats();
        });
        setClick(R.id.navTopups, () -> {
            highlightBottomNav(1);
            openTopups();
        });
        setClick(R.id.navChat, () -> {
            highlightBottomNav(2);
            openChat();
        });
        setClick(R.id.navUsers, () -> {
            highlightBottomNav(3);
            openUsers();
        });
        setClick(R.id.navMore, () -> {
            highlightBottomNav(4);
            // เพิ่มเติม: เปิดเมนูด้านข้าง (โปรโม / Logs / รหัสผ่าน)
            if (drawerLayout != null) drawerLayout.openDrawer(GravityCompat.START);
        });
        highlightBottomNav(0);
    }

    private void highlightBottomNav(int index) {
        int[][] pairs = {
                {R.id.navHomeIcon, R.id.navHomeLabel},
                {R.id.navTopupsIcon, R.id.navTopupsLabel},
                {R.id.navChatIcon, R.id.navChatLabel},
                {R.id.navUsersIcon, R.id.navUsersLabel},
                {R.id.navMoreIcon, R.id.navMoreLabel}
        };
        int active = Color.parseColor("#38BDF8");
        int idle = Color.parseColor("#64748B");
        for (int i = 0; i < pairs.length; i++) {
            int color = (i == index) ? active : idle;
            TextView icon = findViewById(pairs[i][0]);
            TextView label = findViewById(pairs[i][1]);
            if (icon != null) icon.setTextColor(color);
            if (label != null) label.setTextColor(color);
        }
    }

    private void setupHomeUi() {
        View btnRefresh = findViewById(R.id.btnHomeRefresh);
        if (btnRefresh != null) btnRefresh.setOnClickListener(v -> refreshHomeStats());

        View btnLogout = findViewById(R.id.btnHomeLogout);
        if (btnLogout != null) {
            btnLogout.setBackground(pillBg("#7C3AED", 12f));
            btnLogout.setOnClickListener(v -> logoutToLoginScreen());
        }

        View btnWeb = findViewById(R.id.btnHomeWeb);
        if (btnWeb != null) {
            btnWeb.setBackground(pillBg("#1E293B", 12f));
            btnWeb.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PUBLIC_WEB_URL)));
                } catch (Exception e) {
                    Toast.makeText(this, "เปิดเว็บไม่ได้", Toast.LENGTH_SHORT).show();
                }
            });
        }

        setClick(R.id.cardPendingTopups, this::openTopups);
        setClick(R.id.cardUnreadChat, this::openChat);
        setClick(R.id.cardMembers, this::openUsers);
    }

    private void setClick(int id, Runnable action) {
        View v = findViewById(id);
        if (v != null) v.setOnClickListener(x -> action.run());
    }

    private void applyRoundedStyles() {
        int[] cards = {
                R.id.cardMembers, R.id.cardOrders, R.id.cardPendingTopups, R.id.cardUnreadChat
        };
        for (int id : cards) {
            View v = findViewById(id);
            if (v != null) v.setBackground(pillBg("#0F172A", 16f));
        }
    }

    private GradientDrawable pillBg(String fill, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(fill));
        gd.setCornerRadius(dp((int) radiusDp));
        return gd;
    }

    private GradientDrawable cardBg(String fill, String stroke, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(fill));
        gd.setStroke(dp(1), Color.parseColor(stroke));
        gd.setCornerRadius(dp((int) radiusDp));
        return gd;
    }

    private int dp(int v) {
        return Math.max(1, Math.round(v * getResources().getDisplayMetrics().density));
    }

    private void refreshHomeStats() {
        if (tvHomeStatus != null) tvHomeStatus.setText("กำลังโหลด...");

        getCount("/rest/v1/profiles?select=id&limit=1000", n -> {
            if (tvStatMembers != null) tvStatMembers.setText(n >= 0 ? n + " บัญชี" : "—");
        });
        getCount("/rest/v1/financial_transactions?select=id&limit=1000", n -> {
            if (tvStatOrders != null) tvStatOrders.setText(n >= 0 ? n + " รายการ" : "—");
        });
        recountChatUnreadFromMessages();

        // จำนวนรอตรวจ
        getCount("/rest/v1/topup_requests?status=eq.pending&select=id&limit=100", n -> {
            if (tvStatPending != null) tvStatPending.setText(n >= 0 ? String.valueOf(n) : "—");
            updateNavBadge(R.id.navTopupsBadge, n);
        });
        // สมาชิกสมัครใหม่วันนี้ — ถ้าเปิดดูรายชื่อวันนี้แล้ว จุดแดงจะไม่โชว์จนกว่าจะมีคนสมัครใหม่หลังเปิดดู
        refreshMembersNavBadge();

        // รายการคำขอเติมเงินล่าสุด (ทุกสถานะ) บนหน้าแรก
        SupabaseAdminClient.requestAsync(webView,
                SupabaseAdminClient.SUPABASE_URL
                        + "/rest/v1/topup_requests?select=*&order=created_at.desc&limit=15",
                "GET", null, null,
                (status, resp, err) -> runOnUiThread(() -> {
                    if (err != null || status < 200 || status >= 300 || resp == null) {
                        if (tvPendingSectionTitle != null) {
                            tvPendingSectionTitle.setText("คำขอเติมเงินล่าสุด");
                        }
                        if (homePendingList != null) {
                            homePendingList.removeAllViews();
                            addMuted(homePendingList, "โหลดรายการไม่สำเร็จ");
                        }
                        if (tvHomeStatus != null) tvHomeStatus.setText("โหลดบางส่วนไม่สำเร็จ");
                        return;
                    }
                    try {
                        JSONArray arr = new JSONArray(resp);
                        int pendingCount = 0;
                        for (int i = 0; i < arr.length(); i++) {
                            if ("pending".equalsIgnoreCase(arr.getJSONObject(i).optString("status", ""))) {
                                pendingCount++;
                            }
                        }
                        if (tvPendingSectionTitle != null) {
                            tvPendingSectionTitle.setText(
                                    "คำขอเติมเงินล่าสุด (" + arr.length() + ")"
                                            + (pendingCount > 0 ? " · รอตรวจ " + pendingCount : "")
                            );
                        }
                        loadEmailsThenRenderPending(arr);
                    } catch (Exception e) {
                        if (homePendingList != null) {
                            homePendingList.removeAllViews();
                            addMuted(homePendingList, "อ่านรายการไม่สำเร็จ");
                        }
                    }
                    if (tvHomeStatus != null) tvHomeStatus.setText("อัปเดตล่าสุดเมื่อสักครู่");
                }));
    }

    private void loadEmailsThenRenderPending(JSONArray pending) {
        SupabaseAdminClient.requestAsync(webView,
                SupabaseAdminClient.SUPABASE_URL + "/rest/v1/profiles?select=id,email&limit=200",
                "GET", null, null,
                (status, resp, err) -> runOnUiThread(() -> {
                    Map<String, String> emails = new HashMap<>();
                    if (err == null && status >= 200 && status < 300 && resp != null) {
                        try {
                            JSONArray p = new JSONArray(resp);
                            for (int i = 0; i < p.length(); i++) {
                                JSONObject o = p.getJSONObject(i);
                                String id = o.optString("id", "");
                                String email = o.optString("email", "");
                                if (!id.isEmpty() && !email.isEmpty()) emails.put(id, email);
                            }
                        } catch (Exception ignored) {
                        }
                    }
                    renderPendingCards(pending, emails);
                }));
    }

    private void renderPendingCards(JSONArray pending, Map<String, String> emails) {
        if (homePendingList == null) return;
        homePendingList.removeAllViews();
        if (pending == null || pending.length() == 0) {
            addMuted(homePendingList, "ยังไม่มีคำขอเติมเงิน");
            return;
        }
        try {
            for (int i = 0; i < pending.length(); i++) {
                JSONObject row = pending.getJSONObject(i);
                String id = row.optString("id", "");
                String userId = row.optString("user_id", "");
                String email = emails.getOrDefault(userId, userId);
                double amount = row.optDouble("amount", 0);
                String method = firstOf(row, "method", "payment_method", "promptpay");
                String ref = firstOf(row, "reference", "ref_code", "payment_ref", "");
                String created = row.optString("created_at", "");
                String st = row.optString("status", "pending");
                boolean isPending = "pending".equalsIgnoreCase(st);

                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                int pad = dp(12);
                card.setPadding(pad, pad, pad, pad);
                card.setBackground(cardBg("#0F172A", isPending ? "#1E3A5F" : "#1E293B", 12f));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = dp(10);
                card.setLayoutParams(lp);

                LinearLayout top = new LinearLayout(this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);

                TextView tvMain = new TextView(this);
                tvMain.setText("#" + id + " · ฿" + String.format(Locale.US, "%.2f", amount) + " · " + method);
                tvMain.setTextColor(Color.WHITE);
                tvMain.setTextSize(14f);
                tvMain.setTypeface(Typeface.DEFAULT_BOLD);
                LinearLayout.LayoutParams lpMain = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                tvMain.setLayoutParams(lpMain);
                top.addView(tvMain);

                TextView badge = new TextView(this);
                if (isPending) {
                    badge.setText("รอตรวจสอบ");
                    badge.setTextColor(Color.parseColor("#FBBF24"));
                } else if ("approved".equalsIgnoreCase(st) || "completed".equalsIgnoreCase(st)) {
                    badge.setText("อนุมัติแล้ว");
                    badge.setTextColor(Color.parseColor("#34D399"));
                } else if ("rejected".equalsIgnoreCase(st) || "denied".equalsIgnoreCase(st)) {
                    badge.setText("ปฏิเสธแล้ว");
                    badge.setTextColor(Color.parseColor("#F87171"));
                } else {
                    badge.setText(st);
                    badge.setTextColor(Color.parseColor("#94A3B8"));
                }
                badge.setTextSize(11f);
                badge.setTypeface(Typeface.DEFAULT_BOLD);
                top.addView(badge);
                card.addView(top);

                TextView tvEmail = new TextView(this);
                tvEmail.setText(email);
                tvEmail.setTextColor(Color.parseColor("#94A3B8"));
                tvEmail.setTextSize(12f);
                card.addView(tvEmail);

                if (!created.isEmpty()) {
                    TextView tvTime = new TextView(this);
                    tvTime.setText("ส่งเมื่อ " + created);
                    tvTime.setTextColor(Color.parseColor("#64748B"));
                    tvTime.setTextSize(11f);
                    card.addView(tvTime);
                }
                if (!ref.isEmpty()) {
                    TextView tvRef = new TextView(this);
                    tvRef.setText("อ้างอิง: " + ref);
                    tvRef.setTextColor(Color.parseColor("#94A3B8"));
                    tvRef.setTextSize(11f);
                    card.addView(tvRef);
                }

                LinearLayout btnRow = new LinearLayout(this);
                btnRow.setOrientation(LinearLayout.HORIZONTAL);
                btnRow.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams lpRow = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lpRow.topMargin = dp(8);
                btnRow.setLayoutParams(lpRow);

                Button btnCopy = smallBtn("คัดลอกเลขอ้างอิง", "#1E293B", "#CBD5E1");
                final String copyVal = !ref.isEmpty() ? ref : id;
                btnCopy.setOnClickListener(v -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("ref", copyVal));
                        Toast.makeText(this, "คัดลอกแล้ว", Toast.LENGTH_SHORT).show();
                    }
                });
                btnRow.addView(btnCopy);

                if (isPending) {
                    final String topupId = id;
                    Button btnOk = smallBtn("อนุมัติ", "#065F46", "#A7F3D0");
                    LinearLayout.LayoutParams lpOk = (LinearLayout.LayoutParams) btnOk.getLayoutParams();
                    lpOk.leftMargin = dp(8);
                    btnOk.setOnClickListener(v -> reviewTopupFromHome(topupId, true, null));
                    btnRow.addView(btnOk);

                    Button btnNo = smallBtn("ปฏิเสธ", "#7F1D1D", "#FECACA");
                    LinearLayout.LayoutParams lpNo = (LinearLayout.LayoutParams) btnNo.getLayoutParams();
                    lpNo.leftMargin = dp(8);
                    btnNo.setOnClickListener(v -> {
                        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this);
                        final android.widget.EditText input = new android.widget.EditText(this);
                        input.setHint("เหตุผลที่ปฏิเสธ");
                        b.setTitle("ปฏิเสธคำขอ");
                        b.setView(input);
                        b.setPositiveButton("ยืนยัน", (d, w) -> {
                            String reason = input.getText() != null ? input.getText().toString().trim() : "";
                            if (reason.isEmpty()) {
                                Toast.makeText(this, "ต้องระบุเหตุผล", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            reviewTopupFromHome(topupId, false, reason);
                        });
                        b.setNegativeButton("ยกเลิก", null);
                        b.show();
                    });
                    btnRow.addView(btnNo);
                }

                card.addView(btnRow);
                homePendingList.addView(card);
            }
        } catch (Exception e) {
            addMuted(homePendingList, "แสดงรายการไม่สำเร็จ");
        }
    }

    private String firstOf(JSONObject row, String... keys) {
        if (row == null || keys == null) return "";
        for (String k : keys) {
            if (k == null) continue;
            // last arg may be default literal if no column matched — handled below
            if (row.has(k) && !row.isNull(k)) {
                String v = row.optString(k, "").trim();
                if (!v.isEmpty() && !"null".equalsIgnoreCase(v)) return v;
            }
        }
        // if last key looks like a default fallback value (no column with that name)
        if (keys.length > 0) {
            String last = keys[keys.length - 1];
            if (!row.has(last)) return last == null ? "" : last;
        }
        return "";
    }

    private Button smallBtn(String text, String bg, String fg) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(11f);
        b.setTextColor(Color.parseColor(fg));
        b.setAllCaps(false);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        b.setBackground(pillBg(bg, 8f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        b.setLayoutParams(lp);
        return b;
    }

    private void addMuted(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#64748B"));
        tv.setTextSize(13f);
        parent.addView(tv);
    }

    private interface CountCb {
        void on(int n);
    }

    private void getCount(String path, CountCb cb) {
        SupabaseAdminClient.requestAsync(webView,
                SupabaseAdminClient.SUPABASE_URL + path,
                "GET", null, null,
                (status, resp, err) -> runOnUiThread(() -> {
                    if (err != null || status < 200 || status >= 300 || resp == null) {
                        cb.on(-1);
                        return;
                    }
                    try {
                        cb.on(new JSONArray(resp).length());
                    } catch (Exception e) {
                        cb.on(-1);
                    }
                }));
    }

    private boolean anyPanelShowing() {
        return (usersManager != null && usersManager.isShowing())
                || (topupsManager != null && topupsManager.isShowing())
                || (supportChatManager != null && supportChatManager.isShowing())
                || (connectionLogsManager != null && connectionLogsManager.isShowing())
                || (adminPasswordManager != null && adminPasswordManager.isShowing());
    }

    private void closeAllFullScreenPanels() {
        if (usersManager != null) { usersManager.markSeenAndClose(); }
        if (topupsManager != null) topupsManager.closePanel();
        if (supportChatManager != null) supportChatManager.closePanel();
        if (connectionLogsManager != null) connectionLogsManager.closePanel();
        if (adminPasswordManager != null) adminPasswordManager.closePanel();
    }

    private void openUsers() {
        closeAllFullScreenPanels();
        highlightBottomNav(3);
        // ไม่ mark ทันที — ให้เห็นป้าย "ใหม่" รอบนี้ก่อน แล้วค่อย mark ตอนปิดแผง
        updateNavBadge(R.id.navUsersBadge, 0);
        if (usersManager != null) usersManager.showFullScreenPanel();
    }

    private void openTopups() {
        closeAllFullScreenPanels();
        highlightBottomNav(1);
        if (topupsManager != null) topupsManager.showFullScreenPanel();
    }

        private void openChat() {
        closeAllFullScreenPanels();
        highlightBottomNav(2);
        if (supportChatManager != null) supportChatManager.showFullScreenPanel();
        // หลังเปิดรายชื่อ ให้รีเช็ค badge (ห้องที่อ่านแล้วจะเคลียร์ตอนเข้าห้อง)
        autoRefreshHandler.postDelayed(this::refreshChatBadgeOnly, 800);
    }

    private void openPromo() {
        closeAllFullScreenPanels();
        if (promoCodesManager != null) promoCodesManager.showManagerDialog();
    }

    private void openLogs() {
        closeAllFullScreenPanels();
        if (connectionLogsManager != null) connectionLogsManager.showFullScreenPanel();
    }

    private void setupNavigationDrawer() {
        if (navView == null) return;
        Menu menu = navView.getMenu();
        menu.clear();
        SubMenu admin = menu.addSubMenu("งานแอดมิน");
        admin.add(1, 100, 0, "หน้าหลัก");
        admin.add(1, 101, 1, "จัดการสมาชิก & เติมเครดิต");
        admin.add(1, 102, 2, "คำขอเติมเงินลูกค้า");
        admin.add(1, 103, 3, "แชตลูกค้า (Live Support)");
        admin.add(1, 104, 4, "สร้างโค้ดเครดิต / โปรโมชั่น");
        admin.add(1, 105, 5, "Connection Logs");
        admin.add(1, 106, 6, "ตั้งค่ารหัสผ่าน Admin");
        admin.add(1, 107, 7, "รายงานผู้กระทำผิด");
        SubMenu sys = menu.addSubMenu("ระบบ");
        sys.add(2, 201, 1, "รีเฟรชข้อมูล");
        sys.add(2, 205, 2, "ออกจากระบบ (Logout)");

        navView.setNavigationItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == 100) {
                closeAllFullScreenPanels();
                refreshHomeStats();
            } else if (id == 101) openUsers();
            else if (id == 102) openTopups();
            else if (id == 103) openChat();
            else if (id == 104) openPromo();
            else if (id == 105) openLogs();
            else if (id == 106) {
                closeAllFullScreenPanels();
                if (adminPasswordManager != null) adminPasswordManager.showFullScreenPanel();
            } else if (id == 201) {
                closeAllFullScreenPanels();
                refreshHomeStats();
            } else if (id == 205) logoutToLoginScreen();
            if (drawerLayout != null) drawerLayout.closeDrawer(GravityCompat.START);
            return true;
        });
    }

    private BitmapDrawable createHamburgerIcon(int color) {
        float density = getResources().getDisplayMetrics().density;
        int size = Math.max(24, Math.round(24 * density));
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setStrokeWidth(Math.max(2f, 2.2f * density));
        paint.setStrokeCap(Paint.Cap.ROUND);
        float left = size * 0.20f;
        float right = size * 0.80f;
        canvas.drawLine(left, size * 0.30f, right, size * 0.30f, paint);
        canvas.drawLine(left, size * 0.50f, right, size * 0.50f, paint);
        canvas.drawLine(left, size * 0.70f, right, size * 0.70f, paint);
        return new BitmapDrawable(getResources(), bitmap);
    }


    private void reviewTopupFromHome(String topupId, boolean approve, String adminNote) {
        try {
            long requestId = Long.parseLong(topupId.trim());
            JSONObject body = new JSONObject();
            body.put("p_request_id", requestId);
            body.put("p_approve", approve);
            if (adminNote != null && !adminNote.trim().isEmpty()) {
                body.put("p_admin_note", adminNote.trim());
            } else {
                body.put("p_admin_note", JSONObject.NULL);
            }
            SupabaseAdminClient.requestAsync(webView,
                    SupabaseAdminClient.SUPABASE_URL + "/rest/v1/rpc/review_topup_request",
                    "POST", body, null,
                    (status, resp, err) -> runOnUiThread(() -> {
                        if (err != null) {
                            Toast.makeText(this, "ผิดพลาด: " + err.getMessage(), Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (status < 200 || status >= 300) {
                            Toast.makeText(this, "HTTP " + status + ": " + SupabaseAdminClient.shortError(resp), Toast.LENGTH_LONG).show();
                            return;
                        }
                        try {
                            JSONObject r = new JSONObject(resp);
                            if (!r.optBoolean("ok", false)) {
                                Toast.makeText(this, r.optString("message", "ไม่สำเร็จ"), Toast.LENGTH_LONG).show();
                            } else if (approve) {
                                double bal = r.optDouble("new_balance", -1);
                                String msg = "อนุมัติสำเร็จ";
                                if (bal >= 0) msg += " (ยอดใหม่ ฿" + String.format(Locale.US, "%.2f", bal) + ")";
                                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                            } else {
                                Toast.makeText(this, "ปฏิเสธแล้ว", Toast.LENGTH_SHORT).show();
                            }
                        } catch (Exception e) {
                            Toast.makeText(this, "ดำเนินการแล้ว", Toast.LENGTH_SHORT).show();
                        }
                        refreshHomeStats();
                    }));
        } catch (Exception e) {
            Toast.makeText(this, "รหัสคำขอไม่ถูกต้อง", Toast.LENGTH_SHORT).show();
        }
    }

    private void logoutToLoginScreen() {
        if (sessionManager != null) sessionManager.clearSession();
        Intent intent = new Intent(this, AdminLoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 1, 0, "รีเฟรชข้อมูล");
        menu.add(0, 2, 1, "ออกจากระบบ");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == 1) {
            closeAllFullScreenPanels();
            refreshHomeStats();
            return true;
        }
        if (item.getItemId() == 2) {
            logoutToLoginScreen();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onResume() {
        super.onResume();
        autoRefreshHandler.removeCallbacks(autoRefreshRunnable);
        autoRefreshHandler.postDelayed(autoRefreshRunnable, AUTO_REFRESH_MS);
    }

    @Override
    protected void onPause() {
        autoRefreshHandler.removeCallbacks(autoRefreshRunnable);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        autoRefreshHandler.removeCallbacks(autoRefreshRunnable);
        if (webView != null) webView.destroy();
        super.onDestroy();
    }






    private static final String PREF_MEMBERS_SEEN = "members_list_seen_at_ms";

    private void markMembersListSeen() {
        getSharedPreferences("aegis_admin_prefs", MODE_PRIVATE)
                .edit()
                .putLong(PREF_MEMBERS_SEEN, System.currentTimeMillis())
                .apply();
    }

    private long getMembersListSeenAtMs() {
        return getSharedPreferences("aegis_admin_prefs", MODE_PRIVATE)
                .getLong(PREF_MEMBERS_SEEN, 0L);
    }

    private void refreshMembersNavBadge() {
        String todayStartUtc = todayUtcStartIso();
        try {
            String encoded = java.net.URLEncoder.encode(todayStartUtc, "UTF-8");
            final long seenAt = getMembersListSeenAtMs();
            SupabaseAdminClient.requestAsync(
                    webView,
                    SupabaseAdminClient.SUPABASE_URL
                            + "/rest/v1/profiles?select=id,created_at&created_at=gte." + encoded
                            + "&order=created_at.desc&limit=200",
                    "GET", null, null,
                    (status, resp, err) -> runOnUiThread(() -> {
                        int count = 0;
                        if (err == null && status >= 200 && status < 300 && resp != null) {
                            try {
                                JSONArray arr = new JSONArray(resp);
                                for (int i = 0; i < arr.length(); i++) {
                                    String ca = arr.getJSONObject(i).optString("created_at", "");
                                    long ms = parseIsoToMs(ca);
                                    if (ms > seenAt) count++;
                                }
                            } catch (Exception ignored) {
                            }
                        }
                        updateNavBadge(R.id.navUsersBadge, count);
                    })
            );
        } catch (Exception e) {
            updateNavBadge(R.id.navUsersBadge, 0);
        }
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

    /** เริ่มต้นวันปัจจุบันแบบ UTC ในรูป ISO สำหรับ filter created_at */
    private String todayUtcStartIso() {
        java.util.Calendar cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0);
        cal.set(java.util.Calendar.MINUTE, 0);
        cal.set(java.util.Calendar.SECOND, 0);
        cal.set(java.util.Calendar.MILLISECOND, 0);
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US);
        fmt.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return fmt.format(cal.getTime());
    }

    private void updateNavBadge(int badgeId, int count) {
        TextView badge = findViewById(badgeId);
        if (badge == null) return;
        if (count <= 0) {
            badge.setVisibility(View.GONE);
            return;
        }
        badge.setVisibility(View.VISIBLE);
        badge.setText(count > 99 ? "99+" : String.valueOf(count));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#EF4444"));
        badge.setBackground(bg);
    }


    /** เรียกจาก SupportChatManager หลังอ่านข้อความแล้ว */
    public void refreshChatBadgeOnly() {
        // นับจากข้อความล่าสุดของลูกค้า (ไม่พึ่ง admin_unread อย่างเดียว)
        recountChatUnreadFromMessages();
    }

    private void recountChatUnreadFromMessages() {
        if (webView == null) {
            updateChatNavBadge(0);
            updateChatNavBadgeCount(0);
            if (tvStatChat != null) tvStatChat.setText("0");
            return;
        }
        SupabaseAdminClient.requestAsync(
                webView,
                SupabaseAdminClient.SUPABASE_URL
                        + "/rest/v1/support_threads?select=id,admin_unread,support_messages(sender_role,created_at)"
                        + "&support_messages.order=created_at.desc&support_messages.limit=1"
                        + "&order=last_message_at.desc&limit=50",
                "GET", null, null,
                (status, resp, err) -> runOnUiThread(() -> {
                    int rooms = 0;
                    int msgs = 0;
                    if (err == null && status >= 200 && status < 300 && resp != null) {
                        try {
                            JSONArray arr = new JSONArray(resp);
                            for (int i = 0; i < arr.length(); i++) {
                                JSONObject th = arr.getJSONObject(i);
                                int au = th.optInt("admin_unread", 0);
                                String role = "";
                                try {
                                    JSONArray m = th.optJSONArray("support_messages");
                                    if (m != null && m.length() > 0) {
                                        role = m.getJSONObject(0).optString("sender_role", "");
                                    }
                                } catch (Exception ignored) {}
                                boolean fromCustomer = "customer".equalsIgnoreCase(role) || "user".equalsIgnoreCase(role);
                                if (fromCustomer || au > 0) {
                                    if (!"admin".equalsIgnoreCase(role) && !"system".equalsIgnoreCase(role)) {
                                        rooms++;
                                        msgs += Math.max(1, au);
                                    }
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }
                    if (tvStatChat != null) tvStatChat.setText(String.valueOf(rooms));
                    updateChatNavBadge(rooms);
                    updateChatNavBadgeCount(msgs);
                })
        );
    }

    public void updateChatNavBadgePublic(int n) { updateChatNavBadge(n); }
    public void updateChatNavBadgeCountPublic(int n) { updateChatNavBadgeCount(n); }

    private void updateChatNavBadge(int roomCount) {
        TextView badge = findViewById(R.id.navChatBadge);
        if (badge == null) return;
        if (roomCount <= 0) {
            badge.setVisibility(View.GONE);
            return;
        }
        badge.setVisibility(View.VISIBLE);
        badge.setText(roomCount > 99 ? "99+" : String.valueOf(roomCount));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#EF4444"));
        badge.setBackground(bg);
    }

    private void updateChatNavBadgeCount(int unreadMessages) {
        TextView badge = findViewById(R.id.navChatBadge);
        if (badge == null) return;
        if (unreadMessages <= 0) {
            badge.setVisibility(View.GONE);
            return;
        }
        badge.setVisibility(View.VISIBLE);
        badge.setText(unreadMessages > 99 ? "99+" : String.valueOf(unreadMessages));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#EF4444"));
        badge.setBackground(bg);
    }

    private void sumAdminUnread(java.util.function.IntConsumer cb) {
        if (webView == null) {
            if (cb != null) cb.accept(0);
            return;
        }
        SupabaseAdminClient.requestAsync(
                webView,
                SupabaseAdminClient.SUPABASE_URL + "/rest/v1/support_threads?select=admin_unread&admin_unread=gt.0&limit=100",
                "GET", null, null,
                (status, resp, err) -> runOnUiThread(() -> {
                    int sum = 0;
                    if (err == null && status >= 200 && status < 300 && resp != null) {
                        try {
                            JSONArray arr = new JSONArray(resp);
                            for (int i = 0; i < arr.length(); i++) {
                                sum += arr.getJSONObject(i).optInt("admin_unread", 0);
                            }
                        } catch (Exception ignored) {
                        }
                    }
                    if (cb != null) cb.accept(sum);
                })
        );
    }

    public void launchSupportImagePicker() {
        try {
            if (supportImagePicker != null) {
                supportImagePicker.launch("image/*");
            } else {
                Toast.makeText(this, "ตัวเลือกรูปยังไม่พร้อม", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "เปิดแกลเลอรีไม่ได้: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (supportChatManager != null) {
            supportChatManager.onActivityResult(requestCode, resultCode, data);
        }
    }

}
