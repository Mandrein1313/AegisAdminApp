package com.dev.ministudio.auth;

import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

import com.dev.ministudio.MainActivity;
import com.dev.ministudio.R;
import com.dev.ministudio.SupabaseAdminClient;
import com.google.android.material.textfield.TextInputEditText;

public class AdminLoginActivity extends AppCompatActivity {

    private EditText etAdminEmail;
    private TextInputEditText etAdminPassword;
    private Button btnAdminLogin;
    private Button btnResetPasswordLink;
    private TextView tvBackHome;
    private ProgressBar pbLoginLoading;
    private TextView tvAlertError;

    private AdminSessionManager sessionManager;
    private AdminAuthRepository authRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sessionManager = new AdminSessionManager(this);
        if (sessionManager.isLoggedIn()) {
            goToMainDashboard();
            return;
        }

        applyBlackTopChrome();
        setContentView(R.layout.activity_admin_login);

        authRepository = new AdminAuthRepository(
                SupabaseAdminClient.SUPABASE_URL,
                SupabaseAdminClient.SUPABASE_ANON_KEY
        );

        etAdminEmail = findViewById(R.id.etAdminEmail);
        etAdminPassword = findViewById(R.id.etAdminPassword);
        btnAdminLogin = findViewById(R.id.btnAdminLogin);
        btnResetPasswordLink = findViewById(R.id.btnResetPasswordLink);
        tvBackHome = findViewById(R.id.tvBackHome);
        pbLoginLoading = findViewById(R.id.pbLoginLoading);
        tvAlertError = findViewById(R.id.tvAlertError);

        setupFieldFocusStyles();

        btnAdminLogin.setOnClickListener(v -> attemptLogin());
        btnResetPasswordLink.setOnClickListener(v -> sendPasswordResetEmail());
        if (tvBackHome != null) {
            tvBackHome.setOnClickListener(v -> finish());
        }
    }

    private void applyBlackTopChrome() {
        Window window = getWindow();
        if (window == null) return;
        WindowCompat.setDecorFitsSystemWindows(window, true);
        window.setStatusBarColor(Color.parseColor("#000000"));
        window.setNavigationBarColor(Color.parseColor("#000000"));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.setSystemBarsAppearance(
                        0,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                );
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            View decor = window.getDecorView();
            int flags = decor.getSystemUiVisibility();
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    private void setupFieldFocusStyles() {
        if (etAdminEmail != null) {
            etAdminEmail.setOnFocusChangeListener((v, hasFocus) ->
                    v.setBackgroundResource(hasFocus
                            ? R.drawable.bg_input_focused_amber
                            : R.drawable.bg_input_unfocused_dark));
        }
        if (etAdminPassword != null) {
            etAdminPassword.setOnFocusChangeListener((v, hasFocus) ->
                    v.setBackgroundResource(hasFocus
                            ? R.drawable.bg_input_focused_amber
                            : R.drawable.bg_input_unfocused_dark));
        }
    }

    private void attemptLogin() {
        hideError();
        String email = etAdminEmail.getText().toString().trim();
        String password = etAdminPassword.getText() != null
                ? etAdminPassword.getText().toString()
                : "";

        if (TextUtils.isEmpty(email)) {
            showError("กรุณากรอกอีเมลผู้ดูแลระบบ");
            return;
        }
        if (TextUtils.isEmpty(password)) {
            showError("กรุณากรอกรหัสผ่าน");
            return;
        }

        setLoading(true);
        authRepository.loginAdmin(email, password, new AdminAuthRepository.AuthCallback() {
            @Override
            public void onSuccess(String accessToken, String refreshToken, String userId, String userEmail, String fullName) {
                runOnUiThread(() -> {
                    setLoading(false);
                    sessionManager.saveSession(accessToken, refreshToken, userId, userEmail, fullName);
                    goToMainDashboard();
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    setLoading(false);
                    showError(message);
                });
            }
        });
    }

    private void sendPasswordResetEmail() {
        hideError();
        String email = etAdminEmail.getText().toString().trim();
        if (TextUtils.isEmpty(email)) {
            showError("กรุณากรอกอีเมลผู้ดูแลระบบก่อนส่งลิงก์รีเซ็ตรหัสผ่าน");
            return;
        }

        setLoading(true);
        authRepository.sendPasswordReset(email, new AdminAuthRepository.SimpleCallback() {
            @Override
            public void onSuccess(String message) {
                runOnUiThread(() -> {
                    setLoading(false);
                    Toast.makeText(AdminLoginActivity.this, message, Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    setLoading(false);
                    showError(message);
                });
            }
        });
    }

    private void goToMainDashboard() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void setLoading(boolean loading) {
        btnAdminLogin.setEnabled(!loading);
        btnResetPasswordLink.setEnabled(!loading);
        btnAdminLogin.setText(loading ? "กำลังตรวจสอบสิทธิ์..." : "เข้าสู่ระบบผู้ดูแลระบบ");
        pbLoginLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    private void showError(String msg) {
        tvAlertError.setText(msg);
        tvAlertError.setVisibility(View.VISIBLE);
    }

    private void hideError() {
        tvAlertError.setVisibility(View.GONE);
    }
}
