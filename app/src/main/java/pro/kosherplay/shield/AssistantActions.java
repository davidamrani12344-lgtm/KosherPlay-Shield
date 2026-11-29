package pro.kosherplay.shield;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * הצד של העוזר החכם בתוך האפליקציה:
 *  - buildState(): תמונת מצב של המכשיר שנשלחת לשרת (אפליקציות, תכונות, שעות, אתרים, הגנה).
 *  - execute(): מבצע הצעה אחת – רק אחרי שהבעלים לחץ "אשר", ורק כשמצב בעלים פתוח.
 * רשימת הפעולות סגורה וזהה לכלים שבשרת (server/api/assistant.js).
 */
public final class AssistantActions {
    private AssistantActions() {}

    private static final String PREFS = OwnerPin.PREFS_NAME;
    private static final String KEY_ALLOWED = KosherBridge.KEY_ALLOWED_PACKAGES;

    public static JSONObject buildState(Context ctx) {
        JSONObject st = new JSONObject();
        try {
            SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            Set<String> allowedSet = p.getStringSet(KEY_ALLOWED, null);

            JSONArray apps = new JSONArray();
            PackageManager pm = ctx.getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN, null);
            main.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> list = pm.queryIntentActivities(main, 0);
            Set<String> seen = new HashSet<>();
            for (ResolveInfo ri : list) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg == null || !seen.add(pkg) || pkg.equals(ctx.getPackageName())) continue;
                boolean iron = KosherAccessibilityService.isIronExclusion(pkg);
                boolean allowed = iron || (allowedSet == null
                        ? KosherAccessibilityService.isDefaultAllowed(pkg)
                        : allowedSet.contains(pkg));
                JSONObject a = new JSONObject();
                a.put("pkg", pkg);
                a.put("name", ri.loadLabel(pm).toString());
                a.put("allowed", allowed);
                if (iron) a.put("system", true);
                if (KosherAccessibilityService.isBrowserPackage(pkg)) a.put("browser", true);
                apps.put(a);
                if (apps.length() >= 300) break;
            }
            st.put("apps", apps);

            st.put("protection", KosherProtectionService.isProtectionEnabled(ctx));
            JSONObject feats = new JSONObject();
            feats.put("kosher_whatsapp", FeatureFlags.isOn(ctx, FeatureFlags.KOSHER_WHATSAPP));
            feats.put("time_limits", FeatureFlags.isOn(ctx, FeatureFlags.TIME_LIMITS));
            feats.put("unlock_request", FeatureFlags.isOn(ctx, FeatureFlags.UNLOCK_REQUEST));
            feats.put("tamper_alerts", FeatureFlags.isOn(ctx, FeatureFlags.TAMPER_ALERTS));
            feats.put("kosher_browser", FeatureFlags.isOn(ctx, FeatureFlags.KOSHER_BROWSER));
            feats.put("device_owner", FeatureFlags.isOn(ctx, FeatureFlags.DEVICE_OWNER));
            st.put("features", feats);
            st.put("allowed_hours", FeatureFlags.fmt(FeatureFlags.getStart(ctx)) + "-" + FeatureFlags.fmt(FeatureFlags.getEnd(ctx)));
            st.put("outside_allowed_hours_now", FeatureFlags.isOutsideAllowedHours(ctx));
            st.put("owner_sites", new JSONArray(BrowserWhitelist.ownerSites(ctx)));
            st.put("is_device_owner", DeviceOwnerGuard.isDeviceOwner(ctx));
        } catch (Throwable ignored) {}
        return st;
    }

    /** מבצע פעולה מאושרת. מחזיר הודעה קצרה בעברית, או null אם נכשל. */
    public static String execute(Context ctx, JSONObject action) {
        if (!BlockActivity.isBypassActive(ctx)) return null; // רק כשמצב בעלים פתוח
        try {
            String type = action.optString("type");
            JSONObject p = action.optJSONObject("params");
            if (p == null) p = new JSONObject();
            switch (type) {
                case "set_app_allowed": {
                    String pkg = p.optString("packageName");
                    if (pkg.isEmpty() || !isInstalled(ctx, pkg)) return null;
                    setAllowed(ctx, pkg, p.optBoolean("allowed"));
                    return "✓ בוצע";
                }
                case "set_feature": {
                    String f = p.optString("feature");
                    if (!f.matches("kosher_whatsapp|time_limits|unlock_request|tamper_alerts|kosher_browser|device_owner")) return null;
                    String key = "feat_" + f;
                    boolean on = p.optBoolean("on");
                    FeatureFlags.set(ctx, key, on);
                    if (FeatureFlags.KOSHER_BROWSER.equals(key)) BrowserWhitelist.applyComponent(ctx, on);
                    if (FeatureFlags.DEVICE_OWNER.equals(key)) DeviceOwnerGuard.sync(ctx);
                    return "✓ בוצע";
                }
                case "set_time_window": {
                    int s = parseHm(p.optString("start")), e = parseHm(p.optString("end"));
                    if (s < 0 || e < 0 || s == e) return null;
                    FeatureFlags.setWindow(ctx, s, e);
                    return "✓ בוצע";
                }
                case "add_site":
                    return BrowserWhitelist.addOwnerSite(ctx, p.optString("domain")) ? "✓ בוצע" : null;
                case "remove_site":
                    BrowserWhitelist.removeOwnerSite(ctx, BrowserWhitelist.normalize(p.optString("domain")));
                    return "✓ בוצע";
                case "set_protection": {
                    boolean on = p.optBoolean("on");
                    ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                            .putBoolean(KosherProtectionService.KEY_PROTECTION_ENABLED, on).apply();
                    KosherProtectionService.onProtectionToggled(ctx, on);
                    return "✓ בוצע";
                }
                default:
                    return null;
            }
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean isInstalled(Context ctx, String pkg) {
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void setAllowed(Context ctx, String pkg, boolean allowed) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> cur = p.getStringSet(KEY_ALLOWED, null);
        Set<String> upd = new HashSet<>();
        if (cur != null) upd.addAll(cur);
        else Collections.addAll(upd, KosherAccessibilityService.DEFAULT_ALLOWED_PACKAGES);
        if (allowed) upd.add(pkg); else upd.remove(pkg);
        p.edit().putBoolean(KosherBridge.KEY_OWNER_CONFIGURED, true).putStringSet(KEY_ALLOWED, upd).apply();
    }

    private static int parseHm(String s) {
        try {
            String[] a = s.trim().split(":");
            int h = Integer.parseInt(a[0]), m = a.length > 1 ? Integer.parseInt(a[1]) : 0;
            if (h < 0 || h > 23 || m < 0 || m > 59) return -1;
            return h * 60 + m;
        } catch (Throwable t) {
            return -1;
        }
    }
}
