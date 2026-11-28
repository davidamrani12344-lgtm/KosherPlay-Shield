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
import android.view.MotionEvent;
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
               .setContentText("המכשיר מוגן ומסונכרן עם שרתי כשר פליי")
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
                    // סעיף 5: היה 46.7% מרוחב המסך באמצע המסך וכיסה טקסט. עכשיו סמל קטן בפינה.
                    final int badgeSize = Math.max((int) (56 * dm.density), (int) (dm.widthPixels * 0.14f));
                    final int margin = (int) (6 * dm.density);

                    int layoutFlag;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        layoutFlag = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
                    } else {
                        layoutFlag = WindowManager.LayoutParams.TYPE_PHONE;
                    }

                    // FIX: היה FLAG_NOT_TOUCHABLE – לכן לחיצה אחת ו-7 לחיצות למצב בעלים לא עבדו בכלל
                    params = new WindowManager.LayoutParams(
                        badgeSize,
                        badgeSize,
                        layoutFlag,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                        PixelFormat.TRANSLUCENT
                    );

                    final SharedPreferences bp = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                    params.gravity = Gravity.TOP | Gravity.LEFT;
                    params.x = bp.getInt(KEY_BADGE_X, dm.widthPixels - badgeSize - margin); // ברירת מחדל: דופן ימין
                    params.y = bp.getInt(KEY_BADGE_Y, (int) (dm.heightPixels * 0.30f));
                    params.x = Math.max(0, Math.min(params.x, dm.widthPixels - badgeSize));
                    params.y = Math.max(0, Math.min(params.y, dm.heightPixels - badgeSize));

                    final ImageView badgeImg = new ImageView(KosherProtectionService.this);
                    applySealImage(KosherProtectionService.this, badgeImg);
                    badgeImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    badgeImg.setAlpha(0.55f);

                    badgeImg.setVisibility(shouldShowBadge(KosherProtectionService.this) ? View.VISIBLE : View.GONE);

                    // גרירה + הצמדה לדופן הקרובה. לחיצה בלי גרירה = לחיצה רגילה (כולל מנגנון 7 הלחיצות)
                    final int touchSlop = (int) (8 * dm.density);
                    badgeImg.setOnTouchListener(new View.OnTouchListener() {
                        private int startX, startY;
                        private float downRawX, downRawY;
                        private boolean dragging;

                        @Override
                        public boolean onTouch(View v, MotionEvent e) {
                            switch (e.getActionMasked()) {
                                case MotionEvent.ACTION_DOWN:
                                    startX = params.x;
                                    startY = params.y;
                                    downRawX = e.getRawX();
                                    downRawY = e.getRawY();
                                    dragging = false;
                                    return true;
                                case MotionEvent.ACTION_MOVE: {
                                    float dx = e.getRawX() - downRawX;
                                    float dy = e.getRawY() - downRawY;
                                    if (!dragging && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                                        dragging = true;
                                    }
                                    if (dragging) {
                                        params.x = Math.max(0, Math.min(startX + (int) dx, dm.widthPixels - badgeSize));
                                        params.y = Math.max(0, Math.min(startY + (int) dy, dm.heightPixels - badgeSize));
                                        try { windowManager.updateViewLayout(v, params); } catch (Throwable ignored) {}
                                    }
                                    return true;
                                }
                                case MotionEvent.ACTION_UP:
                                    if (dragging) {
                                        boolean toRight = params.x + badgeSize / 2 > dm.widthPixels / 2;
                                        params.x = toRight ? dm.widthPixels - badgeSize - margin : margin;
                                        try { windowManager.updateViewLayout(v, params); } catch (Throwable ignored) {}
                                        bp.edit().putInt(KEY_BADGE_X, params.x).putInt(KEY_BADGE_Y, params.y).apply();
                                    } else {
                                        v.performClick();
                                    }
                                    return true;
                                case MotionEvent.ACTION_CANCEL:
                                    return true;
                            }
                            return false;
                        }
                    });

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
