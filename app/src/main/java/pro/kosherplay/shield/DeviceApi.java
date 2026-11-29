package pro.kosherplay.shield;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * תקשורת עם הבוט של החברה ב-Vercel (התראות עקיפה + בקשות פתיחה + הפעלת רישיון + שחזור FRP).
 *
 * פורמט (לפי מפרט החברה):
 *   POST {API_BASE}/api/device/alert            – התראה על ניסיון עקיפה
 *   POST {API_BASE}/api/device/request-unlock   – בקשת פתיחת אפליקציה
 *   POST {API_BASE}/api/device/activate         – הפעלת רישיון באמצעות קוד תשלום
 *   POST {API_BASE}/api/device/reactivate       – שחזור רישיון לאחר איפוס יצרן לפי מספר טלפון
 *   Body:    {"deviceId","timestamp","eventType","packageName","details"}
 *   Headers: X-Device-Id, X-Signature = HMAC-SHA256(body, DEVICE_API_KEY) בקידוד hex (אותיות קטנות)
 *
 * ⚠️ DEVICE_API_KEY מוזרק רק בזמן הבנייה. הוא משמש רק לחתימת בקשות ולא פותח שום דבר.
 *    לעולם לא SUPPORT_KEY ולא RECOVERY_SECRET.
 * אם המפתח או הכתובת לא הוזרקו – לא נשלח כלום (ולא קורס).
 */
public final class DeviceApi {
    private DeviceApi() {}

    private static final String DEVICE_API_KEY = "REPLACE_WITH_DEVICE_KEY_AT_BUILD_TIME";
    private static final String API_BASE = "https://REPLACE_WITH_API_BASE_URL";

    private static final String KEY_LAST_ALERT = "last_alert_";
    private static final long ALERT_THROTTLE_MS = 10 * 60 * 1000L; // אותה התראה לכל היותר פעם ב-10 דקות

    public interface Callback { void done(boolean ok, String status); }

    public static boolean isConfigured() {
        return !DEVICE_API_KEY.startsWith("REPLACE_") && !API_BASE.contains("REPLACE_");
    }

    /** התראה לבעלים על ניסיון עקיפה – רק אם התכונה מופעלת. */
    public static void alert(Context ctx, String eventType, String pkg, String details) {
        if (ctx == null || !FeatureFlags.isOn(ctx, FeatureFlags.TAMPER_ALERTS)) return;
        SharedPreferences p = ctx.getSharedPreferences(OwnerPin.PREFS_NAME, Context.MODE_PRIVATE);
        String k = KEY_LAST_ALERT + eventType + ":" + pkg;
        long now = System.currentTimeMillis();
        if (now - p.getLong(k, 0) < ALERT_THROTTLE_MS) return;
        p.edit().putLong(k, now).apply();
        post(ctx.getApplicationContext(), "/api/device/alert", eventType, pkg, details, null);
    }

    /** בקשת פתיחת אפליקציה – הבוט שולח לבעלים כפתורי אישור, והבעלים מקבל קוד. */
    public static void requestUnlock(Context ctx, String pkg, String appName, Callback cb) {
        post(ctx.getApplicationContext(), "/api/device/request-unlock", "unlock_request", pkg, appName, cb);
    }

    /** אימות והפעלת רישיון לפי קוד תשלום */
    public static void activateLicense(Context ctx, String paymentCode, Callback cb) {
        post(ctx.getApplicationContext(), "/api/device/activate", "license_activation", paymentCode, "", cb);
    }

    /** שחזור רישיון לאחר איפוס יצרן / FRP */
    public static void reactivateAfterReset(Context ctx, String phone, Callback cb) {
        post(ctx.getApplicationContext(), "/api/device/reactivate", "reset_reactivation", phone, "", cb);
    }

