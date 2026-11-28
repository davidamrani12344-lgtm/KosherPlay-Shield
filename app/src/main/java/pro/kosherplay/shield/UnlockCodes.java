package pro.kosherplay.shield;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * בקשת פתיחת אפליקציה (תכונה מתקדמת).
 *
 * המשתמש מבקש פתיחה של אפליקציה חסומה. הבעלים מקבל מהבוט קוד של 6 ספרות ומוסר אותו.
 * האפליקציה בודקת את הקוד בעצמה – גם בלי אינטרנט.
 *
 * קוד = 6 ספרות מתוך HMAC-SHA256(RECOVERY_SECRET, "unlock:<deviceId>:<package>:<mode>:<yyyyMMdd UTC>")
 *   mode = "30"   → פתיחה ל-30 דקות
 *   mode = "perm" → פתיחה לצמיתות (נוסף לרשימת האפליקציות המותרות)
 * תקף להיום ולאתמול (UTC), חד-פעמי, וכפוף לאותה הגבלת ניסיונות כמו קוד הבעלים.
 * אותו חישוב בדיוק נמצא בשרת: server/unlock_code.js
 *
 * פתיחה דרך קוד חלה רק על אפליקציות רגילות ודפדפנים – לא על הגדרות המכשיר ולא על התקנות.
 */
public final class UnlockCodes {
    private UnlockCodes() {}

    public enum Mode { TEMP_30, PERMANENT }

    private static final String PREFS_NAME = OwnerPin.PREFS_NAME;
    private static final String KEY_USED = "used_unlock_codes";
    private static final String TEMP_PREFIX = "temp_allow_until_";
    private static final long TEMP_MS = 30 * 60 * 1000L;

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    static String codeFor(String deviceId, String pkg, String mode, String yyyymmdd) {
        return OwnerPin.hmacDigits("unlock:" + deviceId + ":" + pkg + ":" + mode + ":" + yyyymmdd, 6);
    }

    /** מחזיר את סוג הפתיחה אם הקוד תקין; null אם לא (וסופר ניסיון שגוי). */
    public static Mode verify(Context ctx, String pkg, String code) {
        if (ctx == null || pkg == null || OwnerPin.isLocked(ctx)) return null;
        String c = code == null ? "" : code.replace(" ", "").replace("-", "").trim();
        String id = OwnerPin.getDeviceId(ctx);
        long now = System.currentTimeMillis();
        String[] days = { OwnerPin.utcDate(now), OwnerPin.utcDate(now - 24L * 60 * 60 * 1000) };
        SharedPreferences p = prefs(ctx);
        Set<String> used = new HashSet<>(p.getStringSet(KEY_USED, new HashSet<String>()));

        for (String d : days) {
            for (String mode : new String[]{"30", "perm"}) {
                String expected = codeFor(id, pkg, mode, d);
                String usedKey = d + ":" + pkg + ":" + c;
                if (expected != null && expected.equals(c) && !used.contains(usedKey)) {
                    used.add(usedKey);
                    p.edit().putStringSet(KEY_USED, used).apply();
                    OwnerPin.resetFailures(ctx);
                    if ("perm".equals(mode)) {
                        allowPermanently(ctx, pkg);
                        return Mode.PERMANENT;
                    }
                    p.edit().putLong(TEMP_PREFIX + pkg, now + TEMP_MS).apply();
                    return Mode.TEMP_30;
                }
            }
        }
        OwnerPin.registerFailure(ctx);
        return null;
    }

    /** האם האפליקציה פתוחה זמנית (אושרה בקוד ל-30 דקות). */
    public static boolean isTempAllowed(Context ctx, String pkg) {
        if (ctx == null || pkg == null) return false;
        try {
            return System.currentTimeMillis() < prefs(ctx).getLong(TEMP_PREFIX + pkg, 0);
        } catch (Throwable t) {
            return false;
        }
    }

    private static void allowPermanently(Context ctx, String pkg) {
        SharedPreferences p = prefs(ctx);
        Set<String> current = p.getStringSet(KosherBridge.KEY_ALLOWED_PACKAGES, null);
        Set<String> updated = new HashSet<>();
        if (current != null) {
            updated.addAll(current);
        } else {
            Collections.addAll(updated, KosherAccessibilityService.DEFAULT_ALLOWED_PACKAGES);
        }
        updated.add(pkg);
        p.edit().putBoolean(KosherBridge.KEY_OWNER_CONFIGURED, true)
                .putStringSet(KosherBridge.KEY_ALLOWED_PACKAGES, updated).apply();
    }
}
