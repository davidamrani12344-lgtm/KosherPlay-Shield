package pro.kosherplay.shield;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.UserManager;

/**
 * הגנת Device Owner (תכונה מתקדמת).
 *
 * פועלת רק במכשיר שבו האפליקציה הוגדרה כ"בעלים של המכשיר" – בחנות, במכשיר אחרי איפוס:
 *   adb shell dpm set-device-owner pro.kosherplay.shield/.KosherDeviceAdminReceiver
 * בכל מכשיר אחר הקוד הזה לא עושה כלום.
 *
 * כשההגנה פעילה, אנדרואיד עצמו אוכף (בלי תלות בשירות הנגישות):
 *   - אי אפשר להסיר את האפליקציה
 *   - אין מצב בטוח (Safe Mode) – הפרצה הכי מוכרת בסינונים
 *   - אין איפוס יצרן מההגדרות
 *   - אין התקנת אפליקציות מקבצי APK (מחוץ לחנות). התקנה מהחנות נשארת אפשרית
 *     כי חנות Play חסומה ממילא ברשימה הלבנה עד שהבעלים מאשר אותה – וכך גם עדכוני
 *     האפליקציה עצמה מ-Google Play ממשיכים לעבוד (DISALLOW_INSTALL_APPS היה חוסם גם אותם).
 *   - אין אפשרויות מפתחים / USB debugging
 *   - אין שינוי שעה ידני (כדי שלא יעקפו את הגבלות הזמן)
 *   - אין הוספת משתמש חדש
 * כשהבעלים הזין קוד (שחרור זמני) – גם התקנת APK נפתחת, כדי שיוכל להתקין אפליקציה.
 * כשהבעלים מכבה את ההגנה – כל ההגבלות מוסרות.
 *
 * ⚠️ חשוב: יש דרך יציאה בטוחה – removeDeviceOwner() ממסך הבעלים. בלעדיה מכשיר עם
 *    איפוס חסום והסרה חסומה היה נתקע לתמיד.
 */
public final class DeviceOwnerGuard {
    private DeviceOwnerGuard() {}

    private static final String KEY_LAST_STATE = "device_owner_last_state";

    private static final String[] ALWAYS = {
        UserManager.DISALLOW_SAFE_BOOT,
        UserManager.DISALLOW_FACTORY_RESET,
        UserManager.DISALLOW_DEBUGGING_FEATURES,
        UserManager.DISALLOW_ADD_USER,
    };

    private static DevicePolicyManager dpm(Context ctx) {
        return (DevicePolicyManager) ctx.getSystemService(Context.DEVICE_POLICY_SERVICE);
    }

    private static ComponentName admin(Context ctx) {
        return new ComponentName(ctx, KosherDeviceAdminReceiver.class);
    }

    public static boolean isDeviceOwner(Context ctx) {
        try {
            DevicePolicyManager d = dpm(ctx);
            return d != null && d.isDeviceOwnerApp(ctx.getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    /** מחיל את ההגבלות לפי המצב הנוכחי. זול לקרוא הרבה פעמים – פועל רק כשהמצב השתנה. */
    public static void sync(Context ctx) {
        if (ctx == null || !isDeviceOwner(ctx)) return;
        boolean featureOn = FeatureFlags.isOn(ctx, FeatureFlags.DEVICE_OWNER);
        boolean protection = KosherProtectionService.isProtectionEnabled(ctx);
        boolean bypass = BlockActivity.isBypassActive(ctx);
        boolean enforce = featureOn && protection;
        boolean blockInstalls = enforce && !bypass;
        String state = enforce + ":" + blockInstalls;

        SharedPreferences p = ctx.getSharedPreferences(OwnerPin.PREFS_NAME, Context.MODE_PRIVATE);
        if (state.equals(p.getString(KEY_LAST_STATE, ""))) return;

        DevicePolicyManager d = dpm(ctx);
        ComponentName a = admin(ctx);
        try {
            d.setUninstallBlocked(a, ctx.getPackageName(), enforce);
            for (String r : ALWAYS) set(d, a, r, enforce);
            set(d, a, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES, blockInstalls);
            if (Build.VERSION.SDK_INT >= 29) {
                set(d, a, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY, blockInstalls);
            }
            if (Build.VERSION.SDK_INT >= 28) {
                set(d, a, UserManager.DISALLOW_CONFIG_DATE_TIME, enforce);
            }
            p.edit().putString(KEY_LAST_STATE, state).apply();
        } catch (Throwable ignored) {}
    }

    private static void set(DevicePolicyManager d, ComponentName a, String restriction, boolean on) {
        try {
            if (on) d.addUserRestriction(a, restriction);
            else d.clearUserRestriction(a, restriction);
        } catch (Throwable ignored) {}
    }

    /**
     * יציאה בטוחה: מסיר את כל ההגבלות ואת מעמד ה-Device Owner.
     * נקרא רק ממסך הבעלים (אחרי קוד בעלים או קוד שחזור).
     */
    public static boolean removeDeviceOwner(Context ctx) {
        if (!isDeviceOwner(ctx)) return false;
        DevicePolicyManager d = dpm(ctx);
        ComponentName a = admin(ctx);
        try {
            d.setUninstallBlocked(a, ctx.getPackageName(), false);
            for (String r : ALWAYS) set(d, a, r, false);
            set(d, a, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES, false);
            if (Build.VERSION.SDK_INT >= 29) set(d, a, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY, false);
            if (Build.VERSION.SDK_INT >= 28) set(d, a, UserManager.DISALLOW_CONFIG_DATE_TIME, false);
            set(d, a, UserManager.DISALLOW_INSTALL_APPS, false); // ניקוי מגרסאות קודמות
            d.clearDeviceOwnerApp(ctx.getPackageName());
            ctx.getSharedPreferences(OwnerPin.PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().remove(KEY_LAST_STATE).apply();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
