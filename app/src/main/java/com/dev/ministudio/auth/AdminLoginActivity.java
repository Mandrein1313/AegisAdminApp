package com.dev.ministudio.auth;

import android.content.Intent;
import android.os.Bundle;
import android.os.Build;
import android.graphics.Color;
import android.view.Window;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.dev.ministudio.MainActivity;
import com.dev.ministudio.R;
import com.dev.ministudio.SupabaseAdminClient;
import com.google.android.material.textfield.TextInputEditText;

public class AdminLoginActivity extends AppCompatActivity {

    private EditText etAdminEmail;
    private TextInputEditText etAdminPassword;
    private Button btnAdminLogin;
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

        setContentView(R.layout.activity_admin_login);

        // Keep the Android status bar (clock, signal and battery area) pure black
        // with light system icons for clear contrast on the login screen.
        Window window = getWindow();
        if (window != null) {
            window.setStatusBarColor(Color.BLACK);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                View decor = window.getDecorView();
                decor.setSystemUiVisibility(
                        decor.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                );
            }
        }

        authRepository = new AdminAuthRepository(
                SupabaseAdminClient.SUPABASE_URL,
                SupabaseAdminClient.SUPABASE_ANON_KEY
        );

        etAdminEmail = findViewById(R.id.etAdminEmail);
        etAdminPassword = findViewById(R.id.etAdminPassword);
        btnAdminLogin = findViewById(R.id.btnAdminLogin);
        pbLoginLoading = findViewById(R.id.pbLoginLoading);
        tvAlertError = findViewById(R.id.tvAlertError);

        btnAdminLogin.setOnClickListener(v -> attemptLogin());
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

    private void goToMainDashboard() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void setLoading(boolean loading) {
        btnAdminLogin.setEnabled(!loading);
        btnAdminLogin.setText(loading ? "กำลังตรวจสอบสิทธิ์..." : "เข้าสู่ระบบ Admin");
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
