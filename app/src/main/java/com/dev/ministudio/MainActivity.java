package com.dev.ministudio;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.SubMenu;
import android.view.View;
import android.view.Window;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;

import com.dev.ministudio.auth.AdminLoginActivity;
import com.dev.ministudio.auth.AdminSessionManager;
import com.google.android.material.navigation.NavigationView;

import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends AppCompatActivity {

    private DrawerLayout drawerLayout;
    private NavigationView navView;
    private WebView webView;
    private Toolbar toolbar;

    private TextView tvHomeGreeting;
    private TextView tvHomeEmail;
    private TextView tvHomeStatus;
    private TextView tvStatMembers;
    private TextView tvStatOrders;
    private TextView tvStatPending;
    private TextView tvStatChat;

    private UsersManager usersManager;
    private TopupsManager topupsManager;
    private SupportChatManager supportChatManager;
    private PromoCodesManager promoCodesManager;
    private ConnectionLogsManager connectionLogsManager;
    private AdminPasswordManager adminPasswordManager;
    private AdminSessionManager sessionManager;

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
                View decorView = window.getDecorView();
                decorView.setSystemUiVisibility(
                        decorView.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                );
            }
        }

        drawerLayout = findViewById(R.id.drawerLayout);
        navView = findViewById(R.id.navView);
        toolbar = findViewById(R.id.adminToolbar);
        webView = findViewById(R.id.adminWebView);

        tvHomeGreeting = findViewById(R.id.tvHomeGreeting);
        tvHomeEmail = findViewById(R.id.tvHomeEmail);
        tvHomeStatus = findViewById(R.id.tvHomeStatus);
        tvStatMembers = findViewById(R.id.tvStatMembers);
        tvStatOrders = findViewById(R.id.tvStatOrders);
        tvStatPending = findViewById(R.id.tvStatPending);
        tvStatChat = findViewById(R.id.tvStatChat);

        if (toolbar != null) {
            toolbar.setBackgroundColor(Color.parseColor("#070B14"));
            toolbar.setTitle("Aegis Admin");
            toolbar.setSubtitle("หน้าหลัก");
            toolbar.setNavigationIcon(createHamburgerIcon(Color.WHITE));
            toolbar.setNavigationContentDescription("เปิดเมนู");
            try {
                setSupportActionBar(toolbar);
            } catch (IllegalStateException ignored) {
            }
            toolbar.setNavigationOnClickListener(v -> {
                if (drawerLayout == null) return;
                if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    drawerLayout.closeDrawer(GravityCompat.START);
                } else {
                    drawerLayout.openDrawer(GravityCompat.START);
                }
            });
        }

        // Hidden WebView still used by managers for token fallback
        if (webView != null) {
            webView.getSettings().setJavaScriptEnabled(true);
            webView.setBackgroundColor(Color.TRANSPARENT);
        }

        usersManager = new UsersManager(this, webView);
        topupsManager = new TopupsManager(this, webView);
        supportChatManager = new SupportChatManager(this, webView);
        promoCodesManager = new PromoCodesManager(this, webView);
        connectionLogsManager = new ConnectionLogsManager(this, webView);
        adminPasswordManager = new AdminPasswordManager(this, webView);

        setupHomeUi();
        setupNavigationDrawer();
        applyCardStyles();

        String name = sessionManager.getFullName();
        String email = sessionManager.getEmail();
        if (tvHomeGreeting != null) {
            tvHomeGreeting.setText("สวัสดี, " + (name != null && !name.isEmpty() ? name : "Admin"));
        }
        if (tvHomeEmail != null) {
            tvHomeEmail.setText(email != null ? email : "");
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (drawerLayout != null && drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    drawerLayout.closeDrawer(GravityCompat.START);
                    return;
                }
                if (anyPanelShowing()) {
                    closeAllFullScreenPanels();
                    if (toolbar != null) toolbar.setSubtitle("หน้าหลัก");
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });

        refreshHomeStats();
    }

    private void setupHomeUi() {
        Button btnRefresh = findViewById(R.id.btnHomeRefresh);
        if (btnRefresh != null) {
            btnRefresh.setOnClickListener(v -> refreshHomeStats());
        }

        View btnTopups = findViewById(R.id.btnActionTopups);
        if (btnTopups != null) {
            btnTopups.setOnClickListener(v -> openTopups());
        }
        View btnChat = findViewById(R.id.btnActionChat);
        if (btnChat != null) {
            btnChat.setOnClickListener(v -> openChat());
        }
        View btnUsers = findViewById(R.id.btnActionUsers);
        if (btnUsers != null) {
            btnUsers.setOnClickListener(v -> openUsers());
        }
        View btnPromo = findViewById(R.id.btnActionPromo);
        if (btnPromo != null) {
            btnPromo.setOnClickListener(v -> openPromo());
        }
        View btnLogs = findViewById(R.id.btnActionLogs);
        if (btnLogs != null) {
            btnLogs.setOnClickListener(v -> openLogs());
        }

        // Tap stats to open related panel
        View cardPending = findViewById(R.id.cardPendingTopups);
        if (cardPending != null) cardPending.setOnClickListener(v -> openTopups());
        View cardChat = findViewById(R.id.cardUnreadChat);
        if (cardChat != null) cardChat.setOnClickListener(v -> openChat());
        View cardMembers = findViewById(R.id.cardMembers);
        if (cardMembers != null) cardMembers.setOnClickListener(v -> openUsers());
    }

    private void applyCardStyles() {
        int[] ids = {
                R.id.cardMembers, R.id.cardOrders, R.id.cardPendingTopups, R.id.cardUnreadChat,
                R.id.btnActionTopups, R.id.btnActionChat, R.id.btnActionUsers,
                R.id.btnActionPromo, R.id.btnActionLogs
        };
        for (int id : ids) {
            View v = findViewById(id);
            if (v != null) {
                v.setBackground(roundedBg("#0F172A", "#1E293B", 14f));
            }
        }
    }

    private GradientDrawable roundedBg(String fill, String stroke, float radiusDp) {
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

        // profiles count
        SupabaseAdminClient.requestAsync(webView,
                SupabaseAdminClient.SUPABASE_URL + "/rest/v1/profiles?select=id&limit=1000",
                "GET", null, null,
                (status, resp, err) -> runOnUiThread(() -> {
                    int n = countJsonArray(status, resp, err);
                    if (tvStatMembers != null) tvStatMembers.setText(n >= 0 ? n + " บัญชี" : "—");
                }));

        // financial transactions count
        SupabaseAdminClient.requestAsync(webView,
                SupabaseAdminClient.SUPABASE_URL + "/rest/v1/financial_transactions?select=id&limit=1000",
                "GET", null, null,
                (status, resp, err) -> runOnUiThread(() -> {
                    int n = countJsonArray(status, resp, err);
                    if (tvStatOrders != null) tvStatOrders.setText(n >= 0 ? n + " รายการ" : "—");
                }));

        // pending topups
        SupabaseAdminClient.requestAsync(webView,
                SupabaseAdminClient.SUPABASE_URL + "/rest/v1/topup_requests?status=eq.pending&select=id&limit=100",
                "GET", null, null,
                (status, resp, err) -> runOnUiThread(() -> {
                    int n = countJsonArray(status, resp, err);
                    if (tvStatPending != null) tvStatPending.setText(n >= 0 ? String.valueOf(n) : "—");
                }));

        // chat unread threads
        SupabaseAdminClient.requestAsync(webView,
                SupabaseAdminClient.SUPABASE_URL + "/rest/v1/support_threads?admin_unread=gt.0&select=id&limit=100",
                "GET", null, null,
                (status, resp, err) -> runOnUiThread(() -> {
                    int n = countJsonArray(status, resp, err);
                    if (tvStatChat != null) tvStatChat.setText(n >= 0 ? String.valueOf(n) : "—");
                    if (tvHomeStatus != null) {
                        tvHomeStatus.setText("อัปเดตล่าสุดเมื่อสักครู่");
                    }
                }));
    }

    private int countJsonArray(int status, String resp, Exception err) {
        if (err != null || status < 200 || status >= 300 || resp == null) return -1;
        try {
            JSONArray arr = new JSONArray(resp);
            return arr.length();
        } catch (Exception e) {
            return -1;
        }
    }

    private boolean anyPanelShowing() {
        return (usersManager != null && usersManager.isShowing())
                || (topupsManager != null && topupsManager.isShowing())
                || (supportChatManager != null && supportChatManager.isShowing())
                || (connectionLogsManager != null && connectionLogsManager.isShowing())
                || (adminPasswordManager != null && adminPasswordManager.isShowing());
    }

    private void closeAllFullScreenPanels() {
        if (usersManager != null) usersManager.closePanel();
        if (topupsManager != null) topupsManager.closePanel();
        if (supportChatManager != null) supportChatManager.closePanel();
        if (connectionLogsManager != null) connectionLogsManager.closePanel();
        if (adminPasswordManager != null) adminPasswordManager.closePanel();
    }

    private void openUsers() {
        closeAllFullScreenPanels();
        if (toolbar != null) toolbar.setSubtitle("จัดการสมาชิก");
        if (usersManager != null) usersManager.showFullScreenPanel();
    }

    private void openTopups() {
        closeAllFullScreenPanels();
        if (toolbar != null) toolbar.setSubtitle("คำขอเติมเงิน");
        if (topupsManager != null) topupsManager.showFullScreenPanel();
    }

    private void openChat() {
        closeAllFullScreenPanels();
        if (toolbar != null) toolbar.setSubtitle("แชตลูกค้า");
        if (supportChatManager != null) supportChatManager.showFullScreenPanel();
    }

    private void openPromo() {
        closeAllFullScreenPanels();
        if (toolbar != null) toolbar.setSubtitle("โค้ดโปรโมชั่น");
        if (promoCodesManager != null) promoCodesManager.showManagerDialog();
    }

    private void openLogs() {
        closeAllFullScreenPanels();
        if (toolbar != null) toolbar.setSubtitle("Connection Logs");
        if (connectionLogsManager != null) connectionLogsManager.showFullScreenPanel();
    }

    private void setupNavigationDrawer() {
        if (navView == null) return;
        Menu menu = navView.getMenu();
        menu.clear();

        SubMenu adminSections = menu.addSubMenu("งานแอดมิน");
        adminSections.add(1, 100, 0, "หน้าหลัก");
        adminSections.add(1, 101, 1, "จัดการสมาชิก & เติมเครดิต");
        adminSections.add(1, 102, 2, "คำขอเติมเงินลูกค้า");
        adminSections.add(1, 103, 3, "แชตลูกค้า (Live Support)");
        adminSections.add(1, 104, 4, "สร้างโค้ดเครดิต / โปรโมชั่น");
        adminSections.add(1, 105, 5, "Connection Logs");
        adminSections.add(1, 106, 6, "ตั้งค่ารหัสผ่าน Admin");

        SubMenu systemGroup = menu.addSubMenu("ระบบ");
        systemGroup.add(2, 201, 1, "รีเฟรชข้อมูลหน้าหลัก");
        systemGroup.add(2, 205, 2, "ออกจากระบบ (Logout)");

        navView.setNavigationItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == 100) {
                closeAllFullScreenPanels();
                if (toolbar != null) toolbar.setSubtitle("หน้าหลัก");
                refreshHomeStats();
            } else if (id == 101) {
                openUsers();
            } else if (id == 102) {
                openTopups();
            } else if (id == 103) {
                openChat();
            } else if (id == 104) {
                openPromo();
            } else if (id == 105) {
                openLogs();
            } else if (id == 106) {
                closeAllFullScreenPanels();
                if (toolbar != null) toolbar.setSubtitle("ตั้งค่ารหัสผ่าน Admin");
                if (adminPasswordManager != null) adminPasswordManager.showFullScreenPanel();
            } else if (id == 201) {
                closeAllFullScreenPanels();
                if (toolbar != null) toolbar.setSubtitle("หน้าหลัก");
                refreshHomeStats();
                Toast.makeText(this, "รีเฟรชแล้ว", Toast.LENGTH_SHORT).show();
            } else if (id == 205) {
                logoutToLoginScreen();
            }

            if (drawerLayout != null) {
                drawerLayout.closeDrawer(GravityCompat.START);
            }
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
        float yTop = size * 0.30f;
        float yMid = size * 0.50f;
        float yBot = size * 0.70f;

        canvas.drawLine(left, yTop, right, yTop, paint);
        canvas.drawLine(left, yMid, right, yMid, paint);
        canvas.drawLine(left, yBot, right, yBot, paint);

        return new BitmapDrawable(getResources(), bitmap);
    }

    private void logoutToLoginScreen() {
        if (sessionManager != null) {
            sessionManager.clearSession();
        }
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
        int id = item.getItemId();
        if (id == 1) {
            closeAllFullScreenPanels();
            if (toolbar != null) toolbar.setSubtitle("หน้าหลัก");
            refreshHomeStats();
            return true;
        } else if (id == 2) {
            logoutToLoginScreen();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }
}
