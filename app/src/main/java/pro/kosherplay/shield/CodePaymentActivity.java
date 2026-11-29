package pro.kosherplay.shield;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

/**
 * מסך הפעלת רישיון והזנת קוד תשלום.
 */
public class CodePaymentActivity extends Activity {

    private EditText etPaymentCode;
    private Button btnConfirm;
    private Button btnRemoveDa;
    private TextView tvDeviceId;
    private TextView tvHelp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_code_payment);

        etPaymentCode = (EditText) findViewById(R.id.et_payment_code);
        btnConfirm = (Button) findViewById(R.id.btn_confirm);
        btnRemoveDa = (Button) findViewById(R.id.btn_remove_da);
        tvDeviceId = (TextView) findViewById(R.id.tv_device_id);
        tvHelp = (TextView) findViewById(R.id.help);

        String deviceId = OwnerPin.getDeviceId(this);
        if (tvDeviceId != null) {
            tvDeviceId.setText(getString(R.string.deviceID) + " " + deviceId);
        }

        if (btnConfirm != null) {
            btnConfirm.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onConfirmClicked();
                }
            });
        }

        if (tvHelp != null) {
            tvHelp.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://kosherplay.com"));
                        startActivity(intent);
                    } catch (Throwable t) {
                        Toast.makeText(CodePaymentActivity.this, "פנה לשירות הלקוחות בכתובת https://kosherplay.com", Toast.LENGTH_LONG).show();
                    }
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

    private void onConfirmClicked() {
        final String code = etPaymentCode.getText() != null ? etPaymentCode.getText().toString().trim() : "";
        if (code.isEmpty()) {
            Toast.makeText(this, "נא להזין קוד תשלום או הפעלה", Toast.LENGTH_SHORT).show();
            return;
        }

        final ProgressDialog pd = new ProgressDialog(this);
        pd.setMessage(getString(R.string.pleaseWait));
        pd.setCancelable(false);
        pd.show();

        LicenseManager.getInstance().verifyPaymentCode(this, code, new LicenseManager.LicenseCallback() {
            @Override
            public void onResult(boolean success, String message) {
                if (!isFinishing() && pd.isShowing()) {
                    pd.dismiss();
                }
                if (success) {
                    Toast.makeText(CodePaymentActivity.this, "הרישיון הופעל בהצלחה!", Toast.LENGTH_LONG).show();
                    setResult(RESULT_OK);
                    Intent intent = new Intent(CodePaymentActivity.this, MainActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(intent);
                    finish();
                } else {
                    Toast.makeText(CodePaymentActivity.this, message, Toast.LENGTH_LONG).show();
                    etPaymentCode.requestFocus();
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
                    Intent intent = new Intent(CodePaymentActivity.this, OwnerActivity.class);
                    startActivity(intent);
                }
            })
            .setNegativeButton(R.string.cancel, null)
            .show();
    }
}
