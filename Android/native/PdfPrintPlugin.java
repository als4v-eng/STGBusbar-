package com.busbar.search;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import androidx.core.content.FileProvider;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.util.Base64;
import android.view.Window;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Tiny native bridge used by Busbar Search:
 *   write({name, data(base64), append})  -> saves a chunk of a file in the app cache
 *   print({name, title, land})           -> opens the Android system print dialog for that PDF
 *   printHtml({name, title, land})       -> prints an HTML file (UTF-8) with the Android print dialog (real text, no images of text)
 *   shareText({title, text})             -> share plain text (Telegram, WhatsApp, SMS, e-mail ...)
 *   share({name, title, mime})           -> opens the Android share sheet (WhatsApp, Telegram, Drive, mail ...)
 *   saveAs({name, mime})                 -> system "save as" picker: the user chooses any folder / Drive
 *   takePhoto()                          -> camera that survives the app being killed (result kept on disk)
 *   pendingPhoto() / clearPhoto()        -> photo taken but not yet imported (after a restart)
 *   openDownloads()                      -> opens the Android Downloads app
 *   saveToDownloads({name, mime})        -> copies the file to Downloads/BusbarSearch
 */
@CapacitorPlugin(name = "PdfPrint")
public class PdfPrintPlugin extends Plugin {

    private static final String PREFS = "busbar_cam";
    private static final String KEY = "pending";

    private WebView printView;

    private File cacheFile(String name) {
        return new File(getContext().getCacheDir(), new File(name).getName());
    }

    @PluginMethod
    public void write(PluginCall call) {
        String name = call.getString("name");
        String data = call.getString("data");
        Boolean ap = call.getBoolean("append", false);
        boolean append = ap != null && ap.booleanValue();
        if (name == null || data == null) {
            call.reject("name and data are required");
            return;
        }
        try {
            File f = cacheFile(name);
            byte[] bytes = Base64.decode(data, Base64.DEFAULT);
            FileOutputStream out = new FileOutputStream(f, append);
            try {
                out.write(bytes);
            } finally {
                out.close();
            }
            JSObject r = new JSObject();
            r.put("path", f.getAbsolutePath());
            call.resolve(r);
        } catch (Exception e) {
            call.reject("write failed: " + e.getMessage());
        }
    }

