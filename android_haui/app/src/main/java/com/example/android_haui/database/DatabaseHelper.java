package com.example.android_haui.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.example.android_haui.model.Equipment;
import com.example.android_haui.model.Room;
import com.example.android_haui.model.StatusHistory;
import com.example.android_haui.model.Schedule;
import com.example.android_haui.receiver.ScheduleReceiver;
import com.example.android_haui.utils.Constants;

import java.util.ArrayList;
import java.security.SecureRandom;
import java.util.Locale;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public class DatabaseHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "RoomManagement.db";
    // Version 2: thêm bảng Equipment (thiết bị trong phòng)
    // Version 5: tài khoản, trạng thái yêu cầu và lịch sử xử lý lịch phòng
    private static final int DATABASE_VERSION = 6;
    private final Context app;

    private static final String TABLE_ROOM = "Room";
    private static final String TABLE_EQUIPMENT = "Equipment";
    private static final String TABLE_HISTORY = "StatusHistory";
    private static final String TABLE_SCHEDULE = "Schedule";
    private static final String TABLE_USER = "AppUser";
    private static final String TABLE_SCHEDULE_HISTORY = "ScheduleHistory";

    public DatabaseHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
        app = context.getApplicationContext();
    }

    // 1. Tạo database và bảng
    @Override
    public void onCreate(SQLiteDatabase db) {

        String sql = "CREATE TABLE " + TABLE_ROOM + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "room_code TEXT NOT NULL UNIQUE, " +
                "floor INTEGER NOT NULL, " +
                "status TEXT NOT NULL, auto_active INTEGER NOT NULL DEFAULT 0)";

        db.execSQL(sql);

        insertInitialRooms(db);

        createEquipmentTable(db);

        createHistoryTable(db);
        createScheduleTable(db);
        createUserTable(db);
        createScheduleHistoryTable(db);
        seedAdmin(db);
    }

    // Tạo bảng lịch sử thay đổi trạng thái
    private void createHistoryTable(SQLiteDatabase db) {

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_HISTORY + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "room_id INTEGER NOT NULL REFERENCES Room(id), " +
                "old_status TEXT NOT NULL, " +
                "new_status TEXT NOT NULL, " +
                "changed_at INTEGER NOT NULL)");
    }

    private void createScheduleTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_SCHEDULE + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "room_id INTEGER NOT NULL REFERENCES Room(id), " +
                "title TEXT NOT NULL, " +
                "organizer TEXT NOT NULL, " +
                "start_at INTEGER NOT NULL, " +
                "end_at INTEGER NOT NULL, " +
                "note TEXT, " +
                "requester_id INTEGER NOT NULL REFERENCES AppUser(id), " +
                "status TEXT NOT NULL DEFAULT 'APPROVED')");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_schedule_room_time ON " +
                TABLE_SCHEDULE + " (room_code, start_at, end_at)");
    }

    private void createUserTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_USER + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "username TEXT NOT NULL UNIQUE COLLATE NOCASE, " +
                "display_name TEXT NOT NULL, " +
                "password_hash TEXT NOT NULL, " +
                "password_salt TEXT NOT NULL, " +
                "role TEXT NOT NULL)");
    }

    private void createScheduleHistoryTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_SCHEDULE_HISTORY + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "schedule_id INTEGER NOT NULL REFERENCES Schedule(id) ON DELETE CASCADE, " +
                "actor_id INTEGER NOT NULL REFERENCES AppUser(id), " +
                "details TEXT, " +
                "changed_at INTEGER NOT NULL)");
    }

    private void seedAdmin(SQLiteDatabase db) {
        Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_USER + " WHERE role = 'ADMIN'", null);
        boolean exists = cursor.moveToFirst() && cursor.getInt(0) > 0;
        cursor.close();
        if (!exists) {
            String salt = createSalt();
            ContentValues values = new ContentValues();
            values.put("username", "admin");
            values.put("display_name", "Quản trị viên");
            values.put("password_hash", hashPassword("Admin123!", salt));
            values.put("password_salt", salt);
            values.put("role", "ADMIN");
            db.insert(TABLE_USER, null, values);
        }
    }

    // Tạo bảng thiết bị và thêm thiết bị mặc định cho các phòng
    private void createEquipmentTable(SQLiteDatabase db) {

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_EQUIPMENT + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "room_id INTEGER NOT NULL REFERENCES Room(id), " +
                "name TEXT NOT NULL, " +
                "quantity INTEGER NOT NULL, " +
                "condition TEXT NOT NULL)");

        String[] names = {"Máy chiếu", "Điều hòa", "Bàn ghế sinh viên", "Bảng trắng"};
        int[] quantities = {1, 2, 40, 1};

        Cursor cursor = db.rawQuery("SELECT room_code FROM " + TABLE_ROOM, null);

        while (cursor.moveToNext()) {
            String roomCode = cursor.getString(0);

            for (int i = 0; i < names.length; i++) {
                ContentValues values = new ContentValues();
                values.put("room_code", roomCode);
                values.put("name", names[i]);
                values.put("quantity", quantities[i]);
                values.put("condition", Constants.GOOD);
                db.insert(TABLE_EQUIPMENT, null, values);
            }
        }

        cursor.close();
    }

    // 2. Thêm 15 phòng ban đầu
    private void insertInitialRooms(SQLiteDatabase db) {

        for (int floor = 14; floor <= 16; floor++) {

            for (int i = 1; i <= 5; i++) {

                String roomCode = floor + "0" + i;

                ContentValues values = new ContentValues();

                values.put("room_code", roomCode);
                values.put("floor", floor);
                values.put("status", Constants.EMPTY);

                db.insert(TABLE_ROOM, null, values);
            }
        }
    }

    // 3. Lấy tất cả phòng
    public ArrayList<Room> getAllRooms() {

        ArrayList<Room> rooms = new ArrayList<>();

        SQLiteDatabase db = getReadableDatabase();

        Cursor cursor = db.rawQuery(
                "SELECT * FROM Room ORDER BY floor, room_code",
                null
        );

        while (cursor.moveToNext()) {
            rooms.add(cursorToRoom(cursor));
        }

        cursor.close();

        return rooms;
    }

    // 4. Lấy phòng theo tầng
    public ArrayList<Room> getRoomsByFloor(int floor) {

        ArrayList<Room> rooms = new ArrayList<>();

        SQLiteDatabase db = getReadableDatabase();

        Cursor cursor = db.rawQuery(
                "SELECT * FROM Room WHERE floor = ? ORDER BY room_code",
                new String[]{String.valueOf(floor)}
        );

        while (cursor.moveToNext()) {
            rooms.add(cursorToRoom(cursor));
        }

        cursor.close();

        return rooms;
    }

    // 5. Lấy chi tiết phòng theo mã
    public Room getRoomByCode(String roomCode) {

        SQLiteDatabase db = getReadableDatabase();

        Cursor cursor = db.rawQuery(
                "SELECT * FROM Room WHERE room_code = ?",
                new String[]{roomCode}
        );

        Room room = null;

        if (cursor.moveToFirst()) {
            room = cursorToRoom(cursor);
        }

        cursor.close();

        return room;
    }

    // 6. Cập nhật trạng thái phòng
    public int updateRoomStatus(String roomCode, String status) {

        if (!Constants.EMPTY.equals(status)
                && !Constants.IN_USE.equals(status)
                && !Constants.MAINTENANCE.equals(status)) {
            return 0;
        }

        SQLiteDatabase db = getWritableDatabase();
        Room before;
        int count;
        db.beginTransaction();
        try {
            before = getRoomByCode(roomCode);
            if (before == null) return 0;
            if (status.equals(before.getStatus())) return 1;
            count = writeStatus(db, before, status, false);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        if (count > 0) {
            ScheduleReceiver.notifyChange(app, before, status);
            ScheduleReceiver.refresh(app);
        }
        return count;
    }

    // Gọi trong transaction của người sửa hoặc bộ đồng bộ lịch.
    public int writeStatus(SQLiteDatabase db, Room before, String status, boolean automatic) {
        String roomCode = before.getRoomCode();
        Room room = before;
        ContentValues values = new ContentValues();

        values.put("auto_active", automatic ? 1 : 0);
        values.put("status", status);

        int result = db.update(
                TABLE_ROOM,
                values,
                "room_code = ?",
                new String[]{roomCode}
        );

        // Ghi lại lịch sử nếu trạng thái thực sự thay đổi
        if (result > 0 && !status.equals(room.getStatus())) {

            ContentValues history = new ContentValues();
            history.put("room_code", roomCode);
            history.put("old_status", room.getStatus());
            history.put("new_status", status);
            history.put("changed_at", System.currentTimeMillis());

            db.insertOrThrow(TABLE_HISTORY, null, history);
        }

        return result;
    }

    // 7. Tìm kiếm phòng
    public ArrayList<Room> searchRooms(String keyword) {

        ArrayList<Room> rooms = new ArrayList<>();

        SQLiteDatabase db = getReadableDatabase();

        Cursor cursor = db.rawQuery(
                "SELECT * FROM Room WHERE room_code LIKE ? ORDER BY room_code",
                new String[]{"%" + keyword + "%"}
        );

        while (cursor.moveToNext()) {
            rooms.add(cursorToRoom(cursor));
        }

        cursor.close();

        return rooms;
    }

    // 8. Đếm phòng theo trạng thái
    public int countRoomsByStatus(String status) {

        SQLiteDatabase db = getReadableDatabase();

        Cursor cursor = db.rawQuery(
                "SELECT COUNT(*) FROM Room WHERE status = ?",
                new String[]{status}
        );

        int count = 0;

        if (cursor.moveToFirst()) {
            count = cursor.getInt(0);
        }

        cursor.close();

        return count;
    }

    // 9. Đếm tổng số phòng
    public int getTotalRoomCount() {

        SQLiteDatabase db = getReadableDatabase();

        Cursor cursor = db.rawQuery(
                "SELECT COUNT(*) FROM Room",
                null
        );

        int count = 0;

        if (cursor.moveToFirst()) {
            count = cursor.getInt(0);
        }

        cursor.close();

        return count;
    }

    // 10. Lấy danh sách phòng theo trạng thái
    public ArrayList<Room> getRoomsByStatus(String status) {

        ArrayList<Room> rooms = new ArrayList<>();

        SQLiteDatabase db = getReadableDatabase();

        Cursor cursor = db.rawQuery(
                "SELECT * FROM Room WHERE status = ? ORDER BY floor, room_code",
                new String[]{status}
        );

        while (cursor.moveToNext()) {
            rooms.add(cursorToRoom(cursor));
        }

        cursor.close();

        return rooms;
    }

    // 11. Lấy danh sách thiết bị của một phòng
    public ArrayList<Equipment> getEquipmentsByRoom(String roomCode) {

        ArrayList<Equipment> list = new ArrayList<>();

        SQLiteDatabase db = getReadableDatabase();

        Cursor cursor = db.rawQuery(
                "SELECT * FROM " + TABLE_EQUIPMENT + " WHERE room_code = ? ORDER BY id",
                new String[]{roomCode}
        );

        while (cursor.moveToNext()) {
            list.add(new Equipment(
                    cursor.getInt(cursor.getColumnIndexOrThrow("id")),
                    cursor.getString(cursor.getColumnIndexOrThrow("room_code")),
                    cursor.getString(cursor.getColumnIndexOrThrow("name")),
                    cursor.getInt(cursor.getColumnIndexOrThrow("quantity")),
                    cursor.getString(cursor.getColumnIndexOrThrow("condition"))
            ));
        }

        cursor.close();

        return list;
    }

    // 12. Thêm thiết bị
    public long addEquipment(Equipment equipment) {

        ContentValues values = new ContentValues();
        values.put("room_code", equipment.getRoomCode());
        values.put("name", equipment.getName());
        values.put("quantity", equipment.getQuantity());
        values.put("condition", equipment.getCondition());

        return getWritableDatabase().insert(TABLE_EQUIPMENT, null, values);
    }

    // 13. Sửa thiết bị
    public int updateEquipment(Equipment equipment) {

        ContentValues values = new ContentValues();
        values.put("name", equipment.getName());
        values.put("quantity", equipment.getQuantity());
        values.put("condition", equipment.getCondition());

        return getWritableDatabase().update(
                TABLE_EQUIPMENT,
                values,
                "id = ?",
                new String[]{String.valueOf(equipment.getId())}
        );
    }

    // 14. Xóa thiết bị
    public int deleteEquipment(int id) {

        return getWritableDatabase().delete(
                TABLE_EQUIPMENT,
                "id = ?",
                new String[]{String.valueOf(id)}
        );
    }

    // 15. Lấy lịch sử đổi trạng thái của phòng (mới nhất trước)
    public ArrayList<StatusHistory> getStatusHistory(String roomCode, int limit) {

        ArrayList<StatusHistory> list = new ArrayList<>();

        SQLiteDatabase db = getReadableDatabase();

        Cursor cursor = db.rawQuery(
                "SELECT * FROM " + TABLE_HISTORY +
                        " WHERE room_code = ? ORDER BY changed_at DESC, id DESC LIMIT " + limit,
                new String[]{roomCode}
        );

        while (cursor.moveToNext()) {
            list.add(new StatusHistory(
                    cursor.getInt(cursor.getColumnIndexOrThrow("id")),
                    cursor.getString(cursor.getColumnIndexOrThrow("room_code")),
                    cursor.getString(cursor.getColumnIndexOrThrow("old_status")),
                    cursor.getString(cursor.getColumnIndexOrThrow("new_status")),
                    cursor.getLong(cursor.getColumnIndexOrThrow("changed_at"))
            ));
        }

        cursor.close();

        return list;
    }

    public ArrayList<Schedule> getAllSchedules() {
        ArrayList<Schedule> list = new ArrayList<>();
        Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT s.*, u.display_name AS requester_name FROM " + TABLE_SCHEDULE +
                        " s LEFT JOIN " + TABLE_USER + " u ON u.id = s.requester_id " +
                        "ORDER BY s.start_at ASC, s.id ASC", null);
        while (cursor.moveToNext()) {
            list.add(cursorToSchedule(cursor));
        }
        cursor.close();
        return list;
    }

    public ArrayList<Schedule> getSchedulesForUser(int userId) {
        ArrayList<Schedule> list = new ArrayList<>();
        Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT s.*, u.display_name AS requester_name FROM " + TABLE_SCHEDULE +
                        " s LEFT JOIN " + TABLE_USER + " u ON u.id = s.requester_id " +
                        "WHERE s.requester_id = ? ORDER BY s.start_at ASC, s.id ASC",
                new String[]{String.valueOf(userId)});
        while (cursor.moveToNext()) list.add(cursorToSchedule(cursor));
        cursor.close();
        return list;
    }

    public int getPendingScheduleCount() {
        Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM " + TABLE_SCHEDULE + " WHERE status = 'PENDING'", null);
        int count = cursor.moveToFirst() ? cursor.getInt(0) : 0;
        cursor.close();
        return count;
    }

    public ArrayList<Room> getAvailableRooms(long startAt, long endAt, int ignoredScheduleId) {
        ArrayList<Room> rooms = new ArrayList<>();
        Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT r.* FROM Room r WHERE r.status != ? AND NOT EXISTS (" +
                        "SELECT 1 FROM " + TABLE_SCHEDULE + " s WHERE s.room_code = r.room_code " +
                        "AND s.status IN ('PENDING','APPROVED') AND s.start_at < ? AND s.end_at > ? " +
                        "AND s.id != ? ) ORDER BY r.floor, r.room_code",
                new String[]{Constants.MAINTENANCE, String.valueOf(endAt),
                        String.valueOf(startAt), String.valueOf(ignoredScheduleId)});
        while (cursor.moveToNext()) rooms.add(cursorToRoom(cursor));
        cursor.close();
        return rooms;
    }

    public long addSchedule(Schedule schedule, int actorId) {
        Room room = getRoomByCode(schedule.getRoomCode());
        if (room == null || Constants.MAINTENANCE.equals(room.getStatus()) ||
                schedule.getEndAt() <= schedule.getStartAt() ||
                hasScheduleConflict(schedule.getRoomCode(), schedule.getStartAt(), schedule.getEndAt(), -1)) {
            return -1;
        }
        ContentValues values = new ContentValues();
        values.put("room_code", schedule.getRoomCode());
        values.put("title", schedule.getTitle());
        values.put("organizer", schedule.getOrganizer());
        values.put("start_at", schedule.getStartAt());
        values.put("end_at", schedule.getEndAt());
        values.put("note", schedule.getNote());
        values.put("requester_id", actorId);
        String status = isAdmin(actorId) ? "APPROVED" : "PENDING";
        values.put("status", status);
        SQLiteDatabase db = getWritableDatabase();
        long id = db.insert(TABLE_SCHEDULE, null, values);
        if (id > 0) addScheduleHistory(db, (int) id, actorId, "CREATED", status);
        if (id > 0) ScheduleReceiver.refresh(app);
        return id;
    }

    private boolean hasScheduleConflict(String roomCode, long startAt, long endAt, int excludedId) {
        String sql = "SELECT COUNT(*) FROM " + TABLE_SCHEDULE +
                " WHERE room_code = ? AND status IN ('PENDING','APPROVED') AND start_at < ? AND end_at > ?";
        String[] args;
        if (excludedId > 0) {
            sql += " AND id != ?";
            args = new String[]{roomCode, String.valueOf(endAt), String.valueOf(startAt), String.valueOf(excludedId)};
        } else {
            args = new String[]{roomCode, String.valueOf(endAt), String.valueOf(startAt)};
        }
        Cursor cursor = getReadableDatabase().rawQuery(sql, args);
        boolean conflict = cursor.moveToFirst() && cursor.getInt(0) > 0;
        cursor.close();
        return conflict;
    }

    public int deleteSchedule(int id) {
        int deleted = getWritableDatabase().delete(TABLE_SCHEDULE, "id = ?", new String[]{String.valueOf(id)});
        if (deleted > 0) ScheduleReceiver.refresh(app);
        return deleted;
    }

    public int updateSchedule(int id, Schedule schedule, int actorId) {
        if (!isAdmin(actorId) || schedule.getEndAt() <= schedule.getStartAt()) return 0;
        Room room = getRoomByCode(schedule.getRoomCode());
        if (room == null || Constants.MAINTENANCE.equals(room.getStatus()) ||
                hasScheduleConflict(schedule.getRoomCode(), schedule.getStartAt(), schedule.getEndAt(), id))
            return 0;
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("room_code", schedule.getRoomCode());
        values.put("title", schedule.getTitle());
        values.put("organizer", schedule.getOrganizer());
        values.put("start_at", schedule.getStartAt());
        values.put("end_at", schedule.getEndAt());
        values.put("note", schedule.getNote());
        int updated = db.update(TABLE_SCHEDULE, values, "id = ?", new String[]{String.valueOf(id)});
        if (updated > 0)
            addScheduleHistory(db, id, actorId, "EDITED", "Đã cập nhật thông tin lịch");
        if (updated > 0) ScheduleReceiver.refresh(app);
        return updated;
    }

    public int updateScheduleStatus(int id, String status, int actorId) {
        if (!isAdmin(actorId) || !("APPROVED".equals(status) || "REJECTED".equals(status) || "CANCELLED".equals(status)))
            return 0;
        SQLiteDatabase db = getWritableDatabase();
        Cursor cursor = db.rawQuery("SELECT room_code, start_at, end_at FROM " + TABLE_SCHEDULE + " WHERE id = ?",
                new String[]{String.valueOf(id)});
        if (!cursor.moveToFirst()) {
            cursor.close();
            return 0;
        }
        String roomCode = cursor.getString(0);
        long startAt = cursor.getLong(1);
        long endAt = cursor.getLong(2);
        cursor.close();
        if ("APPROVED".equals(status)) {
            Room room = getRoomByCode(roomCode);
            if (room == null || Constants.MAINTENANCE.equals(room.getStatus()) ||
                    hasScheduleConflict(roomCode, startAt, endAt, id)) return 0;
        }
        ContentValues values = new ContentValues();
        values.put("status", status);
        int updated = db.update(TABLE_SCHEDULE, values, "id = ?", new String[]{String.valueOf(id)});
        if (updated > 0) addScheduleHistory(db, id, actorId, status, null);
        if (updated > 0) ScheduleReceiver.refresh(app);
        return updated;
    }

    public int cancelOwnSchedule(int id, int userId) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("status", "CANCELLED");
        int updated = db.update(TABLE_SCHEDULE, values,
                "id = ? AND requester_id = ? AND status IN ('PENDING','APPROVED')",
                new String[]{String.valueOf(id), String.valueOf(userId)});
        if (updated > 0) addScheduleHistory(db, id, userId, "CANCELLED_BY_USER", null);
        if (updated > 0) ScheduleReceiver.refresh(app);
        return updated;
    }

    public ArrayList<String> getScheduleHistory(int scheduleId) {
        ArrayList<String> events = new ArrayList<>();
        Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT h.details, h.changed_at, u.display_name FROM " + TABLE_SCHEDULE_HISTORY +
                        " h LEFT JOIN " + TABLE_USER + " u ON u.id = h.actor_id " +
                        "WHERE h.schedule_id = ? ORDER BY h.changed_at DESC, h.id DESC",
                new String[]{String.valueOf(scheduleId)});
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());
        while (cursor.moveToNext()) {
            String action = cursor.getString(0);
            String details = cursor.getString(1);
            String time = fmt.format(new java.util.Date(cursor.getLong(2)));
            String actor = cursor.getString(3);
            events.add(time + " · " + (actor == null ? "Người dùng" : actor) + " · " +
                    historyActionLabel(action) + (details == null || details.isEmpty() ? "" : " — " + details));
        }
        cursor.close();
        return events;
    }

    private String historyActionLabel(String action) {
        if ("CREATED".equals(action)) return "Tạo yêu cầu";
        if ("APPROVED".equals(action)) return "Đã duyệt";
        if ("REJECTED".equals(action)) return "Đã từ chối";
        if ("CANCELLED".equals(action) || "CANCELLED_BY_USER".equals(action)) return "Đã hủy";
        if ("EDITED".equals(action)) return "Chỉnh sửa lịch";
        return action;
    }

    private void addScheduleHistory(SQLiteDatabase db, int scheduleId, int actorId, String action, String details) {
        ContentValues event = new ContentValues();
        event.put("schedule_id", scheduleId);
        event.put("actor_id", actorId);
        event.put("action", action);
        event.put("details", details);
        event.put("changed_at", System.currentTimeMillis());
        db.insert(TABLE_SCHEDULE_HISTORY, null, event);
    }

    public boolean isAdmin(int userId) {
        Cursor cursor = getReadableDatabase().rawQuery("SELECT role FROM " + TABLE_USER + " WHERE id = ?",
                new String[]{String.valueOf(userId)});
        boolean admin = cursor.moveToFirst() && "ADMIN".equals(cursor.getString(0));
        cursor.close();
        return admin;
    }

    public int authenticate(String username, String password) {
        Cursor cursor = getReadableDatabase().rawQuery("SELECT id, password_hash, password_salt FROM " + TABLE_USER +
                " WHERE username = ? COLLATE NOCASE", new String[]{username.trim()});
        int id = -1;
        if (cursor.moveToFirst() && hashPassword(password, cursor.getString(2)).equals(cursor.getString(1)))
            id = cursor.getInt(0);
        cursor.close();
        return id;
    }

    public long registerUser(String username, String displayName, String password) {
        String normalized = username.trim();
        if (normalized.length() < 3 || displayName.trim().isEmpty() || password.length() < 6)
            return -1;
        String salt = createSalt();
        ContentValues values = new ContentValues();
        values.put("username", normalized);
        values.put("display_name", displayName.trim());
        values.put("password_hash", hashPassword(password, salt));
        values.put("password_salt", salt);
        values.put("role", "USER");
        try {
            return getWritableDatabase().insertOrThrow(TABLE_USER, null, values);
        } catch (android.database.SQLException e) {
            return -1;
        }
    }

    public String getUserValue(int id, String column) {
        if (!("username".equals(column) || "display_name".equals(column) || "role".equals(column)))
            return "";
        Cursor cursor = getReadableDatabase().rawQuery("SELECT " + column + " FROM " + TABLE_USER + " WHERE id = ?",
                new String[]{String.valueOf(id)});
        String value = cursor.moveToFirst() ? cursor.getString(0) : "";
        cursor.close();
        return value;
    }

    private String createSalt() {
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        StringBuilder salt = new StringBuilder();
        for (byte b : bytes) salt.append(String.format(Locale.US, "%02x", b));
        return salt.toString();
    }

    private String hashPassword(String password, String salt) {
        try {
            byte[] saltBytes = new byte[salt.length() / 2];
            for (int i = 0; i < saltBytes.length; i++) {
                saltBytes[i] = (byte) Integer.parseInt(salt.substring(i * 2, i * 2 + 2), 16);
            }
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), saltBytes, 120000, 256);
            byte[] digest = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
            spec.clearPassword();
            StringBuilder result = new StringBuilder();
            for (byte b : digest) result.append(String.format(Locale.US, "%02x", b));
            return result.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Schedule cursorToSchedule(Cursor cursor) {
        int requesterId = cursor.getColumnIndex("requester_id") >= 0 ? cursor.getInt(cursor.getColumnIndexOrThrow("requester_id")) : 1;
        String requesterName = cursor.getColumnIndex("requester_name") >= 0 ? cursor.getString(cursor.getColumnIndexOrThrow("requester_name")) : "Quản trị viên";
        String status = cursor.getColumnIndex("status") >= 0 ? cursor.getString(cursor.getColumnIndexOrThrow("status")) : "APPROVED";
        return new Schedule(
                cursor.getInt(cursor.getColumnIndexOrThrow("id")),
                cursor.getString(cursor.getColumnIndexOrThrow("room_code")),
                cursor.getString(cursor.getColumnIndexOrThrow("title")),
                cursor.getString(cursor.getColumnIndexOrThrow("organizer")),
                cursor.getLong(cursor.getColumnIndexOrThrow("start_at")),
                cursor.getLong(cursor.getColumnIndexOrThrow("end_at")),
                cursor.getString(cursor.getColumnIndexOrThrow("note")), requesterId, requesterName, status);
    }

    // 16. Lấy toàn bộ thiết bị hỏng (sắp xếp theo phòng)
    public ArrayList<Equipment> getBrokenEquipments() {

        ArrayList<Equipment> list = new ArrayList<>();

        SQLiteDatabase db = getReadableDatabase();

        Cursor cursor = db.rawQuery(
                "SELECT * FROM " + TABLE_EQUIPMENT +
                        " WHERE condition = ? ORDER BY room_code, id",
                new String[]{Constants.BROKEN}
        );

        while (cursor.moveToNext()) {
            list.add(new Equipment(
                    cursor.getInt(cursor.getColumnIndexOrThrow("id")),
                    cursor.getString(cursor.getColumnIndexOrThrow("room_code")),
                    cursor.getString(cursor.getColumnIndexOrThrow("name")),
                    cursor.getInt(cursor.getColumnIndexOrThrow("quantity")),
                    cursor.getString(cursor.getColumnIndexOrThrow("condition"))
            ));
        }

        cursor.close();

        return list;
    }

    // 17. Chuyển Cursor thành đối tượng Room
    private Room cursorToRoom(Cursor cursor) {

        int id = cursor.getInt(
                cursor.getColumnIndexOrThrow("id")
        );

        String roomCode = cursor.getString(
                cursor.getColumnIndexOrThrow("room_code")
        );

        int floor = cursor.getInt(
                cursor.getColumnIndexOrThrow("floor")
        );

        String status = cursor.getString(
                cursor.getColumnIndexOrThrow("status")
        );

        return new Room(id, roomCode, floor, status);
    }

    @Override
    public void onUpgrade(
            SQLiteDatabase db,
            int oldVersion,
            int newVersion
    ) {
        if (oldVersion < 6 && !hasColumn(db, TABLE_ROOM, "auto_active")) {
            db.execSQL("ALTER TABLE Room ADD COLUMN auto_active INTEGER NOT NULL DEFAULT 0");
        }
        // Nâng cấp từng bước, giữ nguyên dữ liệu cũ
        if (oldVersion < 2) {
            createEquipmentTable(db);
        }

        if (oldVersion < 3) {
            createHistoryTable(db);
        }
        if (oldVersion < 4) {
            createScheduleTable(db);
        }
        if (oldVersion < 5) {
            if (!hasColumn(db, TABLE_SCHEDULE, "requester_id")) {
                db.execSQL("ALTER TABLE " + TABLE_SCHEDULE + " ADD COLUMN requester_id INTEGER NOT NULL DEFAULT 1");
            }
            if (!hasColumn(db, TABLE_SCHEDULE, "status")) {
                db.execSQL("ALTER TABLE " + TABLE_SCHEDULE + " ADD COLUMN status TEXT NOT NULL DEFAULT 'APPROVED'");
            }
            createUserTable(db);
            createScheduleHistoryTable(db);
            seedAdmin(db);
        }
    }

    private boolean hasColumn(SQLiteDatabase db, String table, String column) {
        Cursor cursor = db.rawQuery("PRAGMA table_info(" + table + ")", null);
        while (cursor.moveToNext()) {
            if (column.equals(cursor.getString(cursor.getColumnIndexOrThrow("name")))) {
                cursor.close();
                return true;
            }
        }
        cursor.close();
        return false;
    }
}