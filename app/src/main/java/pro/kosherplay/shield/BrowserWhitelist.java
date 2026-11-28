package pro.kosherplay.shield;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * רשימת האתרים המאושרים לדפדפן הכשר.
 * ברירת מחדל (רשימת החברה) + אתרים שהבעלים מוסיף בעצמו ממסך הבעלים.
 * הורדות קבצים מותרות רק מאתרים מאושרים.
 * אתר מאושר כולל גם את תתי-הדומיינים שלו (למשל gov.il מאשר גם www.gov.il ו-my.gov.il).
 */
public final class BrowserWhitelist {
    private BrowserWhitelist() {}

    private static final String KEY_OWNER_SITES = "browser_owner_sites";

    public static final String[] DEFAULT_SITES = {
        // ממשלה וזכויות
        "gov.il", "btl.gov.il", "taxes.gov.il", "kolzchut.org.il",
        // קופות חולים
        "clalit.co.il", "maccabi4u.co.il", "meuhedet.co.il", "leumit.co.il",
        // בנקים וכרטיסי אשראי
        "bankhapoalim.co.il", "leumi.co.il", "mizrahi-tefahot.co.il", "discountbank.co.il",
        "fibi.co.il", "isracard.co.il", "cal-online.co.il", "max.co.il",
        // תחבורה ציבורית
        "rail.co.il", "egged.co.il", "bus.co.il"
    };

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(OwnerPin.PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static List<String> ownerSites(Context ctx) {
        List<String> l = new ArrayList<>(prefs(ctx).getStringSet(KEY_OWNER_SITES, new HashSet<String>()));
        Collections.sort(l);
        return l;
    }

    /** מנקה קלט של הבעלים לדומיין נקי: בלי https://, בלי www., בלי נתיב. מחזיר null אם לא תקין. */
    public static String normalize(String input) {
        if (input == null) return null;
        String d = input.trim().toLowerCase(Locale.US);
        int i = d.indexOf("://");
        if (i >= 0) d = d.substring(i + 3);
        int slash = d.indexOf('/');
        if (slash >= 0) d = d.substring(0, slash);
        int colon = d.indexOf(':');
        if (colon >= 0) d = d.substring(0, colon);
        if (d.startsWith("www.")) d = d.substring(4);
        if (d.isEmpty() || !d.contains(".") || d.startsWith(".") || d.endsWith(".")) return null;
        for (int k = 0; k < d.length(); k++) {
            char c = d.charAt(k);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '.' || c == '-')) return null;
        }
        return d;
    }

    public static boolean addOwnerSite(Context ctx, String input) {
        String d = normalize(input);
        if (d == null) return false;
        Set<String> s = new HashSet<>(prefs(ctx).getStringSet(KEY_OWNER_SITES, new HashSet<String>()));
        s.add(d);
        prefs(ctx).edit().putStringSet(KEY_OWNER_SITES, s).apply();
        return true;
    }

    public static void removeOwnerSite(Context ctx, String domain) {
        Set<String> s = new HashSet<>(prefs(ctx).getStringSet(KEY_OWNER_SITES, new HashSet<String>()));
        s.remove(domain);
        prefs(ctx).edit().putStringSet(KEY_OWNER_SITES, s).apply();
    }

    public static boolean isAllowedHost(Context ctx, String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.US);
        for (String d : DEFAULT_SITES) {
            if (h.equals(d) || h.endsWith("." + d)) return true;
        }
        for (String d : prefs(ctx).getStringSet(KEY_OWNER_SITES, new HashSet<String>())) {
            if (h.equals(d) || h.endsWith("." + d)) return true;
        }
        return false;
    }

    /** הדפדפן מופיע במסך האפליקציות וכאפשרות דפדפן רק כשהתכונה מופעלת. */
    public static void applyComponent(Context ctx, boolean enabled) {
        try {
            ctx.getPackageManager().setComponentEnabledSetting(
                new ComponentName(ctx, KosherBrowserActivity.class),
                enabled ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
        } catch (Throwable ignored) {}
    }
}
