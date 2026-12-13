package com.dev.ministudio;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.SubMenu;
import android.view.View;
import android.view.Window;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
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

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class MainActivity extends AppCompatActivity {

    public static final String ADMIN_LOGIN_URL = "https://mandrein1313.github.io/aegisvpn-web/admin-login.html";
    public static final String ADMIN_DASHBOARD_URL = "https://mandrein1313.github.io/aegisvpn-web/admin.html";

    private static final Set<String> ALLOWED_HOSTS = new HashSet<>(Arrays.asList(
            "mandrein1313.github.io",
            "supabase.co"
    ));

    private DrawerLayout drawerLayout;
    private NavigationView navView;
    private WebView webView;
    private ProgressBar progressBar;
    private LinearLayout offlineOverlay;
    private Toolbar toolbar;

    private UsersManager usersManager;
    private TopupsManager topupsManager;
    private SupportChatManager supportChatManager;
    private PromoCodesManager promoCodesManager;
    private ConnectionLogsManager connectionLogsManager;
    private AdminPasswordManager adminPasswordManager;
    private AdminSessionManager sessionManager;
    private OverviewStatsManager overviewStatsManager;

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
            window.setStatusBarColor(Color.BLACK);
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

        if (toolbar != null) {
            toolbar.setBackgroundColor(Color.BLACK);
            toolbar.setTitle("Aegis Admin Console");
            toolbar.setSubtitle("Admin Login");
            toolbar.setNavigationIcon(createHamburgerIcon(Color.WHITE));
            toolbar.setNavigationContentDescription("เปิดเมนู");
            try {
                setSupportActionBar(toolbar);
            } catch (IllegalStateException ignored) {
            }
            toolbar.setNavigationOnClickListener(v -> {
                if (drawerLayout != null) {
                    if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                        drawerLayout.closeDrawer(GravityCompat.START);
                    } else {
                        drawerLayout.openDrawer(GravityCompat.START);
                    }
                }
            });
        }

        webView = findViewById(R.id.adminWebView);
        progressBar = findViewById(R.id.pageProgressBar);
        offlineOverlay = findViewById(R.id.offlineOverlay);
        Button btnRetry = findViewById(R.id.btnRetry);

        if (webView == null) {
            Toast.makeText(this, "ไม่พบ WebView ในหน้าจอ", Toast.LENGTH_SHORT).show();
            return;
        }

        usersManager = new UsersManager(this, webView);
        topupsManager = new TopupsManager(this, webView);
        supportChatManager = new SupportChatManager(this, webView);
        promoCodesManager = new PromoCodesManager(this, webView);
        connectionLogsManager = new ConnectionLogsManager(this, webView);
        adminPasswordManager = new AdminPasswordManager(this, webView);
        overviewStatsManager = new OverviewStatsManager(this, webView);
        overviewStatsManager.refreshStats();
        setupNavigationDrawer();

        webView.setBackgroundColor(Color.BLACK);
        if (offlineOverlay != null) {
            offlineOverlay.setBackgroundColor(Color.BLACK);
        }

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, true);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null) return true;
                return handleUrlNavigation(request.getUrl());
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrlNavigation(url != null ? Uri.parse(url) : null);
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (offlineOverlay != null) offlineOverlay.setVisibility(View.GONE);
                if (progressBar != null) progressBar.setVisibility(View.VISIBLE);
                if (toolbar != null && url != null) {
                    toolbar.setSubtitle(url.contains("admin.html") ? "Admin Console" : "Admin Login");
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (progressBar != null) progressBar.setVisibility(View.GONE);
                if (webView != null) {
                    webView.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request != null && request.isForMainFrame()) {
                    if (progressBar != null) progressBar.setVisibility(View.GONE);
                    if (offlineOverlay != null) offlineOverlay.setVisibility(View.VISIBLE);
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (progressBar != null) {
                    progressBar.setProgress(newProgress);
                    if (newProgress >= 100) {
                        progressBar.setVisibility(View.GONE);
                    }
                }
            }
        });

        if (btnRetry != null) {
            btnRetry.setOnClickListener(v -> {
                if (offlineOverlay != null) offlineOverlay.setVisibility(View.GONE);
                loadFreshUrl(ADMIN_LOGIN_URL);
            });
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (drawerLayout != null && drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    drawerLayout.closeDrawer(GravityCompat.START);
                } else if (usersManager != null && usersManager.isShowing()) {
                    usersManager.closePanel();
                } else if (topupsManager != null && topupsManager.isShowing()) {
                    topupsManager.closePanel();
                } else if (supportChatManager != null && supportChatManager.isShowing()) {
                    supportChatManager.closePanel();
                } else if (connectionLogsManager != null && connectionLogsManager.isShowing()) {
                    connectionLogsManager.closePanel();
                } else if (adminPasswordManager != null && adminPasswordManager.isShowing()) {
                    adminPasswordManager.closePanel();
                } else if (webView != null && webView.canGoBack()) {
                    webView.goBack();
                } else {
                    finish();
                }
            }
        });

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(ADMIN_LOGIN_URL);
        }
    }

    private void closeAllFullScreenPanels() {
        if (usersManager != null) usersManager.closePanel();
        if (topupsManager != null) topupsManager.closePanel();
        if (supportChatManager != null) supportChatManager.closePanel();
        if (connectionLogsManager != null) connectionLogsManager.closePanel();
        if (adminPasswordManager != null) adminPasswordManager.closePanel();
    }

    private void setupNavigationDrawer() {
        if (navView == null) return;
        Menu menu = navView.getMenu();
        menu.clear();

        SubMenu adminSections = menu.addSubMenu("ทางลัดหน้าแอดมิน");
        adminSections.add(1, 101, 1, "จัดการสมาชิก & เติมเครดิต");
        adminSections.add(1, 102, 2, "คำขอเติมเงินลูกค้า");
        adminSections.add(1, 103, 3, "แชตลูกค้า (Live Support)");
        adminSections.add(1, 104, 4, "สร้างโค้ดเครดิต / โปรโมชั่น");
        adminSections.add(1, 105, 5, "Connection Logs");
        adminSections.add(1, 106, 6, "ตั้งค่ารหัสผ่าน Admin");

        SubMenu pagesGroup = menu.addSubMenu("หน้าหลักและระบบ");
        pagesGroup.add(2, 201, 1, "หน้าเข้าสู่ระบบแอดมิน");
        pagesGroup.add(2, 202, 2, "หน้า Console หลัก");
        pagesGroup.add(2, 203, 3, "ล้างแคช & โหลดสด");
        pagesGroup.add(2, 204, 4, "เปิดในเบราว์เซอร์ภายนอก");
        pagesGroup.add(2, 205, 5, "ออกจากระบบ (Logout)");

        navView.setNavigationItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == 101) {
                closeAllFullScreenPanels();
                if (toolbar != null) toolbar.setSubtitle("จัดการสมาชิก & เติมเครดิต");
                if (usersManager != null) usersManager.showFullScreenPanel();
            } else if (id == 102) {
                closeAllFullScreenPanels();
                if (toolbar != null) toolbar.setSubtitle("คำขอเติมเงินลูกค้า");
                if (topupsManager != null) topupsManager.showFullScreenPanel();
            } else if (id == 103) {
                closeAllFullScreenPanels();
                if (toolbar != null) toolbar.setSubtitle("แชตลูกค้า (Live Support)");
                if (supportChatManager != null) supportChatManager.showFullScreenPanel();
            } else if (id == 104) {
                closeAllFullScreenPanels();
                if (toolbar != null) toolbar.setSubtitle("สร้างโค้ดเครดิต / โปรโมชั่น");
                if (promoCodesManager != null) promoCodesManager.showManagerDialog();
            } else if (id == 105) {
                closeAllFullScreenPanels();
                if (toolbar != null) toolbar.setSubtitle("Connection Logs");
                if (connectionLogsManager != null) connectionLogsManager.showFullScreenPanel();
            } else if (id == 106) {
                closeAllFullScreenPanels();
                if (toolbar != null) toolbar.setSubtitle("ตั้งค่ารหัสผ่าน Admin");
                if (adminPasswordManager != null) adminPasswordManager.showFullScreenPanel();
            } else if (id == 201) {
                closeAllFullScreenPanels();
                openAdminUrl(ADMIN_LOGIN_URL);
            } else if (id == 202) {
                closeAllFullScreenPanels();
                openAdminUrl(ADMIN_DASHBOARD_URL);
            } else if (id == 203) {
                closeAllFullScreenPanels();
                clearCacheAndReloadFresh();
            } else if (id == 204) {
                String currentUrl = (webView != null && webView.getUrl() != null)
                        ? webView.getUrl()
                        : ADMIN_LOGIN_URL;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)));
                } catch (Exception e) {
                    Toast.makeText(this, "ไม่สามารถเปิดเบราว์เซอร์ได้", Toast.LENGTH_SHORT).show();
                }
            } else if (id == 205) {
                logoutToLoginScreen();
            }

            if (drawerLayout != null) {
                drawerLayout.closeDrawer(GravityCompat.START);
            }
            return true;
        });
    }

    private void openAdminUrl(String targetUrl) {
        if (offlineOverlay != null) offlineOverlay.setVisibility(View.GONE);
        if (webView != null) {
            webView.loadUrl(targetUrl);
        }
    }

    private void loadFreshUrl(String targetUrl) {
        if (offlineOverlay != null) offlineOverlay.setVisibility(View.GONE);
        if (webView != null) {
            webView.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
            webView.loadUrl(targetUrl);
        }
    }

    private void clearCacheAndReloadFresh() {
        if (offlineOverlay != null) offlineOverlay.setVisibility(View.GONE);
        if (webView == null) return;

        webView.clearCache(true);
        webView.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);

        String currentUrl = webView.getUrl();
        if (currentUrl == null || currentUrl.trim().isEmpty()) {
            currentUrl = ADMIN_LOGIN_URL;
        }
        webView.loadUrl(currentUrl);
        Toast.makeText(this, "ล้างแคชและกำลังโหลดหน้าใหม่แล้ว", Toast.LENGTH_SHORT).show();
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

    private boolean handleUrlNavigation(Uri uri) {
        if (uri == null || uri.getScheme() == null) return true;
        String scheme = uri.getScheme().toLowerCase();
        if (!"https".equals(scheme)) {
            Toast.makeText(this, "อนุญาตเฉพาะการเชื่อมต่อ HTTPS เท่านั้น", Toast.LENGTH_SHORT).show();
            return true;
        }
        String host = uri.getHost() != null ? uri.getHost().toLowerCase() : "";
        if (isAllowedHost(host)) {
            return false;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "ไม่สามารถเปิดลิงก์ภายนอกได้", Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    private boolean isAllowedHost(String host) {
        if (host.isEmpty()) return false;
        for (String allowed : ALLOWED_HOSTS) {
            if (host.equals(allowed) || host.endsWith("." + allowed)) {
                return true;
            }
        }
        return false;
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
        menu.add(0, 1, 0, "หน้าเข้าสู่ระบบแอดมิน");
        menu.add(0, 2, 1, "รีเฟรชหน้า");
        menu.add(0, 3, 2, "ล้างแคช & โหลดสด");
        menu.add(0, 4, 3, "ออกจากระบบ");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == 1) {
            openAdminUrl(ADMIN_LOGIN_URL);
            return true;
        } else if (id == 2) {
            if (offlineOverlay != null) offlineOverlay.setVisibility(View.GONE);
            if (webView != null) webView.reload();
            return true;
        } else if (id == 3) {
            clearCacheAndReloadFresh();
            return true;
        } else if (id == 4) {
            logoutToLoginScreen();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) {
            webView.saveState(outState);
        }
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    public void openUsersPanelFromOverview() {
        closeAllFullScreenPanels();
        if (toolbar != null) toolbar.setSubtitle("จัดการสมาชิก & เติมเครดิต");
        if (usersManager != null) usersManager.showFullScreenPanel();
    }

    public void openTopupsPanelFromOverview() {
        closeAllFullScreenPanels();
        if (toolbar != null) toolbar.setSubtitle("คำขอเติมเงินลูกค้า");
        if (topupsManager != null) topupsManager.showFullScreenPanel();
    }

    public void openLogsPanelFromOverview() {
        closeAllFullScreenPanels();
        if (toolbar != null) toolbar.setSubtitle("Connection Logs");
        if (connectionLogsManager != null) connectionLogsManager.showFullScreenPanel();
    }
}
