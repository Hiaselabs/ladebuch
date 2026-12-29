package io.github.hiaselabs.ladebuch;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zeigt das Ladebuch (assets/index.html) in einer WebView.
 * Die Einträge liegen im localStorage der WebView und bleiben bei App-Updates erhalten,
 * solange sich HOST nicht ändert und die APK mit demselben Schlüssel signiert ist.
 */
public class MainActivity extends Activity {

    private static final String HOST = "appassets.androidplatform.net"; // nie ändern
    private static final String START = "https://" + HOST + "/index.html";
    private static final int PICK_FILE = 41;
    private static final String INSTALL_ACTION = "io.github.hiaselabs.ladebuch.INSTALL_STATUS";
    private static final String LOG_FILE = "fehler.log";

    private WebView web;
    private ValueCallback<Uri[]> pendingFiles;
    private BroadcastReceiver installReceiver;
    private volatile boolean updating;

    @Override
    protected void onCreate(Bundle state) {
        installCrashLogger();
        super.onCreate(state);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0B1F4B);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        if (Build.VERSION.SDK_INT >= 30) {
            // Randlos zeichnen und Statusleiste, Navigationsleiste und Tastatur selbst freihalten.
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController bars = getWindow().getInsetsController();
            if (bars != null) {
                bars.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            }
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                Insets i = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            });
        }

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.addJavascriptInterface(new Bridge(), "LadebuchApp");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (!HOST.equals(u.getHost())) return null;
                String path = u.getPath();
                if (path == null || path.isEmpty() || path.equals("/")) path = "/index.html";
                try {
                    InputStream in = getAssets().open(path.substring(1));
                    return new WebResourceResponse(mime(path), "utf-8", in);
                } catch (Exception e) {
                    log("Datei fehlt in der App: " + path);
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
                            new HashMap<>(), new ByteArrayInputStream(new byte[0]));
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (HOST.equals(u.getHost())) return false;
                open(u); // fremde Links im Browser öffnen
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (pendingFiles != null) pendingFiles.onReceiveValue(null);
                pendingFiles = callback;
                boolean images = false;
                String[] types = params.getAcceptTypes();
                if (types != null) for (String t : types) if (t != null && t.startsWith("image/")) images = true;
                Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                pick.setType(images ? "image/*" : "*/*");
                if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                    pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                }
                try {
                    startActivityForResult(pick, PICK_FILE);
                } catch (ActivityNotFoundException e) {
                    pendingFiles = null;
                    log("Kein Dateiauswähler gefunden");
                    return false;
                }
                return true;
            }
        });

        registerInstallReceiver();
        web.loadUrl(START);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != PICK_FILE) {
            super.onActivityResult(request, result, data);
            return;
        }
        Uri[] picked = null;
        if (result == RESULT_OK && data != null) {
            ClipData clip = data.getClipData();
            if (clip != null && clip.getItemCount() > 0) {
                picked = new Uri[clip.getItemCount()];
                for (int k = 0; k < picked.length; k++) picked[k] = clip.getItemAt(k).getUri();
            } else if (data.getData() != null) {
                picked = new Uri[]{data.getData()};
            }
        }
        if (pendingFiles != null) pendingFiles.onReceiveValue(picked);
        pendingFiles = null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // Erst offene Fenster in der Seite schließen, sonst normal zurück.
        web.evaluateJavascript("(window.ladebuchBack && window.ladebuchBack()) ? 1 : 0", r -> {
            if (!"1".equals(r)) super.onBackPressed();
        });
    }

    @Override
    protected void onDestroy() {
        if (installReceiver != null) {
            try { unregisterReceiver(installReceiver); } catch (Exception ignored) { }
        }
        if (web != null) web.destroy();
        super.onDestroy();
    }

    // ---------------------------------------------------------------- Fehlerprotokoll

    private void installCrashLogger() {
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            log("Absturz: " + sw);
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    private synchronized void log(String msg) {
        try {
            File f = new File(getFilesDir(), LOG_FILE);
            if (f.length() > 64 * 1024) f.delete(); // nicht endlos wachsen lassen
            String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.GERMANY).format(new Date());
            try (FileOutputStream out = new FileOutputStream(f, true)) {
                out.write((ts + " [App " + versionName() + ", Android " + Build.VERSION.RELEASE + ", "
                        + Build.MANUFACTURER + " " + Build.MODEL + "] " + msg + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }

    private String readLog() {
        File f = new File(getFilesDir(), LOG_FILE);
        if (!f.exists()) return "";
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = in.read(b);
            return new String(b, 0, Math.max(n, 0), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    // ---------------------------------------------------------------- Update in der App

    private void status(String state, String msg) {
        if (!"progress".equals(state)) log("Update " + state + ": " + msg);
        String js = "window.ladebuchUpdate && window.ladebuchUpdate(" + JSONObject.quote(state) + "," + JSONObject.quote(msg) + ")";
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript(js, null); });
    }

    private void registerInstallReceiver() {
        installReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                int code = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                String text = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                if (code == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (confirm == null) {
                        updating = false;
                        status("error", "Android hat keinen Installationsdialog geliefert.");
                    } else {
                        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        try {
                            startActivity(confirm);
                            status("confirm", "Bitte im Android-Dialog auf „Aktualisieren“ tippen.");
                        } catch (Exception e) {
                            updating = false;
                            status("error", "Android-Dialog ließ sich nicht öffnen: " + e);
                        }
                    }
                    return;
                }
                updating = false;
                if (code == PackageInstaller.STATUS_SUCCESS) {
                    status("done", "Update installiert.");
                } else {
                    status("error", installError(code, text));
                }
            }
        };
        IntentFilter f = new IntentFilter(INSTALL_ACTION);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(installReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(installReceiver, f);
        }
    }

    private static String installError(int code, String text) {
        String why;
        switch (code) {
            case PackageInstaller.STATUS_FAILURE_ABORTED: why = "Abgebrochen."; break;
            case PackageInstaller.STATUS_FAILURE_BLOCKED: why = "Von Android oder Play Protect blockiert."; break;
            case PackageInstaller.STATUS_FAILURE_CONFLICT: why = "Passt nicht zur installierten App (anderer Schlüssel?)."; break;
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE: why = "Nicht mit diesem Handy kompatibel."; break;
            case PackageInstaller.STATUS_FAILURE_INVALID: why = "Die Datei ist beschädigt oder unvollständig."; break;
            case PackageInstaller.STATUS_FAILURE_STORAGE: why = "Zu wenig Speicherplatz."; break;
            default: why = "Installation fehlgeschlagen.";
        }
        return why + (text != null && !text.isEmpty() ? " (" + text + ")" : "") + " Code " + code;
    }

    private void runUpdate(String url) {
        if (updating) { status("error", "Ein Update läuft schon."); return; }
        if (url == null || url.contains("..") || !url.startsWith("https://github.com/Hiaselabs/ladebuch/releases/download/")) {
            status("error", "Ungültige Update-Adresse.");
            return;
        }
        if (!getPackageManager().canRequestPackageInstalls()) {
            status("permission", "Einmal erlauben: Ladebuch darf Apps installieren. Danach nochmal auf „Jetzt aktualisieren“ tippen.");
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    log("Einstellung „Unbekannte Apps“ nicht gefunden: " + e);
                }
            });
            return;
        }
        updating = true;
        new Thread(() -> {
            File apk = new File(getCacheDir(), "update.apk");
            try {
                download(url, apk);
                status("progress", "Prüfe die neue Version …");
                verify(apk);
                status("progress", "Installiere …");
                install(apk);
            } catch (Exception e) {
                updating = false;
                status("error", e.getMessage() != null ? e.getMessage() : e.toString());
            } finally {
                apk.delete();
            }
        }, "update").start();
    }

    private void download(String url, File target) throws Exception {
        HttpURLConnection c = null;
        for (int hop = 0; ; hop++) { // GitHub leitet auf einen Download-Server um
            if (hop > 5) throw new Exception("Download zu oft umgeleitet.");
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String next = c.getHeaderField("Location");
                c.disconnect();
                if (next == null || !next.startsWith("https://")) throw new Exception("Download umgeleitet auf ungültige Adresse.");
                url = next;
                continue;
            }
            if (code != 200) throw new Exception("Download fehlgeschlagen: HTTP " + code + ". Kein Internet oder GitHub nicht erreichbar?");
            break;
        }
        long total = c.getContentLengthLong(), got = 0;
        int lastPct = -1;
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(target)) {
            byte[] buf = new byte[32 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                got += n;
                if (total > 0) {
                    int pct = (int) (got * 100 / total);
                    if (pct != lastPct && pct % 10 == 0) { lastPct = pct; status("progress", "Lade herunter … " + pct + " %"); }
                }
            }
        } finally {
            c.disconnect();
        }
        if (total > 0 && got != total) throw new Exception("Download unvollständig (" + got + " von " + total + " Bytes). Bitte nochmal versuchen.");
    }

    @SuppressWarnings("deprecation")
    private void verify(File apk) throws Exception {
        PackageManager pm = getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo neu = pm.getPackageArchiveInfo(apk.getPath(), flags);
        if (neu == null) throw new Exception("Die heruntergeladene Datei ist keine gültige APK.");
        PackageInfo alt = pm.getPackageInfo(getPackageName(), flags);
        if (!getPackageName().equals(neu.packageName)) throw new Exception("Falsche App im Update: " + neu.packageName);
        if (neu.getLongVersionCode() <= alt.getLongVersionCode()) {
            throw new Exception("Du hast schon die neueste Version (" + alt.versionName + ").");
        }
        if (!sameKey(neu, alt)) {
            throw new Exception(conflict(neu.versionName));
        }
    }

    // ---------------------------------------------------------------- Passt das Update über die installierte App?

    private static final Pattern SCHLUESSEL = Pattern.compile("Schlüssel \\(SHA-256\\):([^\\n]*[0-9a-f]{64}[^\\n]*)");

    /**
     * Im Release-Text stehen die Schlüssel, über deren Apps sich das Update installieren lässt.
     * Ohne diese Angabe gilt es erst einmal als passend, die Prüfung nach dem Download entscheidet dann.
     */
    static boolean fits(String notes, String mine) {
        Matcher m = SCHLUESSEL.matcher(notes == null ? "" : notes);
        return mine.isEmpty() || !m.find() || m.group(1).contains(mine);
    }

    /**
     * "" oder ein Hinweis, dass der Release-Text einen anderen Schlüssel nennt. Der Text ist kein Beweis: Zum Deinstallieren
     * rät die App erst, wenn die heruntergeladene Datei wirklich anders signiert ist (verify).
     */
    private String updateWarning(String notes, String version) {
        return fits(notes, fingerprint()) ? "" : hint(version);
    }

    static String hint(String version) {
        return "Version " + version + " ist da. Laut Beschreibung hat sie einen neuen Schlüssel. Ob das stimmt, prüft die App nach dem Laden. Bitte noch nichts löschen.";
    }

    static String conflict(String version) {
        return "Version " + version + " ist wirklich mit einem anderen Schlüssel signiert und lässt sich nicht darüber installieren. An deiner App hat sich nichts geändert. Kommt das unerwartet, lies erst auf GitHub nach, bevor du etwas löschst. " + "So geht es: „Backup speichern“ antippen, App deinstallieren, neue Version im Browser laden und installieren, Backup einlesen.";
    }

    @SuppressWarnings("deprecation")
    private String fingerprint() {
        try {
            int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
            byte[] cert = certs(getPackageManager().getPackageInfo(getPackageName(), flags));
            StringBuilder s = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(cert)) s.append(String.format("%02x", b));
            return s.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** Gleicher Schlüssel, oder ein neuer, den der bisherige nachweislich abgelöst hat (Schlüsselwechsel ohne Neuinstallation). */
    private static boolean sameKey(PackageInfo neu, PackageInfo alt) {
        byte[] a = certs(alt), n = certs(neu);
        if (a.length == 0 || n.length == 0) return false;
        if (Arrays.equals(a, n)) return true;
        if (neu.signingInfo == null || neu.signingInfo.hasMultipleSigners()) return false;
        Signature[] past = neu.signingInfo.getSigningCertificateHistory();
        if (past != null) for (Signature s : past) if (Arrays.equals(s.toByteArray(), a)) return true;
        return false;
    }

    @SuppressWarnings("deprecation")
    private static byte[] certs(PackageInfo p) {
        Signature[] s = null;
        if (Build.VERSION.SDK_INT >= 28 && p.signingInfo != null) s = p.signingInfo.getApkContentsSigners();
        if (s == null) s = p.signatures;
        if (s == null || s.length == 0) return new byte[0];
        return s[0].toByteArray();
    }

    private void install(File apk) throws Exception {
        PackageInstaller pi = getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(getPackageName());
        params.setSize(apk.length());
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = pi.createSession(params);
        try (PackageInstaller.Session session = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = session.openWrite("ladebuch.apk", 0, apk.length())) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                session.fsync(out);
            }
            Intent cb = new Intent(INSTALL_ACTION).setPackage(getPackageName());
            int pf = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pending = PendingIntent.getBroadcast(this, id, cb, pf);
            session.commit(pending.getIntentSender());
        }
    }

    // ---------------------------------------------------------------- Hilfen

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private void open(Uri u) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (ActivityNotFoundException e) {
            log("Kein Programm für Link: " + u);
        }
    }

    private static String mime(String path) {
        if (path.endsWith(".html")) return "text/html";
        if (path.endsWith(".js")) return "text/javascript";
        if (path.endsWith(".css")) return "text/css";
        if (path.endsWith(".json")) return "application/json";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".woff2")) return "font/woff2";
        if (path.endsWith(".woff")) return "font/woff";
        if (path.endsWith(".txt")) return "text/plain";
        return "application/octet-stream";
    }

    /** Wird in der Seite als window.LadebuchApp sichtbar. */
    private class Bridge {
        @JavascriptInterface
        public String version() {
            return versionName();
        }

        @JavascriptInterface
        public boolean canSelfUpdate() {
            return true;
        }

        /** Warnung, falls sich die Version nicht über die installierte App installieren lässt, sonst "". */
        @JavascriptInterface
        public String updateWarning(String notes, String version) {
            return MainActivity.this.updateWarning(notes, version);
        }

        @JavascriptInterface
        public void installUpdate(String url) {
            runUpdate(url);
        }

        @JavascriptInterface
        public String errorLog() {
            return readLog();
        }

        @JavascriptInterface
        public void clearErrorLog() {
            new File(getFilesDir(), LOG_FILE).delete();
        }

        @JavascriptInterface
        public void logError(String msg) {
            log("Seite: " + msg);
        }

        @JavascriptInterface
        public boolean saveFile(String name, String text) {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, name.endsWith(".json") ? "application/json"
                        : name.endsWith(".csv") ? "text/csv" : "text/plain");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Ladebuch");
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) throw new Exception("Download-Ordner nicht beschreibbar");
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new Exception("Datei ließ sich nicht öffnen");
                    out.write(text.getBytes(StandardCharsets.UTF_8));
                }
                return true;
            } catch (Exception e) {
                log("Speichern von " + name + " fehlgeschlagen: " + e);
                return false;
            }
        }

        @JavascriptInterface
        public boolean copy(String text) {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("Ladebuch", text));
                return true;
            } catch (Exception e) {
                log("Kopieren fehlgeschlagen: " + e);
                return false;
            }
        }

        @JavascriptInterface
        public void openUrl(String url) {
            if (url != null && url.startsWith("https://")) runOnUiThread(() -> open(Uri.parse(url)));
        }
    }
}
