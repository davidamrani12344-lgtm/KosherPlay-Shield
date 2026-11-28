package pro.kosherplay.shield;

import android.app.Activity;
import android.app.AppOpsManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;

public class KosherBridge {
    public static final String PREFS_NAME = "kosher_play_prefs";
    public static final String KEY_PROTECTION_ENABLED = "protection_enabled";
    public static final String KEY_LAUNCHER_ICON = "launcher_icon";
    public static final String KEY_ALLOWED_PACKAGES = "allowed_packages";
    public static final String KEY_OWNER_CONFIGURED = "owner_configured";
    public static final String KEY_SHOW_CLOSE_PAGE_POPUP = "show_close_page_popup";

    private final Activity activity;
    private final WebView webView;

    public KosherBridge(Activity activity, WebView webView) {
        this.activity = activity;
        this.webView = webView;
    }

    /** SECURITY FIX: האם הבעלים הזין קוד (שחרור זמני פעיל). */
    @JavascriptInterface
    public boolean isOwnerUnlocked() {
        try {
            return BlockActivity.isBypassActive(activity);
        } catch (Throwable t) {
            return false;
        }
    }

    /** מחזיר true אם מותר לשנות; אחרת מציג הודעה ופותח את מסך הקוד. */
    private boolean ensureOwnerUnlocked() {
        if (isOwnerUnlocked()) return true;
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(activity, "נדרש קוד בעלים לשינוי הגדרה זו", Toast.LENGTH_SHORT).show();
                try {
                    activity.startActivity(new Intent(activity, OwnerActivity.class));
                } catch (Throwable ignored) {}
            }
        });
        return false;
    }

    @JavascriptInterface
    public boolean isProtectionEnabled() {
        try {
            SharedPreferences prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            return prefs.getBoolean(KEY_PROTECTION_ENABLED, true);
        } catch (Throwable t) {
            return true;
        }
    }

    @JavascriptInterface
    public void setProtectionEnabled(final boolean enabled) {
        if (!ensureOwnerUnlocked()) return;
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    SharedPreferences prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                    prefs.edit().putBoolean(KEY_PROTECTION_ENABLED, enabled).apply();
                    KosherProtectionService.onProtectionToggled(activity, enabled);
                    Toast.makeText(activity, enabled ? "מצב הגנה הופעל" : "מצב הגנה בוטל לחלוטין", Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        });
    }

    @JavascriptInterface
    public boolean isShowClosePagePopupEnabled() {
        try {
            SharedPreferences prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            return prefs.getBoolean(KEY_SHOW_CLOSE_PAGE_POPUP, true);
        } catch (Throwable t) {
            return true;
        }
    }

    @JavascriptInterface
    public void setShowClosePagePopupEnabled(final boolean enabled) {
        if (!ensureOwnerUnlocked()) return;
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    SharedPreferences prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                    prefs.edit().putBoolean(KEY_SHOW_CLOSE_PAGE_POPUP, enabled).apply();
                    Toast.makeText(activity, enabled ? "חלונית 'דף זה נסגר' הופעלה" : "חסימה שקטה מופעלת (חלונית מבוטלת)", Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        });
    }

    @JavascriptInterface
    public void previewPageClosedPopup() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Intent intent = new Intent(activity, PageClosedActivity.class);
                    intent.putExtra("reason", "דפדפן סמסונג נחסם, יש להגדיר את כרום כדפדפן ברירת מחדל");
                    intent.putExtra("support_code", "4137");
                    intent.putExtra("hash", getDeviceId());
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    activity.startActivity(intent);
                } catch (Throwable t) {
                    Toast.makeText(activity, "שגיאה בהפעלת תצוגה מקדימה: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    @JavascriptInterface
    public String getLauncherIcon() {
        try {
            SharedPreferences prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            return prefs.getString(KEY_LAUNCHER_ICON, "shield");
        } catch (Throwable t) {
            return "shield";
        }
    }

    @JavascriptInterface
    public void setLauncherIcon(final String iconKey) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    // סעיף 4: MainActivity לא מכובה יותר – מחליפים רק אליאסים (ראה LauncherIcons)
                    LauncherIcons.apply(activity, iconKey);
                    boolean isTit = "titanium".equalsIgnoreCase(iconKey);
                    boolean isCla = "classic".equalsIgnoreCase(iconKey);

                    String label = "מגן כחול";
                    if (isCla) label = "חותמת קלאסית";
                    else if (isTit) label = "טיטניום 3D";
                    Toast.makeText(activity, "סמל יישום הוגדר: " + label, Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        });
    }

    @JavascriptInterface
    public String getInstalledAppsJson() {
        try {
            PackageManager pm = activity.getPackageManager();
            Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
            mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> pkgAppsList = pm.queryIntentActivities(mainIntent, 0);

            SharedPreferences prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            Set<String> allowedSet = prefs.getStringSet(KEY_ALLOWED_PACKAGES, null);

            JSONArray array = new JSONArray();
            Set<String> seen = new HashSet<>();

            List<JSONObject> items = new ArrayList<>();

            for (ResolveInfo ri : pkgAppsList) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg == null || seen.contains(pkg)) continue;
                seen.add(pkg);

                String label = ri.loadLabel(pm).toString();
                Drawable icon = ri.loadIcon(pm);
                String iconB64 = "";
                try {
                    Bitmap bmp = drawableToBitmap(icon);
                    if (bmp != null) {
                        Bitmap scaled = Bitmap.createScaledBitmap(bmp, 96, 96, true);
                        ByteArrayOutputStream baos = new ByteArrayOutputStream();
                        scaled.compress(Bitmap.CompressFormat.PNG, 85, baos);
                        iconB64 = "data:image/png;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
                    }
                } catch (Throwable ignored) {}

                boolean isIron = KosherAccessibilityService.isIronExclusion(pkg);
                boolean isBrowser = KosherAccessibilityService.isBrowserPackage(pkg);
                boolean allowed;
                if (isIron) {
                    allowed = true;
                } else if (isBrowser) {
                    allowed = (allowedSet != null && allowedSet.contains(pkg));
                } else if (allowedSet == null) {
                    allowed = KosherAccessibilityService.isDefaultAllowed(pkg); // Default deny + basic tools
                } else {
                    allowed = allowedSet.contains(pkg);
                }

                JSONObject item = new JSONObject();
                item.put("pkg", pkg);
                item.put("name", label);
                item.put("icon", iconB64);
                item.put("allowed", allowed);
                item.put("isIron", isIron);
                items.add(item);
            }

            // Sort: non-iron first by name, then iron
            Collections.sort(items, new Comparator<JSONObject>() {
                @Override
                public int compare(JSONObject a, JSONObject b) {
                    boolean ironA = a.optBoolean("isIron");
                    boolean ironB = b.optBoolean("isIron");
                    if (ironA != ironB) return ironA ? 1 : -1;
                    return a.optString("name").compareToIgnoreCase(b.optString("name"));
                }
            });

            for (JSONObject obj : items) {
                array.put(obj);
            }
            return array.toString();
        } catch (Throwable t) {
            t.printStackTrace();
            return "[]";
        }
    }

    @JavascriptInterface
    public void setAppAllowed(final String pkg, final boolean allowed) {
        if (!ensureOwnerUnlocked()) return;
        try {
            SharedPreferences prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            Set<String> current = prefs.getStringSet(KEY_ALLOWED_PACKAGES, null);
            Set<String> updated = new HashSet<>();
            if (current != null) {
                updated.addAll(current);
            } else {
                // שמירה ראשונה: לא לאבד את כלי הבסיס שפתוחים כברירת מחדל
                Collections.addAll(updated, KosherAccessibilityService.DEFAULT_ALLOWED_PACKAGES);
            }

            if (allowed) {
                updated.add(pkg);
            } else {
                updated.remove(pkg);
            }

            prefs.edit()
                .putBoolean(KEY_OWNER_CONFIGURED, true)
                .putStringSet(KEY_ALLOWED_PACKAGES, updated)
                .apply();
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    @JavascriptInterface
    public void openOwnerMode() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Toast.makeText(activity, "פותח חלון הגדרות בעלים...", Toast.LENGTH_SHORT).show();
                    Intent intent = new Intent(activity, OwnerActivity.class);
                    activity.startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(activity, "שגיאה: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    public static Bitmap drawableToBitmap(Drawable drawable) {
        if (drawable == null) return null;
        if (drawable instanceof BitmapDrawable) {
            Bitmap bm = ((BitmapDrawable) drawable).getBitmap();
            if (bm != null) return bm;
        }
        int width = drawable.getIntrinsicWidth();
        int height = drawable.getIntrinsicHeight();
        if (width <= 0) width = 96;
        if (height <= 0) height = 96;
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        drawable.draw(canvas);
        return bitmap;
    }

    // 1. Device Admin
    private boolean isDeviceAdminActive() {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) activity.getSystemService(Context.DEVICE_POLICY_SERVICE);
            ComponentName adminComponent = new ComponentName(activity, KosherDeviceAdminReceiver.class);
            return dpm != null && dpm.isAdminActive(adminComponent);
        } catch (Throwable t) {
            return false;
        }
    }

    // 2. Overlay (SYSTEM_ALERT_WINDOW)
    private boolean canDrawOverlays() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return Settings.canDrawOverlays(activity);
        }
        return true;
    }

    // 3. Battery Optimizations
    private boolean isIgnoringBatteryOptimizations() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PowerManager pm = (PowerManager) activity.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(activity.getPackageName());
        }
        return true;
    }

    // 4. Usage Stats
    private boolean hasUsageStatsPermission() {
        try {
            AppOpsManager appOps = (AppOpsManager) activity.getSystemService(Context.APP_OPS_SERVICE);
            int mode = appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                activity.getPackageName()
            );
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) {
            return false;
        }
    }

    // 5. Accessibility Service
    private boolean isAccessibilityServiceEnabled() {
        try {
            int accessibilityEnabled = Settings.Secure.getInt(
                activity.getContentResolver(),
                Settings.Secure.ACCESSIBILITY_ENABLED, 0
            );
            if (accessibilityEnabled == 1) {
                String settingValue = Settings.Secure.getString(
                    activity.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                );
                if (settingValue != null) {
                    TextUtils.SimpleStringSplitter splitter = new TextUtils.SimpleStringSplitter(':');
                    splitter.setString(settingValue);
                    String expectedService = activity.getPackageName() + "/" + KosherAccessibilityService.class.getName();
                    while (splitter.hasNext()) {
                        String accessService = splitter.next();
                        if (accessService.equalsIgnoreCase(expectedService) || accessService.contains("KosherAccessibilityService")) {
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable t) {
            t.printStackTrace();
        }
        return false;
    }

    @JavascriptInterface
    public String getDeviceId() {
        try {
            String id = Settings.Secure.getString(activity.getContentResolver(), Settings.Secure.ANDROID_ID);
            if (id != null && !id.isEmpty()) {
                return id;
            }
        } catch (Throwable ignored) {}
        return "unknown";
    }

    @JavascriptInterface
    public String checkAllPermissions() {
        JSONObject obj = new JSONObject();
        try {
            boolean admin = isDeviceAdminActive();
            boolean overlay = canDrawOverlays();
            boolean battery = isIgnoringBatteryOptimizations();
            boolean usage = hasUsageStatsPermission();
            boolean access = isAccessibilityServiceEnabled();

            obj.put("deviceAdmin", admin);
            obj.put("overlay", overlay);
            obj.put("batteryOptimization", battery);
            obj.put("usageStats", usage);
            obj.put("accessibility", access);
            obj.put("deviceId", getDeviceId());
            obj.put("allGranted", admin && overlay && battery && usage && access);
        } catch (Exception e) {
            e.printStackTrace();
        }
        return obj.toString();
    }

    @JavascriptInterface
    public void requestDeviceAdmin() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    ComponentName comp = new ComponentName(activity, KosherDeviceAdminReceiver.class);
                    Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
                    intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, comp);
                    intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "הפעלת מנהל מכשיר עבור מגן כשר כדי להגן על המכשיר מחסימות והסרה.");
                    activity.startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(activity, "שגיאה בפתיחת מנהל מכשיר: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    @JavascriptInterface
    public void requestOverlay() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + activity.getPackageName()));
                        activity.startActivity(intent);
                    }
                } catch (Exception e) {
                    try {
                        Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
                        activity.startActivity(intent);
                    } catch (Exception ex) {
                        Toast.makeText(activity, "שגיאה בפתיחת הרשאת תצוגה מעל אפליקציות", Toast.LENGTH_LONG).show();
                    }
                }
            }
        });
    }

    @JavascriptInterface
    public void requestBatteryOptimization() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + activity.getPackageName()));
                        activity.startActivity(intent);
                    }
                } catch (Exception e) {
                    try {
                        Intent intent = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                        activity.startActivity(intent);
                    } catch (Exception ex) {
                        Toast.makeText(activity, "שגיאה בפתיחת הגדרות סוללה", Toast.LENGTH_LONG).show();
                    }
                }
            }
        });
    }

    @JavascriptInterface
    public void requestUsageStats() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Intent intent = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
                    activity.startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(activity, "שגיאה בפתיחת גישה לנתוני שימוש", Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    @JavascriptInterface
    public void requestAccessibility() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                    activity.startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(activity, "שגיאה בפתיחת הגדרות נגישות", Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    // ===================== בדיקת עדכון אמיתית =====================
    public static final String UPDATE_URL = "https://da-ai-pro.surge.sh/kosherplay_version.json";

    private static String firstString(JSONObject o, String... keys) {
        for (String k : keys) {
            String v = o.optString(k, "");
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    private long installedVersionCode() {
        try {
            android.content.pm.PackageInfo pi = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= 28) return pi.getLongVersionCode();
            return pi.versionCode;
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * בודק בשרת אם יש גרסה חדשה. התוצאה חוזרת לדף ב-window.onUpdateCheck({...}).
     * שדות שהקוד מכיר ב-JSON: versionCode / version_code, versionName / version,
     * apkUrl / apk_url / downloadUrl / url, notes / changelog.
     */
    @JavascriptInterface
    public void checkForUpdate() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                JSONObject result = new JSONObject();
                java.net.HttpURLConnection conn = null;
                try {
                    long installed = installedVersionCode();
                    result.put("installedCode", installed);
                    conn = (java.net.HttpURLConnection) new java.net.URL(UPDATE_URL + "?t=" + System.currentTimeMillis()).openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    conn.setUseCaches(false);
                    int http = conn.getResponseCode();
                    if (http != 200) throw new Exception("HTTP " + http);
                    java.io.BufferedReader r = new java.io.BufferedReader(
                            new java.io.InputStreamReader(conn.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = r.readLine()) != null && sb.length() < 64000) sb.append(line);
                    r.close();

                    JSONObject v = new JSONObject(sb.toString());
                    long latest = v.optLong("versionCode", v.optLong("version_code", 0));
                    String apkUrl = firstString(v, "apkUrl", "apk_url", "downloadUrl", "url");
                    if (!apkUrl.startsWith("https://")) apkUrl = ""; // רק קישור מאובטח
                    result.put("status", "ok");
                    result.put("latestCode", latest);
                    result.put("latestName", firstString(v, "versionName", "version"));
                    result.put("notes", firstString(v, "notes", "changelog"));
                    result.put("apkUrl", apkUrl);
                    result.put("updateAvailable", latest > installed && !apkUrl.isEmpty());
                } catch (Throwable t) {
                    try {
                        result.put("status", "error");
                        result.put("error", String.valueOf(t.getMessage()));
                    } catch (Throwable ignored) {}
                } finally {
                    if (conn != null) conn.disconnect();
                }
                final String js = "if (typeof window.onUpdateCheck === 'function') window.onUpdateCheck(" + result.toString() + ");";
                webView.post(new Runnable() {
                    @Override
                    public void run() {
                        webView.evaluateJavascript(js, null);
                    }
                });
            }
        }).start();
    }

    /** פתיחת הורדת העדכון. דורש קוד בעלים – בלי שחרור זמני הדפדפן ומתקין החבילות חסומים. */
    @JavascriptInterface
    public void openUpdateDownload(final String apkUrl) {
        if (apkUrl == null || !apkUrl.startsWith("https://")) return;
        if (!ensureOwnerUnlocked()) return;
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    activity.startActivity(i);
                } catch (Throwable t) {
                    Toast.makeText(activity, "לא ניתן לפתוח את קישור העדכון", Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    @JavascriptInterface
    public void syncKosherPlay() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(activity, "כשר פליי: בודק עדכונים...", Toast.LENGTH_SHORT).show();
                try {
                    Intent svc = new Intent(activity, KosherProtectionService.class);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        activity.startForegroundService(svc);
                    } else {
                        activity.startService(svc);
                    }
                } catch (Throwable t) {
                    t.printStackTrace();
                }
                // FIX: כאן הוצגה הודעה קבועה "מעודכן" בלי לבדוק כלום. עכשיו בדיקה אמיתית מול השרת.
                checkForUpdate();
            }
        });
    }

    @JavascriptInterface
    public void contactSupport() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/972508476477?text=" + Uri.encode("שלום, אני צריך עזרה עם הגדרות כשר פליי / מגן כשר.")));
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    activity.startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(activity, "פנייה לתמיכה: 050-8476477", Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    @JavascriptInterface
    public String getSelectedSeal() {
        return getLauncherIcon();
    }

    @JavascriptInterface
    public void setSelectedSeal(String sealKey) {
        setLauncherIcon(sealKey);
    }

    @JavascriptInterface
    public String getCustomSealBase64() {
        return "";
    }
}
