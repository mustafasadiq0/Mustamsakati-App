package org.mustamsakati.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Offline image reader. Runs Tesseract (WebAssembly, Arabic+English) and jsQR inside a hidden WebView.
 * All files are served from the APK's assets through an intercepted virtual host; the app has no INTERNET
 * permission, and every request outside that host is refused.
 */
final class OcrHelper {
    interface Listener {
        void onProgress(int percent, String status);
        void onResult(String json);
    }

    static final String HOST = "appassets.androidplatform.net";
    private static final String BASE = "https://" + HOST + "/ocr/index.html";

    private final Activity act;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WebView web;
    private boolean pageReady;
    private String pendingRun;
    private volatile byte[] image;
    private int seq;
    private Listener listener;
    private Runnable timeout;

    OcrHelper(Activity a) { act = a; }

    boolean busy() { return listener != null; }

    // ---------------------------------------------------------------- image loading

    /** Decodes, rotates by EXIF, and down-scales the image to a size Tesseract handles well. Returns null on failure. */
    static byte[] prepareImage(Activity a, Uri uri) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in = a.getContentResolver().openInputStream(uri);
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, o);
            in.close();
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int sample = 1;
            while (o.outWidth / (sample * 2) >= 1400 && (long) (o.outWidth / (sample * 2)) * (o.outHeight / (sample * 2)) >= 1_500_000L) sample *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = sample;
            in = a.getContentResolver().openInputStream(uri);
            Bitmap bm = BitmapFactory.decodeStream(in, null, d);
            if (in != null) in.close();
            if (bm == null) return null;
            int rot = exifRotation(a, uri);
            float scale = 1f;
            int w = bm.getWidth(), h = bm.getHeight();
            if (w > 2000) scale = 2000f / w;
            if (h * scale > 12000) scale = 12000f / h;
            if (rot != 0 || scale < 1f) {
                Matrix m = new Matrix();
                if (scale < 1f) m.postScale(scale, scale);
                if (rot != 0) m.postRotate(rot);
                Bitmap r = Bitmap.createBitmap(bm, 0, 0, w, h, m, true);
                if (r != bm) bm.recycle();
                bm = r;
            }
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            bm.compress(Bitmap.CompressFormat.JPEG, 92, bo);
            bm.recycle();
            return bo.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    /** EXIF orientation via reflection (ExifInterface(InputStream) is API 24+). */
    private static int exifRotation(Activity a, Uri uri) {
        InputStream in = null;
        try {
            Class<?> c = Class.forName("android.media.ExifInterface");
            in = a.getContentResolver().openInputStream(uri);
            Object ex = c.getConstructor(InputStream.class).newInstance(in);
            int or = (Integer) c.getMethod("getAttributeInt", String.class, int.class).invoke(ex, "Orientation", 1);
            return or == 6 ? 90 : or == 3 ? 180 : or == 8 ? 270 : 0;
        } catch (Throwable t) {
            return 0;
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) {}
        }
    }

    // ---------------------------------------------------------------- WebView

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void ensureWeb() {
        if (web != null) return;
        web = new WebView(act);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setDomStorageEnabled(false);
        s.setGeolocationEnabled(false);
        s.setSaveFormData(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        web.addJavascriptInterface(new Bridge(), "MstBridge");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                return serve(req.getUrl());
            }

            @Override
            @SuppressWarnings("deprecation")
            public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                return serve(Uri.parse(url));
            }

            // API 24+ overload (not in the API 23 stubs, still dispatched at runtime)
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) { return true; }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) { return true; }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                if (pendingRun != null) {
                    String js = pendingRun;
                    pendingRun = null;
                    web.evaluateJavascript(js, null);
                }
            }
        });
        pageReady = false;
        web.loadUrl(BASE);
    }

    private static final Map<String, String> MIME = new HashMap<String, String>();
    static {
        MIME.put("html", "text/html");
        MIME.put("js", "application/javascript");
        MIME.put("gz", "application/gzip");
        MIME.put("wasm", "application/wasm");
        MIME.put("json", "application/json");
    }

    private WebResourceResponse serve(Uri u) {
        try {
            if (u == null || !HOST.equals(u.getHost()) || !"https".equals(u.getScheme())) return blocked();
            String path = u.getPath() == null ? "" : u.getPath();
            if (path.startsWith("/img/")) {
                byte[] b = image;
                if (b == null) return blocked();
                return resp("image/jpeg", new ByteArrayInputStream(b));
            }
            if (!path.startsWith("/ocr/") || path.contains("..")) return blocked();
            String asset = path.substring(1);
            String ext = asset.substring(asset.lastIndexOf('.') + 1);
            String mime = MIME.containsKey(ext) ? MIME.get(ext) : "application/octet-stream";
            InputStream in = act.getAssets().open(asset, AssetManager.ACCESS_STREAMING);
            return resp(mime, in);
        } catch (Exception e) {
            return blocked();
        }
    }

    private static WebResourceResponse resp(String mime, InputStream in) {
        WebResourceResponse r = new WebResourceResponse(mime, mime.startsWith("text") || mime.contains("javascript") ? "UTF-8" : null, in);
        Map<String, String> h = new HashMap<String, String>();
        h.put("Access-Control-Allow-Origin", "https://" + HOST);
        h.put("Cache-Control", "no-store");
        r.setResponseHeaders(h);
        return r;
    }

    private static WebResourceResponse blocked() {
        WebResourceResponse r = new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
        r.setStatusCodeAndReasonPhrase(403, "Blocked");
        return r;
    }

    final class Bridge {
        @JavascriptInterface
        public void onProgress(final int p, final String status) {
            ui.post(new Runnable() { public void run() { if (listener != null) listener.onProgress(p, status); } });
        }

        @JavascriptInterface
        public void onResult(final String json) {
            ui.post(new Runnable() { public void run() { finish(json); } });
        }
    }

    // ---------------------------------------------------------------- run

    void run(byte[] jpeg, Listener l) {
        image = jpeg;
        listener = l;
        seq++;
        ensureWeb();
        String js = "dir3Run('/img/current.jpg?n=" + seq + "')";
        if (pageReady) web.evaluateJavascript(js, null);
        else pendingRun = js;
        if (timeout != null) ui.removeCallbacks(timeout);
        timeout = new Runnable() {
            public void run() { finish("{\"ok\":false,\"error\":\"timeout\"}"); }
        };
        ui.postDelayed(timeout, 150_000);
    }

    private void finish(String json) {
        if (timeout != null) { ui.removeCallbacks(timeout); timeout = null; }
        Listener l = listener;
        listener = null;
        image = null;
        if (l != null) l.onResult(json);
    }

    void destroy() {
        if (timeout != null) ui.removeCallbacks(timeout);
        listener = null;
        image = null;
        if (web != null) {
            web.removeJavascriptInterface("MstBridge");
            web.destroy();
            web = null;
        }
    }
}
