package com.example.android_haui.activity;

import com.example.android_haui.R;

import android.content.Context;
import android.util.Log;
import android.database.Cursor;
import android.app.DatePickerDialog;
import java.util.Calendar;
import java.util.Arrays;
import com.example.android_haui.view.RoomCalendarView;
import static com.example.android_haui.view.RoomCalendarView.*;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.widget.SearchView;
import java.text.Normalizer;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import com.google.android.material.chip.Chip;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ImageButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.android_haui.database.DatabaseHelper;
import com.example.android_haui.model.Equipment;
import com.example.android_haui.model.Room;
import com.example.android_haui.model.StatusHistory;
import com.example.android_haui.utils.Constants;
import com.example.android_haui.utils.StatusUtils;
import com.example.android_haui.utils.SessionManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

public class RoomDetailActivity extends AppCompatActivity {

    private static final String TAG = "RoomDetailActivity";

    // Cho phép dùng cả layout gốc và layout đã có emoji.
    private static void addIcon(TextView label, String icon) {
        String text = label.getText().toString().trim();
        if (!text.isEmpty() && Character.isLetterOrDigit(text.codePointAt(0))) {
            label.setText(icon + " " + text);
        }
    }

    public static final String EXTRA_ROOM_CODE = "room_code";

    private DatabaseHelper dbHelper;
    private Room room;
    private boolean canManage;

    private TextView txtDetailCode;
    private TextView txtDetailStatus;
    private TextView txtDetailName;
    private TextView txtDetailRoomCode;
    private TextView txtDetailBuilding;
    private TextView txtDetailFloor;
    private TextView txtDetailStatusText;
    private RadioGroup rgStatus;

    // Thiết bị
    private LinearLayout layoutEquipments;
    private TextView txtEquipmentSummary;
    private TextView txtEquipmentHint;

    // Lịch sử trạng thái
    private LinearLayout layoutHistory;
    private static final int HISTORY_LIMIT = 10;

    // Gợi ý tên thiết bị khi nhập
    private static final String[] EQUIPMENT_SUGGESTIONS = {
            "Máy chiếu", "Màn chiếu", "Điều hòa", "Quạt trần", "Bàn ghế sinh viên",
            "Bàn giáo viên", "Bảng trắng", "Loa", "Micro", "Máy tính", "Bóng đèn"
    };

    // Mở màn hình chi tiết của một phòng
    public static void open(Context context, String roomCode) {
        Intent intent = new Intent(context, RoomDetailActivity.class);
        intent.putExtra(EXTRA_ROOM_CODE, roomCode);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_room_detail);

        // Chừa khoảng trống cho thanh trạng thái / thanh điều hướng hệ thống
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.detailRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        dbHelper = new DatabaseHelper(this);
        canManage = SessionManager.isAdmin(this);

        Log.d(TAG, "Khởi tạo màn hình chi tiết phòng");
        initViews();
        addIcon(findViewById(R.id.btnSaveStatus), "💾");
        addIcon(findViewById(R.id.sectionStatus), "🔄");
        addIcon(findViewById(R.id.sectionHistory), "🕘");
        View copy = findViewById(R.id.copyRoomData);
        if (copy instanceof TextView) addIcon((TextView) copy, "📋");

        // Lấy phòng theo mã được truyền sang
        String roomCode = getIntent().getStringExtra(EXTRA_ROOM_CODE);
        room = roomCode == null ? null : dbHelper.getRoomByCode(roomCode);

        if (room == null) {
            Log.w(TAG, "Không tìm thấy phòng khi mở chi tiết");
            Toast.makeText(this, "Không tìm thấy phòng", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        if (savedInstanceState != null) {
            day.setTimeInMillis(savedInstanceState.getLong("calendarDate", day.getTimeInMillis()));
        }
        findViewById(R.id.prevDay).setOnClickListener(v -> moveDay(-1));
        findViewById(R.id.nextDay).setOnClickListener(v -> moveDay(1));
        findViewById(R.id.calendarDay).setOnClickListener(v ->
                new DatePickerDialog(this, (picker, y, m, d) -> {
                    day.set(y,m,d);
                    renderDay();
                },day.get(Calendar.YEAR),day.get(Calendar.MONTH),day.get(Calendar.DAY_OF_MONTH)).show());
        loadEquipments();
    }

    private final Calendar day = Calendar.getInstance();

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putLong("calendarDate", day.getTimeInMillis());
        super.onSaveInstanceState(state);
    }

