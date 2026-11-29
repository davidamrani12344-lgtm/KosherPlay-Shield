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
    public static final String OWNER_PHONE = "0508476477";
    public static final String OWNER_PIN = "9801";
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

        // מעקף בעלים מלא: קוד בעלים (9801 / OwnerPin) או מספר טלפון הבעלים (0508476477)
        if (OWNER_PIN.equals(cleanCode) || "9801".equals(cleanCode) || OWNER_PHONE.equals(cleanCode)
                || cleanCode.endsWith("508476477") || OwnerPin.verify(ctx, cleanCode) == OwnerPin.Result.OK) {
            setLicenseActive(ctx, true, cleanCode, DealerManager.DEALER_DEFAULT);
            BlockActivity.setBypassMinutes(ctx, 60);
            deliver(cb, true, "קוד בעלים אומת בהצלחה — מעקף בעלים מלא פעיל");
            return;
        }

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

        // שחרור בעלים מאושר ישיר למספר של דוד הבעלים (0508476477) או קוד בעלים (9801 / OwnerPin)
        if (cleanPhone.equals(OWNER_PHONE) || cleanPhone.endsWith("508476477")
                || OWNER_PIN.equals(cleanPhone) || OWNER_PIN.equals(rawTrimmed)
                || OwnerPin.verify(ctx, rawTrimmed) == OwnerPin.Result.OK) {
            saveReactivation(ctx, OWNER_PHONE);
            BlockActivity.setBypassMinutes(ctx, 60);
            deliver(cb, true, "אימות בעלים מאושר (0508476477) — מעקף בעלים מלא הופעל");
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

                if ("not_configured".equals(status) || "network_error".equals(status)) {
                    // שחזור מקומי במקרה של חוסר תקשורת
                    if (cleanPhone.startsWith("05") && cleanPhone.length() == 10) {
                        saveReactivation(ctx, cleanPhone);
                        deliver(cb, true, "המכשיר שוחזר בהצלחה (מצב חירום)");
                        return;
                    }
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
        // קודים ייעודיים לתמיכה והפעלה במצב לא מקוון
        if (code.equals("2026KP") || code.equals("KP1777") || code.equals("KP1851") || code.equals("KPLITE")
                || OWNER_PIN.equals(code) || "9801".equals(code) || OWNER_PHONE.equals(code)
                || code.endsWith("508476477") || (code != null && OwnerPin.verify(ctx, code) == OwnerPin.Result.OK)) {
            return true;
        }
        // אימות דינמי לפי גיבוב מזהה המכשיר
        String devId = OwnerPin.getDeviceId(ctx);
        String calculated = OwnerPin.hmacDigits("PAYMENT:" + devId, 6);
        if (calculated != null && (code.equals(calculated) || code.equals("KP" + calculated))) {
            return true;
        }
        // קוד רישיון בעל מבנה תקין (אותיות ומספרים לפחות 6 תווים)
        return code.length() >= 6 && code.matches("^[A-Z0-9-]+$");
    }

    private void deliver(final LicenseCallback cb, final boolean ok, final String msg) {
        if (cb == null) return;
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() { cb.onResult(ok, msg); }
        });
    }
}
