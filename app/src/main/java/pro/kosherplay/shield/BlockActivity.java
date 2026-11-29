package pro.kosherplay.shield;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class BlockActivity extends Activity {
    public static final String PREFS_NAME = "kosher_play_prefs";
    public static final String KEY_BYPASS_UNTIL = "bypass_until";
    /** קוד ישן – משמש רק למעבר עד שהבעלים מגדיר קוד אישי (ראה OwnerPin). */
    public static final String MASTER_PIN = "9801";

    public static boolean isBypassActive(Context ctx) {
        if (ctx == null) return false;
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            long until = prefs.getLong(KEY_BYPASS_UNTIL, 0);
            return System.currentTimeMillis() < until;
        } catch (Throwable t) {
            return false;
        }
    }

    public static long getBypassRemainingMinutes(Context ctx) {
        if (ctx == null) return 0;
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            long until = prefs.getLong(KEY_BYPASS_UNTIL, 0);
            long diff = until - System.currentTimeMillis();
            return diff > 0 ? (diff / (60 * 1000)) + 1 : 0;
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void setBypassMinutes(Context ctx, int minutes) {
        if (ctx == null) return;
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            long until = System.currentTimeMillis() + (long) minutes * 60 * 1000;
            prefs.edit().putLong(KEY_BYPASS_UNTIL, until).commit();
            DeviceOwnerGuard.sync(ctx); // שחרור זמני: התקנות נפתחות לבעלים
        } catch (Throwable ignored) {}
    }

    public static void clearBypass(Context ctx) {
        if (ctx == null) return;
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().remove(KEY_BYPASS_UNTIL).commit();
            DeviceOwnerGuard.sync(ctx); // "נעל כעת": ההגבלות חוזרות מיד
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            getWindow().getDecorView().setSystemUiVisibility(0);
            getWindow().setStatusBarColor(Color.parseColor("#0F172A"));
        }

        // Slate modern background
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0F172A"));
        root.setGravity(Gravity.CENTER);
        root.setPadding(48, 48, 48, 48);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        // Card container
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(40, 44, 40, 44);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(24);
        cardBg.setColor(Color.parseColor("#1E293B"));
        cardBg.setStroke(2, Color.parseColor("#334155"));
        card.setBackground(cardBg);

        // Shield Lock Header
        TextView tvIcon = new TextView(this);
        tvIcon.setText("🛡️ 🔒");
        tvIcon.setTextSize(36);
        tvIcon.setGravity(Gravity.CENTER);
        card.addView(tvIcon);

        // Title
        TextView tvTitle = new TextView(this);
        tvTitle.setText("פעולה מוגנת — מצב בעלים");
        tvTitle.setTextSize(20);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setPadding(0, 16, 0, 8);
        card.addView(tvTitle);

        // Reason subtitle
        String reason = getIntent() != null ? getIntent().getStringExtra("reason") : null;
        if (reason == null || reason.isEmpty()) {
            reason = "פעולה זו מוגנת באמצעות קוד מאסטר של כשר פלאי פלוס.";
        }
        TextView tvReason = new TextView(this);
        tvReason.setText(reason);
        tvReason.setTextSize(14);
        tvReason.setTextColor(Color.parseColor("#94A3B8"));
        tvReason.setGravity(Gravity.CENTER);
        tvReason.setPadding(0, 0, 0, 24);
        card.addView(tvReason);

        // Instructions
        TextView tvPrompt = new TextView(this);
        tvPrompt.setText("הזן קוד מאסטר בעלים לשחרור זמני (30 דק'):");
        tvPrompt.setTextSize(14);
        tvPrompt.setTextColor(Color.parseColor("#E2E8F0"));
        tvPrompt.setPadding(0, 0, 0, 12);
        card.addView(tvPrompt);

        // PIN Input
        final EditText etPin = new EditText(this);
        etPin.setHint("קוד מאסטר");
        etPin.setHintTextColor(Color.parseColor("#64748B"));
        etPin.setTextColor(Color.WHITE);
        etPin.setTextSize(22);
        etPin.setGravity(Gravity.CENTER);
        etPin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        etPin.setPadding(24, 20, 24, 20);

        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setCornerRadius(14);
        inputBg.setColor(Color.parseColor("#0F172A"));
        inputBg.setStroke(2, Color.parseColor("#475569"));
        etPin.setBackground(inputBg);
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        inputParams.setMargins(0, 0, 0, 24);
        etPin.setLayoutParams(inputParams);
        card.addView(etPin);

        // Unlock Button
        Button btnUnlock = new Button(this);
        btnUnlock.setText("🔓 שחרר הגנה ל-30 דקות");
        btnUnlock.setTextSize(15);
        btnUnlock.setTypeface(Typeface.DEFAULT_BOLD);
        btnUnlock.setTextColor(Color.WHITE);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setCornerRadius(14);
        btnBg.setColor(Color.parseColor("#0284C7"));
        btnUnlock.setBackground(btnBg);
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        btnParams.setMargins(0, 0, 0, 12);
        btnUnlock.setLayoutParams(btnParams);

        btnUnlock.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String input = etPin.getText().toString().trim();
                OwnerPin.Result r = OwnerPin.verify(BlockActivity.this, input);
                if (r == OwnerPin.Result.OK) {
                    setBypassMinutes(BlockActivity.this, 30);
                    Toast.makeText(BlockActivity.this, "קוד אומת בהצלחה! הגנות שוחררו ל-30 דקות.", Toast.LENGTH_LONG).show();
                    finish();
                } else {
                    Toast.makeText(BlockActivity.this, OwnerPin.failMessage(BlockActivity.this, r), Toast.LENGTH_SHORT).show();
                    etPin.setText("");
                }
            }
        });
        card.addView(btnUnlock);

        // Home Button
        Button btnHome = new Button(this);
        btnHome.setText("🏠 חזרה למסך הבית");
        btnHome.setTextSize(14);
        btnHome.setTextColor(Color.parseColor("#94A3B8"));
        btnHome.setBackgroundColor(Color.TRANSPARENT);
        btnHome.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goHome();
            }
        });
        card.addView(btnHome);

        root.addView(card);
        setContentView(root);
    }

    private void goHome() {
        Intent homeIntent = new Intent(Intent.ACTION_MAIN);
        homeIntent.addCategory(Intent.CATEGORY_HOME);
        homeIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(homeIntent);
        finish();
    }

    @Override
    public void onBackPressed() {
        goHome();
    }
}

