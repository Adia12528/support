package com.sunport.game;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private static final String ASSET_HOST = "appassets.androidplatform.net";
    private static final String ENTRY_URL = "https://" + ASSET_HOST + "/index.html";
    private static final String REMOTE_BASE_URL = "https://sunport.137-23-38-208.sslip.io";
    private static final String PREFS_NAME = "sunport_ota";
    private static final String KEY_OTA_VERSION = "ota_version";
    private static final int REQ_AUDIO_PERMISSION = 1001;

    private WebView webView;
    private PermissionRequest pendingPermissionRequest;
    private long lastBackPressMs = 0L;
    private File otaIndexFile;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        File otaDir = new File(getFilesDir(), "www");
        if (!otaDir.exists()) {
            otaDir.mkdirs();
        }
        otaIndexFile = new File(otaDir, "index.html");

        webView = new WebView(this);
        webView.setBackgroundColor(0xFF0B1220);
        webView.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void setLandscape() {
                runOnUiThread(() -> {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                    applyImmersiveMode();
                });
            }

            @JavascriptInterface
            public void checkUpdate() {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Checking for updates…", Toast.LENGTH_SHORT).show());
                checkForWebUpdate(true);
            }

            @JavascriptInterface
            public String getWebVersion() {
                return getCurrentVersion();
            }
        }, "AndroidBridge");
        setContentView(webView);

        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setAllowFileAccess(true);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        ws.setSupportZoom(false);
        ws.setBuiltInZoomControls(false);
        ws.setDisplayZoomControls(false);
        ws.setCacheMode(WebSettings.LOAD_CACHE_ELSE_NETWORK);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            ws.setOffscreenPreRaster(true);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        }

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri != null && ASSET_HOST.equals(uri.getHost())) {
                    String path = uri.getPath();
                    if (path == null || path.equals("/") || path.isEmpty()) {
                        path = "/index.html";
                    }
                    if ("/index.html".equals(path) && otaIndexFile != null && otaIndexFile.exists() && otaIndexFile.length() > 1024) {
                        try {
                            return new WebResourceResponse("text/html", "UTF-8", new FileInputStream(otaIndexFile));
                        } catch (IOException ignored) {
                            // Fall back to bundled asset
                        }
                    }
                    String assetPath = "www" + path;
                    try {
                        InputStream is = getAssets().open(assetPath);
                        return new WebResourceResponse(mimeTypeFor(path), "UTF-8", is);
                    } catch (IOException ignored) {
                        return null;
                    }
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri != null && ASSET_HOST.equals(uri.getHost())) {
                    return false;
                }
                if (uri != null && ("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))) {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    return true;
                }
                return false;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> handleWebPermissionRequest(request));
            }
        });

        applyImmersiveMode();
        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(ENTRY_URL);
        }

        checkForWebUpdate(false);
    }

    private void checkForWebUpdate(final boolean manual) {
        new Thread(() -> {
            try {
                String currentVersion = getCurrentVersion();
                String versionJson = httpGetString(REMOTE_BASE_URL + "/version.json", 5000);
                if (versionJson == null || versionJson.isEmpty()) {
                    if (manual) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Update check failed — server unreachable", Toast.LENGTH_SHORT).show());
                    }
                    return;
                }

                JSONObject meta = new JSONObject(versionJson);
                String remoteVersion = meta.optString("v", "");
                if (remoteVersion.isEmpty() || remoteVersion.equals(currentVersion)) {
                    if (manual) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Sunport is already up to date (v" + currentVersion + ")", Toast.LENGTH_SHORT).show());
                    }
                    return;
                }

                byte[] newHtml = httpGetBytes(REMOTE_BASE_URL + "/index.html", 15000);
                if (newHtml == null || newHtml.length < 1024) {
                    if (manual) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Update download failed — try again", Toast.LENGTH_SHORT).show());
                    }
                    return;
                }
                String tail = new String(newHtml, Math.max(0, newHtml.length - 512), Math.min(512, newHtml.length), StandardCharsets.UTF_8);
                if (!tail.contains("</html>") && !tail.contains("</HTML>")) {
                    if (manual) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Update download incomplete — try again", Toast.LENGTH_SHORT).show());
                    }
                    return;
                }

                File tmp = new File(otaIndexFile.getParentFile(), "index.html.tmp");
                try (FileOutputStream fos = new FileOutputStream(tmp)) {
                    fos.write(newHtml);
                }
                if (otaIndexFile.exists()) {
                    otaIndexFile.delete();
                }
                if (!tmp.renameTo(otaIndexFile)) return;

                SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
                prefs.edit().putString(KEY_OTA_VERSION, remoteVersion).apply();

                runOnUiThread(() -> {
                    if (webView == null) return;
                    if (manual) {
                        Toast.makeText(MainActivity.this, "Updated to v" + remoteVersion + "! Reloading…", Toast.LENGTH_SHORT).show();
                        webView.reload();
                        return;
                    }
                    webView.evaluateJavascript(
                        "(function(){var t=document.getElementById('title');return !!(t&&getComputedStyle(t).display!=='none');})()",
                        val -> {
                            if ("true".equals(val)) {
                                Toast.makeText(MainActivity.this, "Sunport updated! Loading latest version…", Toast.LENGTH_SHORT).show();
                                webView.reload();
                            } else {
                                Toast.makeText(MainActivity.this, "Update ready — will apply on next launch", Toast.LENGTH_SHORT).show();
                            }
                        }
                    );
                });
            } catch (Exception ignored) {
                if (manual) {
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "Update check failed — check internet connection", Toast.LENGTH_SHORT).show());
                }
            }
        }).start();
    }

    private String getCurrentVersion() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        if (otaIndexFile != null && otaIndexFile.exists()) {
            String saved = prefs.getString(KEY_OTA_VERSION, "");
            if (!saved.isEmpty()) return saved;
        }
        try (InputStream is = getAssets().open("www/index.html")) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8 && i < digest.length; i++) {
                sb.append(String.format("%02x", digest[i]));
            }
            return sb.toString();
        } catch (Exception ignored) {
            return "";
        }
    }

    private String httpGetString(String urlStr, int timeoutMs) throws IOException {
        byte[] bytes = httpGetBytes(urlStr, timeoutMs);
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    private byte[] httpGetBytes(String urlStr, int timeoutMs) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setUseCaches(false);
        conn.setRequestProperty("Cache-Control", "no-cache");
        try {
            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) return null;
            try (InputStream is = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                return out.toByteArray();
            }
        } finally {
            conn.disconnect();
        }
    }

    private void handleWebPermissionRequest(PermissionRequest request) {
        String[] resources = request.getResources();
        List<String> needed = new ArrayList<>();
        for (String res : resources) {
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)) {
                needed.add(res);
            }
        }
        if (needed.isEmpty()) {
            request.deny();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            request.grant(needed.toArray(new String[0]));
        } else {
            pendingPermissionRequest = request;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERMISSION);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_AUDIO_PERMISSION && pendingPermissionRequest != null) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                pendingPermissionRequest.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
            } else {
                pendingPermissionRequest.deny();
            }
            pendingPermissionRequest = null;
        }
    }

    private String mimeTypeFor(String path) {
        if (path.endsWith(".html")) return "text/html";
        if (path.endsWith(".js")) return "application/javascript";
        if (path.endsWith(".css")) return "text/css";
        if (path.endsWith(".json")) return "application/json";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".woff2")) return "font/woff2";
        if (path.endsWith(".ico")) return "image/x-icon";
        return "application/octet-stream";
    }

    @SuppressWarnings("deprecation")
    private void applyImmersiveMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
            );
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applyImmersiveMode();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) {
            webView.saveState(outState);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
        }
    }

    @Override
    protected void onPause() {
        if (webView != null) {
            webView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            long now = System.currentTimeMillis();
            if (now - lastBackPressMs < 2000L) {
                finish();
            } else {
                lastBackPressMs = now;
                if (webView != null) {
                    webView.evaluateJavascript("window.dispatchEvent(new KeyboardEvent('keydown',{code:'Escape',key:'Escape'}))", null);
                }
                Toast.makeText(this, "Press back again to exit Sunport", Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
