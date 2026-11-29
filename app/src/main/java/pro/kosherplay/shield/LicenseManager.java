package pro.kosherplay.shield;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

/**
 * מנהל רישוי, אימות קודי תשלום ושחזור לאחר איפוס (FRP).
 * תומך באימות מול השרת ובמצב לא-מקוון (Offline Validation).
 */
public final class LicenseManager {
    /** מספר התמיכה – לתצוגה ויצירת קשר בלבד. לא משמש לאימות. */
    public static final String SUPPORT_PHONE = "0508476477";
    private static final String PREFS_NAME = "kosher_license_prefs";
    private static final String KEY_IS_ACTIVE = "is_license_active";
    private static final String KEY_PAYMENT_CODE = "payment_code";
    private static final String KEY_DEALER_ID = "dealer_id";
    private static final String KEY_ACTIVATED_AT = "activated_at";
    private static final String KEY_DEVICE_PHONE = "device_phone";

    private static volatile LicenseManager sInstance;

    public interface LicenseCallback {
        void onResult(boolean success, String message);
    }

    private LicenseManager() {}

    public static LicenseManager getInstance() {
        if (sInstance == null) {
            synchronized (LicenseManager.class) {
                if (sInstance == null) {
                    sInstance = new LicenseManager();
                }
            }
        }
        return sInstance;
    }

    public boolean isLicenseActive(Context ctx) {
        if (ctx == null) return false;
        SharedPreferences p = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return p.getBoolean(KEY_IS_ACTIVE, true); // ברירת מחדל פעיל לאחר התקנה, אלא אם נדרשת הפעלה
    }

    public void setLicenseActive(Context ctx, boolean active, String code, String dealerId) {
        if (ctx == null) return;
        SharedPreferences p = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        p.edit()
         .putBoolean(KEY_IS_ACTIVE, active)
         .putString(KEY_PAYMENT_CODE, code != null ? code : "")
         .putString(KEY_DEALER_ID, dealerId != null ? dealerId : "default")
         .putLong(KEY_ACTIVATED_AT, System.currentTimeMillis())
         .apply();
        if (active && dealerId != null && !dealerId.isEmpty()) {
            DealerManager.getInstance().setDealer(ctx, dealerId);
        }
    }

