package pro.kosherplay.shield;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.util.Log;

import java.util.HashMap;
import java.util.Map;

/**
 * מנהל מיתוג ספקים דינמי (Dynamic Dealer Aliasing).
 * מאפשר החלפת שם ואייקון האפליקציה במסך הבית (Dynamic Component Aliasing)
 * עבור:
 * - פיקס 1777 (Fix Kosher)
 * - אם הכשרות 1851 (Em Hakosharot)
 * - כשר פליי לייט (KP Lite / מגן פלוס)
 * - ברירת מחדל (Default)
 */
public final class DealerManager {
    private static final String TAG = "DealerManager";
    private static final String PREFS_NAME = "kosher_dealer_prefs";
    private static final String KEY_CURRENT_DEALER = "current_dealer";

    public static final String DEALER_DEFAULT = "default";
    public static final String DEALER_1777 = "1777";
    public static final String DEALER_1851 = "1851";
    public static final String DEALER_LITE = "lite";

    private static volatile DealerManager sInstance;

    private static final Map<String, String> DEALER_ALIASES = new HashMap<>();

    static {
        DEALER_ALIASES.put(DEALER_DEFAULT, "pro.kosherplay.shield.MainActivityDefault");
        DEALER_ALIASES.put(DEALER_1777, "pro.kosherplay.shield.MainActivityFixKosher1777");
        DEALER_ALIASES.put(DEALER_1851, "pro.kosherplay.shield.MainActivityEmHakosharot");
        DEALER_ALIASES.put(DEALER_LITE, "pro.kosherplay.shield.MainActivityKPLite");
    }

    private DealerManager() {}

    public static DealerManager getInstance() {
        if (sInstance == null) {
            synchronized (DealerManager.class) {
                if (sInstance == null) {
                    sInstance = new DealerManager();
                }
            }
        }
        return sInstance;
    }

    public String getCurrentDealer(Context context) {
        if (context == null) return DEALER_DEFAULT;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                      .getString(KEY_CURRENT_DEALER, DEALER_DEFAULT);
    }

    public boolean setDealer(Context context, String dealerId) {
        if (context == null) return false;
        if (dealerId == null || !DEALER_ALIASES.containsKey(dealerId)) {
            dealerId = DEALER_DEFAULT;
        }

        // שמירת הספק – והסמל עצמו מוחל במקום אחד בלבד (LauncherIcons),
        // כדי שתמיד יהיה פעיל בדיוק סמל אחד (בלי כפילות עם shield/classic/titanium).
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
               .edit()
               .putString(KEY_CURRENT_DEALER, dealerId)
               .commit();
        LauncherIcons.ensureConsistent(context);
        Log.i(TAG, "Dealer switched to: " + dealerId);
        return true;
    }

    public static String getDealerLabel(Context ctx, String dealerId) {
        if (DEALER_1777.equals(dealerId)) return ctx.getString(R.string.vendor_fix_kosher);
        if (DEALER_1851.equals(dealerId)) return ctx.getString(R.string.vendor_em_hakosharot);
        if (DEALER_LITE.equals(dealerId)) return ctx.getString(R.string.vendor_kp_lite);
        return ctx.getString(R.string.app_name);
    }
}
