package com.example.android_haui.fragment;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.example.android_haui.R;
import com.example.android_haui.activity.LoginActivity;
import com.example.android_haui.database.DatabaseHelper;
import com.example.android_haui.model.Room;
import com.example.android_haui.model.Schedule;
import com.example.android_haui.utils.SessionManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public class ScheduleFragment extends Fragment {
    private DatabaseHelper db;
    private LinearLayout scheduleList;
    private TextView emptyState;
    private View scheduleScroll;
    private int userId;
    private boolean isAdmin;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_schedule, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        db = new DatabaseHelper(requireContext());
        userId = SessionManager.userId(requireContext());
        isAdmin = SessionManager.isAdmin(requireContext());
        scheduleList = view.findViewById(R.id.layoutScheduleList);
        emptyState = view.findViewById(R.id.txtScheduleEmpty);
        scheduleScroll = view.findViewById(R.id.scrollScheduleList);
        TextView heading = view.findViewById(R.id.txtScheduleHeading);
        TextView subtitle = view.findViewById(R.id.txtScheduleSubtitle);
        Button addButton = view.findViewById(R.id.btnAddSchedule);
        heading.setText(isAdmin ? "Quản lý lịch phòng" : "Đặt lịch phòng");
        subtitle.setText(isAdmin ? "Duyệt yêu cầu và quản lý lịch sử dụng phòng" :
                "Chọn phòng còn trống và theo dõi yêu cầu của bạn");
        addButton.setText(isAdmin ? "+  Tạo lịch sử dụng phòng" : "+  Gửi yêu cầu đặt phòng");
        addButton.setOnClickListener(v -> showScheduleDialog(null));
        view.findViewById(R.id.btnScheduleLogout).setOnClickListener(v -> {
            SessionManager.signOut(requireContext());
            Intent intent = new Intent(requireContext(), LoginActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
        });
        loadSchedules();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (db != null && scheduleList != null) loadSchedules();
    }

    private void loadSchedules() {
        if (getActivity() instanceof com.example.android_haui.activity.MainActivity) {
            ((com.example.android_haui.activity.MainActivity) getActivity()).refreshScheduleBadge();
        }
        scheduleList.removeAllViews();
        ArrayList<Schedule> schedules = isAdmin ? db.getAllSchedules() : db.getSchedulesForUser(userId);
        emptyState.setVisibility(schedules.isEmpty() ? View.VISIBLE : View.GONE);
        scheduleScroll.setVisibility(schedules.isEmpty() ? View.GONE : View.VISIBLE);
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = 0; i < schedules.size(); i++) {
            Schedule schedule = schedules.get(i);
            View row = inflater.inflate(R.layout.item_schedule, scheduleList, false);
            ((TextView) row.findViewById(R.id.txtScheduleTitle)).setText(schedule.getTitle());
            ((TextView) row.findViewById(R.id.txtScheduleRoom)).setText("Phòng " + schedule.getRoomCode());
            ((TextView) row.findViewById(R.id.txtScheduleTime)).setText(
                    dateFormat.format(new Date(schedule.getStartAt())) + " – " +
                            dateFormat.format(new Date(schedule.getEndAt())));
            ((TextView) row.findViewById(R.id.txtScheduleOrganizer)).setText(
                    (isAdmin ? "Người yêu cầu: " + schedule.getRequesterName() + " · " : "") +
                            "Phụ trách: " + schedule.getOrganizer());
            TextView note = row.findViewById(R.id.txtScheduleNote);
            if (TextUtils.isEmpty(schedule.getNote())) note.setVisibility(View.GONE);
            else note.setText(schedule.getNote());
            TextView status = row.findViewById(R.id.txtScheduleStatus);
            status.setText(statusLabel(schedule.getStatus()));
            status.setTextColor(statusColor(schedule.getStatus()));

            Button primary = row.findViewById(R.id.btnSchedulePrimary);
            Button secondary = row.findViewById(R.id.btnScheduleSecondary);
            Button edit = row.findViewById(R.id.btnScheduleEdit);
            Button history = row.findViewById(R.id.btnScheduleHistory);
            boolean active = "PENDING".equals(schedule.getStatus()) || "APPROVED".equals(schedule.getStatus());
            history.setOnClickListener(v -> showHistory(schedule));
            history.setVisibility(View.VISIBLE);
            if (isAdmin) {
                if ("PENDING".equals(schedule.getStatus())) {
                    primary.setText("Duyệt");
                    primary.setVisibility(View.VISIBLE);
                    primary.setOnClickListener(v -> updateStatus(schedule, "APPROVED"));
                    secondary.setText("Từ chối");
                    secondary.setVisibility(View.VISIBLE);
                    secondary.setOnClickListener(v -> updateStatus(schedule, "REJECTED"));
                } else {
                    primary.setText("Hủy lịch");
                    primary.setVisibility(active ? View.VISIBLE : View.GONE);
                    primary.setOnClickListener(v -> confirmAdminCancel(schedule));
                    secondary.setVisibility(View.GONE);
                }
                edit.setVisibility(active ? View.VISIBLE : View.GONE);
                edit.setOnClickListener(v -> showScheduleDialog(schedule));
            } else {
                primary.setText("Hủy yêu cầu");
                primary.setVisibility(active ? View.VISIBLE : View.GONE);
                primary.setOnClickListener(v -> confirmOwnCancel(schedule));
                secondary.setVisibility(View.GONE);
                edit.setVisibility(View.GONE);
            }
            if (i > 0) {
                View divider = new View(requireContext());
                divider.setBackgroundColor(0xFFEEF0F5);
                scheduleList.addView(divider, new LinearLayout.LayoutParams(-1, dp(10)));
            }
            scheduleList.addView(row);
        }
    }

    private void showScheduleDialog(@Nullable Schedule editing) {
        View form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_schedule, null);
        Spinner roomSpinner = form.findViewById(R.id.spinnerScheduleRoom);
        EditText titleInput = form.findViewById(R.id.edtScheduleTitle);
        EditText organizerInput = form.findViewById(R.id.edtScheduleOrganizer);
        EditText noteInput = form.findViewById(R.id.edtScheduleNote);
        Button startButton = form.findViewById(R.id.btnScheduleStart);
        Button endButton = form.findViewById(R.id.btnScheduleEnd);
        ArrayList<Room> availableRooms = new ArrayList<>();
        ArrayAdapter<String> roomAdapter = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item, new ArrayList<>());
        roomSpinner.setAdapter(roomAdapter);

        Calendar start = Calendar.getInstance();
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        if (start.get(Calendar.HOUR_OF_DAY) >= 23) start.add(Calendar.DAY_OF_MONTH, 1);
        start.add(Calendar.HOUR_OF_DAY, 1);
        Calendar end = (Calendar) start.clone();
        end.add(Calendar.HOUR_OF_DAY, 1);
        if (editing != null) {
            start.setTimeInMillis(editing.getStartAt());
            end.setTimeInMillis(editing.getEndAt());
            titleInput.setText(editing.getTitle());
            organizerInput.setText(editing.getOrganizer());
            noteInput.setText(editing.getNote());
        } else if (!isAdmin) {
            organizerInput.setText(db.getUserValue(userId, "display_name"));
        }
        Runnable refreshRooms = () -> {
            if (end.getTimeInMillis() <= start.getTimeInMillis()) return;
            availableRooms.clear();
            availableRooms.addAll(db.getAvailableRooms(start.getTimeInMillis(), end.getTimeInMillis(), editing == null ? -1 : editing.getId()));
            roomAdapter.clear();
            ArrayList<String> labels = new ArrayList<>();
            for (Room room : availableRooms) labels.add("Phòng " + room.getRoomCode() + " · Tầng " + room.getFloor());
            roomAdapter.addAll(labels);
            roomAdapter.notifyDataSetChanged();
            if (editing != null) {
                for (int i = 0; i < availableRooms.size(); i++) {
                    if (editing.getRoomCode().equals(availableRooms.get(i).getRoomCode())) roomSpinner.setSelection(i);
                }
            }
        };
        updateDateButton(startButton, "Bắt đầu", start);
        updateDateButton(endButton, "Kết thúc", end);
        refreshRooms.run();
        startButton.setOnClickListener(v -> pickDateTime(start, startButton, "Bắt đầu", refreshRooms));
        endButton.setOnClickListener(v -> pickDateTime(end, endButton, "Kết thúc", refreshRooms));

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(editing == null ? (isAdmin ? "Tạo lịch phòng" : "Gửi yêu cầu đặt phòng") : "Chỉnh sửa lịch")
                .setView(form)
                .setNegativeButton("Đóng", null)
                .setPositiveButton(editing == null ? "Gửi yêu cầu" : "Lưu thay đổi", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String title = titleInput.getText().toString().trim();
            String organizer = organizerInput.getText().toString().trim();
            if (TextUtils.isEmpty(title)) { titleInput.setError("Nhập mục đích sử dụng"); return; }
            if (TextUtils.isEmpty(organizer)) { organizerInput.setError("Nhập người phụ trách"); return; }
            if (start.getTimeInMillis() <= System.currentTimeMillis()) {
                Toast.makeText(requireContext(), "Thời gian bắt đầu phải ở tương lai", Toast.LENGTH_SHORT).show(); return;
            }
            if (end.getTimeInMillis() <= start.getTimeInMillis()) {
                Toast.makeText(requireContext(), "Thời gian kết thúc phải sau thời gian bắt đầu", Toast.LENGTH_SHORT).show(); return;
            }
            if (availableRooms.isEmpty() || roomSpinner.getSelectedItemPosition() < 0) {
                Toast.makeText(requireContext(), "Không có phòng trống trong khung giờ đã chọn", Toast.LENGTH_LONG).show(); return;
            }
            Room selected = availableRooms.get(roomSpinner.getSelectedItemPosition());
            Schedule entry = new Schedule(editing == null ? 0 : editing.getId(), selected.getRoomCode(), title, organizer,
                    start.getTimeInMillis(), end.getTimeInMillis(), noteInput.getText().toString().trim(),
                    editing == null ? userId : editing.getRequesterId(),
                    editing == null ? db.getUserValue(userId, "display_name") : editing.getRequesterName(),
                    editing == null ? (isAdmin ? "APPROVED" : "PENDING") : editing.getStatus());
            long result = editing == null ? db.addSchedule(entry, userId) : db.updateSchedule(editing.getId(), entry, userId);
            if (result <= 0) {
                Toast.makeText(requireContext(), "Không thể lưu: phòng vừa có lịch trùng hoặc chuyển sang bảo trì", Toast.LENGTH_LONG).show(); return;
            }
            dialog.dismiss();
            loadSchedules();
            Toast.makeText(requireContext(), editing == null && !isAdmin ? "Đã gửi yêu cầu chờ quản trị viên duyệt" : "Đã lưu lịch", Toast.LENGTH_SHORT).show();
        }));
        dialog.show();
    }

    private void pickDateTime(Calendar calendar, Button button, String label, Runnable onChanged) {
        new DatePickerDialog(requireContext(), (picker, year, month, day) -> {
            calendar.set(year, month, day);
            new TimePickerDialog(requireContext(), (timePicker, hour, minute) -> {
                calendar.set(Calendar.HOUR_OF_DAY, hour);
                calendar.set(Calendar.MINUTE, minute);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                updateDateButton(button, label, calendar);
                onChanged.run();
            }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), true).show();
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void updateStatus(Schedule schedule, String status) {
        if (db.updateScheduleStatus(schedule.getId(), status, userId) <= 0) {
            Toast.makeText(requireContext(), "Không thể duyệt: phòng bảo trì hoặc khung giờ đã bị đặt", Toast.LENGTH_LONG).show();
        } else {
            loadSchedules();
            Toast.makeText(requireContext(), statusLabel(status), Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmOwnCancel(Schedule schedule) {
        new MaterialAlertDialogBuilder(requireContext()).setTitle("Hủy yêu cầu đặt phòng?")
                .setMessage("Phòng " + schedule.getRoomCode() + " · " + schedule.getTitle())
                .setNegativeButton("Quay lại", null).setPositiveButton("Hủy yêu cầu", (d, w) -> {
                    db.cancelOwnSchedule(schedule.getId(), userId);
                    loadSchedules();
                }).show();
    }

    private void confirmAdminCancel(Schedule schedule) {
        new MaterialAlertDialogBuilder(requireContext()).setTitle("Hủy lịch này?")
                .setMessage("Phòng " + schedule.getRoomCode() + " · " + schedule.getTitle())
                .setNegativeButton("Quay lại", null).setPositiveButton("Hủy lịch", (d, w) -> updateStatus(schedule, "CANCELLED")).show();
    }

    private void showHistory(Schedule schedule) {
        ArrayList<String> history = db.getScheduleHistory(schedule.getId());
        String[] items = history.isEmpty() ? new String[]{"Chưa có lịch sử"} : history.toArray(new String[0]);
        new MaterialAlertDialogBuilder(requireContext()).setTitle("Lịch sử xử lý · Phòng " + schedule.getRoomCode())
                .setItems(items, null).setPositiveButton("Đóng", null).show();
    }

    private String statusLabel(String status) {
        if ("PENDING".equals(status)) return "Chờ duyệt";
        if ("APPROVED".equals(status)) return "Đã duyệt";
        if ("REJECTED".equals(status)) return "Từ chối";
        if ("CANCELLED".equals(status)) return "Đã hủy";
        return status;
    }

    private int statusColor(String status) {
        if ("PENDING".equals(status)) return 0xFFB77B18;
        if ("APPROVED".equals(status)) return 0xFF239653;
        if ("REJECTED".equals(status) || "CANCELLED".equals(status)) return 0xFFC8423B;
        return 0xFF526078;
    }

    private void updateDateButton(Button button, String label, Calendar calendar) {
        button.setText(label + ": " + dateFormat.format(calendar.getTime()));
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        scheduleList = null;
        emptyState = null;
        scheduleScroll = null;
        if (db != null) { db.close(); db = null; }
    }
}
