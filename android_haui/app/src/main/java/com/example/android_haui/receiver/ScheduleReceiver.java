package com.example.android_haui.receiver;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.util.Log;
import com.example.android_haui.activity.RoomDetailActivity;
import com.example.android_haui.database.DatabaseHelper;
import com.example.android_haui.model.Room;
import com.example.android_haui.utils.Constants;
import java.util.*;
import java.util.concurrent.*;

public final class ScheduleReceiver extends BroadcastReceiver {
    // Chỉ lưu tín hiệu thay đổi, không giữ tham chiếu Activity hay View.
    private static final androidx.lifecycle.MutableLiveData<Object> ROOM_CHANGES =
            new androidx.lifecycle.MutableLiveData<>(new Object());

    public static androidx.lifecycle.LiveData<Object> roomChanges() {
        return ROOM_CHANGES;
    }

    private static final long LEAD = TimeUnit.MINUTES.toMillis(30);
    private static final String REMINDER = "room_upcoming";
    private static final String CHANNEL = "room_changes";
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();

    @Override public void onReceive(Context context, Intent intent) {
        PendingResult result = goAsync();
        Context app = context.getApplicationContext();
        WORK.execute(() -> {
            try { reconcile(app); }
            finally { result.finish(); }
        });
    }

    public static void refresh(Context context) {
        Context app = context.getApplicationContext();
        WORK.execute(() -> reconcile(app));
    }

