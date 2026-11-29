package pro.kosherplay.shield;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class OwnerActivity extends Activity {
    public static final String PREFS_NAME = "kosher_play_prefs";
    public static final String KEY_OWNER_CONFIGURED = "owner_configured";
    public static final String KEY_ALLOWED_PACKAGES = "allowed_packages";
    public static final String KEY_PROTECTION_ENABLED = "protection_enabled";
    public static final String KEY_SHOW_CLOSE_PAGE_POPUP = "show_close_page_popup";

    public static class AppItem {
        public String packageName;
        public String label;
        public Drawable icon;
        public boolean isAllowed;
        public boolean isIron;
        public boolean isLauncherApp;

        public AppItem(String packageName, String label, Drawable icon, boolean isAllowed, boolean isIron, boolean isLauncherApp) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
            this.isAllowed = isAllowed;
            this.isIron = isIron;
            this.isLauncherApp = isLauncherApp;
        }
    }

    private final List<AppItem> allApps = new ArrayList<>();
    private final List<AppItem> displayedApps = new ArrayList<>();
    private AppAdapter adapter;

    private TextView tvCounter;
    private ProgressBar progressBar;
    private ListView listView;
    private EditText etSearch;

    private Switch swMasterProtection;
    private TextView tvMasterStatus;
    private TextView tvBypassStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            getWindow().setStatusBarColor(Color.parseColor("#F1F5F9"));
        }

        // Master PIN Check
        if (!BlockActivity.isBypassActive(this)) {
            showPinVerificationPrompt();
        } else {
            afterUnlock();
        }
    }

    /** אחרי אימות: אם עדיין אין קוד אישי (מכשיר ישן / התקנה חדשה) – חובה להגדיר לפני הכניסה. */
    private void afterUnlock() {
        if (OwnerPin.mustSetNewPin(this)) {
            showSetPinDialog(true);
        } else {
            initOwnerUI();
        }
    }

    private void showPinVerificationPrompt() {
        // הגבלת ניסיונות משותפת לכל המסכים (OwnerPin)
        if (OwnerPin.lockRemainingMinutes(this) > 0) {
            Toast.makeText(this, OwnerPin.failMessage(this, OwnerPin.Result.LOCKED), Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("מצב בעלים — קוד בעלים");
        builder.setMessage("הזן קוד בעלים לכניסה להגדרות ושחרור זמני ל-30 דקות:");
        builder.setCancelable(false);

        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setGravity(Gravity.CENTER);
        input.setHint("קוד בעלים");
        input.setPadding(32, 24, 32, 24);
        builder.setView(input);

        builder.setPositiveButton("כניסה", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                String pin = input.getText().toString().trim();
                OwnerPin.Result r = OwnerPin.verify(OwnerActivity.this, pin);
                if (r == OwnerPin.Result.OK) {
                    BlockActivity.setBypassMinutes(OwnerActivity.this, 30);
                    Toast.makeText(OwnerActivity.this, "קוד אומת בהצלחה! שחרור זמני ל-30 דקות פעיל.", Toast.LENGTH_SHORT).show();
                    afterUnlock();
                } else {
                    Toast.makeText(OwnerActivity.this, OwnerPin.failMessage(OwnerActivity.this, r), Toast.LENGTH_LONG).show();
                    finish();
                }
            }
        });

        builder.setNegativeButton("ביטול", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                finish();
            }
        });

        builder.setNeutralButton("שכחתי קוד", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                showRecoveryDialog();
            }
        });

        builder.show();
    }

    /** שחזור קוד: הלקוח מוסר לתמיכה את מזהה המכשיר ומקבל קוד חד-פעמי של 8 ספרות. עובד גם בלי אינטרנט. */
    private void showRecoveryDialog() {
        final String deviceId = OwnerPin.getDeviceId(this);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 16, 48, 0);

        TextView tvId = new TextView(this);
        tvId.setText(deviceId);
        tvId.setTextSize(20);
        tvId.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvId.setGravity(Gravity.CENTER);
        tvId.setTextIsSelectable(true);
        tvId.setTextDirection(View.TEXT_DIRECTION_LTR);
        tvId.setPadding(0, 8, 0, 16);
        box.addView(tvId);

        final EditText etCode = new EditText(this);
        etCode.setInputType(InputType.TYPE_CLASS_NUMBER);
        etCode.setGravity(Gravity.CENTER);
        etCode.setHint("קוד שחזור (8 ספרות)");
        box.addView(etCode);

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("שחזור קוד בעלים");
        builder.setMessage("פנה לתמיכה (050-8476477) ומסור את מזהה המכשיר. תקבל קוד שחזור חד-פעמי:");
        builder.setView(box);
        builder.setCancelable(false);
        builder.setPositiveButton("אמת", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                OwnerPin.Result r = OwnerPin.verifyRecovery(OwnerActivity.this, etCode.getText().toString());
                if (r == OwnerPin.Result.OK) {
                    BlockActivity.setBypassMinutes(OwnerActivity.this, 30);
                    Toast.makeText(OwnerActivity.this, "קוד שחזור אומת. הגדר עכשיו קוד בעלים חדש.", Toast.LENGTH_LONG).show();
                    showSetPinDialog(true);
                } else {
                    Toast.makeText(OwnerActivity.this, OwnerPin.failMessage(OwnerActivity.this, r), Toast.LENGTH_LONG).show();
                    finish();
                }
            }
        });
        builder.setNegativeButton("ביטול", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                finish();
            }
        });
        builder.show();
    }

    /**
     * הגדרת / שינוי קוד בעלים אישי (סעיף 2).
     * forced=true – הגדרה ראשונה חובה (אי אפשר להיכנס בלי). forced=false – שינוי מתוך מסך הבעלים.
     */
    private void showSetPinDialog(final boolean forced) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 16, 48, 0);

        final EditText etNew = new EditText(this);
        etNew.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        etNew.setGravity(Gravity.CENTER);
        etNew.setHint("קוד חדש (" + OwnerPin.MIN_LEN + "–" + OwnerPin.MAX_LEN + " ספרות)");
        box.addView(etNew);

        final EditText etConfirm = new EditText(this);
        etConfirm.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        etConfirm.setGravity(Gravity.CENTER);
        etConfirm.setHint("הקלד שוב את הקוד");
        box.addView(etConfirm);

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(forced ? "הגדרת קוד בעלים אישי" : "שינוי קוד בעלים");
        builder.setMessage(forced
            ? "לאבטחת המכשיר יש להגדיר קוד בעלים אישי. הקוד הישן יפסיק לעבוד. שמור את הקוד במקום בטוח."
            : "הזן קוד בעלים חדש:");
        builder.setView(box);
        builder.setCancelable(false);
        builder.setPositiveButton("שמור", null); // נדרס למטה כדי שהחלון לא ייסגר בשגיאה
        builder.setNegativeButton("ביטול", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                if (forced) {
                    Toast.makeText(OwnerActivity.this, "חובה להגדיר קוד אישי כדי להיכנס למצב בעלים", Toast.LENGTH_LONG).show();
                    finish();
                }
            }
        });

        final AlertDialog dialog = builder.create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override
            public void onShow(DialogInterface d) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        String a = etNew.getText().toString().trim();
                        String b = etConfirm.getText().toString().trim();
                        if (!OwnerPin.isValidFormat(a)) {
                            etNew.setError("הקוד חייב להיות " + OwnerPin.MIN_LEN + "–" + OwnerPin.MAX_LEN + " ספרות");
                            return;
                        }
                        if (OwnerPin.isTooWeak(a)) {
                            etNew.setError("קוד חלש מדי (ספרות זהות, רצף או הקוד הישן)");
                            return;
                        }
                        if (!a.equals(b)) {
                            etConfirm.setError("הקודים לא תואמים");
                            return;
                        }
                        if (!OwnerPin.setPin(OwnerActivity.this, a)) {
                            Toast.makeText(OwnerActivity.this, "שגיאה בשמירת הקוד, נסה שוב", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Toast.makeText(OwnerActivity.this, "קוד הבעלים נשמר בהצלחה", Toast.LENGTH_LONG).show();
                        dialog.dismiss();
                        if (forced) initOwnerUI();
                    }
                });
            }
        });
        dialog.show();
    }

    private void initOwnerUI() {
        // Build clean native RTL UI layout
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F1F5F9"));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        // Header container
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(32, 28, 32, 20);
        header.setBackgroundColor(Color.WHITE);

        // Top bar with title and back
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("מצב בעלים — כשר פלאי פלוס");
        tvTitle.setTextSize(18);
        tvTitle.setTextColor(Color.parseColor("#0F172A"));
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        tvTitle.setLayoutParams(titleParams);
        topBar.addView(tvTitle);

        Button btnLockNow = new Button(this);
        btnLockNow.setText("🔒 נעל כעת");
        btnLockNow.setTextSize(12);
        btnLockNow.setTextColor(Color.parseColor("#DC2626"));
        btnLockNow.setBackgroundColor(Color.TRANSPARENT);
        btnLockNow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                BlockActivity.clearBypass(OwnerActivity.this);
                Toast.makeText(OwnerActivity.this, "השחרור הזמני בוטל — המכשיר נעול מחדש", Toast.LENGTH_SHORT).show();
                finish();
            }
        });
        topBar.addView(btnLockNow);

        Button btnChangePin = new Button(this);
        btnChangePin.setText("🔑 שנה קוד");
        btnChangePin.setTextSize(12);
        btnChangePin.setTextColor(Color.parseColor("#0284C7"));
        btnChangePin.setBackgroundColor(Color.TRANSPARENT);
        btnChangePin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSetPinDialog(false);
            }
        });
        topBar.addView(btnChangePin);

        Button btnClose = new Button(this);
        btnClose.setText("✕ סגור");
        btnClose.setTextSize(13);
        btnClose.setTextColor(Color.parseColor("#64748B"));
        btnClose.setBackgroundColor(Color.TRANSPARENT);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveSettings(false);
                finish();
            }
        });
        topBar.addView(btnClose);
        header.addView(topBar);

        // Bypass Banner Card
        LinearLayout bypassBanner = new LinearLayout(this);
        bypassBanner.setOrientation(LinearLayout.HORIZONTAL);
        bypassBanner.setGravity(Gravity.CENTER_VERTICAL);
        bypassBanner.setPadding(20, 12, 20, 12);
        LinearLayout.LayoutParams bypassParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        bypassParams.setMargins(0, 10, 0, 4);
        bypassBanner.setLayoutParams(bypassParams);

        GradientDrawable bypassBg = new GradientDrawable();
        bypassBg.setCornerRadius(10);
        bypassBg.setColor(Color.parseColor("#EFF6FF"));
        bypassBg.setStroke(1, Color.parseColor("#93C5FD"));
        bypassBanner.setBackground(bypassBg);

        tvBypassStatus = new TextView(this);
        long mins = BlockActivity.getBypassRemainingMinutes(this);
        tvBypassStatus.setText("🔓 שחרור זמני פעיל לעוד " + (mins > 0 ? mins : 30) + " דקות (התקנות והגדרות פתוחות)");
        tvBypassStatus.setTextSize(12);
        tvBypassStatus.setTextColor(Color.parseColor("#1D4ED8"));
        bypassBanner.addView(tvBypassStatus);
        header.addView(bypassBanner);

        // ⚙️ תכונות מתקדמות – מתג לכל תכונה (לבקשת מנהל החברה)
        Button btnFeatures = new Button(this);
        btnFeatures.setText("⚙️ תכונות מתקדמות — הפעלה וכיבוי");
        btnFeatures.setTextSize(14);
        btnFeatures.setTypeface(Typeface.DEFAULT_BOLD);
        btnFeatures.setTextColor(Color.WHITE);
        GradientDrawable featBg = new GradientDrawable();
        featBg.setCornerRadius(14);
        featBg.setColor(Color.parseColor("#0F172A"));
        btnFeatures.setBackground(featBg);
        LinearLayout.LayoutParams featParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        featParams.setMargins(0, 8, 0, 4);
        btnFeatures.setLayoutParams(featParams);
        btnFeatures.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAdvancedFeaturesDialog();
            }
        });
        header.addView(btnFeatures);

        // 🤖 עוזר חכם – השרת מאשר רק את המכשיר של בעל האפליקציה
        Button btnAssistant = new Button(this);
        btnAssistant.setText("🤖 עוזר חכם");
        btnAssistant.setTextSize(14);
        btnAssistant.setTypeface(Typeface.DEFAULT_BOLD);
        btnAssistant.setTextColor(Color.parseColor("#0F172A"));
        GradientDrawable asBg = new GradientDrawable();
        asBg.setCornerRadius(14);
        asBg.setColor(Color.parseColor("#E0F2FE"));
        btnAssistant.setBackground(asBg);
        LinearLayout.LayoutParams asParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        asParams.setMargins(0, 4, 0, 4);
        btnAssistant.setLayoutParams(asParams);
        btnAssistant.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(OwnerActivity.this, AssistantActivity.class));
            }
        });
        header.addView(btnAssistant);

        // Master Protection Card
        final SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean isMasterOn = prefs.getBoolean(KEY_PROTECTION_ENABLED, true);

        LinearLayout masterCard = new LinearLayout(this);
        masterCard.setOrientation(LinearLayout.HORIZONTAL);
        masterCard.setGravity(Gravity.CENTER_VERTICAL);
        masterCard.setPadding(24, 20, 24, 20);
        LinearLayout.LayoutParams masterCardParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        masterCardParams.setMargins(0, 10, 0, 8);
        masterCard.setLayoutParams(masterCardParams);

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(16);
        cardBg.setColor(Color.parseColor("#F8FAFC"));
        cardBg.setStroke(2, Color.parseColor("#CBD5E1"));
        masterCard.setBackground(cardBg);

        LinearLayout masterTextCol = new LinearLayout(this);
        masterTextCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mtcParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        masterTextCol.setLayoutParams(mtcParams);

        TextView tvMasterTitle = new TextView(this);
        tvMasterTitle.setText("מצב הגנה ראשי");
        tvMasterTitle.setTextSize(16);
        tvMasterTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvMasterTitle.setTextColor(Color.parseColor("#0F172A"));
        masterTextCol.addView(tvMasterTitle);

        tvMasterStatus = new TextView(this);
        tvMasterStatus.setTextSize(12);
        updateMasterStatusText(isMasterOn);
        masterTextCol.addView(tvMasterStatus);

        masterCard.addView(masterTextCol);

        swMasterProtection = new Switch(this);
        swMasterProtection.setChecked(isMasterOn);
        swMasterProtection.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                prefs.edit().putBoolean(KEY_PROTECTION_ENABLED, isChecked).apply();
                KosherProtectionService.onProtectionToggled(OwnerActivity.this, isChecked);
                updateMasterStatusText(isChecked);
                Toast.makeText(OwnerActivity.this, isChecked ? "מצב הגנה הופעל" : "מצב הגנה כבוי — כל האפליקציות פתוחות", Toast.LENGTH_SHORT).show();
            }
        });
        masterCard.addView(swMasterProtection);
        header.addView(masterCard);

        // Close Page Popup Switch Card
        boolean isPopupOn = prefs.getBoolean(KEY_SHOW_CLOSE_PAGE_POPUP, true);

        LinearLayout popupCard = new LinearLayout(this);
        popupCard.setOrientation(LinearLayout.HORIZONTAL);
        popupCard.setGravity(Gravity.CENTER_VERTICAL);
        popupCard.setPadding(24, 18, 24, 18);
        LinearLayout.LayoutParams popupCardParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        popupCardParams.setMargins(0, 4, 0, 8);
        popupCard.setLayoutParams(popupCardParams);

        GradientDrawable popupCardBg = new GradientDrawable();
        popupCardBg.setCornerRadius(16);
        popupCardBg.setColor(Color.parseColor("#F8FAFC"));
        popupCardBg.setStroke(2, Color.parseColor("#CBD5E1"));
        popupCard.setBackground(popupCardBg);

        LinearLayout popupTextCol = new LinearLayout(this);
        popupTextCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ptcParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        popupTextCol.setLayoutParams(ptcParams);

        TextView tvPopupTitle = new TextView(this);
        tvPopupTitle.setText("הצגת חלונית סגירת דף");
        tvPopupTitle.setTextSize(16);
        tvPopupTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvPopupTitle.setTextColor(Color.parseColor("#0F172A"));
        popupTextCol.addView(tvPopupTitle);

        final TextView tvPopupStatus = new TextView(this);
        tvPopupStatus.setTextSize(12);
        tvPopupStatus.setText(isPopupOn ? "פעיל — חלונית 'דף זה נסגר' קופצת בעת חסימה" : "כבוי — סגירת דפים מתבצעת בשקט ללא חלונית");
        tvPopupStatus.setTextColor(isPopupOn ? Color.parseColor("#059669") : Color.parseColor("#DC2626"));
        popupTextCol.addView(tvPopupStatus);

        popupCard.addView(popupTextCol);

        Switch swClosePagePopup = new Switch(this);
        swClosePagePopup.setChecked(isPopupOn);
        swClosePagePopup.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                prefs.edit().putBoolean(KEY_SHOW_CLOSE_PAGE_POPUP, isChecked).apply();
                tvPopupStatus.setText(isChecked ? "פעיל — חלונית 'דף זה נסגר' קופצת בעת חסימה" : "כבוי — סגירת דפים מתבצעת בשקט ללא חלונית");
                tvPopupStatus.setTextColor(isChecked ? Color.parseColor("#059669") : Color.parseColor("#DC2626"));
                Toast.makeText(OwnerActivity.this, isChecked ? "הצגת חלונית סגירת דף הופעלה" : "סגירת דפים תתבצע בשקט", Toast.LENGTH_SHORT).show();
            }
        });
        popupCard.addView(swClosePagePopup);
        header.addView(popupCard);

        // Floating badge on/off (סעיף 5)
        boolean isBadgeOn = !prefs.getBoolean(KosherProtectionService.KEY_BADGE_HIDDEN, false);
        LinearLayout badgeCard = new LinearLayout(this);
        badgeCard.setOrientation(LinearLayout.HORIZONTAL);
        badgeCard.setGravity(Gravity.CENTER_VERTICAL);
        badgeCard.setPadding(24, 18, 24, 18);
        LinearLayout.LayoutParams badgeCardParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        badgeCardParams.setMargins(0, 4, 0, 8);
        badgeCard.setLayoutParams(badgeCardParams);
        GradientDrawable badgeCardBg = new GradientDrawable();
        badgeCardBg.setCornerRadius(16);
        badgeCardBg.setColor(Color.parseColor("#F8FAFC"));
        badgeCardBg.setStroke(2, Color.parseColor("#CBD5E1"));
        badgeCard.setBackground(badgeCardBg);

        LinearLayout badgeTextCol = new LinearLayout(this);
        badgeTextCol.setOrientation(LinearLayout.VERTICAL);
        badgeTextCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        TextView tvBadgeTitle = new TextView(this);
        tvBadgeTitle.setText("סמל צף \"מגן כשר\"");
        tvBadgeTitle.setTextSize(16);
        tvBadgeTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvBadgeTitle.setTextColor(Color.parseColor("#0F172A"));
        badgeTextCol.addView(tvBadgeTitle);
        final TextView tvBadgeStatus = new TextView(this);
        tvBadgeStatus.setTextSize(12);
        tvBadgeStatus.setText(isBadgeOn ? "מוצג על המסך" : "מוסתר — ההגנה ממשיכה לפעול ברקע");
        tvBadgeStatus.setTextColor(isBadgeOn ? Color.parseColor("#059669") : Color.parseColor("#64748B"));
        badgeTextCol.addView(tvBadgeStatus);
        badgeCard.addView(badgeTextCol);

        Switch swBadge = new Switch(this);
        swBadge.setChecked(isBadgeOn);
        swBadge.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                prefs.edit().putBoolean(KosherProtectionService.KEY_BADGE_HIDDEN, !isChecked).apply();
                KosherProtectionService.setBadgeVisibility(true);
                tvBadgeStatus.setText(isChecked ? "מוצג על המסך" : "מוסתר — ההגנה ממשיכה לפעול ברקע");
                tvBadgeStatus.setTextColor(isChecked ? Color.parseColor("#059669") : Color.parseColor("#64748B"));
            }
        });
        badgeCard.addView(swBadge);
        header.addView(badgeCard);

        tvCounter = new TextView(this);
        tvCounter.setText("טוען אפליקציות וסמלים...");
        tvCounter.setTextSize(13);
        tvCounter.setTextColor(Color.parseColor("#0284C7"));
        tvCounter.setPadding(0, 6, 0, 0);
        header.addView(tvCounter);

        // Search Bar
        etSearch = new EditText(this);
        etSearch.setHint("🔍 חיפוש אפליקציה לפי שם או חבילה...");
        etSearch.setTextSize(14);
        etSearch.setPadding(24, 18, 24, 18);
        GradientDrawable searchBg = new GradientDrawable();
        searchBg.setCornerRadius(12);
        searchBg.setColor(Color.parseColor("#F1F5F9"));
        searchBg.setStroke(1, Color.parseColor("#E2E8F0"));
        etSearch.setBackground(searchBg);
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        searchParams.setMargins(0, 12, 0, 0);
        etSearch.setLayoutParams(searchParams);
        header.addView(etSearch);

        // Action Buttons Row (Allow All, Block All, Save)
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, 14, 0, 0);

        Button btnAllowAll = new Button(this);
        btnAllowAll.setText("פתח הכל");
        btnAllowAll.setTextSize(13);
        btnAllowAll.setBackgroundColor(Color.parseColor("#E2E8F0"));
        btnAllowAll.setTextColor(Color.parseColor("#1E293B"));
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        p1.setMargins(0, 0, 8, 0);
        btnAllowAll.setLayoutParams(p1);

        Button btnBlockAll = new Button(this);
        btnBlockAll.setText("נעל הכל");
        btnBlockAll.setTextSize(13);
        btnBlockAll.setBackgroundColor(Color.parseColor("#FEE2E2"));
        btnBlockAll.setTextColor(Color.parseColor("#991B1B"));
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        p2.setMargins(8, 0, 8, 0);
        btnBlockAll.setLayoutParams(p2);

        Button btnSave = new Button(this);
        btnSave.setText("שמור שינויים");
        btnSave.setTextSize(13);
        btnSave.setBackgroundColor(Color.parseColor("#0284C7"));
        btnSave.setTextColor(Color.WHITE);
        btnSave.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f);
        p3.setMargins(8, 0, 0, 0);
        btnSave.setLayoutParams(p3);

        btnRow.addView(btnAllowAll);
        btnRow.addView(btnBlockAll);
        btnRow.addView(btnSave);
        header.addView(btnRow);

        root.addView(header);

        // Progress bar
        progressBar = new ProgressBar(this);
        progressBar.setPadding(0, 48, 0, 48);
        root.addView(progressBar);

        // Apps List
        listView = new ListView(this);
        listView.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
        listView.setDivider(new GradientDrawable());
        listView.setDividerHeight(1);
        adapter = new AppAdapter();
        listView.setAdapter(adapter);
        root.addView(listView);

        setContentView(root);

        // Button Click Listeners
        btnAllowAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (AppItem item : allApps) {
                    item.isAllowed = true;
                }
                adapter.notifyDataSetChanged();
                updateCounter();
                saveSettings(false);
            }
        });

        btnBlockAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (AppItem item : allApps) {
                    if (!item.isIron) {
                        item.isAllowed = false;
                    }
                }
                adapter.notifyDataSetChanged();
                updateCounter();
                saveSettings(false);
            }
        });

        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveSettings(true);
            }
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterList(s != null ? s.toString() : "");
            }
            @Override
            public void afterTextChanged(Editable s) {}
        });

        // Load Apps Asynchronously
        loadInstalledApps();
    }

    // ===================== תכונות מתקדמות =====================
    private void showAdvancedFeaturesDialog() {
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(32, 16, 32, 16);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.addView(list);

        addFeatureRow(list, FeatureFlags.KOSHER_WHATSAPP, "וואטסאפ כשר",
            "חוסם סטטוסים, ערוצים ועדכונים. הצ'אטים נשארים פתוחים.", true);
        addFeatureRow(list, FeatureFlags.TIME_LIMITS, "הגבלות זמן",
            "מחוץ לשעות שנבחרו נפתחים רק שעון, אנשי קשר, הודעות ומחשבון.", true);

        // כפתור בחירת שעות
        final Button btnHours = new Button(this);
        btnHours.setText("🕒 שעות מותרות: " + FeatureFlags.fmt(FeatureFlags.getStart(this))
            + "–" + FeatureFlags.fmt(FeatureFlags.getEnd(this)));
        btnHours.setTextSize(13);
        btnHours.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickHours(btnHours);
            }
        });
        list.addView(btnHours);

        addFeatureRow(list, FeatureFlags.TAMPER_ALERTS, "התראות על ניסיונות עקיפה",
            "הודעה לבעלים בוואטסאפ: ניסיון התקנה, אפשרויות מפתחים, איפוס, כיבוי נגישות, 5 קודים שגויים.", true);
        addFeatureRow(list, FeatureFlags.UNLOCK_REQUEST, "בקשת פתיחת אפליקציה",
            "במסך החסימה: \"בקשת אישור / יש לי קוד\". הבעלים מקבל קוד ומוסר אותו.", true);
        addFeatureRow(list, FeatureFlags.KOSHER_BROWSER, "דפדפן כשר",
            "פותח רק אתרים מרשימה מאושרת. מופיע במסך האפליקציות כשהוא מופעל.", true);

        Button btnSites = new Button(this);
        btnSites.setText("🌐 אתרים מאושרים — הוספה והסרה");
        btnSites.setTextSize(13);
        btnSites.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSitesDialog();
            }
        });
        list.addView(btnSites);
        addFeatureRow(list, FeatureFlags.REMOTE_PANEL, "פאנל ניהול מרחוק",
            "ניהול הטלפון מהטלפון של הבעלים.", false);
        final boolean isOwner = DeviceOwnerGuard.isDeviceOwner(this);
        addFeatureRow(list, FeatureFlags.DEVICE_OWNER, "הגנת Device Owner",
            isOwner ? "פעיל במכשיר הזה: חוסם מצב בטוח, איפוס, התקנות, הסרה, אפשרויות מפתחים ושינוי שעה – ברמת המערכת."
                    : "המכשיר לא מוגדר כ-Device Owner (מוגדר בחנות אחרי איפוס). כרגע אין לזה השפעה.", true);
        if (isOwner) {
            Button btnRemoveOwner = new Button(this);
            btnRemoveOwner.setText("⚠️ הסרת הגנת Device Owner מהמכשיר");
            btnRemoveOwner.setTextSize(12);
            btnRemoveOwner.setTextColor(Color.parseColor("#B91C1C"));
            btnRemoveOwner.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    new AlertDialog.Builder(OwnerActivity.this)
                        .setTitle("להסיר את הגנת Device Owner?")
                        .setMessage("אחרי ההסרה אפשר יהיה לאפס את המכשיר, להיכנס למצב בטוח ולהסיר את האפליקציה. "
                            + "כדי להחזיר את ההגנה צריך איפוס והגדרה מחדש בחנות.")
                        .setPositiveButton("הסר", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                boolean ok = DeviceOwnerGuard.removeDeviceOwner(OwnerActivity.this);
                                Toast.makeText(OwnerActivity.this, ok ? "הגנת Device Owner הוסרה" : "ההסרה נכשלה", Toast.LENGTH_LONG).show();
                            }
                        })
                        .setNegativeButton("ביטול", null)
                        .show();
                }
            });
            list.addView(btnRemoveOwner);
        }

        new AlertDialog.Builder(this)
            .setTitle("תכונות מתקדמות")
            .setView(scroll)
            .setPositiveButton("סגור", null)
            .show();
    }

    /** שורה עם מתג. built=false → מוצג "בקרוב" והמתג נעול. */
    private void addFeatureRow(LinearLayout parent, final String key, String title, String desc, boolean built) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(8, 18, 8, 18);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView tvT = new TextView(this);
        tvT.setText(built ? title : title + "  (בקרוב)");
        tvT.setTextSize(15);
        tvT.setTypeface(Typeface.DEFAULT_BOLD);
        tvT.setTextColor(Color.parseColor(built ? "#0F172A" : "#94A3B8"));
        col.addView(tvT);

        TextView tvD = new TextView(this);
        tvD.setText(desc);
        tvD.setTextSize(12);
        tvD.setTextColor(Color.parseColor("#64748B"));
        col.addView(tvD);
        row.addView(col);

        Switch sw = new Switch(this);
        sw.setChecked(built && FeatureFlags.isOn(this, key));
        sw.setEnabled(built);
        if (built) {
            sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton b, boolean on) {
                    FeatureFlags.set(OwnerActivity.this, key, on);
                    if (FeatureFlags.KOSHER_BROWSER.equals(key)) {
                        BrowserWhitelist.applyComponent(OwnerActivity.this, on);
                    }
                    if (FeatureFlags.DEVICE_OWNER.equals(key)) {
                        DeviceOwnerGuard.sync(OwnerActivity.this);
                    }
                    Toast.makeText(OwnerActivity.this, on ? "התכונה הופעלה" : "התכונה כובתה", Toast.LENGTH_SHORT).show();
                }
            });
        }
        row.addView(sw);
        parent.addView(row);
    }

    private void showSitesDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 16, 40, 0);

        TextView tvDefaults = new TextView(this);
        tvDefaults.setText("כלולים תמיד: " + BrowserWhitelist.DEFAULT_SITES.length
            + " אתרים של ממשלה, קופות חולים, בנקים ותחבורה.\nאתרים שהוספת (לחיצה על אתר מסירה אותו):");
        tvDefaults.setTextSize(13);
        tvDefaults.setPadding(0, 0, 0, 12);
        box.addView(tvDefaults);

        final LinearLayout ownerList = new LinearLayout(this);
        ownerList.setOrientation(LinearLayout.VERTICAL);
        box.addView(ownerList);

        final EditText etSite = new EditText(this);
        etSite.setHint("למשל: example.co.il");
        etSite.setSingleLine(true);
        etSite.setTextDirection(View.TEXT_DIRECTION_LTR);
        box.addView(etSite);

        final Runnable[] refresh = new Runnable[1];
        refresh[0] = new Runnable() {
            @Override
            public void run() {
                ownerList.removeAllViews();
                List<String> sites = BrowserWhitelist.ownerSites(OwnerActivity.this);
                if (sites.isEmpty()) {
                    TextView none = new TextView(OwnerActivity.this);
                    none.setText("(עדיין לא נוספו אתרים)");
                    none.setTextColor(Color.parseColor("#94A3B8"));
                    ownerList.addView(none);
                }
                for (final String d : sites) {
                    Button b = new Button(OwnerActivity.this);
                    b.setText("✕  " + d);
                    b.setAllCaps(false);
                    b.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            BrowserWhitelist.removeOwnerSite(OwnerActivity.this, d);
                            refresh[0].run();
                        }
                    });
                    ownerList.addView(b);
                }
            }
        };
        refresh[0].run();

        final AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("אתרים מאושרים לדפדפן הכשר")
            .setView(box)
            .setPositiveButton("הוסף", null)
            .setNegativeButton("סגור", null)
            .create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override
            public void onShow(DialogInterface d) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (BrowserWhitelist.addOwnerSite(OwnerActivity.this, etSite.getText().toString())) {
                            etSite.setText("");
                            refresh[0].run();
                        } else {
                            etSite.setError("כתובת לא תקינה");
                        }
                    }
                });
            }
        });
        dialog.show();
    }

    private void pickHours(final Button btnHours) {
        final int curStart = FeatureFlags.getStart(this);
        final int curEnd = FeatureFlags.getEnd(this);
        new android.app.TimePickerDialog(this, new android.app.TimePickerDialog.OnTimeSetListener() {
            @Override
            public void onTimeSet(android.widget.TimePicker tp, int h1, int m1) {
                final int start = h1 * 60 + m1;
                new android.app.TimePickerDialog(OwnerActivity.this, new android.app.TimePickerDialog.OnTimeSetListener() {
                    @Override
                    public void onTimeSet(android.widget.TimePicker tp2, int h2, int m2) {
                        int end = h2 * 60 + m2;
                        if (end == start) {
                            Toast.makeText(OwnerActivity.this, "שעת התחלה וסיום לא יכולות להיות זהות", Toast.LENGTH_LONG).show();
                            return;
                        }
                        FeatureFlags.setWindow(OwnerActivity.this, start, end);
                        btnHours.setText("🕒 שעות מותרות: " + FeatureFlags.fmt(start) + "–" + FeatureFlags.fmt(end));
                    }
                }, curEnd / 60, curEnd % 60, true) {{ setTitle("שעת סיום"); }}.show();
            }
        }, curStart / 60, curStart % 60, true) {{ setTitle("שעת התחלה"); }}.show();
    }

    private void updateMasterStatusText(boolean isMasterOn) {
        if (isMasterOn) {
            tvMasterStatus.setText("פעיל — הגנות מערכת ונעילת אפליקציות מבצעיות");
            tvMasterStatus.setTextColor(Color.parseColor("#059669"));
        } else {
            tvMasterStatus.setText("מושבת — כל האפליקציות פתוחות");
            tvMasterStatus.setTextColor(Color.parseColor("#DC2626"));
        }
    }

    private void filterList(String query) {
        displayedApps.clear();
        String q = query.trim().toLowerCase();
        for (AppItem item : allApps) {
            if (q.isEmpty() || item.label.toLowerCase().contains(q) || item.packageName.toLowerCase().contains(q)) {
                displayedApps.add(item);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void updateCounter() {
        int allowed = 0;
        int blocked = 0;
        for (AppItem item : allApps) {
            if (item.isAllowed) allowed++;
            else blocked++;
        }
        tvCounter.setText("אפליקציות פתוחות: " + allowed + " | נעולות: " + blocked + " (סה״כ " + allApps.size() + ")");
    }

    private void saveSettings(boolean showToast) {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Set<String> allowedSet = new HashSet<>();
        for (AppItem item : allApps) {
            if (item.isAllowed) {
                allowedSet.add(item.packageName);
            }
        }

        prefs.edit()
             .putBoolean(KEY_OWNER_CONFIGURED, true)
             .putStringSet(KEY_ALLOWED_PACKAGES, allowedSet)
             .apply();

        if (showToast) {
            Toast.makeText(this, "הגדרות נשמרו בהצלחה! (" + allowedSet.size() + " אפליקציות פתוחות)", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (!allApps.isEmpty()) {
            saveSettings(false);
        }
    }

    private void loadInstalledApps() {
        new AsyncTask<Void, Void, List<AppItem>>() {
            @Override
            protected List<AppItem> doInBackground(Void... voids) {
                PackageManager pm = getPackageManager();
                SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                boolean isOwnerConfigured = prefs.getBoolean(KEY_OWNER_CONFIGURED, false);
                Set<String> savedAllowed = prefs.getStringSet(KEY_ALLOWED_PACKAGES, null);

                // 1. Get launcher apps
                Intent launcherIntent = new Intent(Intent.ACTION_MAIN, null);
                launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> launcherApps = pm.queryIntentActivities(launcherIntent, 0);
                Map<String, ResolveInfo> launcherMap = new HashMap<>();
                for (ResolveInfo ri : launcherApps) {
                    if (ri.activityInfo != null) {
                        launcherMap.put(ri.activityInfo.packageName, ri);
                    }
                }

                // 2. Get all installed packages
                List<PackageInfo> pkgList = pm.getInstalledPackages(0);
                List<AppItem> result = new ArrayList<>();
                Set<String> seenPackages = new HashSet<>();

                for (PackageInfo pi : pkgList) {
                    String pkg = pi.packageName;
                    if (seenPackages.contains(pkg)) continue;
                    seenPackages.add(pkg);

                    boolean isLauncherApp = launcherMap.containsKey(pkg);
                    CharSequence labelChar = null;
                    Drawable icon = null;

                    if (isLauncherApp) {
                        ResolveInfo ri = launcherMap.get(pkg);
                        try {
                            labelChar = ri.loadLabel(pm);
                            icon = ri.loadIcon(pm);
                        } catch (Throwable ignored) {}
                    }

                    if (labelChar == null && pi.applicationInfo != null) {
                        try {
                            labelChar = pi.applicationInfo.loadLabel(pm);
                        } catch (Throwable ignored) {}
                    }
                    if (icon == null && pi.applicationInfo != null) {
                        try {
                            icon = pi.applicationInfo.loadIcon(pm);
                        } catch (Throwable ignored) {}
                    }
                    if (icon == null) {
                        icon = pm.getDefaultActivityIcon();
                    }

                    String label = labelChar != null ? labelChar.toString() : pkg;
                    boolean isIron = KosherAccessibilityService.isIronExclusion(pkg);
                    boolean isAllowed;
                    if (isIron) {
                        isAllowed = true;
                    } else if (savedAllowed != null) {
                        isAllowed = savedAllowed.contains(pkg);
                    } else {
                        isAllowed = KosherAccessibilityService.isDefaultAllowed(pkg); // Default Deny + basic tools
                    }

                    result.add(new AppItem(pkg, label, icon, isAllowed, isIron, isLauncherApp));
                }

                Collections.sort(result, new Comparator<AppItem>() {
                    @Override
                    public int compare(AppItem o1, AppItem o2) {
                        if (o1.isIron != o2.isIron) {
                            return o1.isIron ? 1 : -1;
                        }
                        if (o1.isLauncherApp != o2.isLauncherApp) {
                            return o1.isLauncherApp ? -1 : 1;
                        }
                        return o1.label.compareToIgnoreCase(o2.label);
                    }
                });

                return result;
            }

            @Override
            protected void onPostExecute(List<AppItem> items) {
                progressBar.setVisibility(View.GONE);
                allApps.clear();
                allApps.addAll(items);
                displayedApps.clear();
                displayedApps.addAll(items);
                adapter.notifyDataSetChanged();
                updateCounter();
            }
        }.execute();
    }

    private class AppAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return displayedApps.size();
        }

        @Override
        public AppItem getItem(int position) {
            return displayedApps.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final AppItem item = getItem(position);

            LinearLayout row;
            ImageView ivIcon;
            TextView tvName;
            TextView tvStatus;
            TextView tvPkg;
            Switch swAllowed;

            if (convertView == null) {
                row = new LinearLayout(OwnerActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(28, 18, 28, 18);
                row.setBackgroundColor(Color.WHITE);
                row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

                ivIcon = new ImageView(OwnerActivity.this);
                int iconSize = (int) (58 * getResources().getDisplayMetrics().density);
                LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(iconSize, iconSize);
                ivIcon.setLayoutParams(iconParams);
                ivIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                row.addView(ivIcon);

                LinearLayout textCol = new LinearLayout(OwnerActivity.this);
                textCol.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams colParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                colParams.setMargins(20, 0, 20, 0);
                textCol.setLayoutParams(colParams);

                tvName = new TextView(OwnerActivity.this);
                tvName.setTextSize(16);
                tvName.setTextColor(Color.parseColor("#0F172A"));
                tvName.setTypeface(Typeface.DEFAULT_BOLD);
                textCol.addView(tvName);

                tvStatus = new TextView(OwnerActivity.this);
                tvStatus.setTextSize(13);
                tvStatus.setTypeface(Typeface.DEFAULT_BOLD);
                tvStatus.setPadding(0, 2, 0, 2);
                textCol.addView(tvStatus);

                tvPkg = new TextView(OwnerActivity.this);
                tvPkg.setTextSize(11);
                tvPkg.setTextColor(Color.parseColor("#94A3B8"));
                textCol.addView(tvPkg);

                row.addView(textCol);

                swAllowed = new Switch(OwnerActivity.this);
                row.addView(swAllowed);

                row.setTag(new ViewHolder(ivIcon, tvName, tvStatus, tvPkg, swAllowed));
            } else {
                row = (LinearLayout) convertView;
                ViewHolder vh = (ViewHolder) row.getTag();
                ivIcon = vh.ivIcon;
                tvName = vh.tvName;
                tvStatus = vh.tvStatus;
                tvPkg = vh.tvPkg;
                swAllowed = vh.swAllowed;
            }

            if (item.icon != null) {
                ivIcon.setImageDrawable(item.icon);
            }
            tvName.setText(item.label);

            final TextView fStatus = tvStatus;

            if (item.isIron) {
                tvPkg.setText(item.packageName + " • רכיב מערכת מוגן");
                fStatus.setText("חסין נעילה (מערכת)");
                fStatus.setTextColor(Color.parseColor("#3B82F6"));
                swAllowed.setChecked(true);
                swAllowed.setEnabled(false);
                swAllowed.setOnCheckedChangeListener(null);
            } else {
                tvPkg.setText(item.packageName);
                updateItemStatus(fStatus, item.isAllowed);
                swAllowed.setEnabled(true);
                swAllowed.setOnCheckedChangeListener(null);
                swAllowed.setChecked(item.isAllowed);
                swAllowed.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        item.isAllowed = isChecked;
                        updateItemStatus(fStatus, isChecked);
                        updateCounter();
                        saveSettings(false);
                    }
                });
            }

            return row;
        }

        private void updateItemStatus(TextView tv, boolean allowed) {
            if (allowed) {
                tv.setText("✓ מותרת לפתיחה (פתוחה)");
                tv.setTextColor(Color.parseColor("#059669"));
            } else {
                tv.setText("✗ נעולה וחסומה (נעולה)");
                tv.setTextColor(Color.parseColor("#DC2626"));
            }
        }
    }

    private static class ViewHolder {
        public final ImageView ivIcon;
        public final TextView tvName;
        public final TextView tvStatus;
        public final TextView tvPkg;
        public final Switch swAllowed;

        public ViewHolder(ImageView ivIcon, TextView tvName, TextView tvStatus, TextView tvPkg, Switch swAllowed) {
            this.ivIcon = ivIcon;
            this.tvName = tvName;
            this.tvStatus = tvStatus;
            this.tvPkg = tvPkg;
            this.swAllowed = swAllowed;
        }
    }
}

