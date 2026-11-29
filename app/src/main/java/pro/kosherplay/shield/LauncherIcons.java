package pro.kosherplay.shield;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

/**
 * מקור שליטה יחיד לסמל האפליקציה במסך הבית (Single Source of Truth).
 *
 * בכל רגע פעיל בדיוק אליאס אחד מתוך 7:
 *   - אם הוגדר ספק (DealerManager) שאינו ברירת מחדל → סמל הספק (פיקס 1777 / אם הכשרות 1851 / לייט).
 *   - אחרת → הסגנון שהבעלים בחר: "default" (סמל כשר פליי המקורי), "shield", "classic" או "titanium".
 *
 * MainActivity עצמו תמיד נשאר פעיל ובלי LAUNCHER, ומחליפים רק אליאסים.
 * ensureConsistent() נקרא כשהשירותים עולים (גם אחרי עדכון) ומתקן כל מצב ישן –
 * כך לא יכולים להופיע שני סמלים, ולא יכול להיווצר מצב בלי סמל בכלל.
 */
public final class LauncherIcons {
    private LauncherIcons() {}

    public static final String KEY_LAUNCHER_ICON = "launcher_icon";
    private static final String PKG = "pro.kosherplay.shield";

    private static final String[] ALL_ALIASES = {
        ".MainActivityDefault", ".MainActivityShield", ".MainActivityClassic", ".MainActivityTitanium",
        ".MainActivityFixKosher1777", ".MainActivityEmHakosharot", ".MainActivityKPLite"
    };

    public static String current(Context ctx) {
        try {
            SharedPreferences p = ctx.getSharedPreferences(OwnerPin.PREFS_NAME, Context.MODE_PRIVATE);
            return normalize(p.getString(KEY_LAUNCHER_ICON, "default"));
        } catch (Throwable t) {
            return "default";
        }
    }

    private static String normalize(String key) {
        if ("titanium".equalsIgnoreCase(key)) return "titanium";
        if ("classic".equalsIgnoreCase(key)) return "classic";
        if ("shield".equalsIgnoreCase(key)) return "shield";
        return "default";
    }

    /** שומר את סגנון הסמל שהבעלים בחר ומחיל. (סמל של ספק גובר על הבחירה.) */
    public static void apply(Context ctx, String iconKey) {
        ctx.getSharedPreferences(OwnerPin.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_LAUNCHER_ICON, normalize(iconKey)).apply();
        ensureConsistent(ctx);
    }

    /** מוודא שפעיל בדיוק הסמל הנכון. בטוח לקרוא כמה פעמים שרוצים. */
    public static void ensureConsistent(Context ctx) {
        try {
            applyComponents(ctx, targetAlias(ctx));
        } catch (Throwable ignored) {}
    }

    private static String targetAlias(Context ctx) {
        String dealer = DealerManager.getInstance().getCurrentDealer(ctx);
        if (DealerManager.DEALER_1777.equals(dealer)) return ".MainActivityFixKosher1777";
        if (DealerManager.DEALER_1851.equals(dealer)) return ".MainActivityEmHakosharot";
        if (DealerManager.DEALER_LITE.equals(dealer)) return ".MainActivityKPLite";
        String style = current(ctx);
        if ("titanium".equals(style)) return ".MainActivityTitanium";
        if ("classic".equals(style)) return ".MainActivityClassic";
        if ("shield".equals(style)) return ".MainActivityShield";
        return ".MainActivityDefault";
    }

    private static void applyComponents(Context ctx, String chosen) {
        PackageManager pm = ctx.getPackageManager();
        // היעד תמיד חוזר להגדרה שבמניפסט (פעיל) – מתקן מכשירים שגרסה ישנה כיבתה בהם אותו
        setState(pm, ctx, PKG + ".MainActivity", PackageManager.COMPONENT_ENABLED_STATE_DEFAULT);
        // קודם מדליקים את הנבחר ורק אז מכבים את השאר – כדי שלא יהיה רגע בלי סמל
        setState(pm, ctx, PKG + chosen, PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
        for (String alias : ALL_ALIASES) {
            if (!alias.equals(chosen)) {
                setState(pm, ctx, PKG + alias, PackageManager.COMPONENT_ENABLED_STATE_DISABLED);
            }
        }
    }

    private static void setState(PackageManager pm, Context ctx, String cls, int state) {
        try {
            ComponentName cn = new ComponentName(ctx, cls);
            if (pm.getComponentEnabledSetting(cn) != state) {
                pm.setComponentEnabledSetting(cn, state, PackageManager.DONT_KILL_APP);
            }
        } catch (Throwable ignored) {}
    }
}