    // Gọi từ Activity khi người dùng bật thông báo.
    public static void enable(Activity activity) {
        refresh(activity);
        if (Build.VERSION.SDK_INT >= 33 &&
                activity.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1401);
        }
    }

    private static void reconcile(Context app) {
        Map<Room, String> changes = new LinkedHashMap<>();
        long next = Long.MAX_VALUE;
        try (DatabaseHelper helper = new DatabaseHelper(app)) {
            SQLiteDatabase db = helper.getWritableDatabase();
            db.beginTransaction();
            try {
                long now = System.currentTimeMillis();
                Set<String> active = new HashSet<>();
                try (Cursor c = db.rawQuery("SELECT room_code,start_at,end_at FROM Schedule " +
                                "WHERE status='APPROVED' AND end_at > ? AND end_at > start_at",
                        new String[]{Long.toString(now)})) {
                    while (c.moveToNext()) {
                        long start = c.getLong(1);
                        if (start > now + LEAD) next = Math.min(next, start - LEAD);
                        if (start <= now) active.add(c.getString(0));
                        next = Math.min(next, start > now ? start : c.getLong(2));
                    }
                }
                // Cờ và cập nhật phòng cùng transaction. Nếu lỗi, lần sau sẽ thử lại.
                db.execSQL("CREATE TABLE IF NOT EXISTS RoomSyncState (id INTEGER PRIMARY KEY)");
                boolean firstSync;
                try (Cursor marker = db.rawQuery("SELECT id FROM RoomSyncState WHERE id=1", null)) {
                    firstSync = !marker.moveToFirst();
                }
                if (firstSync) {
                    // Nhận quản lý cả phòng đang dùng từ dữ liệu cũ. Vòng lặp dưới
                    // sẽ trả phòng không có lịch về EMPTY và ghi lịch sử đúng một lần.
                    db.execSQL("UPDATE Room SET auto_active=1 WHERE status=?",
                            new Object[]{Constants.IN_USE});
                }
                Set<String> owned = new HashSet<>();
                try (Cursor c = db.rawQuery("SELECT room_code FROM Room WHERE auto_active=1", null)) {
                    while (c.moveToNext()) owned.add(c.getString(0));
                }
                for (Room room : helper.getAllRooms()) {
                    String code = room.getRoomCode();
                    boolean busy = active.contains(code);
                    String old = room.getStatus();
                    if (Constants.MAINTENANCE.equals(old)) continue;
                    if ((busy && Constants.EMPTY.equals(old)) ||
                            (!busy && owned.contains(code) && Constants.IN_USE.equals(old))) {
                        String target = busy ? Constants.IN_USE : Constants.EMPTY;
                        if (helper.writeStatus(db, room, target, busy) > 0) changes.put(room, target);
                    }
                }
                if (firstSync) db.execSQL("INSERT INTO RoomSyncState(id) VALUES(1)");
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
        } catch (RuntimeException error) {
            Log.e("ScheduleReceiver", "Database sync failed", error);
            arm(app, System.currentTimeMillis() + 60000L);
            return;
        }
        // Một lần phát cho cả transaction, kể cả khi không có quyền thông báo.
        if (!changes.isEmpty()) ROOM_CHANGES.postValue(new Object());
        arm(app, next);
        try {
            syncReminders(app);
        } catch (RuntimeException error) {
            Log.e("ScheduleReceiver", "Reminder sync failed", error);
            arm(app, Math.min(next, System.currentTimeMillis() + 60000L));
        }
        for (Map.Entry<Room,String> change : changes.entrySet())
            sendStatusNotification(app, change.getKey(), change.getValue());
    }

    // WORK tuần tự hóa các lần refresh và onReceive trong cùng tiến trình.
    private static void syncReminders(Context app) {
        NotificationManager manager = (NotificationManager)
                app.getSystemService(Context.NOTIFICATION_SERVICE);
        long now = System.currentTimeMillis();
        try (DatabaseHelper helper = new DatabaseHelper(app)) {
            SQLiteDatabase db = helper.getWritableDatabase();
            db.execSQL("CREATE TABLE IF NOT EXISTS RoomReminder30 (" +
                    "schedule_id INTEGER PRIMARY KEY, start_at INTEGER NOT NULL, room_code TEXT NOT NULL)");
            // Gỡ thông báo cũ khi đổi giờ, đổi phòng, hủy, xóa hoặc bắt đầu lịch.
            List<Integer> stale = new ArrayList<>();
            try (Cursor c = db.rawQuery("SELECT m.schedule_id FROM RoomReminder30 m " +
                            "WHERE NOT EXISTS (SELECT 1 FROM Schedule s JOIN Room r ON r.room_code=s.room_code " +
                            "WHERE s.id=m.schedule_id AND s.start_at=m.start_at AND s.room_code=m.room_code " +
                            "AND s.status='APPROVED' AND s.start_at>? AND s.end_at>s.start_at AND r.status<>?)",
                    new String[]{Long.toString(now), Constants.MAINTENANCE})) {
                while (c.moveToNext()) stale.add(c.getInt(0));
            }
            for (int id : stale) {
                manager.cancel(REMINDER, id);
                db.delete("RoomReminder30", "schedule_id=?", new String[]{Integer.toString(id)});
            }

            if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(
                    "android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return;
            if (!manager.areNotificationsEnabled()) return;
            if (Build.VERSION.SDK_INT >= 26) {
                manager.createNotificationChannel(new NotificationChannel(REMINDER,
                        "Nhắc lịch phòng trước 30 phút", NotificationManager.IMPORTANCE_DEFAULT));
                if (manager.getNotificationChannel(REMINDER).getImportance()
                        == NotificationManager.IMPORTANCE_NONE) return;
            }

            // Bao gồm lịch vừa được duyệt khi còn dưới 30 phút.
            try (Cursor c = db.rawQuery("SELECT s.id,s.room_code,s.start_at FROM Schedule s " +
                            "JOIN Room r ON r.room_code=s.room_code " +
                            "LEFT JOIN RoomReminder30 m ON m.schedule_id=s.id " +
                            "WHERE s.status='APPROVED' AND s.start_at>? AND s.start_at<=? " +
                            "AND s.end_at>s.start_at AND r.status<>? AND m.schedule_id IS NULL",
                    new String[]{Long.toString(now), Long.toString(now + LEAD), Constants.MAINTENANCE})) {
                while (c.moveToNext()) {
                    int id = c.getInt(0);
                    String code = c.getString(1);
                    long start = c.getLong(2);
                    long remaining = start - System.currentTimeMillis();
                    if (remaining <= 0 || remaining > LEAD) continue;
                    Intent detail = new Intent(app, RoomDetailActivity.class)
                            .setAction(app.getPackageName() + ".OPEN_REMINDER")
                            .putExtra(RoomDetailActivity.EXTRA_ROOM_CODE, code);
                    PendingIntent click = PendingIntent.getActivity(app, id, detail,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                    String time = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault())
                            .format(new Date(start));
                    Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                            ? new Notification.Builder(app, REMINDER) : new Notification.Builder(app);
                    if (Build.VERSION.SDK_INT >= 26) builder.setTimeoutAfter(remaining);
                    Notification notice = builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                            .setContentTitle("Phòng " + code + " · Sắp đến giờ")
                            .setContentText("Bắt đầu lúc " + time + " (còn " +
                                    ((remaining + 59999L) / 60000L) + " phút)")
                            .setContentIntent(click).setAutoCancel(true).setOnlyAlertOnce(true).build();
                    try {
                        manager.notify(REMINDER, id, notice);
                    } catch (SecurityException denied) {
                        Log.w("ScheduleReceiver", "Reminder permission denied", denied);
                        continue;
                    }
                    db.execSQL("INSERT OR REPLACE INTO RoomReminder30(schedule_id,start_at,room_code) " +
                            "VALUES(?,?,?)", new Object[]{id, start, code});
                }
            }
        }
    }

    private static void arm(Context app, long when) {
        AlarmManager manager = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        PendingIntent alarm = PendingIntent.getBroadcast(app, 0,
                new Intent(app, ScheduleReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (when == Long.MAX_VALUE) {
            manager.cancel(alarm);
            return;
        }
        int type = AlarmManager.RTC_WAKEUP;
        try {
            if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
                manager.setExactAndAllowWhileIdle(type, when, alarm);
                return;
            }
        } catch (SecurityException revoked) {
            Log.w("ScheduleReceiver", "Exact alarm permission revoked", revoked);
        }
        manager.setAndAllowWhileIdle(type, when, alarm);
    }

    private static String label(String status) {
        if (Constants.EMPTY.equals(status)) return "Trống";
        if (Constants.IN_USE.equals(status)) return "Đang sử dụng";
        if (Constants.MAINTENANCE.equals(status)) return "Bảo trì";
        return status;
    }

    // DatabaseHelper gọi sau khi cập nhật thủ công đã commit.
    public static void notifyChange(Context app, Room before, String target) {
        ROOM_CHANGES.postValue(new Object());
        sendStatusNotification(app, before, target);
    }

    private static void sendStatusNotification(Context app, Room before, String target) {
        if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(
                "android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager manager = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                    "Thay đổi trạng thái phòng", NotificationManager.IMPORTANCE_DEFAULT));
        }
        Intent detail = new Intent(app, RoomDetailActivity.class)
                .putExtra(RoomDetailActivity.EXTRA_ROOM_CODE, before.getRoomCode());
        PendingIntent click = PendingIntent.getActivity(app, before.getId(), detail,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(app, CHANNEL) : new Notification.Builder(app);
        Notification notification = builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Phòng " + before.getRoomCode())
                .setContentText(label(before.getStatus()) + " → " + label(target))
                .setContentIntent(click).setAutoCancel(true).build();
        try { manager.notify(CHANNEL, before.getId(), notification); }
        catch (SecurityException denied) { Log.w("ScheduleReceiver", "Notifications disabled", denied); }
    }
}