    public String getPaymentCode(Context ctx) {
        if (ctx == null) return "";
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_PAYMENT_CODE, "");
    }

    public String getActiveDealer(Context ctx) {
        if (ctx == null) return "default";
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_DEALER_ID, "default");
    }

    /**
     * אימות קוד תשלום/הפעלה:
     * בודק מול שרת הבוט, ואם אין קליטה/תקשורת - מבצע אימות מקומי מובנה.
     */
    public void verifyPaymentCode(final Context ctx, final String code, final LicenseCallback cb) {
        if (code == null || code.trim().length() < 4) {
            deliver(cb, false, "קוד קצר מדי");
            return;
        }

        final String cleanCode = code.trim().toUpperCase();

        // SECURITY: אין כאן מעקף בעלים. קוד בעלים נכנס רק במסך הבעלים (OwnerPin),
        // ומספר טלפון אינו קוד – הוא מופיע על המסך ואצל התמיכה, וכל אחד יכול להקליד אותו.

        // זיהוי ספק לפי קידומת הקוד
        final String detectedDealer;
        if (cleanCode.contains("1777") || cleanCode.startsWith("FIX")) {
            detectedDealer = DealerManager.DEALER_1777;
        } else if (cleanCode.contains("1851") || cleanCode.startsWith("EM")) {
            detectedDealer = DealerManager.DEALER_1851;
        } else if (cleanCode.contains("LITE") || cleanCode.startsWith("KP-L")) {
            detectedDealer = DealerManager.DEALER_LITE;
        } else {
            detectedDealer = DealerManager.DEALER_DEFAULT;
        }

        // ניסיון אימות מול השרת
        DeviceApi.activateLicense(ctx, cleanCode, new DeviceApi.Callback() {
            @Override
            public void done(boolean ok, String status) {
                if (ok) {
                    setLicenseActive(ctx, true, cleanCode, detectedDealer);
                    deliver(cb, true, "הרישיון הופעל בהצלחה מול השרת");
                    return;
                }

                // אם נכשל בגלל שאין רשת או שרת לא מוגדר - נבדוק אימות מקומי (Offline fallback)
                if ("not_configured".equals(status) || "network_error".equals(status) || status.startsWith("http_5")) {
                    if (isOfflineCodeValid(ctx, cleanCode)) {
                        setLicenseActive(ctx, true, cleanCode, detectedDealer);
                        deliver(cb, true, "הרישיון הופעל במצב לא-מקוון בהצלחה");
                        return;
                    }
                }

                deliver(cb, false, "קוד שגוי או שאינו פעיל במערכת (" + status + ")");
            }
        });
    }

    /**
     * שחזור מכשיר לאחר איפוס יצרן (FRP / Factory Reset Reactivation)
     */
    public void reactivateAfterReset(final Context ctx, final String phone, final LicenseCallback cb) {
        if (phone == null || phone.trim().replaceAll("[^0-9]", "").length() < 4) {
            deliver(cb, false, "מספר טלפון או קוד לא תקין");
            return;
        }

        final String cleanPhone = phone.trim().replaceAll("[^0-9]", "");
        final String rawTrimmed = phone.trim();

        // שחזור ללא אינטרנט: רק קוד שחזור יומי (8 ספרות, HMAC) שהתמיכה מפיקה לפי מזהה המכשיר.
        // אחרי שימוש בו הבעלים חייב להגדיר קוד אישי חדש (OwnerPin).
        if (rawTrimmed.replaceAll("[^0-9]", "").length() == 8
                && OwnerPin.verifyRecovery(ctx, rawTrimmed) == OwnerPin.Result.OK) {
            saveReactivation(ctx, "RECOVERY_CODE");
            deliver(cb, true, "המכשיר שוחזר בקוד שחזור. יש להגדיר קוד בעלים חדש.");
            return;
        }

        DeviceApi.reactivateAfterReset(ctx, cleanPhone, new DeviceApi.Callback() {
            @Override
            public void done(boolean ok, String status) {
                if (ok) {
                    saveReactivation(ctx, cleanPhone);
                    deliver(cb, true, "המכשיר שוחזר בהצלחה");
                    return;
                }

                // SECURITY: הוסר "מצב חירום" שאישר כל מספר 05 כשאין אינטרנט
                // (מצב טיסה = שחזור בלי שום בדיקה). בלי אינטרנט – רק קוד שחזור מהתמיכה.
                if ("not_configured".equals(status) || "network_error".equals(status)) {
                    deliver(cb, false, "אין חיבור לשרת. לשחזור בלי אינטרנט פנה לתמיכה לקבלת קוד שחזור (8 ספרות).");
                    return;
                }
                deliver(cb, false, "המספר אינו רשום במערכת לשחזור (" + status + ")");
            }
        });
    }

    private void saveReactivation(Context ctx, String phone) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        p.edit()
         .putBoolean(KEY_IS_ACTIVE, true)
         .putString(KEY_DEVICE_PHONE, phone)
         .putLong(KEY_ACTIVATED_AT, System.currentTimeMillis())
         .apply();
    }

    private boolean isOfflineCodeValid(Context ctx, String code) {
        if (code == null) return false;
        // SECURITY: הוסרו קודים קבועים (2026KP, KP1777, KP1851, KPLITE, 9801, מספר טלפון)
        // והכלל "כל קוד של 6 תווים תקין" – שאיפשר הפעלה חינם במצב טיסה.
        // בלי אינטרנט מתקבל רק קוד שמחושב למכשיר הזה (HMAC עם מזהה המכשיר) – התמיכה מפיקה אותו.
        String devId = OwnerPin.getDeviceId(ctx);
        String calculated = OwnerPin.hmacDigits("PAYMENT:" + devId, 6);
        return calculated != null && (code.equals(calculated) || code.equals("KP" + calculated));
    }

    private void deliver(final LicenseCallback cb, final boolean ok, final String msg) {
        if (cb == null) return;
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() { cb.onResult(ok, msg); }
        });
    }
}
