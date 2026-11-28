package pro.kosherplay.shield;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.SecretKeySpec;
import javax.crypto.spec.PBEKeySpec;

/**
 * ניהול קוד בעלים אישי (סעיף 2 – מאושר ע"י החברה).
 *
 * - כל בעלים מגדיר קוד משלו (4–6 ספרות). הקוד לא נשמר כטקסט אלא כ-Hash (PBKDF2 + Salt אקראי).
 * - מקום אחד לבדיקת קוד עבור כל המסכים: מצב בעלים, מסך נעילה, חלונית "דף זה נסגר".
 * - הגבלת ניסיונות משותפת: 5 טעויות = נעילה ל-5 דקות.
 * - מעבר מגרסה ישנה: כל עוד לא הוגדר קוד אישי, הקוד הישן (LEGACY) עובד –
 *   ומיד אחרי כניסה איתו מסך הבעלים מחייב להגדיר קוד חדש. אחרי זה הקוד הישן מפסיק לעבוד.
 */
public final class OwnerPin {
    private OwnerPin() {}

    public static final String PREFS_NAME = "kosher_play_prefs";
    private static final String KEY_PIN_HASH = "owner_pin_hash";
    private static final String KEY_PIN_SALT = "owner_pin_salt";
    private static final String KEY_PIN_FAILS = "pin_fail_count";
    private static final String KEY_PIN_LOCK_UNTIL = "pin_lock_until";

    /** הקוד הישן – עובד רק עד שהבעלים מגדיר קוד אישי. */
    static final String LEGACY_PIN = BlockActivity.MASTER_PIN;

    public static final int MIN_LEN = 4;
    public static final int MAX_LEN = 6;
    private static final int MAX_FAILS = 5;
    private static final long LOCK_MS = 5 * 60 * 1000L;
    private static final int ITERATIONS = 10000;

    public enum Result { OK, WRONG, LOCKED }

    // ===================== קוד שחזור (Device-Bound OTP) =====================
    // קוד = 8 ספרות מתוך HMAC-SHA256(מפתח סודי, "<מזהה מכשיר>:<תאריך yyyyMMdd לפי UTC>")
    // תקף להיום ולאתמול (כדי שלא ייפול בגלל אזור זמן), ופעם אחת בלבד.
    // עובד גם בלי אינטרנט. אותו חישוב בדיוק נמצא בקובץ השרת recovery_code.js.
    //
    // ⚠️ חובה: המפתח כאן ובשרת חייבים להיות זהים. הוא סודי – לא לשלוח בוואטסאפ ולא לשמור ב-Git ציבורי.
    // ⚠️ מגבלה: מי שמפרק את ה-APK יכול למצוא את המפתח. לכן להפעיל Obfuscation (R8/ProGuard)
    //    ולהחליף את המפתח מדי פעם בגרסה חדשה (הקוד הישן מפסיק לעבוד מיד).
    private static final String RECOVERY_SECRET = "REPLACE_WITH_SECRET_AT_BUILD_TIME";
    private static final String KEY_USED_RECOVERY = "used_recovery_codes";
    private static final String KEY_FORCE_NEW_PIN = "force_new_pin";

    static String recoveryCodeFor(String deviceId, String yyyymmdd) {
        return hmacDigits(deviceId + ":" + yyyymmdd, 8);
    }

