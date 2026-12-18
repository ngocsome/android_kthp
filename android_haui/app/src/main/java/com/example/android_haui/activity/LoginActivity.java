package com.example.android_haui.activity;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.android_haui.R;
import com.example.android_haui.database.DatabaseHelper;
import com.example.android_haui.utils.SessionManager;

public class LoginActivity extends AppCompatActivity {
    private DatabaseHelper db;
    private EditText username;
    private EditText displayName;
    private EditText password;
    private TextView title;
    private TextView helper;
    private Button submit;
    private TextView toggle;
    private boolean registering;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        db = new DatabaseHelper(this);
        username = findViewById(R.id.edtLoginUsername);
        displayName = findViewById(R.id.edtLoginDisplayName);
        password = findViewById(R.id.edtLoginPassword);
        title = findViewById(R.id.txtLoginTitle);
        helper = findViewById(R.id.txtLoginHelper);
        submit = findViewById(R.id.btnLoginSubmit);
        toggle = findViewById(R.id.btnLoginToggle);
        submit.setOnClickListener(v -> submit());
        toggle.setOnClickListener(v -> {
            registering = !registering;
            updateMode();
        });
    }

    private void updateMode() {
        title.setText(registering ? "Tạo tài khoản người dùng" : "Đăng nhập");
        displayName.setVisibility(registering ? View.VISIBLE : View.GONE);
        submit.setText(registering ? "Tạo tài khoản" : "Đăng nhập");
        toggle.setText(registering ? "Đã có tài khoản? Đăng nhập" : "Tạo tài khoản người dùng");
        helper.setVisibility(registering ? View.GONE : View.VISIBLE);
    }

    private void submit() {
        try {
            submitWithDatabase();
        } catch (RuntimeException error) {
            Log.e("LoginActivity", "Login database operation failed", error);
            Toast.makeText(this,
                    "Không thể truy cập dữ liệu ứng dụng. Vui lòng kiểm tra cấu hình database.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void submitWithDatabase() {
        String user = username.getText().toString().trim();
        String pass = password.getText().toString();
        if (TextUtils.isEmpty(user) || TextUtils.isEmpty(pass)) {
            Toast.makeText(this, "Nhập tên đăng nhập và mật khẩu", Toast.LENGTH_SHORT).show();
            return;
        }
        int userId;
        if (registering) {
            String name = displayName.getText().toString().trim();
            if (TextUtils.isEmpty(name) || pass.length() < 6 || user.length() < 3) {
                Toast.makeText(this, "Tên đăng nhập cần 3 ký tự, tên hiển thị và mật khẩu ít nhất 6 ký tự", Toast.LENGTH_LONG).show();
                return;
            }
            long result = db.registerUser(user, name, pass);
            if (result <= 0) {
                Toast.makeText(this, "Tên đăng nhập đã tồn tại hoặc thông tin không hợp lệ", Toast.LENGTH_LONG).show();
                return;
            }
            userId = (int) result;
        } else {
            userId = db.authenticate(user, pass);
            if (userId < 0) {
                Toast.makeText(this, "Tên đăng nhập hoặc mật khẩu chưa đúng", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        SessionManager.signIn(this, userId, db.getUserValue(userId, "role"));
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (db != null) db.close();
    }
}
