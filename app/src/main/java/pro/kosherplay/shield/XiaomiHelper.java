package pro.kosherplay.shield;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * מודול תוסף שיאומי (Xiaomi Helper) והדרכות למכשירי MIUI/HyperOS/ROM סיני:
 * 1. שידורי מערכת להפעלת וביטול מגבלות מול com.kosherplay.xiaomiplugin.demo.
 * 2. שכבת הדרכה צפה ומעבר מהיר להגדרות Autostart, Battery Optimization וחלונות קופצים.
 */
public final class XiaomiHelper {
    private static final String TAG = "XiaomiHelper";
    public static final String PLUGIN_PACKAGE = "com.kosherplay.xiaomiplugin.demo";
    public static final String PLUGIN_RECEIVER = "com.kosherplay.xiaomiplugin.demo.KpReceiver";
    public static final String ACTION_RESTRICTIONS = "restrictions.active";

    private XiaomiHelper() {}

    /** בדיקה האם המכשיר הוא שיאומי / רדמי / פוקו */
    public static boolean isXiaomiDevice() {
        String man = Build.MANUFACTURER != null ? Build.MANUFACTURER.toLowerCase() : "";
        String brand = Build.BRAND != null ? Build.BRAND.toLowerCase() : "";
        return man.contains("xiaomi") || man.contains("redmi") || brand.contains("poco") ||
               man.contains("blackshark") || hasSystemProperty("ro.miui.ui.version.name");
    }

    /** בדיקה האם תוסף שיאומי מותקן */
    public static boolean isPluginInstalled(Context context) {
        if (context == null) return false;
        try {
            context.getPackageManager().getPackageInfo(PLUGIN_PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** הפעלת הגבלות שיאומי דרך התוסף */
    public static boolean enableRestrictions(Context context) {
        return sendRestrictionsBroadcast(context, "active");
    }

    /** ביטול הגבלות שיאומי דרך התוסף */
    public static boolean disableRestrictions(Context context) {
        return sendRestrictionsBroadcast(context, "NO");
    }

    private static boolean sendRestrictionsBroadcast(Context context, String state) {
        if (context == null) return false;
        try {
            if (!isPluginInstalled(context)) {
                Log.w(TAG, "Xiaomi plugin not installed: " + PLUGIN_PACKAGE);
                return false;
            }
            Intent intent = new Intent(ACTION_RESTRICTIONS);
            intent.addFlags(32 /* Intent.FLAG_INCLUDE_STOPPED_PACKAGES */);
            intent.setComponent(new ComponentName(PLUGIN_PACKAGE, PLUGIN_RECEIVER));
            intent.putExtra(ACTION_RESTRICTIONS, state);
            context.sendBroadcast(intent);
            Log.i(TAG, "Broadcast sent to " + PLUGIN_PACKAGE + " with state=" + state);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to send broadcast to Xiaomi plugin", t);
            return false;
        }
    }

    /** פתיחת הגדרת Autostart */
    public static void openAutostartSettings(Context context) {
        if (context == null) return;
        try {
            Intent intent = new Intent();
            intent.setComponent(new ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return;
        } catch (Throwable ignored) {}
        openAppSettings(context);
    }

    /** פתיחת הגדרת חיסכון בסוללה */
    public static void openBatterySettings(Context context) {
        if (context == null) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                intent.setData(Uri.parse("package:" + context.getPackageName()));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
                return;
            }
        } catch (Throwable ignored) {}
        openAppSettings(context);
    }

    /** פתיחת הרשאות חלונות קופצים והרשאות מיוחדות ב-MIUI */
    public static void openPopupPermissions(Context context) {
        if (context == null) return;
        try {
            Intent intent = new Intent("miui.intent.action.APP_PERM_EDITOR");
            intent.setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity");
            intent.putExtra("extra_pkgname", context.getPackageName());
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return;
        } catch (Throwable ignored) {}
        openAppSettings(context);
    }

    private static void openAppSettings(Context context) {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + context.getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable t) {
            Toast.makeText(context, "נא לפתוח את הגדרות האפליקציה ידנית", Toast.LENGTH_SHORT).show();
        }
    }

    private static boolean hasSystemProperty(String key) {
        try {
            Class<?> c = Class.forName("android.os.SystemProperties");
            Object val = c.getMethod("get", String.class).invoke(c, key);
            return val != null && !val.toString().isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * הצגת שכבת הדרכה צפה מעל המסך להגדרת המכשיר הסיני / שיאומי
     */
    public static void showGuideOverlay(final Context context, final String title, final String message, final Runnable onSettingsClick) {
        if (context == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            Toast.makeText(context, title + ": " + message, Toast.LENGTH_LONG).show();
            if (onSettingsClick != null) onSettingsClick.run();
            return;
        }

        try {
            final WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) return;

            final LinearLayout layout = new LinearLayout(context);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setBackgroundColor(Color.parseColor("#EE254061"));
            layout.setPadding(32, 32, 32, 32);

            TextView tvTitle = new TextView(context);
            tvTitle.setText(title);
            tvTitle.setTextColor(Color.WHITE);
            tvTitle.setTextSize(18);
            tvTitle.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            layout.addView(tvTitle);

            TextView tvMsg = new TextView(context);
            tvMsg.setText(message);
            tvMsg.setTextColor(Color.parseColor("#E0E0E0"));
            tvMsg.setTextSize(14);
            tvMsg.setPadding(0, 16, 0, 24);
            tvMsg.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            layout.addView(tvMsg);

            LinearLayout btnRow = new LinearLayout(context);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            btnRow.setGravity(Gravity.CENTER);

            Button btnAction = new Button(context);
            btnAction.setText("פתח הגדרות");
            btnAction.setBackgroundColor(Color.parseColor("#4F81BD"));
            btnAction.setTextColor(Color.WHITE);
            btnAction.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try { wm.removeView(layout); } catch (Throwable ignored) {}
                    if (onSettingsClick != null) onSettingsClick.run();
                }
            });
            btnRow.addView(btnAction);

            Button btnClose = new Button(context);
            btnClose.setText("סגור");
            btnClose.setBackgroundColor(Color.parseColor("#555555"));
            btnClose.setTextColor(Color.WHITE);
            btnClose.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try { wm.removeView(layout); } catch (Throwable ignored) {}
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(20, 0, 0, 0);
            btnRow.addView(btnClose, lp);

            layout.addView(btnRow);

            int layoutType;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                layoutType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
            } else {
                layoutType = WindowManager.LayoutParams.TYPE_PHONE;
            }

            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            );
            params.gravity = Gravity.BOTTOM;

            wm.addView(layout, params);
        } catch (Throwable t) {
            Log.e(TAG, "Failed to show overlay guide", t);
            Toast.makeText(context, title + ": " + message, Toast.LENGTH_LONG).show();
            if (onSettingsClick != null) onSettingsClick.run();
        }
    }
}