    /** HMAC-SHA256 עם המפתח הסודי + Dynamic truncation (כמו TOTP) למספר ספרות נתון. */
    static String hmacDigits(String message, int digits) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(RECOVERY_SECRET.getBytes("UTF-8"), "HmacSHA256"));
            byte[] h = mac.doFinal(message.getBytes("UTF-8"));
            int off = h[h.length - 1] & 0x0f;
            int bin = ((h[off] & 0x7f) << 24) | ((h[off + 1] & 0xff) << 16)
                    | ((h[off + 2] & 0xff) << 8) | (h[off + 3] & 0xff);
            int mod = 1;
            for (int i = 0; i < digits; i++) mod *= 10;
            return String.format(Locale.US, "%0" + digits + "d", bin % mod);
        } catch (Throwable t) {
            return null;
        }
    }

    // עזרים משותפים להגבלת ניסיונות (משמשים גם את UnlockCodes)
    static boolean isLocked(Context ctx) {
        return lockRemainingMinutes(ctx) > 0;
    }

    static Result registerFailure(Context ctx) {
        SharedPreferences p = prefs(ctx);
        int fails = p.getInt(KEY_PIN_FAILS, 0) + 1;
        if (fails >= MAX_FAILS) {
            p.edit().putInt(KEY_PIN_FAILS, 0)
                    .putLong(KEY_PIN_LOCK_UNTIL, System.currentTimeMillis() + LOCK_MS).apply();
            return Result.LOCKED;
        }
        p.edit().putInt(KEY_PIN_FAILS, fails).apply();
        return Result.WRONG;
    }

    static void resetFailures(Context ctx) {
        prefs(ctx).edit().putInt(KEY_PIN_FAILS, 0).apply();
    }

    static String utcDate(long millis) {
        SimpleDateFormat f = new SimpleDateFormat("yyyyMMdd", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(millis));
    }

    public static String getDeviceId(Context ctx) {
        try {
            String id = android.provider.Settings.Secure.getString(ctx.getContentResolver(),
                    android.provider.Settings.Secure.ANDROID_ID);
            if (id != null && !id.isEmpty()) return id;
        } catch (Throwable ignored) {}
        return "unknown";
    }

    /** בדיקת קוד שחזור. כפוף לאותה הגבלת ניסיונות כמו קוד הבעלים. */
    public static Result verifyRecovery(Context ctx, String code) {
        if (ctx == null) return Result.WRONG;
        SharedPreferences p = prefs(ctx);
        if (lockRemainingMinutes(ctx) > 0) return Result.LOCKED;

        String id = getDeviceId(ctx);
        long now = System.currentTimeMillis();
        String c = code == null ? "" : code.replace(" ", "").replace("-", "").trim();
        Set<String> used = new HashSet<>(p.getStringSet(KEY_USED_RECOVERY, new HashSet<String>()));
        boolean ok = false;
        String[] days = { utcDate(now), utcDate(now - 24L * 60 * 60 * 1000) };
        for (String d : days) {
            String expected = recoveryCodeFor(id, d);
            if (expected != null && constantTimeEquals(expected, c) && !used.contains(d + ":" + c)) {
                used.add(d + ":" + c);
                ok = true;
                break;
            }
        }
        if (ok) {
            p.edit().putStringSet(KEY_USED_RECOVERY, used)
                    .putInt(KEY_PIN_FAILS, 0)
                    .putBoolean(KEY_FORCE_NEW_PIN, true)
                    .apply();
            return Result.OK;
        }
        int fails = p.getInt(KEY_PIN_FAILS, 0) + 1;
        if (fails >= MAX_FAILS) {
            p.edit().putInt(KEY_PIN_FAILS, 0)
                    .putLong(KEY_PIN_LOCK_UNTIL, System.currentTimeMillis() + LOCK_MS).apply();
            return Result.LOCKED;
        }
        p.edit().putInt(KEY_PIN_FAILS, fails).apply();
        return Result.WRONG;
    }

    /** אחרי שחזור – חובה להגדיר קוד חדש לפני כניסה. */
    public static boolean mustSetNewPin(Context ctx) {
        return !isPinSet(ctx) || prefs(ctx).getBoolean(KEY_FORCE_NEW_PIN, false);
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isPinSet(Context ctx) {
        return prefs(ctx).getString(KEY_PIN_HASH, null) != null;
    }

    public static boolean isValidFormat(String pin) {
        if (pin == null) return false;
        if (pin.length() < MIN_LEN || pin.length() > MAX_LEN) return false;
        for (int i = 0; i < pin.length(); i++) {
            if (!Character.isDigit(pin.charAt(i))) return false;
        }
        return true;
    }

    /** קוד חלש מדי: כל הספרות זהות, רצף עולה/יורד, או הקוד הישן. */
    public static boolean isTooWeak(String pin) {
        if (!isValidFormat(pin)) return true;
        if (LEGACY_PIN.equals(pin)) return true;
        boolean same = true, up = true, down = true;
        for (int i = 1; i < pin.length(); i++) {
            int a = pin.charAt(i - 1), b = pin.charAt(i);
            if (a != b) same = false;
            if (b != a + 1) up = false;
            if (b != a - 1) down = false;
        }
        return same || up || down;
    }

    public static long lockRemainingMinutes(Context ctx) {
        long until = prefs(ctx).getLong(KEY_PIN_LOCK_UNTIL, 0);
        long diff = until - System.currentTimeMillis();
        return diff > 0 ? diff / 60000 + 1 : 0;
    }

    public static int remainingAttempts(Context ctx) {
        return Math.max(0, MAX_FAILS - prefs(ctx).getInt(KEY_PIN_FAILS, 0));
    }

    /** בדיקת קוד עם הגבלת ניסיונות. */
    public static Result verify(Context ctx, String pin) {
        if (ctx == null) return Result.WRONG;
        SharedPreferences p = prefs(ctx);
        if (lockRemainingMinutes(ctx) > 0) return Result.LOCKED;

        boolean ok;
        String hash = p.getString(KEY_PIN_HASH, null);
        if (hash == null) {
            ok = LEGACY_PIN.equals(pin); // מעבר מגרסה ישנה בלבד
        } else {
            String salt = p.getString(KEY_PIN_SALT, "");
            ok = pin != null && constantTimeEquals(hash, hashPin(pin, salt));
        }

        if (ok) {
            p.edit().putInt(KEY_PIN_FAILS, 0).apply();
            return Result.OK;
        }
        int fails = p.getInt(KEY_PIN_FAILS, 0) + 1;
        if (fails >= MAX_FAILS) {
            p.edit().putInt(KEY_PIN_FAILS, 0)
                    .putLong(KEY_PIN_LOCK_UNTIL, System.currentTimeMillis() + LOCK_MS).apply();
            return Result.LOCKED;
        }
        p.edit().putInt(KEY_PIN_FAILS, fails).apply();
        return Result.WRONG;
    }

    /** שמירת קוד חדש. מחזיר false אם הקוד לא תקין או חלש. */
    public static boolean setPin(Context ctx, String pin) {
        if (ctx == null || isTooWeak(pin)) return false;
        byte[] saltBytes = new byte[16];
        new SecureRandom().nextBytes(saltBytes);
        String salt = Base64.encodeToString(saltBytes, Base64.NO_WRAP);
        String hash = hashPin(pin, salt);
        if (hash == null) return false;
        return prefs(ctx).edit()
                .putString(KEY_PIN_SALT, salt)
                .putString(KEY_PIN_HASH, hash)
                .putInt(KEY_PIN_FAILS, 0)
                .putBoolean(KEY_FORCE_NEW_PIN, false)
                .commit();
    }

    /** הודעה אחידה לכל המסכים אחרי בדיקה שנכשלה. */
    public static String failMessage(Context ctx, Result r) {
        if (r == Result.LOCKED) {
            return "יותר מדי ניסיונות שגויים. נסה שוב בעוד " + lockRemainingMinutes(ctx) + " דקות";
        }
        return "קוד שגוי! נותרו " + remainingAttempts(ctx) + " ניסיונות";
    }

    private static String hashPin(String pin, String salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(),
                    Base64.decode(salt, Base64.NO_WRAP), ITERATIONS, 256);
            SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
            return Base64.encodeToString(f.generateSecret(spec).getEncoded(), Base64.NO_WRAP);
        } catch (Throwable t) {
            try { // גיבוי למכשירים ישנים מאוד
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                md.update(salt.getBytes("UTF-8"));
                return Base64.encodeToString(md.digest(pin.getBytes("UTF-8")), Base64.NO_WRAP);
            } catch (Throwable t2) {
                return null;
            }
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) return false;
        int r = 0;
        for (int i = 0; i < a.length(); i++) r |= a.charAt(i) ^ b.charAt(i);
        return r == 0;
    }
}
