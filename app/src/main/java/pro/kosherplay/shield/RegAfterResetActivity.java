package pro.kosherplay.shield;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

/**
 * מסך שחזור רישיון ונעילה לאחר איפוס יצרן (FRP / Re-registration After Reset).
 */
public class RegAfterResetActivity extends Activity {

    private EditText etPhone;
    private Button btnReg;
    private Button btnCancel;
    private Button btnRemoveDa;
    private TextView tvDeviceId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reg_after_reset);

        etPhone = (EditText) findViewById(R.id.et_phone);
        btnReg = (Button) findViewById(R.id.btn_reg);
        btnCancel = (Button) findViewById(R.id.btn_cancel);
        btnRemoveDa = (Button) findViewById(R.id.btn_remove_da);
        tvDeviceId = (TextView) findViewById(R.id.tv_device_id);

        String deviceId = OwnerPin.getDeviceId(this);
        if (tvDeviceId != null) {
            tvDeviceId.setText(getString(R.string.deviceID) + " " + deviceId);
        }

        if (btnReg != null) {
            btnReg.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onRegisterClicked();
                }
            });
        }

        if (btnCancel != null) {
            btnCancel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    finish();
                }
            });
        }

        if (btnRemoveDa != null) {
            btnRemoveDa.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showRemoveAdminDialog();
                }
            });
        }
    }

    private void onRegisterClicked() {
        final String rawInput = etPhone.getText() != null ? etPhone.getText().toString().trim() : "";
        if (rawInput.isEmpty()) {
            Toast.makeText(this, R.string.enterDeviceNUm, Toast.LENGTH_SHORT).show();
            return;
        }

        final String cleanInput = rawInput.replaceAll("[^0-9]", "");

        // בדיקת מעקף בעלים: אם הוזן קוד בעלים (9801 / OwnerPin) או מספר טלפון הבעלים (0508476477)
        if (LicenseManager.OWNER_PIN.equals(rawInput) || LicenseManager.OWNER_PIN.equals(cleanInput)
                || "9801".equals(rawInput) || "9801".equals(cleanInput)
                || OwnerPin.verify(this, rawInput) == OwnerPin.Result.OK
                || cleanInput.equals(LicenseManager.OWNER_PHONE) || cleanInput.endsWith("508476477")) {
            LicenseManager.getInstance().setLicenseActive(this, true, "OWNER_BYPASS", DealerManager.DEALER_DEFAULT);
            BlockActivity.setBypassMinutes(this, 60);
            Toast.makeText(this, "אימות בעלים מאושר (0508476477) — שחרור בעלים מלא הופעל!", Toast.LENGTH_LONG).show();
            setResult(RESULT_OK);
            Intent intent = new Intent(RegAfterResetActivity.this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(intent);
            finish();
            return;
        }

        final ProgressDialog pd = new ProgressDialog(this);
        pd.setMessage(getString(R.string.reRegistering));
        pd.setCancelable(false);
        pd.show();

        LicenseManager.getInstance().reactivateAfterReset(this, rawInput, new LicenseManager.LicenseCallback() {
            @Override
            public void onResult(boolean success, String message) {
                if (!isFinishing() && pd.isShowing()) {
                    pd.dismiss();
                }
                if (success) {
                    Toast.makeText(RegAfterResetActivity.this, "המכשיר שוחזר בהצלחה!", Toast.LENGTH_LONG).show();
                    setResult(RESULT_OK);
                    Intent intent = new Intent(RegAfterResetActivity.this, MainActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(intent);
                    finish();
                } else {
                    Toast.makeText(RegAfterResetActivity.this, message, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void showRemoveAdminDialog() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.deviceAdminREmoval)
            .setMessage("האם ברצונך לבטל את מנהל המכשיר ולהסיר את ההגנה? פעולה זו דורשת אישור הבעלים.")
            .setPositiveButton("אישור", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    Intent intent = new Intent(RegAfterResetActivity.this, OwnerActivity.class);
                    startActivity(intent);
                }
            })
            .setNegativeButton(R.string.cancel, null)
            .show();
    }
}
