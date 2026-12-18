package com.example.android_haui.activity;

import com.example.android_haui.R;
import com.example.android_haui.fragment.RoomListFragment;
import com.example.android_haui.fragment.SearchFragment;
import com.example.android_haui.fragment.StatisticsFragment;
import com.example.android_haui.fragment.StatusFragment;
import com.example.android_haui.fragment.ScheduleFragment;
import com.example.android_haui.receiver.ScheduleReceiver;
import com.example.android_haui.utils.SessionManager;

import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.badge.BadgeDrawable;
import com.google.android.material.bottomnavigation.BottomNavigationView;

public class MainActivity extends AppCompatActivity {

    private BottomNavigationView bottomNav;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (SessionManager.userId(this) < 0) {
            startActivity(new android.content.Intent(
                    this, LoginActivity.class
            ));
            finish();
            return;
        }

        // Hiển thị giao diện chính
        setContentView(R.layout.activity_main);

        // Đồng bộ trạng thái phòng, xin quyền thông báo
        // và thiết lập AlarmManager
        ScheduleReceiver.enable(this);

        // Xử lý khoảng cách thanh trạng thái
        ViewCompat.setOnApplyWindowInsetsListener(
                findViewById(R.id.main), (v, insets) -> {
                    Insets bars = insets.getInsets(
                            WindowInsetsCompat.Type.systemBars()
                    );
                    v.setPadding(
                            bars.left, bars.top,
                            bars.right, bars.bottom
                    );
                    return WindowInsetsCompat.CONSUMED;
                });

        bottomNav = findViewById(R.id.bottomNav);

        bottomNav.getMenu()
                .findItem(R.id.nav_status)
                .setVisible(SessionManager.isAdmin(this));
        bottomNav.getMenu()
                .findItem(R.id.nav_statistics)
                .setVisible(SessionManager.isAdmin(this));

        refreshScheduleBadge();
        // Chuyển màn hình khi chọn mục trên thanh điều hướng
        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();

            if (id == R.id.nav_rooms) {
                showFragment(new RoomListFragment());
            } else if (id == R.id.nav_search) {
                showFragment(new SearchFragment());
            } else if (id == R.id.nav_status) {
                showFragment(new StatusFragment());
            } else if (id == R.id.nav_statistics) {
                if (!SessionManager.isAdmin(this)) return false;
                showFragment(new StatisticsFragment());
            } else if (id == R.id.nav_schedule) {
                showFragment(new ScheduleFragment());
            }
            return true;
        });

        // Chọn lại mục đang mở thì không làm gì
        bottomNav.setOnItemReselectedListener(item -> { });

        // Mặc định hiển thị danh sách phòng
        if (savedInstanceState == null) {
            showFragment(new RoomListFragment());
        }
    }

    // Thay Fragment đang hiển thị
    private void showFragment(Fragment fragment) {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragmentContainer, fragment)
                .commit();
    }

    public void refreshScheduleBadge() {
        if (bottomNav == null) return;
        BadgeDrawable badge = bottomNav.getOrCreateBadge(R.id.nav_schedule);
        badge.setBackgroundColor(0xFFE53935);
        badge.setBadgeGravity(BadgeDrawable.TOP_END);
        badge.clearNumber();

        try (com.example.android_haui.database.DatabaseHelper db =
                     new com.example.android_haui.database.DatabaseHelper(this)) {
            int pendingCount = db.getPendingScheduleCount();
            badge.setVisible(SessionManager.isAdmin(this) && pendingCount > 0);
        } catch (RuntimeException error) {
            Log.e("MainActivity", "Cannot load pending schedule count", error);
            badge.setVisible(false);
            Toast.makeText(this, "Không thể tải dữ liệu lịch phòng", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshScheduleBadge();
    }
}
