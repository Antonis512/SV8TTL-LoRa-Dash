package org.overmesh.android;

import android.content.SharedPreferences;

/** Rules for app settings that travel in a full backup, kept apart from Android UI code so they can be tested. */
final class SettingsBackup {
    private SettingsBackup() {}

    /** Settings that only make sense on the phone that wrote them (timers based on that phone's uptime, its last MECP code check), and room passwords, which stay out of backup files. */
    static boolean deviceOnly(String key) {
        return key.startsWith("multi_send_cooldown_") || key.equals("mecp_checked_at") || key.startsWith("room_password:");
    }

    /** Settings the app reads with getLong. JSON turns small numbers into Integer, which getLong cannot read. */
    static boolean longValued(String key) {
        return key.equals("usage_recording_epoch") || key.equals("multi_send_cooldown_wall") || key.equals("multi_send_cooldown_elapsed");
    }

    /** Reads a long setting even if an older backup restore saved it as an int. */
    static long readLong(SharedPreferences preferences,String key,long fallback) {
        try {return preferences.getLong(key,fallback);}
        catch(ClassCastException wrongType) {
            return asLong(preferences.getAll().get(key),fallback);
        }
    }

    static long asLong(Object value,long fallback) {
        if(value instanceof Number)return ((Number)value).longValue();
        if(value instanceof String)try{return Long.parseLong((String)value);}catch(NumberFormatException ignored){}
        return fallback;
    }

    /** Saves one restored setting with the type the app reads it with. Returns false for values it cannot store. */
    static boolean put(SharedPreferences.Editor editor,String key,Object value) {
        if(value instanceof Number&&longValued(key)) editor.putLong(key,((Number)value).longValue());
        else if(value instanceof Boolean) editor.putBoolean(key,(Boolean)value);
        else if(value instanceof Integer) editor.putInt(key,(Integer)value);
        else if(value instanceof Long) editor.putLong(key,(Long)value);
        else if(value instanceof Number) editor.putFloat(key,((Number)value).floatValue());
        else if(value instanceof String) editor.putString(key,(String)value);
        else return false;
        return true;
    }
}
