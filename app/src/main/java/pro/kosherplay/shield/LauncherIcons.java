package pro.kosherplay.shield;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

/**
 * החלפת סמל האפליקציה (סעיף 4 – מאושר ע"י החברה).
 *
 * MainActivity תמיד נשאר פעיל ובלי LAUNCHER משלו. יש 3 אליאסים שכולם מפנים אליו,
 * ומדליקים/מכבים רק אותם. כך היעד אף פעם לא כבוי והסמל נפתח יציב בכל מכשיר (כולל Samsung One UI).
 *
 * מעבר מגרסה ישנה: הגרסה הקודמת כיבתה את MainActivity ואת MainActivityShield ושמרה את זה במכשיר.
 * לכן ensureConsistent() נקרא אוטומטית כשהשירותים עולים אחרי העדכון ומתקן את המצב –
 * אחרת אחרי העדכון לא היה נשאר שום סמל במסך.
 */
public final class LauncherIcons {
    private LauncherIcons() {}

    public static final String KEY_LAUNCHER_ICON = "launcher_icon";
    private static final String PKG = "pro.kosherplay.shield";

    public static String current(Context ctx) {
        try {
            SharedPreferences p = ctx.getSharedPreferences(OwnerPin.PREFS_NAME, Context.MODE_PRIVATE);
            return normalize(p.getString(KEY_LAUNCHER_ICON, "shield"));
        } catch (Throwable t) {
            return "shield";
        }
    }

    private static String normalize(String key) {
        if ("titanium".equalsIgnoreCase(key)) return "titanium";
        if ("classic".equalsIgnoreCase(key)) return "classic";
        return "shield";
    }

    /** שומר את הבחירה ומחיל אותה. */
    public static void apply(Context ctx, String iconKey) {
        String key = normalize(iconKey);
        ctx.getSharedPreferences(OwnerPin.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_LAUNCHER_ICON, key).apply();
        applyComponents(ctx, key);
    }

    /** מוודא שמצב הרכיבים תואם לבחירה השמורה. בטוח לקרוא כמה פעמים שרוצים. */
    public static void ensureConsistent(Context ctx) {
        try {
            applyComponents(ctx, current(ctx));
        } catch (Throwable ignored) {}
    }

    private static void applyComponents(Context ctx, String key) {
        PackageManager pm = ctx.getPackageManager();
        // היעד תמיד חוזר להגדרה שבמניפסט (פעיל) – מתקן מכשירים שהגרסה הישנה כיבתה בהם אותו
        setState(pm, ctx, PKG + ".MainActivity", PackageManager.COMPONENT_ENABLED_STATE_DEFAULT);

        // קודם מדליקים את הנבחר ורק אז מכבים את האחרים – כדי שלא יהיה רגע בלי סמל בכלל
        String chosen = key.equals("titanium") ? ".MainActivityTitanium"
                : key.equals("classic") ? ".MainActivityClassic" : ".MainActivityShield";
        setState(pm, ctx, PKG + chosen, PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
        for (String alias : new String[]{".MainActivityShield", ".MainActivityClassic", ".MainActivityTitanium"}) {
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
