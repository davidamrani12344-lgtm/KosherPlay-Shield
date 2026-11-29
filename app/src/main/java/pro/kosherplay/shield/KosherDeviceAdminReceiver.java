package pro.kosherplay.shield;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

public class KosherDeviceAdminReceiver extends DeviceAdminReceiver {
    @Override
    public void onEnabled(Context context, Intent intent) {
        super.onEnabled(context, intent);
        Toast.makeText(context, "כשר פלאי פלוס: הרשאת מנהל מכשיר הופעלה בהצלחה", Toast.LENGTH_SHORT).show();
    }

    @Override
    public CharSequence onDisableRequested(Context context, Intent intent) {
        if (!BlockActivity.isBypassActive(context)) {
            try {
                Intent lockIntent = new Intent(context, BlockActivity.class);
                lockIntent.putExtra("reason", "ניסיון ביטול הרשאת מנהל מכשיר נחסם. נדרש אימות קוד בעלים.");
                lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                context.startActivity(lockIntent);
            } catch (Throwable ignored) {}
            return "אזהרה: ביטול מנהל מכשיר חסום! נדרש קוד בעלים לשחרור.";
        }
        return null;
    }

    @Override
    public void onDisabled(Context context, Intent intent) {
        super.onDisabled(context, intent);
        Toast.makeText(context, "כשר פלאי פלוס: מנהל מכשיר בוטל", Toast.LENGTH_LONG).show();
    }
}

