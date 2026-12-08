package com.example.android_haui.utils;

import android.content.Context;
import android.content.SharedPreferences;

public class SessionManager {
    private static final String PREFS = "room_management_session";
    private static final String USER_ID = "user_id";
    private static final String ROLE = "role";

    public static void signIn(Context context, int userId, String role) {
        preferences(context).edit().putInt(USER_ID, userId).putString(ROLE, role).apply();
    }

    public static int userId(Context context) { return preferences(context).getInt(USER_ID, -1); }
    public static boolean isAdmin(Context context) { return "ADMIN".equals(preferences(context).getString(ROLE, "")); }
    public static void signOut(Context context) { preferences(context).edit().clear().apply(); }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
