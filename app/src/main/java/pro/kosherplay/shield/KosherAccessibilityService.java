package pro.kosherplay.shield;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class KosherAccessibilityService extends AccessibilityService {
    public static boolean isLauncherPackage(Context context, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        String p = pkg.toLowerCase();
        if (p.equals("com.sec.android.app.launcher") || 
            p.contains("launcher") || 
            p.contains("trebuchet") || 
            p.contains("pixelui") ||
            p.equals("com.google.android.apps.nexuslauncher") ||
            p.equals("com.android.launcher3")) {
            return true;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_HOME);
            PackageManager pm = context.getPackageManager();
            ResolveInfo defaultHome = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (defaultHome != null && defaultHome.activityInfo != null && pkg.equals(defaultHome.activityInfo.packageName)) {
                return true;
            }
            List<ResolveInfo> homes = pm.queryIntentActivities(intent, 0);
            for (ResolveInfo ri : homes) {
                if (ri.activityInfo != null && pkg.equals(ri.activityInfo.packageName)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static final String PREFS_NAME = "kosher_play_prefs";
    public static final String KEY_OWNER_CONFIGURED = "owner_configured";
    public static final String KEY_ALLOWED_PACKAGES = "allowed_packages";
    public static final String KEY_PROTECTION_ENABLED = "protection_enabled";
    public static final String KEY_SHOW_CLOSE_PAGE_POPUP = "show_close_page_popup";

    private long lastBlockTime = 0;
    private long lastOwnerSync = 0;
    /** האפליקציה שנחסמה עכשיו – רק אם מותר לבקש עבורה קוד פתיחה (לא הגדרות ולא התקנות). */
    private String unlockablePkg = null;

    /** נקרא כששירות הנגישות מכובה (למשל מההגדרות) – התראה לבעלים. */
    @Override
    public boolean onUnbind(Intent intent) {
        try {
            DeviceApi.alert(this, "accessibility_disabled", getPackageName(), "Accessibility service was turned off");
        } catch (Throwable ignored) {}
        return super.onUnbind(intent);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        // השירות עולה מחדש אוטומטית אחרי עדכון האפליקציה – זה המקום לתקן את סמלי המסך
        LauncherIcons.ensureConsistent(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        // Device Owner: מסנכרן הגבלות מערכת (פעם ב-5 שניות לכל היותר; לא עושה כלום אם המכשיר לא Device Owner)
        long nowSync = System.currentTimeMillis();
        if (nowSync - lastOwnerSync > 5000) {
            lastOwnerSync = nowSync;
            DeviceOwnerGuard.sync(this);
        }
        // FIX: התראות/הודעות קופצות מאפליקציה חסומה ברקע לא אמורות לזרוק את המשתמש למסך הבית
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED ||
            type == AccessibilityEvent.TYPE_ANNOUNCEMENT) {
            return;
        }
        CharSequence pkgChar = event.getPackageName();
        if (pkgChar == null) return;
        String pkg = pkgChar.toString();

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean isProtectionEnabled = prefs.getBoolean(KEY_PROTECTION_ENABLED, true);

        // If protection is disabled: hide badge and DO NOT block anything
        if (!isProtectionEnabled) {
            KosherProtectionService.setBadgeVisibility(false);
            return;
        }

        // Floating badge must stay PERMANENTLY visible across all apps and windows
        KosherProtectionService.setBadgeVisibility(true);

        // 1. Never block self (DA.ai exclusion removed – approved by company)
        if (pkg.equals(getPackageName())) return;

        // 2. Check temporary bypass (master PIN entered within last 30 minutes)
        if (BlockActivity.isBypassActive(this)) {
            return;
        }

        // 3. Package Installer blocker: intercept APK installs / uninstalls (anti-tamper)
        if (isPackageInstaller(pkg)) {
            DeviceApi.alert(this, "install_attempt", pkg, "Attempt to install/uninstall an app");
            blockAndClose("ניסיון התקנה או הסרה של אפליקציה נחסם על ידי הבעלים");
            return;
        }

        // 4. Settings Watchdog: Developer options, Anti-Uninstall, Accessibility, Device Admin, Factory Reset & Settings
        if (isSettings(pkg)) {
            if (isDeveloperOptions(event)) {
                DeviceApi.alert(this, "developer_options", pkg, "Attempt to open Developer Options / USB debugging");
                blockAndClose("גישה לאפשרויות למפתחים (Developer Options / USB Debugging) נחסמה");
                return;
            }
            if (isDangerousSettingsScreen(event)) {
                DeviceApi.alert(this, "settings_tamper", pkg, "Attempt to open reset / device admin / app info of the shield");
                blockAndClose("גישה להגדרות אבטחה, איפוס או שינוי שירותי נגישות נחסמה");
                return;
            }
            if (isBasicAllowedSettings(event)) {
                return; // Basic settings allowed (Wi-Fi, Bluetooth, Sound, Display)
            }
            blockAndClose("הגדרות המכשיר נעולות. נדרש אישור בעלים");
            return;
        }

        // 5. Iron exclusions: launchers, dialer, keyboards, systemui, google play services
        if (isIronExclusion(pkg)) return;

        // 5b. וואטסאפ כשר (תכונה מתקדמת): חסימת סטטוסים / ערוצים / עדכונים, הצ'אטים פתוחים
        if (FeatureFlags.isOn(this, FeatureFlags.KOSHER_WHATSAPP) && isWhatsApp(pkg) && isWhatsAppUpdatesScreen(event)) {
            performGlobalAction(GLOBAL_ACTION_BACK);
            showThrottledToast("סטטוסים וערוצים חסומים בוואטסאפ כשר");
            return;
        }

        // 5c. הגבלות זמן (תכונה מתקדמת): מחוץ לשעות המותרות נשארים פתוחים רק כלי בסיס
        if (FeatureFlags.isOutsideAllowedHours(this) && !isDefaultAllowed(pkg)) {
            blockAndClose("מחוץ לשעות השימוש שהגדיר הבעלים (" +
                FeatureFlags.fmt(FeatureFlags.getStart(this)) + "–" + FeatureFlags.fmt(FeatureFlags.getEnd(this)) + ")");
            return;
        }

        // 6. Strict Browser Blocker: Chrome, Samsung Browser, Firefox, Opera, Edge, etc.
        if (isBrowserPackage(pkg)) {
            Set<String> allowed = prefs.getStringSet(KEY_ALLOWED_PACKAGES, null);
            if (allowed != null && allowed.contains(pkg)) {
                return; // Explicitly allowed by owner
            }
            if (UnlockCodes.isTempAllowed(this, pkg)) return; // אושר בקוד ל-30 דקות
            unlockablePkg = pkg;
            blockAndClose("דפדפן אינטרנט נחסם. נדרש אישור בעלים (כשר פלאי פלוס)");
            return;
        }

        // 7. Strict Whitelist Policy (Default Deny):
        Set<String> allowed = prefs.getStringSet(KEY_ALLOWED_PACKAGES, null);
        if (allowed != null && allowed.contains(pkg)) {
            return; // Explicitly allowed by owner
        }
        if (allowed == null && isDefaultAllowed(pkg)) {
            return; // Owner hasn't configured yet – basic system tools open by default
        }
        if (UnlockCodes.isTempAllowed(this, pkg)) {
            return; // אושר בקוד אישור ל-30 דקות
        }
        unlockablePkg = pkg;

        // Block unauthorized package
        blockAndClose("האפליקציה אינה מורשית לשימוש (מצב בעלים - כשר פלאי פלוס)");
    }

    // ===================== וואטסאפ כשר =====================
    private static boolean isWhatsApp(String pkg) {
        return "com.whatsapp".equals(pkg) || "com.whatsapp.w4b".equals(pkg);
    }

    private static final String[] WA_TAB_LABELS = {
        "עדכונים", "סטטוס", "סטטוסים", "ערוצים", "Updates", "Status", "Channels"
    };

    /** מסך סטטוס/ערוץ שנפתח, או לחיצה על לשונית "עדכונים". */
    private boolean isWhatsAppUpdatesScreen(AccessibilityEvent event) {
        CharSequence cls = event.getClassName();
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && cls != null) {
            String c = cls.toString().toLowerCase();
            if (c.contains("status") || c.contains("newsletter") || c.contains("updates") || c.contains("channel")) {
                return true;
            }
        }
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            // התאמה מדויקת בלבד – כדי לא לחסום הודעה רגילה שמופיעה בה המילה
            if (event.getText() != null) {
                for (CharSequence cs : event.getText()) {
                    if (cs != null && isWaTabLabel(cs.toString())) return true;
                }
            }
            if (event.getContentDescription() != null && isWaTabLabel(event.getContentDescription().toString())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isWaTabLabel(String t) {
        String x = t.trim();
        for (String l : WA_TAB_LABELS) {
            if (l.equalsIgnoreCase(x)) return true;
        }
        return false;
    }

    private long lastToastTime = 0;

    private void showThrottledToast(final String msg) {
        long now = System.currentTimeMillis();
        if (now - lastToastTime < 2500) return;
        lastToastTime = now;
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(KosherAccessibilityService.this, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    public static boolean isBrowserPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        String p = pkg.toLowerCase();
        if (p.equals("com.android.chrome") ||
            p.equals("com.sec.android.app.sbrowser") ||
            p.equals("com.sec.android.app.sbrowser.beta") ||
            p.equals("com.google.android.apps.chrome") ||
            p.equals("org.mozilla.firefox") ||
            p.equals("org.mozilla.fenix") ||
            p.equals("com.opera.browser") ||
            p.equals("com.opera.mini.native") ||
            p.equals("com.opera.touch") ||
            p.equals("com.microsoft.emmx") ||
            p.equals("com.brave.browser") ||
            p.equals("com.duckduckgo.mobile.android") ||
            p.equals("com.kiwibrowser.browser") ||
            p.equals("com.android.browser") ||
            p.equals("com.yandex.browser") ||
            p.equals("com.vivaldi.browser") ||
            p.equals("com.ucmobile.intl") ||
            p.equals("com.huawei.browser")) {
            return true;
        }
        if (p.contains("browser") || p.contains("chromium")) {
            if (!isIronExclusion(pkg)) return true;
        }
        return false;
    }

    private boolean isPackageInstaller(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase();
        return p.contains("packageinstaller") ||
               p.equals("com.android.packageinstaller") ||
               p.equals("com.google.android.packageinstaller");
    }

    private boolean isSettings(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase();
        return p.equals("com.android.settings") ||
               p.equals("com.google.android.settings") ||
               p.contains("settings");
    }

    private boolean isDeveloperOptions(AccessibilityEvent event) {
        if (event == null) return false;
        CharSequence cls = event.getClassName();
        if (cls != null) {
            String c = cls.toString().toLowerCase();
            if (c.contains("developmentsettings") || c.contains("developeroptions")) {
                return true;
            }
        }
        if (event.getText() != null) {
            for (CharSequence cs : event.getText()) {
                if (cs != null && matchDevOptionsText(cs.toString())) return true;
            }
        }
        if (event.getContentDescription() != null) {
            if (matchDevOptionsText(event.getContentDescription().toString())) return true;
        }
        return false;
    }

    private boolean matchDevOptionsText(String text) {
        if (text == null || text.isEmpty()) return false;
        String t = text.toLowerCase();
        return t.contains("developer options") ||
               t.contains("development settings") ||
               t.contains("אפשרויות למפתחים") ||
               t.contains("אפשרויות מפתח") ||
               t.contains("ניפוי באגים") ||
               t.contains("usb debugging") ||
               t.contains("oem unlocking") ||
               t.contains("בטל נעילת oem");
    }

    private boolean isBasicAllowedSettings(AccessibilityEvent event) {
        if (event == null) return false;
        CharSequence cls = event.getClassName();
        if (cls != null) {
            String c = cls.toString().toLowerCase();
            if (c.contains("wifi") || c.contains("bluetooth") || c.contains("networkprovider") ||
                c.contains("sound") || c.contains("display") || c.contains("volume")) {
                return true;
            }
        }
        if (event.getText() != null) {
            for (CharSequence cs : event.getText()) {
                if (cs != null) {
                    String t = cs.toString().toLowerCase();
                    if (t.contains("wi-fi") || t.contains("wifi") || t.contains("וייפיי") ||
                        t.contains("bluetooth") || t.contains("בלוטות") || t.contains("בלוטוס") ||
                        t.contains("בהירות") || t.contains("צלילים ורטט") || t.contains("תצוגה")) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean isDangerousSettingsScreen(AccessibilityEvent event) {
        // 1. Check event text and description
        if (event != null && event.getText() != null) {
            for (CharSequence cs : event.getText()) {
                if (cs != null && matchDangerousText(cs.toString())) {
                    return true;
                }
            }
        }
        if (event != null && event.getContentDescription() != null) {
            if (matchDangerousText(event.getContentDescription().toString())) {
                return true;
            }
        }

        // 2. Scan active window content tree
        AccessibilityNodeInfo root = null;
        try {
            root = getRootInActiveWindow();
            if (root != null) {
                return scanNode(root, 0);
            }
        } catch (Throwable ignored) {
        } finally {
            if (root != null) {
                try { root.recycle(); } catch (Throwable ignored) {}
            }
        }
        return false;
    }

    private boolean scanNode(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 25) return false;
        CharSequence text = node.getText();
        if (text != null && matchDangerousText(text.toString())) {
            return true;
        }
        CharSequence desc = node.getContentDescription();
        if (desc != null && matchDangerousText(desc.toString())) {
            return true;
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                boolean found = scanNode(child, depth + 1);
                try { child.recycle(); } catch (Throwable ignored) {}
                if (found) return true;
            }
        }
        return false;
    }

    private boolean matchDangerousText(String text) {
        if (text == null || text.isEmpty()) return false;
        String t = text.toLowerCase();

        // 1. Shield App info / uninstallation / clear data / force stop
        if (t.contains("pro.kosherplay.shield") || 
            t.contains("כשר פלאי פלוס") || 
            t.contains("מגן כשר")) {
            return true;
        }

        // 2. Factory Reset / Wipe Data
        if (t.contains("איפוס להגדרות יצרן") || 
            t.contains("איפוס נתונים") || 
            t.contains("איפוס כל הנתונים") || 
            t.contains("איפוס מכשיר") || 
            t.contains("איפוס טלפון") || 
            t.contains("מחיקת כל הנתונים") || 
            t.contains("factory data reset") || 
            t.contains("factory reset") || 
            t.contains("erase all data") || 
            t.contains("masterclear") || 
            t.contains("reset options")) {
            return true;
        }

        // 3. Device Admin Settings
        if (t.contains("מנהלי מכשירים") || 
            t.contains("מנהלי מכשיר") || 
            t.contains("אפליקציות לניהול מכשיר") || 
            t.contains("device admin") || 
            t.contains("device administrators")) {
            return true;
        }

        // 4. Developer options
        if (matchDevOptionsText(t)) {
            return true;
        }

        return false;
    }

    /**
     * רשימת ברירת מחדל (מאושרת ע"י החברה): שעון, אנשי קשר, הודעות SMS ומחשבון.
     * פתוחים עד שהבעלים מגדיר אחרת – הבעלים יכול לנעול כל אחד מהם במסך הבעלים.
     * (החייגן כבר פטור תמיד דרך isIronExclusion)
     */
    public static final String[] DEFAULT_ALLOWED_PACKAGES = {
        // Clock
        "com.sec.android.app.clockpackage", "com.google.android.deskclock", "com.android.deskclock",
        // Contacts
        "com.samsung.android.app.contacts", "com.google.android.contacts", "com.android.contacts",
        // SMS / Messages
        "com.samsung.android.messaging", "com.google.android.apps.messaging", "com.android.mms",
        // Calculator
        "com.sec.android.app.popupcalculator", "com.google.android.calculator", "com.android.calculator2"
    };

    public static boolean isDefaultAllowed(String pkg) {
        if (pkg == null) return false;
        for (String d : DEFAULT_ALLOWED_PACKAGES) {
            if (d.equalsIgnoreCase(pkg)) return true;
        }
        return false;
    }

    public static boolean isIronExclusion(String pkg) {
        if (pkg == null || pkg.isEmpty()) return true;
        String p = pkg.toLowerCase();

        // Self
        if (p.equals("pro.kosherplay.shield")) return true;

        // System UI / Android core
        if (p.equals("android") || p.contains("systemui")) return true;

        // Google Play Services core (needed for push notifications, time sync)
        if (p.equals("com.google.android.gms")) return true;

        // Launchers (Home)
        if (p.contains("launcher") || p.contains("trebuchet") || p.contains("pixelui") || p.contains("sec.android.app.launcher")) {
            return true;
        }

        // Phone / Dialer / Telecom / InCall
        // FIX: היה contains("phone") – כל אפליקציה עם המילה phone בשם (למשל משחק) עקפה את החסימה
        if (p.contains("dialer") || p.contains("telecom") || p.contains("incall") ||
            p.equals("com.android.phone") || p.equals("com.samsung.android.app.telephonyui") ||
            p.equals("com.android.server.telecom")) {
            return true;
        }

        // Keyboards / Input Methods
        if (p.contains("inputmethod") || p.contains("keyboard") || p.contains("gboard") || p.contains("honeyboard")) {
            return true;
        }

        return false;
    }

    private void blockAndClose(final String reason) {
        final String blockedPkg = unlockablePkg;
        unlockablePkg = null;
        performGlobalAction(GLOBAL_ACTION_HOME);

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean showPopup = prefs.getBoolean(KEY_SHOW_CLOSE_PAGE_POPUP, true);
        if (!showPopup) {
            // כאשר המתג כבוי – סגירת דפים/מסכים מתבצעת בשקט ללא הקפצת החלונית
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastBlockTime > 1500) {
            lastBlockTime = now;
            try {
                Intent popupIntent = new Intent(this, PageClosedActivity.class);
                popupIntent.putExtra("reason", reason);
                popupIntent.putExtra("support_code", "4137");
                popupIntent.putExtra("hash", getRealDeviceId());
                if (blockedPkg != null) popupIntent.putExtra("blocked_pkg", blockedPkg);
                popupIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(popupIntent);
            } catch (Throwable t) {
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(KosherAccessibilityService.this, reason, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }
    }

    private String getRealDeviceId() {
        try {
            String id = android.provider.Settings.Secure.getString(getContentResolver(),
                    android.provider.Settings.Secure.ANDROID_ID);
            if (id != null && !id.isEmpty()) return id;
        } catch (Throwable ignored) {}
        return "unknown";
    }

    @Override
    public void onInterrupt() {}
}