    @Override protected void onResume() {
        super.onResume();
        Log.d(TAG, "onResume: tải lại thông tin phòng");
        if (room == null) return;
        Room latest = dbHelper.getRoomByCode(room.getRoomCode());
        if (latest == null) { finish(); return; }
        room = latest;
        showRoom();
        loadHistory();
        renderDay();
    }

    private void moveDay(int delta) {
        day.add(Calendar.DAY_OF_MONTH, delta);
        renderDay();
    }

    private static String clock(int minutes) {
        return String.format(Locale.ROOT, "%02d:%02d", minutes/60, minutes%60);
    }

    private void renderDay() {
        Calendar midnight = (Calendar) day.clone();
        midnight.set(Calendar.HOUR_OF_DAY,0);
        midnight.set(Calendar.MINUTE,0);
        midnight.set(Calendar.SECOND,0);
        midnight.set(Calendar.MILLISECOND,0);
        long start = midnight.getTimeInMillis();
        midnight.add(Calendar.DAY_OF_MONTH,1);
        long end = midnight.getTimeInMillis();
        TextView date = findViewById(R.id.calendarDay);
        String title = new SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).format(day.getTime());
        date.setText("📅 " + title);
        date.setContentDescription("Chọn ngày " + title);
        TextView legend = findViewById(R.id.dayLegend);
        int[] minutes = new int[1440];
        if (Constants.MAINTENANCE.equals(room.getStatus())) {
            Arrays.fill(minutes, MAINTENANCE);
            legend.setText("🛠️ Phòng đang bảo trì · Tạm ngừng đặt lịch");
        } else {
            legend.setText(androidx.core.text.HtmlCompat.fromHtml(
                    "<font color='#149575'>●</font> Trống　<font color='#D34C58'>●</font> Đã đặt　"
                            + "<font color='#E69921'>●</font> Chờ duyệt",
                    androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY));
            // Đọc các lịch giao với ngày đang xem, kể cả lịch qua nửa đêm.
            try (Cursor c = dbHelper.getReadableDatabase().rawQuery(
                    "SELECT start_at,end_at,status FROM Schedule WHERE room_code=? "
                            + "AND status IN ('APPROVED','PENDING') AND start_at < ? AND end_at > ? "
                            + "AND end_at > start_at ORDER BY CASE status WHEN 'APPROVED' THEN 1 ELSE 0 END",
                    new String[]{room.getRoomCode(),Long.toString(end),Long.toString(start)})) {
                while (c.moveToNext()) {
                    int a = (int)((Math.max(start,c.getLong(0))-start)/60000L);
                    int b = (int)((Math.min(end,c.getLong(1))-start+59999L)/60000L);
                    Arrays.fill(minutes, Math.min(1440,a), Math.min(1440,b),
                            "APPROVED".equals(c.getString(2)) ? BOOKED : PENDING);
                }
            }
        }
        String[] labels = {"🟢 Trống","🔴 Đã đặt","🟠 Chờ duyệt","🛠️ Bảo trì"};
        StringBuilder text = new StringBuilder();
        ArrayList<Slot> slots = new ArrayList<>();
        for (int a=0; a<1440;) {
            int b=a+1;
            while (b<1440 && minutes[b]==minutes[a]) b++;
            slots.add(new Slot(a,b,minutes[a]));
            if (a>0) text.append('\n');
            text.append(clock(a)).append(" – ").append(clock(b)).append("    ").append(labels[minutes[a]]);
            a=b;
        }
        RoomCalendarView chart = findViewById(R.id.dayCanvas);
        chart.setSlots(slots);
        Log.d(TAG, "Lịch " + title + " | số khoảng giờ: " + slots.size());
        ((TextView)findViewById(R.id.dayIntervals)).setText(text);
    }

    // 1. Ánh xạ giao diện
    private void initViews() {
        ImageButton btnBack = findViewById(R.id.btnBack);
        Button btnSaveStatus = findViewById(R.id.btnSaveStatus);

        txtDetailCode = findViewById(R.id.txtDetailCode);
        txtDetailStatus = findViewById(R.id.txtDetailStatus);
        txtDetailName = findViewById(R.id.txtDetailName);
        txtDetailRoomCode = findViewById(R.id.txtDetailRoomCode);
        txtDetailBuilding = findViewById(R.id.txtDetailBuilding);
        txtDetailFloor = findViewById(R.id.txtDetailFloor);
        txtDetailStatusText = findViewById(R.id.txtDetailStatusText);
        rgStatus = findViewById(R.id.rgStatus);

        if (!canManage) {
            rgStatus.setVisibility(View.GONE);
            findViewById(R.id.btnSaveStatus).setVisibility(View.GONE);
            findViewById(R.id.btnAddEquipment).setVisibility(View.GONE);
        }

        layoutEquipments = findViewById(R.id.layoutEquipments);
        txtEquipmentSummary = findViewById(R.id.txtEquipmentSummary);
        txtEquipmentHint = findViewById(R.id.txtEquipmentHint);
        layoutHistory = findViewById(R.id.layoutHistory);

        findViewById(R.id.btnAddEquipment).setOnClickListener(v -> showEquipmentDialog(null));

        btnBack.setOnClickListener(v -> finish());
        equipmentFilter = new RowFilter(layoutEquipments, R.id.searchEquipment);
        historyFilter = new RowFilter(layoutHistory, R.id.searchHistory);
        findViewById(R.id.copyRoomData).setOnClickListener(v -> chooseCopy());
        setupSectionNavigation();
        btnSaveStatus.setOnClickListener(v -> saveStatus());
    }

    private RowFilter equipmentFilter, historyFilter;

    private static String normalize(String value) {
        return Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('đ', 'd').trim();
    }

    private final class RowFilter implements SearchView.OnQueryTextListener {
        final LinearLayout list;
        final SearchView search;
        final ArrayList<String> lines = new ArrayList<>();
        final ArrayList<String> keys = new ArrayList<>();
        final ArrayList<View> rows = new ArrayList<>();
        final ArrayList<View> dividers = new ArrayList<>();
        final TextView noMatch;
        final ArrayList<String> visible = new ArrayList<>();

        RowFilter(LinearLayout list, int searchId) {
            this.list = list;
            search = findViewById(searchId);
            search.setOnQueryTextListener(this);
            noMatch = new TextView(RoomDetailActivity.this);
            noMatch.setText("🔍 Không có kết quả phù hợp");
            noMatch.setPadding(dp(16), dp(16), dp(16), dp(16));
        }

        void reset() {
            list.removeAllViews();
            lines.clear();
            keys.clear();
            rows.clear();
            dividers.clear();
            visible.clear();
        }

        void add(View row, String line) {
            View divider = null;
            if (!rows.isEmpty()) {
                divider = new View(RoomDetailActivity.this);
                divider.setBackgroundColor(0xFFEEF0F5);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 1);
                lp.setMargins(dp(16), 0, dp(16), 0);
                list.addView(divider, lp);
            }
            dividers.add(divider);
            list.addView(row);
            rows.add(row);
            lines.add(line);
            keys.add(normalize(line));
        }

        void finishLoading() {
            list.addView(noMatch);
            onQueryTextChange(search.getQuery().toString());
        }

        @Override public boolean onQueryTextChange(String query) {
            String key = normalize(query);
            visible.clear();
            for (int i = 0; i < rows.size(); i++) {
                boolean match = keys.get(i).contains(key);
                rows.get(i).setVisibility(match ? View.VISIBLE : View.GONE);
                View divider = dividers.get(i);
                if (divider != null) {
                    divider.setVisibility(match && !visible.isEmpty() ? View.VISIBLE : View.GONE);
                }
                if (match) visible.add(lines.get(i));
            }
            Log.d(TAG, (list == layoutEquipments ? "Thiết bị" : "Lịch sử")
                    + " | hiển thị " + visible.size() + "/" + rows.size());
            noMatch.setVisibility(!rows.isEmpty() && visible.isEmpty() ? View.VISIBLE : View.GONE);
            if (list == layoutEquipments) {
                txtEquipmentHint.setVisibility(canManage && !visible.isEmpty() ? View.VISIBLE : View.GONE);
            }
            return true;
        }

        @Override public boolean onQueryTextSubmit(String query) {
            search.clearFocus();
            return true;
        }
    }

    private void chooseCopy() {
        String[] labels = {"🔢 Mã phòng", "ℹ️ Thông tin phòng",
                "🖥️ Thiết bị đang hiển thị (" + equipmentFilter.visible.size() + ")",
                "🕘 Lịch sử đang hiển thị (" + historyFilter.visible.size() + ")"};
        new MaterialAlertDialogBuilder(this)
                .setTitle("📋 Sao chép")
                .setItems(labels, (dialog, index) -> {
                    String data;
                    if (index == 0) {
                        data = room.getRoomCode();
                    } else if (index == 1) {
                        data = txtDetailName.getText() + "\nMã phòng: " + room.getRoomCode()
                                + "\nKhu nhà: " + txtDetailBuilding.getText()
                                + "\nTầng: " + txtDetailFloor.getText()
                                + "\nTrạng thái: " + txtDetailStatusText.getText();
                    } else {
                        data = TextUtils.join("\n", index == 2
                                ? equipmentFilter.visible : historyFilter.visible);
                    }
                    if (TextUtils.isEmpty(data)) {
                        Toast.makeText(this, "Không có dữ liệu để sao chép", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    clipboard.setPrimaryClip(ClipData.newPlainText(labels[index], data));
                    Log.d(TAG, "Đã sao chép | mục " + index);
                    if (android.os.Build.VERSION.SDK_INT < 33) {
                        Toast.makeText(this, "Đã sao chép", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    private void setupSectionNavigation() {
        ScrollView scroll = findViewById(R.id.roomScroll);
        HorizontalScrollView strip = findViewById(R.id.sectionStrip);
        View content = scroll.getChildAt(0);
        View[] sections = {
                findViewById(R.id.sectionRoom), findViewById(R.id.sectionStatus),
                findViewById(R.id.sectionCalendar), findViewById(R.id.sectionEquipment), findViewById(R.id.sectionHistory)
        };
        Chip[] chips = {
                findViewById(R.id.chipRoom), findViewById(R.id.chipStatus),
                findViewById(R.id.chipCalendar), findViewById(R.id.chipEquipment), findViewById(R.id.chipHistory)
        };
        if (!canManage) {
            sections[1].setVisibility(View.GONE);
            chips[1].setVisibility(View.GONE);
        }

        class Navigator {
            int requested = -1;

            int target(int index) {
                return Math.max(0, sections[index].getTop() - content.getPaddingTop());
            }

            void select(int index) {
                Chip chip = chips[index];
                if (!chip.isChecked()) {
                    chip.setChecked(true);
                    strip.smoothScrollTo(chip.getLeft() - (strip.getWidth() - chip.getWidth()) / 2, 0);
                }
            }

            void jump(int index) {
                Log.d(TAG, "Chuyển mục: " + chips[index].getText());
                requested = index;
                select(index);
                scroll.smoothScrollTo(0, target(index));
            }

            void sync() {
                int y = scroll.getScrollY();
                int max = Math.max(0, content.getHeight() - scroll.getHeight());
                // Nhiều mục gần cuối có thể cùng chạm giới hạn cuộn.
                if (requested >= 0 && y == Math.min(max, target(requested))) {
                    select(requested);
                    return;
                }
                int active = 0;
                for (int i = 1; i < sections.length; i++) {
                    if (sections[i].getVisibility() == View.VISIBLE && target(i) <= y) {
                        active = i;
                    }
                }
                select(max > 0 && y >= max ? chips.length - 1 : active);
            }
        }

        Navigator nav = new Navigator();
        for (int i = 0; i < chips.length; i++) {
            final int index = i;
//            addIcon(chips[i], new String[]{"ℹ️", "🔄", "📅", "🖥️", "🕘"}[i]);
            chips[i].setOnClickListener(v -> nav.jump(index));
        }
        scroll.getViewTreeObserver().addOnScrollChangedListener(nav::sync);
        content.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> nav.sync());
        scroll.post(nav::sync);
    }

    // 2. Hiển thị thông tin phòng
    private void showRoom() {
        String status = room.getStatus();

        txtDetailCode.setText(room.getRoomCode());
        txtDetailName.setText("Phòng học " + room.getRoomCode());
        txtDetailRoomCode.setText(room.getRoomCode());
        txtDetailBuilding.setText("Khu A - CS1 HaUI");
        txtDetailFloor.setText("Tầng " + room.getFloor());

        StatusUtils.applyBadge(txtDetailStatus, status);

        txtDetailStatusText.setText(StatusUtils.getLabel(status));
        txtDetailStatusText.setTextColor(StatusUtils.getTextColor(status));

        // Chọn sẵn trạng thái hiện tại
        if (Constants.EMPTY.equals(status)) {
            rgStatus.check(R.id.rbEmpty);
        } else if (Constants.IN_USE.equals(status)) {
            rgStatus.check(R.id.rbInUse);
        } else if (Constants.MAINTENANCE.equals(status)) {
            rgStatus.check(R.id.rbMaintenance);
        } else {
            rgStatus.clearCheck();
        }
    }

    // 3. Lưu trạng thái mới vào SQLite
    private void saveStatus() {
        int checkedId = rgStatus.getCheckedRadioButtonId();
        String newStatus;

        if (checkedId == R.id.rbEmpty) {
            newStatus = Constants.EMPTY;
        } else if (checkedId == R.id.rbInUse) {
            newStatus = Constants.IN_USE;
        } else if (checkedId == R.id.rbMaintenance) {
            newStatus = Constants.MAINTENANCE;
        } else {
            Toast.makeText(this, "Vui lòng chọn trạng thái", Toast.LENGTH_SHORT).show();
            return;
        }

        if (newStatus.equals(room.getStatus())) {
            Toast.makeText(this, "Trạng thái không thay đổi", Toast.LENGTH_SHORT).show();
            return;
        }

        int result = dbHelper.updateRoomStatus(room.getRoomCode(), newStatus);

        if (result > 0) {
            Log.i(TAG, "Đổi trạng thái " + room.getStatus() + " → " + newStatus);
            room.setStatus(newStatus);
            renderDay();
            showRoom();
            loadHistory();
            Toast.makeText(this,
                    "Đã cập nhật phòng " + room.getRoomCode() + ": "
                            + StatusUtils.getLabel(newStatus),
                    Toast.LENGTH_SHORT).show();
        } else {
            Log.e(TAG, "Không cập nhật được trạng thái phòng");
            Toast.makeText(this, "Cập nhật thất bại", Toast.LENGTH_SHORT).show();
        }
    }

    // 4. Hiển thị danh sách thiết bị của phòng
    private void loadEquipments() {
        ArrayList<Equipment> equipments = dbHelper.getEquipmentsByRoom(room.getRoomCode());

        equipmentFilter.reset();

        int total = 0;
        int broken = 0;
        LayoutInflater inflater = LayoutInflater.from(this);

        for (int i = 0; i < equipments.size(); i++) {
            Equipment equipment = equipments.get(i);
            total += equipment.getQuantity();
            if (Constants.BROKEN.equals(equipment.getCondition())) {
                broken += equipment.getQuantity();
            }

            View row = inflater.inflate(R.layout.item_equipment, layoutEquipments, false);

            TextView txtName = row.findViewById(R.id.txtEquipmentName);
            TextView txtQuantity = row.findViewById(R.id.txtEquipmentQuantity);
            TextView txtCondition = row.findViewById(R.id.txtEquipmentCondition);

            txtName.setText(equipment.getName());
            txtQuantity.setText("Số lượng: " + equipment.getQuantity());
            StatusUtils.applyConditionBadge(txtCondition, equipment.getCondition());

            if (canManage) {
                row.setOnClickListener(v -> showEquipmentDialog(equipment));
                row.setOnLongClickListener(v -> {
                    confirmDeleteEquipment(equipment);
                    return true;
                });
            }

            equipmentFilter.add(row, txtName.getText() + " · " + txtQuantity.getText()
                    + " · " + txtCondition.getText());
        }

        if (equipments.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("📦 Chưa có thiết bị nào");
            empty.setTextColor(0xFF8992A5);
            empty.setTextSize(14);
            empty.setPadding(dp(16), dp(16), dp(16), dp(16));
            layoutEquipments.addView(empty);
            txtEquipmentHint.setVisibility(View.GONE);
        } else {
            txtEquipmentHint.setVisibility(View.VISIBLE);
        }

        String summary = equipments.size() + " loại · " + total + " thiết bị";
        if (broken > 0) {
            summary += " · " + broken + " hỏng";
        }
        txtEquipmentSummary.setText(summary);
        equipmentFilter.finishLoading();
    }

    // 5. Hộp thoại thêm mới (equipment == null) hoặc sửa thiết bị
    private void showEquipmentDialog(Equipment equipment) {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_equipment, null);

        AutoCompleteTextView edtName = dialogView.findViewById(R.id.edtEquipmentName);
        EditText edtQuantity = dialogView.findViewById(R.id.edtEquipmentQuantity);
        RadioGroup rgCondition = dialogView.findViewById(R.id.rgCondition);

        edtName.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line, EQUIPMENT_SUGGESTIONS));

        boolean isEdit = equipment != null;

        if (isEdit) {
            edtName.setText(equipment.getName());
            edtName.setSelection(edtName.getText().length());
            edtQuantity.setText(String.valueOf(equipment.getQuantity()));
            rgCondition.check(Constants.BROKEN.equals(equipment.getCondition())
                    ? R.id.rbBroken : R.id.rbGood);
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(isEdit ? "✏️ Sửa thiết bị" : "➕ Thêm thiết bị - Phòng " + room.getRoomCode())
                .setView(dialogView)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Lưu", null)
                .show();

        // Tự xử lý nút Lưu để không đóng hộp thoại khi nhập sai
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = edtName.getText().toString().trim();
            String quantityText = edtQuantity.getText().toString().trim();

            if (TextUtils.isEmpty(name)) {
                edtName.setError("Vui lòng nhập tên thiết bị");
                return;
            }

            int quantity;
            try {
                quantity = Integer.parseInt(quantityText);
            } catch (NumberFormatException e) {
                quantity = 0;
            }

            if (quantity <= 0) {
                edtQuantity.setError("Số lượng phải lớn hơn 0");
                return;
            }

            String condition = rgCondition.getCheckedRadioButtonId() == R.id.rbBroken
                    ? Constants.BROKEN : Constants.GOOD;

            boolean success;
            if (isEdit) {
                equipment.setName(name);
                equipment.setQuantity(quantity);
                equipment.setCondition(condition);
                success = dbHelper.updateEquipment(equipment) > 0;
            } else {
                Equipment newEquipment = new Equipment(
                        0, room.getRoomCode(), name, quantity, condition);
                success = dbHelper.addEquipment(newEquipment) != -1;
            }

            if (success) {
                Log.i(TAG, isEdit ? "Đã sửa thiết bị" : "Đã thêm thiết bị");
                Toast.makeText(this,
                        isEdit ? "Đã cập nhật thiết bị" : "Đã thêm thiết bị",
                        Toast.LENGTH_SHORT).show();
                loadEquipments();
                dialog.dismiss();
            } else {
                Log.e(TAG, "Không lưu được thiết bị");
                Toast.makeText(this, "Lưu thất bại", Toast.LENGTH_SHORT).show();
            }
        });
    }

    // 6. Xác nhận xóa thiết bị
    private void confirmDeleteEquipment(Equipment equipment) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("🗑️ Xóa thiết bị")
                .setMessage("Xóa \"" + equipment.getName() + "\" khỏi phòng "
                        + room.getRoomCode() + "?")
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Xóa", (d, w) -> {
                    if (dbHelper.deleteEquipment(equipment.getId()) > 0) {
                        Log.i(TAG, "Đã xóa thiết bị");
                        Toast.makeText(this, "Đã xóa thiết bị", Toast.LENGTH_SHORT).show();
                        loadEquipments();
                    } else {
                        Log.e(TAG, "Không xóa được thiết bị");
                    }
                })
                .show();
    }

    // 7. Hiển thị lịch sử thay đổi trạng thái (10 lần gần nhất)
    private void loadHistory() {
        ArrayList<StatusHistory> histories =
                dbHelper.getStatusHistory(room.getRoomCode(), HISTORY_LIMIT);

        historyFilter.reset();

        SimpleDateFormat format = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());
        LayoutInflater inflater = LayoutInflater.from(this);

        for (int i = 0; i < histories.size(); i++) {
            StatusHistory history = histories.get(i);

            View row = inflater.inflate(R.layout.item_history, layoutHistory, false);

            StatusUtils.applyBadge(row.findViewById(R.id.txtHistoryOld), history.getOldStatus());
            StatusUtils.applyBadge(row.findViewById(R.id.txtHistoryNew), history.getNewStatus());

            TextView txtTime = row.findViewById(R.id.txtHistoryTime);
            txtTime.setText(format.format(new Date(history.getChangedAt())));

            TextView oldStatus = row.findViewById(R.id.txtHistoryOld);
            TextView newStatus = row.findViewById(R.id.txtHistoryNew);
            historyFilter.add(row, txtTime.getText() + " · " + oldStatus.getText()
                    + " → " + newStatus.getText());
        }

        if (histories.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("🕘 Chưa có thay đổi nào");
            empty.setTextColor(0xFF8992A5);
            empty.setTextSize(14);
            empty.setPadding(dp(16), dp(16), dp(16), dp(16));
            layoutHistory.addView(empty);
        }
        historyFilter.finishLoading();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        Log.d(TAG, "onDestroy: đóng màn hình");
        super.onDestroy();
        if (dbHelper != null) {
            dbHelper.close();
        }
    }
}
