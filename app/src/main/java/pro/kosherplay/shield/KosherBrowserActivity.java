package pro.kosherplay.shield;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * דפדפן כשר (תכונה מתקדמת): פותח רק אתרים מהרשימה המאושרת (BrowserWhitelist).
 * - רק https.
 * - כל מעבר לדף (כולל הפניות וקישורים) נבדק מול הרשימה.
 * - קישורים מאפליקציות אחרות נפתחים כאן אם הוא נבחר כדפדפן ברירת מחדל.
 */
public class KosherBrowserActivity extends Activity {

    private WebView web;
    private EditText etUrl;
    private ScrollView homeView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (!FeatureFlags.isOn(this, FeatureFlags.KOSHER_BROWSER)) {
            Toast.makeText(this, "הדפדפן הכשר כבוי. ניתן להפעיל אותו במצב בעלים.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        // סרגל עליון: בית | כתובת | מעבר
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(16, 12, 16, 12);
        bar.setBackgroundColor(Color.parseColor("#F1F5F9"));

        Button btnHome = new Button(this);
        btnHome.setText("🏠");
        btnHome.setBackgroundColor(Color.TRANSPARENT);
        btnHome.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { showHome(); }
        });
        bar.addView(btnHome);

        etUrl = new EditText(this);
        etUrl.setHint("כתובת אתר מאושר");
        etUrl.setSingleLine(true);
        etUrl.setTextSize(14);
        etUrl.setTextDirection(View.TEXT_DIRECTION_LTR);
        etUrl.setImeOptions(EditorInfo.IME_ACTION_GO);
        GradientDrawable urlBg = new GradientDrawable();
        urlBg.setCornerRadius(20);
        urlBg.setColor(Color.WHITE);
        urlBg.setStroke(2, Color.parseColor("#CBD5E1"));
        etUrl.setBackground(urlBg);
        etUrl.setPadding(24, 12, 24, 12);
        etUrl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        etUrl.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                go(etUrl.getText().toString());
                return true;
            }
        });
        bar.addView(etUrl);

        Button btnGo = new Button(this);
        btnGo.setText("מעבר");
        btnGo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { go(etUrl.getText().toString()); }
        });
        bar.addView(btnGo);
        root.addView(bar);

        // מסך בית: רשימת האתרים המאושרים
        homeView = new ScrollView(this);
        homeView.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(homeView);

        web = new WebView(this);
        web.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);     // בנקים וקופות חולים דורשים
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        ws.setSupportMultipleWindows(false); // חלון חדש נפתח באותו מקום – ונבדק מול הרשימה
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                Uri u = request.getUrl();
                if (isAllowed(u)) return false;
                blocked(u);
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                // שכבת הגנה נוספת למקרה של הפניה שלא עברה דרך shouldOverrideUrlLoading
                Uri u = Uri.parse(url);
                if (!isAllowed(u)) {
                    view.stopLoading();
                    blocked(u);
                    showHome();
                    return;
                }
                etUrl.setText(u.getHost());
            }
        });
        web.setDownloadListener(new android.webkit.DownloadListener() {
            @Override
            public void onDownloadStart(String url, String ua, String cd, String mime, long len) {
                // לפי החלטת החברה: הורדות מותרות רק מאתרים מאושרים (טפסים מבנקים, קופות חולים, ממשלה)
                Uri u = Uri.parse(url);
                if (!isAllowed(u)) {
                    Toast.makeText(KosherBrowserActivity.this, "הורדה מאתר שאינו מאושר חסומה", Toast.LENGTH_LONG).show();
                    return;
                }
                try {
                    String name = android.webkit.URLUtil.guessFileName(url, cd, mime);
                    android.app.DownloadManager.Request r = new android.app.DownloadManager.Request(u);
                    r.setMimeType(mime);
                    r.addRequestHeader("User-Agent", ua);
                    String cookies = android.webkit.CookieManager.getInstance().getCookie(url);
                    if (cookies != null) r.addRequestHeader("Cookie", cookies);
                    r.setTitle(name);
                    r.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    if (android.os.Build.VERSION.SDK_INT >= 29) {
                        r.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, name);
                    } else {
                        r.setDestinationInExternalFilesDir(KosherBrowserActivity.this, android.os.Environment.DIRECTORY_DOWNLOADS, name);
                    }
                    ((android.app.DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
                    Toast.makeText(KosherBrowserActivity.this, "מוריד: " + name, Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    Toast.makeText(KosherBrowserActivity.this, "ההורדה נכשלה", Toast.LENGTH_SHORT).show();
                }
            }
        });
        root.addView(web);

        setContentView(root);

        Uri incoming = getIntent() != null ? getIntent().getData() : null;
        if (incoming != null) {
            go(incoming.toString());
        } else {
            showHome();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.getData() != null) go(intent.getData().toString());
    }

    private boolean isAllowed(Uri u) {
        return u != null && "https".equalsIgnoreCase(u.getScheme())
            && BrowserWhitelist.isAllowedHost(this, u.getHost());
    }

    private void blocked(Uri u) {
        String host = u != null && u.getHost() != null ? u.getHost() : String.valueOf(u);
        Toast.makeText(this, "האתר " + host + " אינו ברשימה המאושרת", Toast.LENGTH_LONG).show();
    }

    private void go(String input) {
        String s = input == null ? "" : input.trim();
        if (s.isEmpty()) return;
        if (!s.contains("://")) s = "https://" + s;
        if (s.startsWith("http://")) s = "https://" + s.substring(7); // רק מוצפן
        Uri u = Uri.parse(s);
        if (!isAllowed(u)) {
            blocked(u);
            return;
        }
        homeView.setVisibility(View.GONE);
        web.setVisibility(View.VISIBLE);
        web.loadUrl(u.toString());
    }

    private void showHome() {
        web.setVisibility(View.GONE);
        homeView.setVisibility(View.VISIBLE);
        etUrl.setText("");

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(32, 24, 32, 24);

        TextView title = new TextView(this);
        title.setText("🛡️ דפדפן כשר — אתרים מאושרים");
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.parseColor("#0F172A"));
        title.setPadding(0, 0, 0, 16);
        list.addView(title);

        List<String> sites = new ArrayList<>();
        for (String d : BrowserWhitelist.DEFAULT_SITES) sites.add(d);
        sites.addAll(BrowserWhitelist.ownerSites(this));
        for (final String d : sites) {
            Button b = new Button(this);
            b.setText(d);
            b.setAllCaps(false);
            b.setTextDirection(View.TEXT_DIRECTION_LTR);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { go("https://" + d); }
            });
            list.addView(b);
        }
        homeView.removeAllViews();
        homeView.addView(list);
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.getVisibility() == View.VISIBLE && web.canGoBack()) {
            web.goBack();
        } else if (web != null && web.getVisibility() == View.VISIBLE) {
            showHome();
        } else {
            super.onBackPressed();
        }
    }
}
