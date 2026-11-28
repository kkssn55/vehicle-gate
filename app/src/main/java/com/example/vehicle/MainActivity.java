package com.example.vehicle;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.provider.MediaStore;
import android.webkit.ValueCallback;
import androidx.core.content.FileProvider;
import java.io.File;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.webkit.WebViewAssetLoader;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import java.util.Locale;

public class MainActivity extends Activity {
    WebView web;
    TextToSpeech tts;
    PermissionRequest pending;
    TextRecognizer rec;
    static final int REQ_FILE = 2;
    ValueCallback<Uri[]> fileCb;
    Uri photoUri;

    void js(String code) { runOnUiThread(() -> web.evaluateJavascript(code, null)); }

    void finishPick(Uri[] r) {
        if (fileCb != null) { fileCb.onReceiveValue(r); fileCb = null; }
        if (r == null) js("window.onPickCancel&&window.onPickCancel()");
    }

    // <input type=file> 처리: capture 속성이 있으면 카메라 앱, 없으면 갤러리
    boolean openChooser(ValueCallback<Uri[]> cb, WebChromeClient.FileChooserParams p) {
        if (fileCb != null) fileCb.onReceiveValue(null);
        fileCb = cb;
        photoUri = null;
        try {
            Intent it;
            if (p.isCaptureEnabled()) {
                if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    finishPick(null);
                    js("document.getElementById('status').textContent='카메라 권한을 허용한 뒤 다시 눌러주세요'");
                    requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
                    return true;
                }
                File dir = new File(getCacheDir(), "shots");
                dir.mkdirs();
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                File out = new File(dir, "shot_" + System.currentTimeMillis() + ".jpg");
                photoUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", out);
                it = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                it.putExtra(MediaStore.EXTRA_OUTPUT, photoUri);
                it.setClipData(ClipData.newRawUri("", photoUri));
                it.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                it = new Intent(Intent.ACTION_GET_CONTENT);
                it.addCategory(Intent.CATEGORY_OPENABLE);
                it.setType("image/*");
            }
            startActivityForResult(it, REQ_FILE);
        } catch (Exception e) {
            photoUri = null;
            finishPick(null);
            js("document.getElementById('status').textContent='카메라/갤러리 앱을 열 수 없습니다'");
        }
        return true;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE) {
            Uri[] r = null;
            if (res == RESULT_OK) {
                if (photoUri != null) r = new Uri[]{photoUri};
                else if (data != null && data.getData() != null) r = new Uri[]{data.getData()};
            }
            photoUri = null;
            finishPick(r);
            return;
        }
        super.onActivityResult(req, res, data);
    }

    void send(String t) {
        final String js = "window.onNativeOcr(" + org.json.JSONObject.quote(t == null ? "" : t) + ")";
        runOnUiThread(() -> web.evaluateJavascript(js, null));
    }

    class Bridge {
        @JavascriptInterface
        public void speak(String t) { tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "v"); }

        @JavascriptInterface
        public void recognize(String b64) {
            try {
                byte[] d = Base64.decode(b64, Base64.DEFAULT);
                Bitmap bm = BitmapFactory.decodeByteArray(d, 0, d.length);
                rec.process(InputImage.fromBitmap(bm, 0))
                    .addOnSuccessListener(r -> send(r.getText()))
                    .addOnFailureListener(e -> send(""));
            } catch (Exception e) { send(""); }
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        tts = new TextToSpeech(this, s -> { if (s == TextToSpeech.SUCCESS) tts.setLanguage(Locale.KOREAN); });
        rec = TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
        web = new WebView(this);
        setContentView(web);
        WebSettings st = web.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        st.setMediaPlaybackRequiresUserGesture(false);
        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return loader.shouldInterceptRequest(r.getUrl());
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                return openChooser(cb, p);
            }

            @Override
            public void onPermissionRequest(final PermissionRequest r) {
                runOnUiThread(() -> {
                    if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        r.grant(r.getResources());
                    } else {
                        pending = r;
                        requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
                    }
                });
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
        }
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html");
    }

    @Override
    public void onRequestPermissionsResult(int c, String[] p, int[] g) {
        boolean ok = g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED;
        if (pending != null) {
            if (ok) pending.grant(pending.getResources()); else pending.deny();
            pending = null;
        } else if (ok) {
            web.reload();
        }
    }
}
