package io.github.mohamedabdelhamid7895.pdfreader;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.res.Configuration;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Shows the web app and hands it the PDFs that other apps open or share. */
public class MainActivity extends Activity {
    private static final String HOME = "https://mohamedabdelhamid7895.github.io/pdf-reader/";
    private static final int PICK = 1;

    private final ConcurrentLinkedQueue<Uri> waiting = new ConcurrentLinkedQueue<>();
    private WebView web;
    private ValueCallback<Uri[]> picker;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int ground = night ? 0xFF121316 : 0xFFF6F6F8;
        getWindow().setStatusBarColor(ground);
        getWindow().setNavigationBarColor(ground);

        web = new WebView(this);
        web.setBackgroundColor(ground);
        if (!night) web.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.addJavascriptInterface(new Phone(), "PdfPhone");
        web.setWebViewClient(new Pages());
        web.setWebChromeClient(new Chooser());
        setContentView(web);

        boolean again = state != null || (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0;
        if (!again) collect(getIntent());
        web.loadUrl(HOME);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        collect(intent);
        if (!waiting.isEmpty()) web.evaluateJavascript("window.fromPhone && window.fromPhone()", null);
    }

    @SuppressWarnings("deprecation")
    private void collect(Intent intent) {
        String action = intent.getAction();
        if (Intent.ACTION_VIEW.equals(action)) {
            add(intent.getData());
        } else if (Intent.ACTION_SEND.equals(action)) {
            add((Uri) intent.getParcelableExtra(Intent.EXTRA_STREAM));
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            ArrayList<Uri> all = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (all != null) for (Uri uri : all) add(uri);
        }
    }

    /** Only content: files, so that another app cannot point us at our own private files. */
    private void add(Uri uri) {
        if (uri != null && "content".equals(uri.getScheme()) && !getPackageName().equals(uri.getAuthority())) waiting.add(uri);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || picker == null) return;
        ArrayList<Uri> uris = new ArrayList<>();
        if (result == RESULT_OK && data != null) {
            ClipData clip = data.getClipData();
            if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
        }
        picker.onReceiveValue(uris.isEmpty() ? null : uris.toArray(new Uri[0]));
        picker = null;
    }

    private class Chooser extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
            if (picker != null) picker.onReceiveValue(null);
            picker = callback;
            Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/pdf").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try {
                startActivityForResult(open, PICK);
            } catch (ActivityNotFoundException e) {
                picker = null;
                return false;
            }
            return true;
        }
    }

    private class Pages extends WebViewClient {
        /** Nothing but the app itself loads here, since pages here can reach Phone. */
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            if (request.getUrl().toString().startsWith(HOME)) return false;
            try {
                if ("https".equals(request.getUrl().getScheme())) startActivity(new Intent(Intent.ACTION_VIEW, request.getUrl()));
            } catch (ActivityNotFoundException ignored) {
            }
            return true;
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (!request.isForMainFrame()) return;
            String page = "<meta name=viewport content='width=device-width'><meta name=color-scheme content='light dark'>"
                    + "<body dir=rtl style='font:18px sans-serif;text-align:center;padding:35vh 24px 0'>"
                    + "<p>أول مرة بس محتاج نت. وصّل النت وجرّب تاني.</p>"
                    + "<p><a style='color:#d63a26;font-weight:bold' href='" + HOME + "'>جرّب تاني</a>";
            view.loadDataWithBaseURL(HOME, page, "text/html", "utf-8", null);
        }
    }

    /** window.PdfPhone in the page. Files cross in base64 pieces; calls arrive on one background thread. */
    private class Phone {
        private final byte[] piece = new byte[3 * 256 * 1024];
        private InputStream in;
        private OutputStream out;
        private Uri saved;

        /** Opens the next waiting file and returns its name, or "" when there is none. */
        @JavascriptInterface
        public String nextFile() {
            closeIn();
            Uri uri = waiting.poll();
            if (uri == null) return "";
            String name = null;
            try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) name = c.getString(0);
            } catch (RuntimeException ignored) {
            }
            try {
                in = getContentResolver().openInputStream(uri);
            } catch (Exception e) {
                in = null;
            }
            return name == null || name.isEmpty() ? "PDF" : name;
        }

        /** The next piece of the open file, "" at its end, "!" if it cannot be read. */
        @JavascriptInterface
        public String readPiece() {
            if (in == null) return "!";
            try {
                int n = 0, got;
                while (n < piece.length && (got = in.read(piece, n, piece.length - n)) > 0) n += got;
                if (n == 0) closeIn();
                return Base64.encodeToString(piece, 0, n, Base64.NO_WRAP);
            } catch (Exception e) {
                closeIn();
                return "!";
            }
        }

        @JavascriptInterface
        public boolean saveStart(String name) {
            try {
                ContentValues row = new ContentValues();
                row.put(MediaStore.Downloads.DISPLAY_NAME, name);
                row.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
                row.put(MediaStore.Downloads.IS_PENDING, 1);
                saved = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, row);
                out = saved == null ? null : getContentResolver().openOutputStream(saved);
                return out != null;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean savePiece(String base64) {
            try {
                out.write(Base64.decode(base64, Base64.DEFAULT));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        /** Finishes the download, or removes the unfinished file when ok is false. */
        @JavascriptInterface
        public boolean saveEnd(boolean ok) {
            try {
                if (out != null) out.close();
            } catch (Exception e) {
                ok = false;
            }
            out = null;
            if (saved == null) return false;
            try {
                if (ok) {
                    ContentValues row = new ContentValues();
                    row.put(MediaStore.Downloads.IS_PENDING, 0);
                    getContentResolver().update(saved, row, null, null);
                } else {
                    getContentResolver().delete(saved, null, null);
                }
            } catch (Exception e) {
                ok = false;
            }
            saved = null;
            return ok;
        }

        private void closeIn() {
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {
            }
            in = null;
        }
    }
}
