package pro.kosherplay.shield;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class MainActivity extends Activity {
    public static final int REQ_PICK_IMAGE = 2001;
    private static final String ONLINE_URL = "https://da-ai-pro.surge.sh/kosher_permissions.html";
    private static final String FALLBACK_URL = "file:///android_asset/kosher_permissions.html";

    private WebView webView;
    private KosherBridge kosherBridge;
    private boolean isLoadedFallback = false;

    // 7 clicks detection on the top portion of the screen
    private int topClickCount = 0;
    private long firstTopClickTime = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            getWindow().setStatusBarColor(Color.parseColor("#F5F6F8"));
        }

        FrameLayout layout = new FrameLayout(this);
        layout.setLayoutParams(new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        layout.setBackgroundColor(Color.parseColor("#F5F6F8"));

        webView = new WebView(this);
        webView.setLayoutParams(new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ));
        webView.setBackgroundColor(Color.parseColor("#F5F6F8"));

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);

        kosherBridge = new KosherBridge(this, webView);
        webView.addJavascriptInterface(kosherBridge, "KosherPlay");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url.startsWith("tel:") || url.startsWith("mailto:") || url.startsWith("whatsapp:") || url.contains("wa.me")) {
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                        startActivity(intent);
                        return true;
                    } catch (Exception ignored) {}
                }
                return false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                // Inject 7-click listener on header/title in the webpage
                String js = "(function() {" +
                    "var cnt = 0; var tmr = null;" +
                    "function bindEl(el) {" +
                    "  if (!el) return;" +
                    "  el.addEventListener('click', function() {" +
                    "    cnt++; clearTimeout(tmr);" +
                    "    if (cnt >= 7) {" +
                    "      cnt = 0;" +
                    "      if (window.KosherPlay && window.KosherPlay.openOwnerMode) window.KosherPlay.openOwnerMode();" +
                    "    } else {" +
                    "      tmr = setTimeout(function() { cnt = 0; }, 3000);" +
                    "    }" +
                    "  });" +
                    "}" +
                    "bindEl(document.querySelector('.header'));" +
                    "bindEl(document.querySelector('.title'));" +
                    "bindEl(document.querySelector('header'));" +
                    "})();";
                view.evaluateJavascript(js, null);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request.isForMainFrame() && !isLoadedFallback) {
                    isLoadedFallback = true;
                    view.loadUrl(FALLBACK_URL);
                }
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                if (!isLoadedFallback) {
                    isLoadedFallback = true;
                    view.loadUrl(FALLBACK_URL);
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient());

        layout.addView(webView);
        setContentView(layout);

        webView.loadUrl(FALLBACK_URL);
        startProtectionServiceIfAllowed();
    }

    public void pickGalleryImage() {
        try {
            Intent intent = new Intent(Intent.ACTION_PICK);
            intent.setType("image/*");
            startActivityForResult(intent, REQ_PICK_IMAGE);
        } catch (Throwable t) {
            try {
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.setType("image/*");
                startActivityForResult(intent, REQ_PICK_IMAGE);
            } catch (Throwable ex) {
                Toast.makeText(this, "לא ניתן לפתוח גלריה", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            try {
                Uri uri = data.getData();
                InputStream is = getContentResolver().openInputStream(uri);
                if (is != null) {
                    File outFile = new File(getFilesDir(), "custom_seal.png");
                    FileOutputStream fos = new FileOutputStream(outFile);
                    byte[] buf = new byte[8192];
                    int len;
                    while ((len = is.read(buf)) > 0) {
                        fos.write(buf, 0, len);
                    }
                    fos.flush();
                    fos.close();
                    is.close();

                    SharedPreferences prefs = getSharedPreferences("kosher_play_prefs", Context.MODE_PRIVATE);
                    prefs.edit()
                         .putString("selected_seal", "custom")
                         .putString("custom_seal_path", outFile.getAbsolutePath())
                         .apply();

                    KosherProtectionService.updateSeal(this, "custom");

                    Bitmap bitmap = BitmapFactory.decodeFile(outFile.getAbsolutePath());
                    String b64 = "";
                    if (bitmap != null) {
                        int maxDim = 160;
                        int w = bitmap.getWidth();
                        int h = bitmap.getHeight();
                        float scale = Math.min((float) maxDim / w, (float) maxDim / h);
                        Bitmap scaled = Bitmap.createScaledBitmap(bitmap, Math.max(1, (int)(w * scale)), Math.max(1, (int)(h * scale)), true);
                        ByteArrayOutputStream baos = new ByteArrayOutputStream();
                        scaled.compress(Bitmap.CompressFormat.PNG, 90, baos);
                        b64 = "data:image/png;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
                    }

                    final String finalB64 = b64;
                    if (webView != null) {
                        webView.post(new Runnable() {
                            @Override
                            public void run() {
                                webView.evaluateJavascript("if (typeof window.onCustomSealPicked === 'function') window.onCustomSealPicked('" + finalB64 + "');", null);
                            }
                        });
                    }
                    Toast.makeText(this, "הסמל עודכן בהצלחה מהגלריה!", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception e) {
                e.printStackTrace();
                Toast.makeText(this, "שגיאה בטעינת תמונה: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_DOWN) {
            float y = ev.getY();
            // If tapped in top 150dp (header area)
            float density = getResources().getDisplayMetrics().density;
            if (y < 150 * density) {
                long now = System.currentTimeMillis();
                if (topClickCount == 0 || (now - firstTopClickTime > 3000)) {
                    topClickCount = 1;
                    firstTopClickTime = now;
                } else {
                    topClickCount++;
                    if (topClickCount >= 7) {
                        topClickCount = 0;
                        firstTopClickTime = 0;
                        if (kosherBridge != null) {
                            kosherBridge.openOwnerMode();
                        }
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void startProtectionServiceIfAllowed() {
        try {
            boolean canOverlay = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                canOverlay = Settings.canDrawOverlays(this);
            }
            if (canOverlay) {
                Intent svc = new Intent(this, KosherProtectionService.class);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(svc);
                } else {
                    startService(svc);
                }
            }
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.evaluateJavascript("if (typeof init === 'function') { init(); } else if (typeof checkPermissions === 'function') { checkPermissions(); }", null);
        }
        startProtectionServiceIfAllowed();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}

