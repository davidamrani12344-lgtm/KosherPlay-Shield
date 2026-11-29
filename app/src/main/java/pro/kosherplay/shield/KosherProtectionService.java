package pro.kosherplay.shield;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.Toast;
import java.io.File;

public class KosherProtectionService extends Service {
    public static volatile KosherProtectionService instance;
    private BroadcastReceiver screenReceiver;
    public static final String PREFS_NAME = "kosher_play_prefs";
    public static final String KEY_PROTECTION_ENABLED = "protection_enabled";
    public static final String KEY_SELECTED_SEAL = "selected_seal";
    // סעיף 5: סמל צף קטן, נגרר ונצמד לדופן, וניתן להסתרה מהגדרות הבעלים
    public static final String KEY_BADGE_HIDDEN = "badge_hidden";
    public static final String KEY_BADGE_X = "badge_x";
    public static final String KEY_BADGE_Y = "badge_y";

    public static boolean isBadgeHidden(Context ctx) {
        if (ctx == null) return false;
        try {
            return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_BADGE_HIDDEN, false);
        } catch (Throwable t) {
            return false;
        }
    }

    /** יוצג רק אם ההגנה פעילה והבעלים לא הסתיר את הסמל. */
    private static boolean shouldShowBadge(Context ctx) {
        return isProtectionEnabled(ctx) && !isBadgeHidden(ctx);
    }

    public static boolean isProtectionEnabled(Context ctx) {
        if (ctx == null) return true;
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            return prefs.getBoolean(KEY_PROTECTION_ENABLED, true);
        } catch (Throwable t) {
            return true;
        }
    }

    public static void applySealImage(Context ctx, ImageView imageView) {
        if (imageView == null || ctx == null) return;
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String seal = prefs.getString(KEY_SELECTED_SEAL, "titanium");
            if ("shield".equalsIgnoreCase(seal)) {
                seal = "titanium";
                try {
                    prefs.edit().putString(KEY_SELECTED_SEAL, "titanium").apply();
                } catch (Throwable ignored) {}
            }
            if ("custom".equalsIgnoreCase(seal)) {
                File customFile = new File(ctx.getFilesDir(), "custom_seal.png");
                if (customFile.exists() && customFile.length() > 0) {
                    Bitmap bmp = BitmapFactory.decodeFile(customFile.getAbsolutePath());
                    if (bmp != null) {
                        imageView.setImageBitmap(bmp);
                        return;
                    }
                }
            }

            int resId = R.drawable.kosher_play_seal;
            if ("classic".equalsIgnoreCase(seal)) {
                resId = R.drawable.kosher_play_seal_classic;
            }
            imageView.setImageResource(resId);
        } catch (Throwable t) {
            imageView.setImageResource(R.drawable.kosher_play_seal);
        }
    }

    public static void setBadgeVisibility(final boolean visible) {
        if (instance != null) {
            final boolean isEnabled = shouldShowBadge(instance);
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    if (instance != null) {
                        if (instance.floatingBadgeView == null && isEnabled) {
                            instance.initFloatingBadge();
                        } else if (instance.floatingBadgeView != null) {
                            instance.floatingBadgeView.setVisibility(isEnabled ? View.VISIBLE : View.GONE);
                        }
                    }
                }
            });
        }
    }

    public static void onProtectionToggled(final Context context, final boolean enabled) {
        DeviceOwnerGuard.sync(context);
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                if (instance != null && instance.floatingBadgeView != null) {
                    instance.floatingBadgeView.setVisibility(enabled && !isBadgeHidden(instance) ? View.VISIBLE : View.GONE);
                }
            }
        });
    }

    public static void updateSeal(final Context context, final String sealName) {
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                if (instance != null && instance.floatingBadgeView instanceof ImageView) {
                    applySealImage(context != null ? context : instance, (ImageView) instance.floatingBadgeView);
                }
            }
        });
    }

    private static final String CHANNEL_ID = "kosher_protection_channel";
    private WindowManager windowManager;
    private View floatingBadgeView;
    private WindowManager.LayoutParams params;

    // Multi-tap detection for 7 clicks
    private int clickCount = 0;
    private long firstClickTime = 0;
    private final Handler clickHandler = new Handler(Looper.getMainLooper());
    private final Runnable singleTapRunnable = new Runnable() {
        @Override
        public void run() {
            if (clickCount > 0 && clickCount < 7) {
                Intent appIntent = new Intent(KosherProtectionService.this, MainActivity.class);
                appIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(appIntent);
            }
            clickCount = 0;
            firstClickTime = 0;
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        createNotificationChannel();
        LauncherIcons.ensureConsistent(this); // מתקן סמלים אחרי עדכון מגרסה ישנה
        DeviceOwnerGuard.sync(this);

        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
            this, 0, openIntent,
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0
        );

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }

        builder.setContentTitle("מגן כשר פעיל")
               .setContentText("המכשיר מוגן – הסינון פעיל")
               .setSmallIcon(R.mipmap.ic_launcher)
               .setContentIntent(pendingIntent)
               .setOngoing(true);

        try {
            startForeground(7701, builder.build());
        } catch (Throwable ignored) {}

        initFloatingBadge();

        registerScreenReceiver();

    }

    /** FIX: הרישום קרה גם ב-onCreate וגם בכל onStartCommand – נוצרו כפילויות ודליפת זיכרון. עכשיו פעם אחת בלבד. */
    private void registerScreenReceiver() {
        if (screenReceiver != null) return;
        try {
            screenReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null || intent.getAction() == null) return;
                    String action = intent.getAction();
                    if (Intent.ACTION_SCREEN_ON.equals(action) || Intent.ACTION_USER_PRESENT.equals(action)) {
                        boolean isEnabled = isProtectionEnabled(KosherProtectionService.this);
                        if (isEnabled) {
                            setBadgeVisibility(true);
                        }
                    }
                }
            };
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            registerReceiver(screenReceiver, filter);
        } catch (Throwable ignored) {}
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel serviceChannel = new NotificationChannel(
                CHANNEL_ID,
                "הגנת מגן כשר",
                NotificationManager.IMPORTANCE_LOW
            );
            serviceChannel.setDescription("שירות הגנה פעיל של מגן כשר");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(serviceChannel);
            }
        }
    }

    private void initFloatingBadge() {
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        if (!Settings.canDrawOverlays(KosherProtectionService.this)) {
                            return; // Overlay permission not granted yet
                        }
                    }

                    if (floatingBadgeView != null) {
                        return; // Already attached
                    }

                    windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
                    if (windowManager == null) return;

                    final DisplayMetrics dm = getResources().getDisplayMetrics();
                    // לבקשת מנהל החברה: הסמל במיקום ובגודל המקוריים בדיוק – קבוע, לא זז, לא מוקטן ולא חתוך.
                    // בטלפון במצב רגיל (לאורך) זה בדיוק 46.7% מרוחב המסך, באותו מקום כמו בגרסה 2.7.2.
                    final int badgeSize = badgeSizeFor(dm);

                    int layoutFlag;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        layoutFlag = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
                    } else {
                        layoutFlag = WindowManager.LayoutParams.TYPE_PHONE;
                    }

                    // FLAG_NOT_TOUCHABLE: הסמל גדול, ולכן חייב לא לתפוס לחיצות – אחרת הוא היה חוסם
                    // לחיצות על מה שמתחתיו (ווידג'טים, כפתורים). לכן גם לחיצה עליו לא עושה כלום.
                    params = new WindowManager.LayoutParams(
                        badgeSize,
                        badgeSize,
                        layoutFlag,
                        // הוסר FLAG_LAYOUT_NO_LIMITS: הוא איפשר לסמל לצאת מגבולות המסך – ואז הוא נחתך
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                        PixelFormat.TRANSLUCENT
                    );

                    params.gravity = Gravity.TOP | Gravity.LEFT;
                    placeBadge(params, dm);

                    final ImageView badgeImg = new ImageView(KosherProtectionService.this);
                    applySealImage(KosherProtectionService.this, badgeImg);
                    badgeImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    badgeImg.setAlpha(0.42f);
                    badgeImg.setClickable(false);

                    badgeImg.setVisibility(shouldShowBadge(KosherProtectionService.this) ? View.VISIBLE : View.GONE);

                    // 7 Clicks mechanism:
                    badgeImg.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            long now = System.currentTimeMillis();
                            if (clickCount == 0 || (now - firstClickTime > 3000)) {
                                clickCount = 1;
                                firstClickTime = now;
                                clickHandler.removeCallbacks(singleTapRunnable);
                                clickHandler.postDelayed(singleTapRunnable, 500);
                            } else {
                                clickCount++;
                                if (clickCount >= 7) {
                                    clickHandler.removeCallbacks(singleTapRunnable);
                                    clickCount = 0;
                                    firstClickTime = 0;
                                    Toast.makeText(KosherProtectionService.this, "פתיחת מצב בעלים...", Toast.LENGTH_SHORT).show();
                                    Intent ownerIntent = new Intent(KosherProtectionService.this, OwnerActivity.class);
                                    ownerIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                                    startActivity(ownerIntent);
                                }
                            }
                        }
                    });

                    floatingBadgeView = badgeImg;
                    windowManager.addView(floatingBadgeView, params);

                } catch (Throwable e) {
                    e.printStackTrace();
                }
            }
        });
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        initFloatingBadge();
        registerScreenReceiver();

        return START_STICKY;
    }

    /** גודל הסמל: 46.7% מהצלע הקצרה של המסך – בטלפון לאורך זה בדיוק כמו קודם, ובמצב רוחב הוא לא גולש. */
    private static int badgeSizeFor(DisplayMetrics dm) {
        return (int) (Math.min(dm.widthPixels, dm.heightPixels) * 0.467f);
    }

    /** המיקום המקורי (0.449 / 0.108), עם הגבלה כך שהסמל תמיד נשאר כולו בתוך המסך. */
    private static void placeBadge(WindowManager.LayoutParams p, DisplayMetrics dm) {
        int size = badgeSizeFor(dm);
        p.width = size;
        p.height = size;
        p.x = Math.max(0, Math.min((int) (dm.widthPixels * 0.449f), dm.widthPixels - size));
        p.y = Math.max(0, Math.min((int) (dm.heightPixels * 0.108f), dm.heightPixels - size));
    }

    /** סיבוב מסך / שינוי גודל תצוגה – מחשבים מחדש כדי שהסמל לא ייחתך. */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        try {
            if (floatingBadgeView != null && windowManager != null && params != null) {
                placeBadge(params, getResources().getDisplayMetrics());
                windowManager.updateViewLayout(floatingBadgeView, params);
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        if (screenReceiver != null) {
            try {
                unregisterReceiver(screenReceiver);
            } catch (Throwable ignored) {}
            screenReceiver = null;
        }

        if (instance == this) instance = null;
        if (floatingBadgeView != null && windowManager != null) {
            try {
                windowManager.removeView(floatingBadgeView);
            } catch (Throwable ignored) {}
            floatingBadgeView = null;
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
