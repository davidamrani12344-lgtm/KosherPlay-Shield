package pro.kosherplay.shield;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * עוזר חכם לבעלים (צ'אט). נפתח רק ממסך הבעלים, ורק כשמצב בעלים פתוח (אחרי קוד).
 * השרת עונה רק למכשיר של בעל האפליקציה (ASSISTANT_DEVICE_IDS).
 * כל שינוי מוצג כהצעה עם "אשר" / "דחה" – שום דבר לא מתבצע בלי לחיצה של הבעלים.
 */
public class AssistantActivity extends Activity {

    private LinearLayout chat;
    private ScrollView scroll;
    private EditText input;
    private Button btnSend;
    private final JSONArray history = new JSONArray();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!BlockActivity.isBypassActive(this)) {
            Toast.makeText(this, "נדרש קוד בעלים", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F1F5F9"));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView title = new TextView(this);
        title.setText("🤖 עוזר חכם — רק לבעלים");
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.parseColor("#0F172A"));
        title.setPadding(32, 28, 32, 8);
        title.setBackgroundColor(Color.WHITE);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("כתוב מה צריך, למשל: \"תפתח את וויז\", \"למה יוטיוב חסום?\", \"שעות 16 עד 20\". כל שינוי יחכה לאישור שלך.");
        sub.setTextSize(12);
        sub.setTextColor(Color.parseColor("#64748B"));
        sub.setPadding(32, 0, 32, 20);
        sub.setBackgroundColor(Color.WHITE);
        root.addView(sub);

        scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        chat = new LinearLayout(this);
        chat.setOrientation(LinearLayout.VERTICAL);
        chat.setPadding(20, 20, 20, 20);
        scroll.addView(chat);
        root.addView(scroll);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(16, 12, 16, 16);
        bar.setBackgroundColor(Color.WHITE);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        input = new EditText(this);
        input.setHint("כתוב לעוזר...");
        input.setMaxLines(4);
        input.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(input);

        btnSend = new Button(this);
        btnSend.setText("שלח");
        btnSend.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { send(); }
        });
        bar.addView(btnSend);
        root.addView(bar);

        setContentView(root);
        bubble("שלום! במה אפשר לעזור?", false);
    }

    private void send() {
        final String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        if (!BlockActivity.isBypassActive(this)) {
            Toast.makeText(this, "מצב הבעלים ננעל. היכנס שוב עם הקוד.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        input.setText("");
        bubble(text, true);
        addHistory("user", text);
        final TextView thinking = bubble("חושב...", false);
        btnSend.setEnabled(false);

        JSONObject req = new JSONObject();
        try {
            req.put("messages", history);
            req.put("state", AssistantActions.buildState(this));
        } catch (Throwable ignored) {}

        DeviceApi.postSigned(this, "/api/assistant", req, new DeviceApi.JsonCallback() {
            @Override
            public void done(boolean ok, JSONObject r, String error) {
                btnSend.setEnabled(true);
                chat.removeView(thinking);
                if (!ok) {
                    bubble(errorText(error), false);
                    return;
                }
                String reply = r.optString("reply", "");
                if (!reply.isEmpty()) {
                    bubble(reply, false);
                    addHistory("assistant", reply);
                }
                JSONArray actions = r.optJSONArray("actions");
                if (actions != null) {
                    for (int i = 0; i < actions.length(); i++) {
                        JSONObject a = actions.optJSONObject(i);
                        if (a != null) actionCard(a);
                    }
                }
            }
        });
    }

    private String errorText(String error) {
        if ("device_not_allowed".equals(error)) return "העוזר זמין רק בטלפון של בעל האפליקציה.";
        if ("not_configured".equals(error) || "server_not_configured".equals(error)) return "העוזר עדיין לא מחובר לשרת.";
        if ("network_error".equals(error)) return "אין חיבור לאינטרנט. נסה שוב.";
        return "משהו השתבש (" + error + "). נסה שוב.";
    }

    private void addHistory(String role, String content) {
        try {
            JSONObject m = new JSONObject();
            m.put("role", role);
            m.put("content", content);
            history.put(m);
            while (history.length() > 12) history.remove(0);
        } catch (Throwable ignored) {}
    }

    private TextView bubble(String text, boolean mine) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(15);
        tv.setTextIsSelectable(true);
        tv.setTextColor(Color.parseColor(mine ? "#FFFFFF" : "#0F172A"));
        tv.setPadding(28, 18, 28, 18);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(28);
        bg.setColor(Color.parseColor(mine ? "#0284C7" : "#FFFFFF"));
        tv.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 8, 0, 8);
        lp.gravity = mine ? Gravity.START : Gravity.END; // RTL: שלי מימין
        tv.setLayoutParams(lp);
        chat.addView(tv);
        scrollDown();
        return tv;
    }

    private void actionCard(final JSONObject action) {
        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(24, 18, 24, 18);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(20);
        bg.setColor(Color.parseColor("#FFFBEB"));
        bg.setStroke(2, Color.parseColor("#FCD34D"));
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 8, 0, 8);
        card.setLayoutParams(lp);

        TextView t = new TextView(this);
        t.setText("הצעה: " + action.optString("label", action.optString("type")));
        t.setTextSize(15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(Color.parseColor("#78350F"));
        card.addView(t);

        final LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        Button ok = new Button(this);
        ok.setText("אשר");
        Button no = new Button(this);
        no.setText("דחה");
        btns.addView(ok);
        btns.addView(no);
        card.addView(btns);

        final TextView status = new TextView(this);
        status.setTextSize(13);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String res = AssistantActions.execute(AssistantActivity.this, action);
                card.removeView(btns);
                status.setText(res != null ? res : "✗ לא בוצע (אולי מצב הבעלים ננעל, או שהפעולה לא תקינה)");
                status.setTextColor(Color.parseColor(res != null ? "#047857" : "#B91C1C"));
                card.addView(status);
                addHistory("user", (res != null ? "אישרתי: " : "הפעולה נכשלה: ") + action.optString("label"));
            }
        });
        no.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                card.removeView(btns);
                status.setText("נדחה");
                status.setTextColor(Color.parseColor("#64748B"));
                card.addView(status);
                addHistory("user", "דחיתי: " + action.optString("label"));
            }
        });
        chat.addView(card);
        scrollDown();
    }

    private void scrollDown() {
        scroll.post(new Runnable() {
            @Override
            public void run() { scroll.fullScroll(View.FOCUS_DOWN); }
        });
    }
}