    @PluginMethod
    public void print(final PluginCall call) {
        String name = call.getString("name");
        String t = call.getString("title");
        Boolean ld = call.getBoolean("land", false);
        final boolean land = ld != null && ld.booleanValue();
        final String title = (t == null || t.length() == 0) ? "Busbar Search" : t;
        if (name == null) {
            call.reject("name is required");
            return;
        }
        final File f = cacheFile(name);
        if (!f.exists() || f.length() == 0) {
            call.reject("PDF file not found");
            return;
        }
        if (getActivity() == null) {
            call.reject("No activity");
            return;
        }
        getActivity().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    PrintManager pm = (PrintManager) getActivity().getSystemService(Context.PRINT_SERVICE);
                    if (pm == null) {
                        call.reject("Print service not available");
                        return;
                    }
                    PrintAttributes.MediaSize size = land
                            ? PrintAttributes.MediaSize.ISO_A4.asLandscape()
                            : PrintAttributes.MediaSize.ISO_A4;
                    PrintAttributes attrs = new PrintAttributes.Builder()
                            .setMediaSize(size)
                            .setResolution(new PrintAttributes.Resolution("busbar300", "300 dpi", 300, 300))
                            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                            .build();
                    pm.print(jobName(title), new FileAdapter(f, jobName(title)), attrs);
                    call.resolve();
                } catch (Exception e) {
                    call.reject("print failed: " + e.getMessage());
                }
            }
        });
    }

    @PluginMethod
    public void printHtml(final PluginCall call) {
        String name = call.getString("name");
        String t = call.getString("title");
        Boolean ld = call.getBoolean("land", false);
        final boolean land = ld != null && ld.booleanValue();
        final String title = (t == null || t.length() == 0) ? "Busbar Search" : t;
        if (name == null) {
            call.reject("name is required");
            return;
        }
        final File f = cacheFile(name);
        if (!f.exists() || f.length() == 0) {
            call.reject("HTML file not found");
            return;
        }
        final String html;
        try {
            byte[] bytes = new byte[(int) f.length()];
            DataInputStream din = new DataInputStream(new FileInputStream(f));
            try {
                din.readFully(bytes);
            } finally {
                din.close();
            }
            html = new String(bytes, "UTF-8");
        } catch (Exception e) {
            call.reject("read failed: " + e);
            return;
        }
        if (getActivity() == null) {
            call.reject("No activity");
            return;
        }
        getActivity().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    final WebView wv = new WebView(getActivity());
                    printView = wv;
                    final boolean[] started = new boolean[]{false};
                    wv.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onPageFinished(WebView view, String url) {
                            if (started[0]) {
                                return;
                            }
                            started[0] = true;
                            try {
                                PrintManager pm = (PrintManager) getActivity().getSystemService(Context.PRINT_SERVICE);
                                PrintAttributes.MediaSize size = land
                                        ? PrintAttributes.MediaSize.ISO_A4.asLandscape()
                                        : PrintAttributes.MediaSize.ISO_A4;
                                PrintAttributes attrs = new PrintAttributes.Builder()
                                        .setMediaSize(size)
                                        .setResolution(new PrintAttributes.Resolution("busbar300", "300 dpi", 300, 300))
                                        .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                                        .build();
                                pm.print(jobName(title), view.createPrintDocumentAdapter(jobName(title)), attrs);
                            } catch (Exception ignored) {
                            }
                        }
                    });
                    wv.loadDataWithBaseURL("https://localhost/", html, "text/html", "UTF-8", null);
                    call.resolve();
                } catch (Exception e) {
                    call.reject("print failed: " + e);
                }
            }
        });
    }

    @PluginMethod
    public void shareText(final PluginCall call) {
        final String text = call.getString("text");
        String t = call.getString("title");
        final String title = (t == null || t.length() == 0) ? "Busbar Search" : t;
        if (text == null) {
            call.reject("text is required");
            return;
        }
        if (getActivity() == null) {
            call.reject("No activity");
            return;
        }
        getActivity().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(Intent.EXTRA_TEXT, text);
                    send.putExtra(Intent.EXTRA_SUBJECT, title);
                    getActivity().startActivity(Intent.createChooser(send, title));
                    call.resolve();
                } catch (Exception e) {
                    call.reject("share failed: " + e);
                }
            }
        });
    }

    @PluginMethod
    public void share(final PluginCall call) {
        String name = call.getString("name");
        String m = call.getString("mime");
        String t = call.getString("title");
        final String mime = (m == null || m.length() == 0) ? "*/*" : m;
        final String title = (t == null || t.length() == 0) ? "Busbar Search" : t;
        if (name == null) {
            call.reject("name is required");
            return;
        }
        final File f = cacheFile(name);
        if (!f.exists() || f.length() == 0) {
            call.reject("file not found");
            return;
        }
        if (getActivity() == null) {
            call.reject("No activity");
            return;
        }
        getActivity().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Uri uri = FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", f);
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType(mime);
                    send.putExtra(Intent.EXTRA_STREAM, uri);
                    send.putExtra(Intent.EXTRA_SUBJECT, title);
                    send.setClipData(ClipData.newRawUri(title, uri));
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    Intent chooser = Intent.createChooser(send, title);
                    chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    getActivity().startActivity(chooser);
                    call.resolve();
                } catch (Exception e) {
                    call.reject("share failed: " + e);
                }
            }
        });
    }

    private String pendingPath() {
        SharedPreferences sp = getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return sp.getString(KEY, null);
    }

    private void setPending(String p) {
        SharedPreferences.Editor e = getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        if (p == null) {
            e.remove(KEY);
        } else {
            e.putString(KEY, p);
        }
        e.commit();
    }

    /** Shrinks a big camera photo (e.g. 50 MP) in place to about 1800 px, keeping its rotation. Never throws. */
    private void shrinkPhoto(File f) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            int w = o.outWidth;
            int h = o.outHeight;
            int max = Math.max(w, h);
            if (w <= 0 || h <= 0 || max <= 2000) {
                return;
            }
            int sample = 1;
            while (max / (sample * 2) >= 1800) {
                sample *= 2;
            }
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = sample;
            Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath(), d);
            if (b == null) {
                return;
            }
            float scale = 1800f / Math.max(b.getWidth(), b.getHeight());
            if (scale > 1f) {
                scale = 1f;
            }
            int rot = 0;
            try {
                ExifInterface ex = new ExifInterface(f.getAbsolutePath());
                int ori = ex.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (ori == ExifInterface.ORIENTATION_ROTATE_90) {
                    rot = 90;
                } else if (ori == ExifInterface.ORIENTATION_ROTATE_180) {
                    rot = 180;
                } else if (ori == ExifInterface.ORIENTATION_ROTATE_270) {
                    rot = 270;
                }
            } catch (Exception ignored) {
            }
            Matrix m = new Matrix();
            m.postScale(scale, scale);
            if (rot != 0) {
                m.postRotate(rot);
            }
            Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            File tmp = new File(f.getAbsolutePath() + ".tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            try {
                r.compress(Bitmap.CompressFormat.JPEG, 85, out);
            } finally {
                out.close();
            }
            if (tmp.length() > 0) {
                f.delete();
                tmp.renameTo(f);
            }
        } catch (Throwable ignored) {
        }
    }

    @PluginMethod
    public void takePhoto(PluginCall call) {
        try {
            File dir = new File(getContext().getCacheDir(), "cam");
            dir.mkdirs();
            File f = new File(dir, "cam-" + System.currentTimeMillis() + ".jpg");
            setPending(f.getAbsolutePath());
            Uri uri = FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", f);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, uri);
            i.setClipData(ClipData.newRawUri("photo", uri));
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(call, i, "photoResult");
        } catch (Exception e) {
            call.reject("camera failed: " + e);
        }
    }

    @ActivityCallback
    private void photoResult(PluginCall call, ActivityResult result) {
        if (call == null) {
            return;
        }
        String p = pendingPath();
        File f = p == null ? null : new File(p);
        if (f != null && f.exists() && f.length() > 0) {
            final File ff = f;
            final PluginCall pc = call;
            // decode / shrink off the UI thread (a 50 MP photo froze the app for seconds)
            new Thread(new Runnable() {
                @Override
                public void run() {
                    shrinkPhoto(ff);
                    JSObject r = new JSObject();
                    r.put("path", ff.getAbsolutePath());
                    pc.resolve(r);
                }
            }).start();
        } else {
            setPending(null);
            call.reject("cancelled");
        }
    }

    @PluginMethod
    public void pendingPhoto(PluginCall call) {
        JSObject r = new JSObject();
        String p = pendingPath();
        if (p != null) {
            File f = new File(p);
            if (f.exists() && f.length() > 0) {
                final File ff = f;
                final PluginCall pc = call;
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        shrinkPhoto(ff);
                        JSObject o = new JSObject();
                        o.put("path", ff.getAbsolutePath());
                        pc.resolve(o);
                    }
                }).start();
                return;
            } else if (!f.exists()) {
                setPending(null);
            }
        }
        call.resolve(r);
    }

    @PluginMethod
    public void clearPhoto(PluginCall call) {
        String p = call.getString("path");
        if (p == null) {
            p = pendingPath();
        }
        if (p != null) {
            File f = new File(p);
            File dir = new File(getContext().getCacheDir(), "cam");
            try {
                if (f.getParentFile() != null && f.getParentFile().getCanonicalPath().equals(dir.getCanonicalPath())) {
                    f.delete();
                }
            } catch (IOException ignored) {
            }
        }
        setPending(null);
        call.resolve();
    }

    /** Safe-area insets (in CSS px) measured by MainActivity, so the web page can draw edge to edge. */
    @PluginMethod
    public void insets(final PluginCall call) {
        JSObject r = new JSObject();
        r.put("top", MainActivity.insT);
        r.put("bottom", MainActivity.insB);
        r.put("left", MainActivity.insL);
        r.put("right", MainActivity.insR);
        call.resolve(r);
    }

    /** Dark or light icons in the status bar and the navigation bar. */
    @PluginMethod
    public void bars(final PluginCall call) {
        Boolean lb = call.getBoolean("light", Boolean.TRUE);
        final boolean light = lb == null || lb.booleanValue();
        final android.app.Activity act = getActivity();
        if (act == null) { call.resolve(); return; }
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Window w = act.getWindow();
                    WindowInsetsControllerCompat c = WindowCompat.getInsetsController(w, w.getDecorView());
                    if (c != null) {
                        c.setAppearanceLightStatusBars(light);
                        c.setAppearanceLightNavigationBars(light);
                    }
                } catch (Exception e) { }
                call.resolve();
            }
        });
    }

    @PluginMethod
    public void openDownloads(final PluginCall call) {
        if (getActivity() == null) {
            call.reject("No activity");
            return;
        }
        getActivity().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Intent i = new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    getActivity().startActivity(i);
                    call.resolve();
                } catch (Exception e) {
                    call.reject("open failed: " + e);
                }
            }
        });
    }

    @PluginMethod
    public void saveAs(PluginCall call) {
        String name = call.getString("name");
        String m = call.getString("mime");
        String mime = (m == null || m.length() == 0) ? "application/octet-stream" : m;
        if (name == null) {
            call.reject("name is required");
            return;
        }
        File f = cacheFile(name);
        if (!f.exists() || f.length() == 0) {
            call.reject("file not found");
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType(mime);
            i.putExtra(Intent.EXTRA_TITLE, f.getName());
            startActivityForResult(call, i, "saveAsResult");
        } catch (Exception e) {
            call.reject("save as failed: " + e);
        }
    }

    @ActivityCallback
    private void saveAsResult(PluginCall call, ActivityResult result) {
        if (call == null) {
            return;
        }
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null || result.getData().getData() == null) {
            call.reject("cancelled");
            return;
        }
        InputStream in = null;
        OutputStream out = null;
        try {
            Uri uri = result.getData().getData();
            File f = cacheFile(call.getString("name"));
            in = new FileInputStream(f);
            out = getContext().getContentResolver().openOutputStream(uri);
            if (out == null) {
                call.reject("could not open the chosen file");
                return;
            }
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
            JSObject r = new JSObject();
            r.put("where", "the location you chose");
            call.resolve(r);
        } catch (Exception e) {
            call.reject("save failed: " + e);
        } finally {
            try {
                if (in != null) in.close();
            } catch (IOException ignored) {
            }
            try {
                if (out != null) out.close();
            } catch (IOException ignored) {
            }
        }
    }

    @PluginMethod
    public void saveToDownloads(PluginCall call) {
        String name = call.getString("name");
        String m = call.getString("mime");
        String mime = (m == null || m.length() == 0) ? "application/octet-stream" : m;
        if (name == null) {
            call.reject("name is required");
            return;
        }
        File f = cacheFile(name);
        if (!f.exists() || f.length() == 0) {
            call.reject("file not found");
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            call.reject("save to Downloads needs Android 10 or newer");
            return;
        }
        InputStream in = null;
        OutputStream out = null;
        try {
            ContentResolver resolver = getContext().getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, f.getName());
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            final boolean isImg = mime.startsWith("image/");
            // photos go to the phone Gallery (Pictures/BusbarSearch); everything else to Downloads/BusbarSearch
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, (isImg ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_DOWNLOADS) + "/BusbarSearch");
            Uri uri = resolver.insert(isImg ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI : MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) {
                call.reject("could not create the file in Downloads");
                return;
            }
            in = new FileInputStream(f);
            out = resolver.openOutputStream(uri);
            if (out == null) {
                call.reject("could not open the file in Downloads");
                return;
            }
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
            JSObject r = new JSObject();
            r.put("where", isImg ? "Gallery / BusbarSearch" : "Downloads/BusbarSearch/" + f.getName());
            call.resolve(r);
        } catch (Exception e) {
            call.reject("save failed: " + e);
        } finally {
            try {
                if (in != null) in.close();
            } catch (IOException ignored) {
            }
            try {
                if (out != null) out.close();
            } catch (IOException ignored) {
            }
        }
    }

    /** Print-job name: plain letters/digits so every print service (HP, Mopria, Samsung...) accepts the job. */
    private static String jobName(String t) {
        String n = t == null ? "" : t.replaceAll("[^A-Za-z0-9 ._-]+", " ").trim().replaceAll("\\s+", " ");
        if (n.length() == 0) n = "Busbar Search";
        if (n.length() > 60) n = n.substring(0, 60);
        return n;
    }

    private static class FileAdapter extends PrintDocumentAdapter {
        private final File file;
        private final String name;

        FileAdapter(File file, String name) {
            this.file = file;
            this.name = name;
        }

        @Override
        public void onLayout(PrintAttributes oldAttributes, PrintAttributes newAttributes,
                             CancellationSignal cancellationSignal, LayoutResultCallback callback, Bundle extras) {
            if (cancellationSignal.isCanceled()) {
                callback.onLayoutCancelled();
                return;
            }
            int pages = PrintDocumentInfo.PAGE_COUNT_UNKNOWN;
            try {
                android.graphics.pdf.PdfRenderer pr = new android.graphics.pdf.PdfRenderer(
                        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY));
                pages = pr.getPageCount();
                pr.close();
            } catch (Throwable ignored) {
            }
            PrintDocumentInfo info = new PrintDocumentInfo.Builder(name.endsWith(".pdf") ? name : name + ".pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(pages)
                    .build();
            callback.onLayoutFinished(info, true);
        }

        @Override
        public void onWrite(PageRange[] pages, ParcelFileDescriptor destination,
                            CancellationSignal cancellationSignal, WriteResultCallback callback) {
            InputStream in = null;
            OutputStream out = null;
            try {
                in = new FileInputStream(file);
                out = new FileOutputStream(destination.getFileDescriptor());
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (cancellationSignal.isCanceled()) {
                        callback.onWriteCancelled();
                        return;
                    }
                    out.write(buf, 0, n);
                }
                callback.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
            } catch (Exception e) {
                callback.onWriteFailed(String.valueOf(e));
            } finally {
                try {
                    if (in != null) in.close();
                } catch (IOException ignored) {
                }
                try {
                    if (out != null) out.close();
                } catch (IOException ignored) {
                }
            }
        }
    }
}
