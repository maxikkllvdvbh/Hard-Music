package ru.hardloschka.hardmusic;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;\nimport android.net.Uri;\nimport java.io.File;\nimport java.io.FileOutputStream;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.core.app.ActivityCompat;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private WebView webView;
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private static volatile WebView activeWebView;\n    private static final int PICK_AUDIO = 2204;

    public static void dispatchMediaAction(String action) {
        WebView view = activeWebView;
        if (view != null) view.post(() -> view.evaluateJavascript("window.onNativeMediaAction && window.onNativeMediaAction(" + JSONObject.quote(action) + ")", null));
    }

    @Override
    @SuppressWarnings("SetJavaScriptEnabled")
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1001);
        }
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
        webView = new WebView(this);
        activeWebView = webView;
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setMediaPlaybackRequiresUserGesture(true);
        webView.getSettings().setAllowFileAccess(true);
        webView.getSettings().setAllowFileAccessFromFileURLs(true);
        webView.getSettings().setAllowContentAccess(true);
        webView.addJavascriptInterface(new MusicApiBridge(), "AndroidMusic");
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient());
        setContentView(webView);
        if (savedInstanceState == null) webView.loadUrl("file:///android_asset/www/index.html");
        else webView.restoreState(savedInstanceState);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {\n        super.onActivityResult(requestCode, resultCode, data);\n        if (requestCode == PICK_AUDIO && resultCode == RESULT_OK && data != null) {\n            network.execute(() -> {\n                org.json.JSONArray imported = new org.json.JSONArray();\n                try {\n                    if (data.getClipData() != null) {\n                        for (int i=0;i<data.getClipData().getItemCount();i++) copyPicked(data.getClipData().getItemAt(i).getUri(), imported);\n                    } else if (data.getData() != null) copyPicked(data.getData(), imported);\n                } catch (Exception ignored) {}\n                String payload = imported.toString();\n                runOnUiThread(() -> { if (webView != null) webView.evaluateJavascript("window.onLocalTracksImported(" + JSONObject.quote(payload) + ")", null); });\n            });\n        }\n    }\n\n    private void copyPicked(Uri uri, org.json.JSONArray out) throws Exception {\n        String name = "Трек";\n        try (android.database.Cursor c = getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (c != null && c.moveToFirst()) name = c.getString(0); }\n        String safe = name == null ? "Трек" : name.replaceAll("[^\\\\p{L}\\\\p{N}._ -]", "_");\n        String id = java.util.UUID.randomUUID().toString();\n        File dir = new File(getFilesDir(), "local_music"); if (!dir.exists()) dir.mkdirs();\n        File target = new File(dir, id + ".audio");\n        try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream fileOut = new FileOutputStream(target)) { if (in == null) throw new Exception("Cannot open audio"); byte[] b = new byte[16384]; int n; while ((n=in.read(b))!=-1) fileOut.write(b,0,n); }\n        String title = safe.replaceFirst("\\\\.[^.]+$", "");\n        JSONObject item = new JSONObject(); item.put("localId", id); item.put("trackName", title); item.put("artistName", "Моя музыка"); item.put("localUrl", Uri.fromFile(target).toString()); out.put(item);\n    }\n\n    public class MusicApiBridge {\n        @JavascriptInterface public void openAudioPicker() { runOnUiThread(() -> { Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT); pick.setType("audio/*"); pick.addCategory(Intent.CATEGORY_OPENABLE); pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true); startActivityForResult(pick, PICK_AUDIO); }); }
        @JavascriptInterface
        public void search(String term, int requestId) {
            network.execute(() -> {
                HttpURLConnection connection = null;
                String response;
                try {
                    String encoded = URLEncoder.encode(term, "UTF-8");
                    URL url = new URL("https://itunes.apple.com/search?term=" + encoded + "&entity=song&limit=25&media=music");
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(20000);
                    connection.setRequestProperty("Accept", "application/json");
                    connection.setRequestProperty("User-Agent", "HardMusic/1.0 Android");
                    int code = connection.getResponseCode();
                    InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                    if (stream == null) throw new Exception("HTTP " + code);
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                    }
                    if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
                    response = body.toString();
                    new JSONObject(response);
                } catch (Exception e) {
                    response = "{\"error\":" + JSONObject.quote(e.getMessage() == null ? "Network error" : e.getMessage()) + "}";
                } finally {
                    if (connection != null) connection.disconnect();
                }
                final String result = response;
                runOnUiThread(() -> {
                    if (webView != null) webView.evaluateJavascript("window.onMusicSearchResult(" + requestId + "," + JSONObject.quote(result) + ")", null);
                });
            });
        }

        @JavascriptInterface
        public boolean hasOffline(String trackId) {
            return offlineFile(trackId).exists();
        }

        @JavascriptInterface
        public String getOfflineUrl(String trackId) {
            java.io.File file = offlineFile(trackId);
            return file.exists() ? android.net.Uri.fromFile(file).toString() : "";
        }

        @JavascriptInterface
        public void downloadPreview(String previewUrl, String trackId) {
            network.execute(() -> {
                boolean ok = false;
                HttpURLConnection connection = null;
                java.io.File target = offlineFile(trackId);
                try {
                    if (previewUrl == null || !previewUrl.startsWith("https://") || !trackId.matches("[0-9]{1,20}")) throw new Exception("Invalid download");
                    java.io.File dir = target.getParentFile();
                    if (!dir.exists() && !dir.mkdirs()) throw new Exception("Cannot create storage");
                    URL url = new URL(previewUrl);
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(20000);
                    connection.setInstanceFollowRedirects(true);
                    try (InputStream in = connection.getInputStream(); java.io.FileOutputStream out = new java.io.FileOutputStream(target)) {
                        byte[] buffer = new byte[8192]; int n; long total = 0;
                        while ((n = in.read(buffer)) != -1) { total += n; if (total > 15 * 1024 * 1024) throw new Exception("File too large"); out.write(buffer, 0, n); }
                        out.flush();
                    }
                    ok = target.exists() && target.length() > 0;
                } catch (Exception e) {
                    if (target.exists()) target.delete();
                } finally {
                    if (connection != null) connection.disconnect();
                }
                final boolean success = ok;
                runOnUiThread(() -> { if (webView != null) webView.evaluateJavascript("window.onPreviewSaved(" + JSONObject.quote(trackId) + "," + success + ")", null); });
            });
        }

        private java.io.File offlineFile(String trackId) {
            String safe = trackId != null && trackId.matches("[0-9]{1,20}") ? trackId : "invalid";
            return new java.io.File(new java.io.File(getFilesDir(), "previews"), safe + ".m4a");
        }

        @JavascriptInterface
        public void updateTrack(String title, String artist) {
            Intent intent = new Intent(MainActivity.this, MusicPlaybackService.class);
            intent.setAction(MusicPlaybackService.ACTION_METADATA);
            intent.putExtra("title", title);
            intent.putExtra("artist", artist);
            startService(intent);
        }

        @JavascriptInterface
        public void setPlaying(boolean playing) {
            Intent intent = new Intent(MainActivity.this, MusicPlaybackService.class);
            intent.setAction(playing ? MusicPlaybackService.ACTION_PLAY : MusicPlaybackService.ACTION_PAUSE);
            if (Build.VERSION.SDK_INT >= 26 && playing) startForegroundService(intent);
            else startService(intent);
        }
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        if (webView != null) webView.saveState(outState);
        super.onSaveInstanceState(outState);
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (activeWebView == webView) activeWebView = null;
        network.shutdownNow();
        if (webView != null) { webView.destroy(); webView = null; }
        super.onDestroy();
    }
}