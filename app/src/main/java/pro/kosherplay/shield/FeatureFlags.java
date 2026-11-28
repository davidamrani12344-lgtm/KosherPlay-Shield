package pro.kosherplay.shield;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;

/**
 * מתגי "תכונות מתקדמות" – הבעלים מפעיל ומכבה כל תכונה ממסך הבעלים.
 * כל התכונות כבויות כברירת מחדל, כדי שעדכון לא ישנה כלום אצל לקוח קיים.
 */
public final class FeatureFlags {
    private FeatureFlags() {}

    public static final String PREFS_NAME = "kosher_play_prefs";

    // שלב 1 – בנוי ועובד
    public static final String KOSHER_WHATSAPP = "feat_kosher_whatsapp";
    public static final String TIME_LIMITS = "feat_time_limits";

    // שלבים הבאים – מופיעים במסך כ"בקרוב"
    public static final String DEVICE_OWNER = "feat_device_owner";
    public static final String UNLOCK_REQUEST = "feat_unlock_request";
    public static final String TAMPER_ALERTS = "feat_tamper_alerts";
    public static final String KOSHER_BROWSER = "feat_kosher_browser";
    public static final String REMOTE_PANEL = "feat_remote_panel";

    // הגדרות הגבלת זמן: חלון שעות שבו האפליקציות המותרות פתוחות (דקות מתחילת היום)
    private static final String KEY_TL_START = "time_limit_start_min";
    private static final String KEY_TL_END = "time_limit_end_min";
    public static final int DEFAULT_START = 16 * 60; // 16:00
    public static final int DEFAULT_END = 21 * 60;   // 21:00

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isOn(Context ctx, String key) {
        if (ctx == null) return false;
        try {
            return prefs(ctx).getBoolean(key, false);
        } catch (Throwable t) {
            return false;
        }
    }

    public static void set(Context ctx, String key, boolean on) {
        prefs(ctx).edit().putBoolean(key, on).apply();
    }

    public static int getStart(Context ctx) {
        return prefs(ctx).getInt(KEY_TL_START, DEFAULT_START);
    }

    public static int getEnd(Context ctx) {
        return prefs(ctx).getInt(KEY_TL_END, DEFAULT_END);
    }

    public static void setWindow(Context ctx, int startMin, int endMin) {
        prefs(ctx).edit().putInt(KEY_TL_START, startMin).putInt(KEY_TL_END, endMin).apply();
    }

    public static String fmt(int minutes) {
        return String.format(java.util.Locale.US, "%02d:%02d", minutes / 60, minutes % 60);
    }

    /** האם עכשיו מחוץ לשעות המותרות. תומך גם בחלון שחוצה חצות (למשל 20:00–02:00). */
    public static boolean isOutsideAllowedHours(Context ctx) {
        if (!isOn(ctx, TIME_LIMITS)) return false;
        Calendar c = Calendar.getInstance();
        int now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        int s = getStart(ctx), e = getEnd(ctx);
        if (s == e) return false; // חלון לא תקין – לא חוסמים
        boolean inside = s < e ? (now >= s && now < e) : (now >= s || now < e);
        return !inside;
    }
}