    private static void post(final Context ctx, final String path, final String eventType,
                             final String pkg, final String details, final Callback cb) {
        if (!isConfigured()) {
            deliver(cb, false, "not_configured");
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection conn = null;
                try {
                    String deviceId = OwnerPin.getDeviceId(ctx);
                    JSONObject body = new JSONObject();
                    body.put("deviceId", deviceId);
                    body.put("timestamp", System.currentTimeMillis() / 1000);
                    body.put("eventType", eventType);
                    body.put("packageName", pkg == null ? "" : pkg);
                    body.put("details", details == null ? "" : details);
                    byte[] bytes = body.toString().getBytes("UTF-8");

                    conn = (HttpURLConnection) new URL(API_BASE + path).openConnection();
                    conn.setRequestMethod("POST");
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    conn.setRequestProperty("X-Device-Id", deviceId);
                    conn.setRequestProperty("X-Signature", hmacHex(bytes));
                    OutputStream os = conn.getOutputStream();
                    os.write(bytes);
                    os.close();

                    int code = conn.getResponseCode();
                    String status = "http_" + code;
                    if (code == 200) {
                        java.io.InputStream in = conn.getInputStream();
                        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[2048];
                        int n;
                        while ((n = in.read(buf)) > 0 && bo.size() < 16000) bo.write(buf, 0, n);
                        in.close();
                        JSONObject r = new JSONObject(bo.toString("UTF-8"));
                        status = r.optString("status", "ok");
                        deliver(cb, r.optBoolean("success", false), status);
                    } else {
                        deliver(cb, false, status);
                    }
                } catch (Throwable t) {
                    deliver(cb, false, "network_error");
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        }).start();
    }

    public interface JsonCallback { void done(boolean ok, JSONObject result, String error); }

    /**
     * בקשה חתומה כללית (למשל לעוזר החכם). גוף הבקשה = extra + deviceId + timestamp.
     * התשובה (גם בשגיאה) חוזרת כ-JSON ב-Thread הראשי.
     */
    public static void postSigned(final Context ctx, final String path, final JSONObject extra, final JsonCallback cb) {
        if (!isConfigured()) {
            deliverJson(cb, false, null, "not_configured");
            return;
        }
        final Context app = ctx.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection conn = null;
                try {
                    String deviceId = OwnerPin.getDeviceId(app);
                    JSONObject body = extra != null ? new JSONObject(extra.toString()) : new JSONObject();
                    body.put("deviceId", deviceId);
                    body.put("timestamp", System.currentTimeMillis() / 1000);
                    byte[] bytes = body.toString().getBytes("UTF-8");

                    conn = (HttpURLConnection) new URL(API_BASE + path).openConnection();
                    conn.setRequestMethod("POST");
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(45000); // תשובת AI יכולה לקחת זמן
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    conn.setRequestProperty("X-Device-Id", deviceId);
                    conn.setRequestProperty("X-Signature", hmacHex(bytes));
                    OutputStream os = conn.getOutputStream();
                    os.write(bytes);
                    os.close();

                    int code = conn.getResponseCode();
                    java.io.InputStream in = code < 400 ? conn.getInputStream() : conn.getErrorStream();
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    if (in != null) {
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = in.read(buf)) > 0 && bo.size() < 200000) bo.write(buf, 0, n);
                        in.close();
                    }
                    JSONObject r;
                    try { r = new JSONObject(bo.toString("UTF-8")); } catch (Throwable t) { r = new JSONObject(); }
                    if (code == 200 && r.optBoolean("success", false)) {
                        deliverJson(cb, true, r, null);
                    } else {
                        deliverJson(cb, false, r, r.optString("error", "http_" + code));
                    }
                } catch (Throwable t) {
                    deliverJson(cb, false, null, "network_error");
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        }).start();
    }

    private static void deliverJson(final JsonCallback cb, final boolean ok, final JSONObject r, final String err) {
        if (cb == null) return;
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() { cb.done(ok, r, err); }
        });
    }

    static String hmacHex(byte[] data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(DEVICE_API_KEY.getBytes("UTF-8"), "HmacSHA256"));
        byte[] h = mac.doFinal(data);
        StringBuilder sb = new StringBuilder();
        for (byte b : h) sb.append(String.format(java.util.Locale.US, "%02x", b));
        return sb.toString();
    }

    private static void deliver(final Callback cb, final boolean ok, final String status) {
        if (cb == null) return;
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() { cb.done(ok, status); }
        });
    }
}
