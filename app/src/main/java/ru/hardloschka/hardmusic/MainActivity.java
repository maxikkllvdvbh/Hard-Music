package ru.hardloschka.hardmusic;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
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
    private static volatile WebView activeWebView;
    private static final int PICK_AUDIO = 2204;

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

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_AUDIO && resultCode == RESULT_OK && data != null) {
            network.execute(() -> {
                org.json.JSONArray imported = new org.json.JSONArray();
                try {
                    if (data.getClipData() != null) {
                        for (int i=0;i<data.getClipData().getItemCount();i++) copyPicked(data.getClipData().getItemAt(i).getUri(), imported);
                    } else if (data.getData() != null) copyPicked(data.getData(), imported);
                } catch (Exception ignored) {}
                String payload = imported.toString();
                runOnUiThread(() -> { if (webView != null) webView.evaluateJavascript("window.onLocalTracksImported(" + JSONObject.quote(payload) + ")", null); });
            });
        }
    }

    private void copyPicked(Uri uri, org.json.JSONArray out) throws Exception {
        String name = "Трек";
        try (android.database.Cursor c = getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (c != null && c.moveToFirst()) name = c.getString(0); }
        String safe = name == null ? "Трек" : name.replaceAll("[^\\p{L}\\p{N}._ -]", "_");
        String id = java.util.UUID.randomUUID().toString();
        String extension = null;
        int dot = safe.lastIndexOf('.');
        if (dot >= 0 && dot < safe.length() - 1) extension = safe.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
        if (extension == null || !extension.matches("[a-z0-9]{1,8}")) {
            String mime = getContentResolver().getType(uri);
            extension = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
        }
        if (extension == null || !extension.matches("[a-zA-Z0-9]{1,8}")) extension = "mp3";
        File dir = new File(getFilesDir(), "local_music"); if (!dir.exists() && !dir.mkdirs()) throw new Exception("Cannot create music folder");
        File target = new File(dir, id + "." + extension);
        try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream fileOut = new FileOutputStream(target)) {
            if (in == null) throw new Exception("Cannot open audio");
            byte[] b = new byte[16384]; int n; long total = 0;
            while ((n=in.read(b))!=-1) { total += n; if (total > 250L * 1024L * 1024L) throw new Exception("Audio file is too large"); fileOut.write(b,0,n); }
        } catch (Exception e) { if (target.exists()) target.delete(); throw e; }
        String title = safe.replaceFirst("\\.[^.]+$", "");
        JSONObject item = new JSONObject(); item.put("localId", id); item.put("trackName", title); item.put("artistName", "Моя музыка"); item.put("localUrl", Uri.fromFile(target).toString()); out.put(item);
    }

    public class MusicApiBridge {
        @JavascriptInterface public String getAppVersion() { try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return "3.6"; } }
        @JavascriptInterface public void openAudioPicker() { runOnUiThread(() -> { Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT); pick.setType("audio/*"); pick.addCategory(Intent.CATEGORY_OPENABLE); pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true); startActivityForResult(pick, PICK_AUDIO); }); }
        @JavascriptInterface
        public void openExternal(String url) {
            runOnUiThread(() -> {
                try {
                    if (url == null || !url.startsWith("https://")) return;
                    Uri uri = Uri.parse(url);
                    String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(java.util.Locale.US);
                    if ("music.youtube.com".equals(host)) {
                        Intent musicIntent = new Intent(Intent.ACTION_VIEW, uri);
                        musicIntent.setPackage("com.google.android.apps.youtube.music");
                        try { startActivity(musicIntent); }
                        catch (Exception notInstalled) { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
                    } else if ("youtube.com".equals(host) || "www.youtube.com".equals(host) || "youtu.be".equals(host)) {
                        Intent videoIntent = new Intent(Intent.ACTION_VIEW, uri);
                        videoIntent.setPackage("com.google.android.youtube");
                        try { startActivity(videoIntent); }
                        catch (Exception notInstalled) { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
                    }
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void searchYouTube(String term, int requestId, String mode, String apiKey) {
            network.execute(() -> {
                HttpURLConnection connection = null;
                String response;
                try {
                    Uri.Builder builder = Uri.parse("https://www.googleapis.com/youtube/v3/search").buildUpon()
                        .appendQueryParameter("part", "snippet").appendQueryParameter("type", "video")
                        .appendQueryParameter("videoCategoryId", "10").appendQueryParameter("maxResults", "50")
                        .appendQueryParameter("key", apiKey == null ? "" : apiKey.trim());
                    String query = term == null ? "" : term.trim();
                    if (query.isEmpty()) query = "popular music";
                    builder.appendQueryParameter("q", query);
                    if ("new".equals(mode)) builder.appendQueryParameter("order", "date");
                    else if ("popular".equals(mode) || "wave".equals(mode)) builder.appendQueryParameter("order", "viewCount");
                    else builder.appendQueryParameter("order", "relevance");
                    URL url = new URL(builder.build().toString());
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setConnectTimeout(15000); connection.setReadTimeout(25000);
                    connection.setRequestProperty("Accept", "application/json");
                    int code = connection.getResponseCode();
                    InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                    if (stream == null) throw new Exception("YouTube API HTTP " + code);
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                        String line; while ((line = reader.readLine()) != null) body.append(line);
                    }
                    if (code < 200 || code >= 300) throw new Exception("YouTube API: " + body);
                    JSONObject root = new JSONObject(body.toString());
                    org.json.JSONArray source = root.optJSONArray("items"), normalized = new org.json.JSONArray();
                    if (source != null) for (int i=0;i<source.length();i++) {
                        JSONObject item=source.optJSONObject(i); if(item==null) continue;
                        JSONObject id=item.optJSONObject("id"), snippet=item.optJSONObject("snippet");
                        if(id==null||snippet==null) continue;
                        String videoId=id.optString("videoId",""); if(videoId.isEmpty()) continue;
                        JSONObject thumbs=snippet.optJSONObject("thumbnails"), medium=thumbs==null?null:thumbs.optJSONObject("medium");
                        JSONObject track=new JSONObject();
                        track.put("trackId","yt_"+videoId);
                        track.put("trackName",snippet.optString("title","YouTube video"));
                        track.put("artistName",snippet.optString("channelTitle","YouTube"));
                        track.put("collectionName","YouTube");
                        track.put("artworkUrl100",medium==null?"":medium.optString("url",""));
                        track.put("source","youtube");
                        track.put("shareUrl","https://www.youtube.com/watch?v="+videoId);
                        normalized.put(track);
                    }
                    JSONObject result=new JSONObject(); result.put("resultCount",normalized.length()); result.put("results",normalized);
                    response=result.toString();
                } catch(Exception e) {
                    response=new JSONObject(java.util.Collections.singletonMap("error",e.getMessage()==null?"YouTube search failed":e.getMessage())).toString();
                } finally { if(connection!=null) connection.disconnect(); }
                final String result=response;
                runOnUiThread(()->{if(webView!=null)webView.evaluateJavascript("window.onMusicSearchResult("+requestId+","+JSONObject.quote(result)+")",null);});
            });
        }

        @JavascriptInterface
        public void searchSoundCloud(String term, int requestId, String mode, String clientId) {
            network.execute(() -> {
                HttpURLConnection connection = null;
                String response;
                try {
                    String query=term==null?"":term.trim();
                    if(query.isEmpty()) query="popular music";
                    Uri.Builder builder=Uri.parse("https://api-v2.soundcloud.com/search/tracks").buildUpon()
                        .appendQueryParameter("q",query).appendQueryParameter("limit","50")
                        .appendQueryParameter("client_id",clientId==null?"":clientId.trim());
                    if("popular".equals(mode)||"wave".equals(mode)) builder.appendQueryParameter("sort","popular");
                    URL url=new URL(builder.build().toString());
                    connection=(HttpURLConnection)url.openConnection();
                    connection.setConnectTimeout(15000);connection.setReadTimeout(25000);
                    connection.setRequestProperty("Accept","application/json");
                    connection.setRequestProperty("User-Agent","Mozilla/5.0 SONORA Android");
                    int code=connection.getResponseCode();
                    InputStream stream=code>=200&&code<300?connection.getInputStream():connection.getErrorStream();
                    if(stream==null)throw new Exception("SoundCloud API HTTP "+code);
                    StringBuilder body=new StringBuilder();
                    try(BufferedReader reader=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))){String line;while((line=reader.readLine())!=null)body.append(line);}
                    if(code<200||code>=300)throw new Exception("SoundCloud API: "+body);
                    JSONObject root=new JSONObject(body.toString());
                    org.json.JSONArray source=root.optJSONArray("collection"),normalized=new org.json.JSONArray();
                    if(source!=null)for(int i=0;i<source.length();i++){
                        JSONObject item=source.optJSONObject(i);if(item==null)continue;
                        String id=item.optString("id","");if(id.isEmpty())continue;
                        String streamUrl="";
                        JSONObject media=item.optJSONObject("media");
                        org.json.JSONArray trans=media==null?null:media.optJSONArray("transcodings");
                        if(trans!=null)for(int k=0;k<trans.length();k++){
                            JSONObject tr=trans.optJSONObject(k);if(tr==null)continue;
                            JSONObject format=tr.optJSONObject("format");
                            if(format!=null&&"progressive".equals(format.optString("protocol"))){streamUrl=tr.optString("url","");break;}
                        }
                        if(streamUrl.isEmpty())continue;
                        JSONObject track=new JSONObject();
                        track.put("trackId","sc_"+id);track.put("trackName",item.optString("title","SoundCloud track"));
                        JSONObject user=item.optJSONObject("user");
                        track.put("artistName",user==null?"SoundCloud":user.optString("username","SoundCloud"));
                        track.put("collectionName","SoundCloud");
                        track.put("artworkUrl100",item.optString("artwork_url",""));
                        track.put("previewUrl",streamUrl+(streamUrl.contains("?")?"&":"?")+"client_id="+URLEncoder.encode(clientId,"UTF-8"));
                        track.put("duration",item.optLong("duration",0)/1000);
                        track.put("source","soundcloud");track.put("shareUrl",item.optString("permalink_url",""));
                        normalized.put(track);
                    }
                    JSONObject result=new JSONObject();result.put("resultCount",normalized.length());result.put("results",normalized);
                    response=result.toString();
                }catch(Exception e){
                    response=new JSONObject(java.util.Collections.singletonMap("error",e.getMessage()==null?"SoundCloud search failed":e.getMessage())).toString();
                }finally{if(connection!=null)connection.disconnect();}
                final String result=response;
                runOnUiThread(()->{if(webView!=null)webView.evaluateJavascript("window.onMusicSearchResult("+requestId+","+JSONObject.quote(result)+")",null);});
            });
        }

        @JavascriptInterface
        public void searchAudius(String term, int requestId, String mode, String unusedCredential) {
            network.execute(() -> {
                HttpURLConnection connection = null;
                String response;
                try {
                    Uri.Builder builder = Uri.parse("https://discoveryprovider.audius.co/v1/tracks/search").buildUpon()
                        .appendQueryParameter("limit", "50")
                        .appendQueryParameter("app_name", "SONORA");
                    if ("popular".equals(mode) || "wave".equals(mode)) builder.appendQueryParameter("sort_method", "popular");
                    else if ("new".equals(mode)) builder.appendQueryParameter("sort_method", "recent");
                    else builder.appendQueryParameter("sort_method", "relevant");
                    String query = term == null ? "" : term.trim();
                    if (query.isEmpty()) {
                        if ("popular".equals(mode)) query = "popular";
                        else if ("new".equals(mode)) query = "new releases";
                        else query = "electronic hip hop pop";
                    }
                    builder.appendQueryParameter("query", query);
                    URL url = new URL(builder.build().toString());
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(25000);
                    connection.setRequestProperty("Accept", "application/json");
                    connection.setRequestProperty("User-Agent", "SONORA/3.6 Android");
                    int code = connection.getResponseCode();
                    InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                    if (stream == null) throw new Exception("Audius HTTP " + code);
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                    }
                    if (code < 200 || code >= 300) throw new Exception("Audius HTTP " + code);
                    JSONObject root = new JSONObject(body.toString());
                    org.json.JSONArray source = root.optJSONArray("data");
                    org.json.JSONArray normalized = new org.json.JSONArray();
                    if (source != null) {
                        for (int i = 0; i < source.length(); i++) {
                            JSONObject item = source.optJSONObject(i);
                            if (item == null) continue;
                            String id = item.optString("id", "");
                            if (id.isEmpty()) continue;
                            JSONObject user = item.optJSONObject("user");
                            JSONObject artwork = item.optJSONObject("artwork");
                            String image = "";
                            if (artwork != null) image = artwork.optString("150x150", artwork.optString("480x480", ""));
                            String streamUrl = Uri.parse("https://api.audius.co/v1/tracks/" + Uri.encode(id) + "/stream").buildUpon()
                                .appendQueryParameter("skip_play_count", "true").build().toString();
                            JSONObject track = new JSONObject();
                            track.put("trackId", "au_" + id);
                            track.put("trackName", item.optString("title", "Без названия"));
                            track.put("artistName", user == null ? "Audius" : user.optString("name", "Audius"));
                            track.put("collectionName", item.optString("album_name", ""));
                            track.put("artworkUrl100", image);
                            track.put("previewUrl", streamUrl);
                            track.put("duration", item.optInt("duration", 0));
                            track.put("source", "audius");
                            track.put("downloadAllowed", item.optBoolean("is_downloadable", item.optBoolean("downloadable", false)));
                            track.put("shareUrl", item.optString("permalink", ""));
                            normalized.put(track);
                        }
                    }
                    JSONObject result = new JSONObject();
                    result.put("resultCount", normalized.length());
                    result.put("results", normalized);
                    response = result.toString();
                } catch (Exception e) {
                    response = new JSONObject(java.util.Collections.singletonMap("error",
                        e.getMessage() == null ? "Audius network error" : e.getMessage())).toString();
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
                    connection.setRequestProperty("User-Agent", "SONORA/3.5 Android");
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
        public void importAudiusPlaylist(String shareUrl, int requestId) {
            network.execute(() -> {
                HttpURLConnection connection = null;
                String response;
                try {
                    Uri shared = Uri.parse(shareUrl == null ? "" : shareUrl.trim());
                    String host = shared.getHost() == null ? "" : shared.getHost().toLowerCase(java.util.Locale.US);
                    if (!"https".equalsIgnoreCase(shared.getScheme()) || !("audius.co".equals(host) || "www.audius.co".equals(host) || "m.audius.co".equals(host))) {
                        throw new Exception("Пока поддерживаются ссылки только на плейлисты Audius");
                    }
                    Uri resolve = Uri.parse("https://api.audius.co/v1/resolve").buildUpon()
                        .appendQueryParameter("url", shared.toString()).build();
                    URL resolveUrl = new URL(resolve.toString());
                    connection = (HttpURLConnection) resolveUrl.openConnection();
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(18000);
                    connection.setInstanceFollowRedirects(false);
                    connection.setRequestProperty("Accept", "application/json");
                    connection.setRequestProperty("User-Agent", "SONORA/3.5 Android");
                    int code = connection.getResponseCode();
                    String location = connection.getHeaderField("Location");
                    String body = "";
                    InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                    if (stream != null) {
                        StringBuilder text = new StringBuilder();
                        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                            String line; while ((line = reader.readLine()) != null) text.append(line);
                        }
                        body = text.toString();
                    }
                    connection.disconnect();
                    connection = null;
                    String playlistId = "";
                    String playlistName = "Импортированный плейлист";
                    if (location != null && location.contains("/playlists/")) {
                        java.util.regex.Matcher match = java.util.regex.Pattern.compile("/playlists/([^/?]+)").matcher(location);
                        if (match.find()) playlistId = match.group(1);
                    }
                    if (!body.isEmpty()) {
                        JSONObject resolved = new JSONObject(body);
                        JSONObject data = resolved.optJSONObject("data");
                        if (data == null) {
                            org.json.JSONArray resolvedItems = resolved.optJSONArray("data");
                            if (resolvedItems != null && resolvedItems.length() > 0) data = resolvedItems.optJSONObject(0);
                        }
                        if (data != null) {
                            String type = data.optString("type", data.optString("entity_type", ""));
                            if (type.toLowerCase(java.util.Locale.US).contains("playlist") || data.has("playlist_id") || data.has("playlist_name")) {
                                playlistId = data.optString("id", data.optString("playlist_id", playlistId));
                                playlistName = data.optString("playlist_name", data.optString("name", data.optString("title", playlistName)));
                            }
                        }
                    }
                    if (playlistId.isEmpty()) throw new Exception("Не удалось распознать ссылку как плейлист Audius");
                    HttpURLConnection detailsConnection = null;
                    try {
                        URL detailsUrl = new URL("https://api.audius.co/v1/playlists/" + Uri.encode(playlistId));
                        detailsConnection = (HttpURLConnection) detailsUrl.openConnection();
                        detailsConnection.setConnectTimeout(10000);
                        detailsConnection.setReadTimeout(15000);
                        detailsConnection.setRequestProperty("Accept", "application/json");
                        int detailsCode = detailsConnection.getResponseCode();
                        InputStream detailsStream = detailsCode >= 200 && detailsCode < 300 ? detailsConnection.getInputStream() : detailsConnection.getErrorStream();
                        if (detailsStream != null) {
                            StringBuilder detailsBody = new StringBuilder();
                            try (BufferedReader reader = new BufferedReader(new InputStreamReader(detailsStream, StandardCharsets.UTF_8))) {
                                String line; while ((line = reader.readLine()) != null) detailsBody.append(line);
                            }
                            JSONObject detailsRoot = new JSONObject(detailsBody.toString());
                            org.json.JSONArray detailsData = detailsRoot.optJSONArray("data");
                            if (detailsData != null && detailsData.length() > 0) {
                                JSONObject details = detailsData.optJSONObject(0);
                                if (details != null) playlistName = details.optString("playlist_name", playlistName);
                            }
                        }
                    } catch (Exception ignored) {
                    } finally {
                        if (detailsConnection != null) detailsConnection.disconnect();
                    }
                    URL tracksUrl = new URL("https://api.audius.co/v1/playlists/" + Uri.encode(playlistId) + "/tracks?limit=100");
                    connection = (HttpURLConnection) tracksUrl.openConnection();
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(20000);
                    connection.setRequestProperty("Accept", "application/json");
                    connection.setRequestProperty("User-Agent", "SONORA/3.5 Android");
                    int tracksCode = connection.getResponseCode();
                    InputStream tracksStream = tracksCode >= 200 && tracksCode < 300 ? connection.getInputStream() : connection.getErrorStream();
                    if (tracksStream == null) throw new Exception("Не удалось загрузить список треков");
                    StringBuilder tracksBody = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(tracksStream, StandardCharsets.UTF_8))) {
                        String line; while ((line = reader.readLine()) != null) tracksBody.append(line);
                    }
                    if (tracksCode < 200 || tracksCode >= 300) throw new Exception("Audius HTTP " + tracksCode);
                    JSONObject root = new JSONObject(tracksBody.toString());
                    JSONObject meta = root.optJSONObject("playlist");
                    if (meta != null) playlistName = meta.optString("playlist_name", playlistName);
                    org.json.JSONArray source = root.optJSONArray("data");
                    org.json.JSONArray tracks = new org.json.JSONArray();
                    if (source != null) {
                        for (int i = 0; i < source.length(); i++) {
                            JSONObject item = source.optJSONObject(i);
                            if (item == null) continue;
                            String id = item.optString("id", "");
                            if (id.isEmpty()) continue;
                            JSONObject user = item.optJSONObject("user");
                            JSONObject artwork = item.optJSONObject("artwork");
                            String image = artwork == null ? "" : artwork.optString("150x150", artwork.optString("480x480", ""));
                            JSONObject track = new JSONObject();
                            track.put("trackId", "au_" + id);
                            track.put("trackName", item.optString("title", "Без названия"));
                            track.put("artistName", user == null ? "Audius" : user.optString("name", "Audius"));
                            track.put("collectionName", playlistName);
                            track.put("artworkUrl100", image);
                            track.put("previewUrl", "https://api.audius.co/v1/tracks/" + Uri.encode(id) + "/stream?app_name=SONORA");
                            track.put("duration", item.optInt("duration", 0));
                            track.put("source", "audius");
                            track.put("downloadAllowed", item.optBoolean("is_downloadable", item.optBoolean("downloadable", false)));
                            track.put("shareUrl", item.optString("permalink", ""));
                            tracks.put(track);
                        }
                    }
                    if (tracks.length() == 0) throw new Exception("В этом плейлисте нет доступных треков");
                    JSONObject result = new JSONObject();
                    result.put("name", playlistName);
                    result.put("tracks", tracks);
                    response = result.toString();
                } catch (Exception e) {
                    response = new JSONObject(java.util.Collections.singletonMap("error",
                        e.getMessage() == null ? "Не удалось импортировать плейлист" : e.getMessage())).toString();
                } finally {
                    if (connection != null) connection.disconnect();
                }
                final String result = response;
                runOnUiThread(() -> {
                    if (webView != null) webView.evaluateJavascript("window.onAudiusPlaylistImported(" + requestId + "," + JSONObject.quote(result) + ")", null);
                });
            });
        }

        private JSONObject fetchYouTubeJson(String requestUrl) throws Exception {
            HttpURLConnection request = null;
            try {
                request = (HttpURLConnection) new URL(requestUrl).openConnection();
                request.setConnectTimeout(12000);
                request.setReadTimeout(18000);
                request.setRequestMethod("GET");
                request.setRequestProperty("Accept", "application/json");
                request.setRequestProperty("User-Agent", "SONORA/3.6 Android");
                int code = request.getResponseCode();
                InputStream stream = code >= 200 && code < 300 ? request.getInputStream() : request.getErrorStream();
                if (stream == null) throw new Exception("YouTube API HTTP " + code);
                StringBuilder body = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) body.append(line);
                }
                JSONObject json = new JSONObject(body.toString());
                if (code < 200 || code >= 300) {
                    JSONObject error = json.optJSONObject("error");
                    String message = error == null ? "" : error.optString("message", "");
                    if (message.isEmpty()) message = "YouTube API HTTP " + code;
                    throw new Exception(message);
                }
                return json;
            } finally {
                if (request != null) request.disconnect();
            }
        }

        @JavascriptInterface
        public void importYouTubePlaylist(String shareUrl, String apiKey, int requestId) {
            network.execute(() -> {
                String response;
                try {
                    String key = apiKey == null ? "" : apiKey.trim();
                    if (key.isEmpty()) throw new Exception("Добавь YouTube Data API Key в настройках SONORA");
                    Uri shared = Uri.parse(shareUrl == null ? "" : shareUrl.trim());
                    String host = shared.getHost() == null ? "" : shared.getHost().toLowerCase(java.util.Locale.US);
                    boolean allowedHost = "youtube.com".equals(host) || "www.youtube.com".equals(host)
                        || "m.youtube.com".equals(host) || "music.youtube.com".equals(host) || "youtu.be".equals(host);
                    if (!"https".equalsIgnoreCase(shared.getScheme()) || !allowedHost) {
                        throw new Exception("Нужна HTTPS-ссылка на YouTube");
                    }
                    String playlistId = shared.getQueryParameter("list");
                    if (playlistId == null || !playlistId.matches("[A-Za-z0-9_-]{10,128}")) {
                        throw new Exception("В ссылке не найден ID плейлиста YouTube");
                    }

                    String playlistName = "Плейлист YouTube";
                    Uri.Builder detailsUrl = Uri.parse("https://www.googleapis.com/youtube/v3/playlists").buildUpon()
                        .appendQueryParameter("part", "snippet")
                        .appendQueryParameter("id", playlistId)
                        .appendQueryParameter("key", key);
                    JSONObject details = fetchYouTubeJson(detailsUrl.toString());
                    org.json.JSONArray detailItems = details.optJSONArray("items");
                    if (detailItems != null && detailItems.length() > 0) {
                        JSONObject snippet = detailItems.optJSONObject(0) == null ? null : detailItems.optJSONObject(0).optJSONObject("snippet");
                        if (snippet != null) playlistName = snippet.optString("title", playlistName);
                    }

                    org.json.JSONArray tracks = new org.json.JSONArray();
                    String pageToken = null;
                    boolean truncated = false;
                    for (int page = 0; page < 10; page++) {
                        Uri.Builder itemsUrl = Uri.parse("https://www.googleapis.com/youtube/v3/playlistItems").buildUpon()
                            .appendQueryParameter("part", "snippet,contentDetails")
                            .appendQueryParameter("maxResults", "50")
                            .appendQueryParameter("playlistId", playlistId)
                            .appendQueryParameter("key", key);
                        if (pageToken != null && !pageToken.isEmpty()) itemsUrl.appendQueryParameter("pageToken", pageToken);
                        JSONObject pageData = fetchYouTubeJson(itemsUrl.toString());
                        org.json.JSONArray items = pageData.optJSONArray("items");
                        if (items != null) {
                            for (int i = 0; i < items.length(); i++) {
                                JSONObject item = items.optJSONObject(i);
                                if (item == null) continue;
                                JSONObject snippet = item.optJSONObject("snippet");
                                JSONObject content = item.optJSONObject("contentDetails");
                                JSONObject resource = snippet == null ? null : snippet.optJSONObject("resourceId");
                                String videoId = resource == null ? "" : resource.optString("videoId", "");
                                if (videoId.isEmpty() && content != null) videoId = content.optString("videoId", "");
                                if (videoId.isEmpty()) continue;

                                String title = snippet == null ? "Видео YouTube" : snippet.optString("title", "Видео YouTube");
                                if ("Deleted video".equalsIgnoreCase(title) || "Private video".equalsIgnoreCase(title)) continue;
                                JSONObject thumbnails = snippet == null ? null : snippet.optJSONObject("thumbnails");
                                JSONObject thumb = thumbnails == null ? null : thumbnails.optJSONObject("high");
                                if (thumb == null && thumbnails != null) thumb = thumbnails.optJSONObject("medium");
                                if (thumb == null && thumbnails != null) thumb = thumbnails.optJSONObject("default");
                                String image = thumb == null ? "" : thumb.optString("url", "");
                                JSONObject track = new JSONObject();
                                track.put("trackId", "yt_" + videoId);
                                track.put("trackName", title);
                                track.put("artistName", snippet == null ? "YouTube" : snippet.optString("videoOwnerChannelTitle", snippet.optString("channelTitle", "YouTube")));
                                track.put("collectionName", playlistName);
                                track.put("artworkUrl100", image);
                                track.put("duration", 0);
                                track.put("source", "youtube");
                                track.put("downloadAllowed", false);
                                track.put("shareUrl", "https://www.youtube.com/watch?v=" + videoId);
                                tracks.put(track);
                            }
                        }
                        pageToken = pageData.optString("nextPageToken", "");
                        if (page == 9 && !pageToken.isEmpty()) truncated = true;
                        if (pageToken.isEmpty() || items == null || items.length() == 0) break;
                    }
                    if (tracks.length() == 0) throw new Exception("В плейлисте нет доступных видео");
                    JSONObject result = new JSONObject();
                    result.put("name", playlistName);
                    result.put("tracks", tracks);
                    result.put("source", "youtube");
                    result.put("truncated", truncated);
                    response = result.toString();
                } catch (Exception e) {
                    response = new JSONObject(java.util.Collections.singletonMap("error",
                        e.getMessage() == null ? "Не удалось импортировать плейлист YouTube" : e.getMessage())).toString();
                }
                final String result = response;
                runOnUiThread(() -> {
                    if (webView != null) webView.evaluateJavascript("window.onPlaylistImported(" + requestId + "," + JSONObject.quote(result) + ")", null);
                });
            });
        }

        @JavascriptInterface
        public void resolveSoundCloudStream(String transcodingUrl, int requestId) {
            network.execute(() -> {
                HttpURLConnection connection = null;
                String response;
                try {
                    if (transcodingUrl == null || !transcodingUrl.startsWith("https://api-v2.soundcloud.com/")) throw new Exception("Недопустимый адрес потока");
                    URL url = new URL(transcodingUrl);
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(18000);
                    connection.setRequestProperty("Accept", "application/json");
                    connection.setRequestProperty("User-Agent", "Mozilla/5.0 SONORA Android");
                    int code = connection.getResponseCode();
                    InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                    if (stream == null) throw new Exception("SoundCloud не вернул аудиопоток");
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                    }
                    if (code < 200 || code >= 300) throw new Exception("SoundCloud HTTP " + code);
                    String streamUrl = new JSONObject(body.toString()).optString("url", "");
                    if (!streamUrl.startsWith("https://")) throw new Exception("Поток недоступен");
                    response = new JSONObject(java.util.Collections.singletonMap("url", streamUrl)).toString();
                } catch (Exception e) {
                    response = new JSONObject(java.util.Collections.singletonMap("error",
                        e.getMessage() == null ? "Не удалось получить аудиопоток" : e.getMessage())).toString();
                } finally {
                    if (connection != null) connection.disconnect();
                }
                final String result = response;
                runOnUiThread(() -> {
                    if (webView != null) webView.evaluateJavascript("window.onStreamResolved(" + requestId + "," + JSONObject.quote(result) + ")", null);
                });
            });
        }

        @JavascriptInterface
        public void fetchLyrics(String trackName, String artistName, int duration, int requestId) {
            network.execute(() -> {
                HttpURLConnection connection = null;
                String response;
                try {
                    Uri.Builder builder = Uri.parse("https://lrclib.net/api/get").buildUpon()
                        .appendQueryParameter("track_name", trackName == null ? "" : trackName)
                        .appendQueryParameter("artist_name", artistName == null ? "" : artistName);
                    if (duration > 0) builder.appendQueryParameter("duration", String.valueOf(duration));
                    URL url = new URL(builder.build().toString());
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(18000);
                    connection.setRequestProperty("Accept", "application/json");
                    connection.setRequestProperty("User-Agent", "SONORA/3.5 (Android music player)");
                    int code = connection.getResponseCode();
                    InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                    if (stream == null) throw new Exception("Текст песни не найден");
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                    }
                    if (code < 200 || code >= 300) throw new Exception("Текст песни не найден");
                    JSONObject item = new JSONObject(body.toString());
                    JSONObject result = new JSONObject();
                    result.put("plainLyrics", item.optString("plainLyrics", ""));
                    result.put("syncedLyrics", item.optString("syncedLyrics", ""));
                    result.put("instrumental", item.optBoolean("instrumental", false));
                    result.put("source", "LRCLIB");
                    response = result.toString();
                    if (item.optString("plainLyrics", "").isEmpty() && item.optString("syncedLyrics", "").isEmpty() && !item.optBoolean("instrumental", false)) {
                        response = new JSONObject(java.util.Collections.singletonMap("error", "Текст для этого трека не найден")).toString();
                    }
                } catch (Exception e) {
                    response = new JSONObject(java.util.Collections.singletonMap("error",
                        e.getMessage() == null ? "Не удалось загрузить текст" : e.getMessage())).toString();
                } finally {
                    if (connection != null) connection.disconnect();
                }
                final String result = response;
                runOnUiThread(() -> {
                    if (webView != null) webView.evaluateJavascript("window.onLyricsResult(" + requestId + "," + JSONObject.quote(result) + ")", null);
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
                    if (trackId == null || !(trackId.matches("[0-9]{1,20}") || trackId.matches("au_[A-Za-z0-9_-]{1,80}"))) throw new Exception("Invalid track ID");
                    java.io.File dir = target.getParentFile();
                    if (!dir.exists() && !dir.mkdirs()) throw new Exception("Cannot create storage");
                    String downloadUrl = previewUrl == null ? "" : previewUrl;
                    if (trackId.startsWith("au_")) {
                        String audiusId = trackId.substring(3);
                        downloadUrl = "https://api.audius.co/v1/tracks/" + Uri.encode(audiusId) + "/download?app_name=SONORA";
                    }
                    if (!downloadUrl.startsWith("https://")) throw new Exception("Invalid download URL");
                    URL url = new URL(downloadUrl);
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
            String safe = trackId != null && (trackId.matches("[0-9]{1,20}") || trackId.matches("au_[A-Za-z0-9_-]{1,80}")) ? trackId : "invalid";
            String extension = safe.startsWith("au_") ? ".mp3" : ".m4a";
            return new java.io.File(new java.io.File(getFilesDir(), "previews"), safe + extension);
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