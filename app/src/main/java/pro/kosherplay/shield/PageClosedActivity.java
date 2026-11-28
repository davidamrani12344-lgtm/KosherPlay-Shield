package pro.kosherplay.shield;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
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

public class PageClosedActivity extends Activity {
    public static final String PREFS_NAME = "kosher_play_prefs";
    public static final String KEY_SHOW_CLOSE_PAGE_POPUP = "show_close_page_popup";
    /** לא בשימוש יותר לבדיקה – הבדיקה עוברת דרך OwnerPin. נשאר כדי לא לשבור קוד אחר. */
    public static final String MASTER_PIN = BlockActivity.MASTER_PIN;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Clean white status bar with dark icons
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            getWindow().setStatusBarColor(Color.WHITE);
        }

        float density = getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        // Top flexible spacer to balance content vertically
        View topSpacer = new View(this);
        LinearLayout.LayoutParams topSpacerParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.3f
        );
        root.addView(topSpacer, topSpacerParams);

        // Content Container
        LinearLayout contentBox = new LinearLayout(this);
        contentBox.setOrientation(LinearLayout.VERTICAL);
        contentBox.setGravity(Gravity.CENTER_HORIZONTAL);
        contentBox.setPadding((int)(28 * density), 0, (int)(28 * density), 0);
        LinearLayout.LayoutParams contentParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        contentBox.setLayoutParams(contentParams);

        // Main Title: "דף זה נסגר"
        TextView tvTitle = new TextView(this);
        tvTitle.setText("דף זה נסגר");
        tvTitle.setTextSize(24);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.parseColor("#4A4A4A"));
        tvTitle.setGravity(Gravity.CENTER);
        contentBox.addView(tvTitle);

        // Subtitle / Reason
        String reason = getIntent() != null ? getIntent().getStringExtra("reason") : null;
        if (reason != null && !reason.trim().isEmpty() && !reason.equals("דף זה נסגר")) {
            TextView tvSubtitle = new TextView(this);
            tvSubtitle.setText(reason);
            tvSubtitle.setTextSize(17);
            tvSubtitle.setTextColor(Color.parseColor("#5A5A5A"));
            tvSubtitle.setGravity(Gravity.CENTER);
            tvSubtitle.setLineSpacing(0, 1.25f);
            LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            subParams.setMargins(0, (int)(10 * density), 0, 0);
            tvSubtitle.setLayoutParams(subParams);
            contentBox.addView(tvSubtitle);
        }

        // Space before support prompt
        View midSpace1 = new View(this);
        LinearLayout.LayoutParams ms1Params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (int)(44 * density)
        );
        contentBox.addView(midSpace1, ms1Params);

        // "קוד לפניה לתמיכה:"
        TextView tvSupportPrompt = new TextView(this);
        tvSupportPrompt.setText("קוד לפניה לתמיכה:");
        tvSupportPrompt.setTextSize(21);
        tvSupportPrompt.setTypeface(Typeface.DEFAULT_BOLD);
        tvSupportPrompt.setTextColor(Color.parseColor("#555555"));
        tvSupportPrompt.setGravity(Gravity.CENTER);
        contentBox.addView(tvSupportPrompt);

        // Support Code: "4137"
        String supportCode = getIntent() != null && getIntent().getStringExtra("support_code") != null
            ? getIntent().getStringExtra("support_code") : "4137";
        final TextView tvSupportCode = new TextView(this);
        tvSupportCode.setText(supportCode);
        tvSupportCode.setTextSize(16);
        tvSupportCode.setTextColor(Color.parseColor("#8A8A8A"));
        tvSupportCode.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams scParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        scParams.setMargins(0, (int)(14 * density), 0, (int)(18 * density));
        tvSupportCode.setLayoutParams(scParams);

        // Long click on support code opens master PIN dialog for the owner
        tvSupportCode.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                promptMasterPin();
                return true;
            }
        });
        contentBox.addView(tvSupportCode);

        // "סגירה" Button (#5BBFDC)
        Button btnClose = new Button(this);
        btnClose.setText("סגירה");
        btnClose.setTextSize(18);
        btnClose.setTypeface(Typeface.DEFAULT_BOLD);
        btnClose.setTextColor(Color.WHITE);

        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(Color.parseColor("#5BBFDC"));
        btnBg.setCornerRadius(10 * density);
        btnClose.setBackground(btnBg);

        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (int)(50 * density)
        );
        btnClose.setLayoutParams(btnParams);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goHome();
            }
        });
        contentBox.addView(btnClose);

        // בקשת פתיחת אפליקציה (תכונה מתקדמת) – רק לאפליקציות רגילות ודפדפנים
        final String blockedPkg = getIntent() != null ? getIntent().getStringExtra("blocked_pkg") : null;
        if (blockedPkg != null && FeatureFlags.isOn(this, FeatureFlags.UNLOCK_REQUEST)) {
            Button btnUnlock = new Button(this);
            btnUnlock.setText("🔓 בקשת אישור / יש לי קוד");
            btnUnlock.setTextSize(15);
            btnUnlock.setTextColor(Color.parseColor("#0369A1"));
            btnUnlock.setBackgroundColor(Color.TRANSPARENT);
            LinearLayout.LayoutParams ubParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            ubParams.setMargins(0, (int)(8 * density), 0, 0);
            btnUnlock.setLayoutParams(ubParams);
            btnUnlock.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showUnlockDialog(blockedPkg);
                }
            });
            contentBox.addView(btnUnlock);
        }

        // Small gray hash at the bottom: "5b1c7bd33c42894e"
        String hash = getIntent() != null && getIntent().getStringExtra("hash") != null
            ? getIntent().getStringExtra("hash") : "";
        TextView tvHash = new TextView(this);
        tvHash.setText(hash);
        tvHash.setTextSize(12);
        tvHash.setTextColor(Color.parseColor("#A0A0A0"));
        tvHash.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hashParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        hashParams.setMargins(0, (int)(12 * density), 0, 0);
        tvHash.setLayoutParams(hashParams);
        contentBox.addView(tvHash);

        root.addView(contentBox);

        // Bottom spacer to keep balance
        View bottomSpacer = new View(this);
        LinearLayout.LayoutParams bottomSpacerParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.7f
        );
        root.addView(bottomSpacer, bottomSpacerParams);

        setContentView(root);
    }

    private void promptMasterPin() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("מצב בעלים — שחרור זמני");
        builder.setMessage("הזן קוד מאסטר בעלים לשחרור זמני (30 דקות):");

        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setGravity(Gravity.CENTER);
        builder.setView(input);

        builder.setPositiveButton("שחרר", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                String pin = input.getText().toString().trim();
                OwnerPin.Result r = OwnerPin.verify(PageClosedActivity.this, pin);
                if (r == OwnerPin.Result.OK) {
                    BlockActivity.setBypassMinutes(PageClosedActivity.this, 30);
                    Toast.makeText(PageClosedActivity.this, "הגנות שוחררו ל-30 דקות", Toast.LENGTH_LONG).show();
                    finish();
                } else {
                    Toast.makeText(PageClosedActivity.this, OwnerPin.failMessage(PageClosedActivity.this, r), Toast.LENGTH_SHORT).show();
                }
            }
        });
        builder.setNegativeButton("ביטול", null);
        builder.show();
    }

    private void showUnlockDialog(final String pkg) {
        String appName = pkg;
        try {
            android.content.pm.PackageManager pm = getPackageManager();
            appName = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Throwable ignored) {}

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 16, 48, 0);

        TextView info = new TextView(this);
        info.setText("מסור לבעלים את הפרטים:\nאפליקציה: " + appName + "\nמזהה מכשיר: " + OwnerPin.getDeviceId(this));
        info.setTextIsSelectable(true);
        info.setTextSize(15);
        info.setPadding(0, 0, 0, 16);
        box.addView(info);

        final EditText etCode = new EditText(this);
        etCode.setInputType(InputType.TYPE_CLASS_NUMBER);
        etCode.setGravity(Gravity.CENTER);
        etCode.setHint("קוד אישור (6 ספרות)");
        box.addView(etCode);

        new AlertDialog.Builder(this)
            .setTitle("בקשת פתיחה: " + appName)
            .setView(box)
            .setPositiveButton("פתח", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    UnlockCodes.Mode m = UnlockCodes.verify(PageClosedActivity.this, pkg, etCode.getText().toString());
                    if (m == UnlockCodes.Mode.TEMP_30) {
                        Toast.makeText(PageClosedActivity.this, "האפליקציה נפתחה ל-30 דקות", Toast.LENGTH_LONG).show();
                        openApp(pkg);
                    } else if (m == UnlockCodes.Mode.PERMANENT) {
                        Toast.makeText(PageClosedActivity.this, "האפליקציה אושרה לצמיתות", Toast.LENGTH_LONG).show();
                        openApp(pkg);
                    } else if (OwnerPin.isLocked(PageClosedActivity.this)) {
                        Toast.makeText(PageClosedActivity.this, OwnerPin.failMessage(PageClosedActivity.this, OwnerPin.Result.LOCKED), Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(PageClosedActivity.this, "קוד שגוי", Toast.LENGTH_SHORT).show();
                    }
                }
            })
            .setNegativeButton("ביטול", null)
            .setNeutralButton("שלח בקשה לבעלים", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    sendRequest(pkg);
                }
            })
            .show();
    }

    private void sendRequest(final String pkg) {
        String name = pkg;
        try {
            android.content.pm.PackageManager pm = getPackageManager();
            name = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Throwable ignored) {}
        Toast.makeText(this, "שולח בקשה לבעלים...", Toast.LENGTH_SHORT).show();
        DeviceApi.requestUnlock(this, pkg, name, new DeviceApi.Callback() {
            @Override
            public void done(boolean ok, String status) {
                if (ok) {
                    Toast.makeText(PageClosedActivity.this,
                        "הבקשה נשלחה. כשהבעלים יאשר, הוא יקבל קוד – הקש אותו כאן.", Toast.LENGTH_LONG).show();
                } else if ("not_configured".equals(status)) {
                    Toast.makeText(PageClosedActivity.this,
                        "שליחה אוטומטית לא זמינה. מסור לבעלים את הפרטים ידנית.", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(PageClosedActivity.this,
                        "השליחה נכשלה (אין אינטרנט?). אפשר למסור לבעלים את הפרטים ידנית.", Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void openApp(String pkg) {
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            }
        } catch (Throwable ignored) {}
        finish();
    }

    private void goHome() {
        try {
            Intent homeIntent = new Intent(Intent.ACTION_MAIN);
            homeIntent.addCategory(Intent.CATEGORY_HOME);
            homeIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(homeIntent);
        } catch (Throwable ignored) {}
        finish();
    }

    @Override
    public void onBackPressed() {
        goHome();
    }
}
