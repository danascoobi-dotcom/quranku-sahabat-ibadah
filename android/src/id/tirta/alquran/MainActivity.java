package id.tirta.alquran;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.Toast;
import android.view.View;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** Quranku Sahabat Ibadah — Swardana Tirta Isfandi. WebView APK lokal. */
public class MainActivity extends Activity {
    private WebView web;
    private GeolocationPermissions.Callback geoCallback;
    private String geoOrigin;

    /** Jembatan dari shim.js: koordinat GPS untuk jadwal adzan otomatis. */
    public class AdzanBridge {
        @JavascriptInterface
        public void setLokasi(double lat, double lon) {
            try {
                AdzanScheduler.simpanLokasi(MainActivity.this, lat, lon);
                AdzanScheduler.jadwalkanBerikutnya(MainActivity.this);
            } catch (Throwable ignored) {}
        }

        @JavascriptInterface
        public String berikutnya() {
            try {
                return AdzanScheduler.berikutnyaTeks(MainActivity.this);
            } catch (Throwable ignored) {
                return "";
            }
        }

        /** Tes bunyi adzan sekarang juga (jalur service yang sama). */
        @JavascriptInterface
        public void tesAdzan() {
            runOnUiThread(() -> {
                try {
                    Intent putar = new Intent(MainActivity.this, AdzanService.class)
                            .setAction(AdzanService.ACTION_PUTAR)
                            .putExtra(AdzanScheduler.EXTRA_NAMA, "Tes");
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        startForegroundService(putar);
                    } else {
                        startService(putar);
                    }
                    Toast.makeText(MainActivity.this,
                            "Tes adzan diputar. Matikan lewat notifikasi.",
                            Toast.LENGTH_LONG).show();
                } catch (Throwable e) {
                    Toast.makeText(MainActivity.this,
                            "Tes adzan gagal dimulai di HP ini.",
                            Toast.LENGTH_LONG).show();
                }
            });
        }

        /** Tes alarm latar: bunyi 1 menit lagi walau aplikasi ditutup. */
        @JavascriptInterface
        public void tesAlarm() {
            runOnUiThread(() -> {
                AdzanScheduler.jadwalkanTes(MainActivity.this);
                Toast.makeText(MainActivity.this,
                        "Alarm tes dipasang: adzan bunyi 1 menit lagi. "
                                + "Tutup aplikasi dan kunci layar untuk membuktikan.",
                        Toast.LENGTH_LONG).show();
            });
        }

        @JavascriptInterface
        public String status() {
            try {
                AdzanScheduler.jadwalkanBerikutnya(MainActivity.this);
                return AdzanScheduler.statusTeks(MainActivity.this);
            } catch (Throwable ignored) {
                return "";
            }
        }

        /** Buka halaman izin: notifikasi / alarm / baterai / autostart / aplikasi. */
        @JavascriptInterface
        public void bukaIzin(String jenis) {
            runOnUiThread(() -> bukaHalamanIzin(jenis));
        }
    }

    private void bukaHalamanIzin(String jenis) {
        String pkg = getPackageName();
        try {
            if ("notifikasi".equals(jenis)) {
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                        Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{
                            Manifest.permission.POST_NOTIFICATIONS}, 2);
                    return;
                }
                Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, pkg);
                startActivity(i);
            } else if ("alarm".equals(jenis)
                    && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                startActivity(new Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:" + pkg)));
            } else if ("baterai".equals(jenis)) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                if (pm != null && !pm.isIgnoringBatteryOptimizations(pkg)) {
                    startActivity(new Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + pkg)));
                } else {
                    Toast.makeText(this, "Penghemat baterai sudah bebas untuk aplikasi ini.",
                            Toast.LENGTH_LONG).show();
                }
            } else if ("autostart".equals(jenis)) {
                // Halaman Mulai Otomatis MIUI/HyperOS (Xiaomi/Redmi/Poco).
                String[][] kandidat = {
                        {"com.miui.securitycenter",
                         "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                        {"com.miui.securitycenter",
                         "com.miui.permcenter.permissions.PermissionsEditorActivity"}};
                boolean terbuka = false;
                for (String[] k : kandidat) {
                    try {
                        Intent i = new Intent().setClassName(k[0], k[1])
                                .putExtra("extra_pkgname", pkg);
                        startActivity(i);
                        terbuka = true;
                        break;
                    } catch (Throwable ignored) {}
                }
                if (!terbuka) {
                    Toast.makeText(this,
                            "Buka Pengaturan > Aplikasi > Quranku > Mulai otomatis, lalu nyalakan.",
                            Toast.LENGTH_LONG).show();
                    bukaHalamanIzin("aplikasi");
                }
            } else {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + pkg)));
            }
        } catch (Throwable e) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + pkg)));
            } catch (Throwable ignored) {}
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Setiap kembali ke aplikasi (mis. selesai mengatur izin),
        // jadwalkan ulang semua adzan hari ini + besok.
        try { AdzanScheduler.jadwalkanBerikutnya(this); } catch (Throwable ignored) {}
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Tampilkan aplikasi dulu; urusan adzan/izin sesudahnya dan
        // dibungkus try/catch supaya tidak menjatuhkan aplikasi
        // (crash "terus berhenti" di v1.3).
        web = new WebView(this);
        setContentView(web);
        web.addJavascriptInterface(new AdzanBridge(), "AndroidAdzan");

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        try { s.setDatabaseEnabled(true); } catch (Throwable ignored) {}
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        try { s.setAllowFileAccessFromFileURLs(true); } catch (Throwable ignored) {}
        try { s.setAllowUniversalAccessFromFileURLs(true); } catch (Throwable ignored) {}
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setGeolocationEnabled(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setUserAgentString(s.getUserAgentString() + " QurankuSahabatIbadah/1.0");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri url = req.getUrl();
                String scheme = url.getScheme();
                if ("tel".equals(scheme) || "mailto".equals(scheme) || "sms".equals(scheme)
                        || "intent".equals(scheme) || "whatsapp".equals(scheme)) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, url)); } catch (Exception ignored) {}
                    return true;
                }
                return false;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin,
                    GeolocationPermissions.Callback callback) {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED) {
                    callback.invoke(origin, true, false);
                } else {
                    geoOrigin = origin;
                    geoCallback = callback;
                    requestPermissions(new String[]{
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
                }
            }
        });

        boolean dimuat = false;
        if (savedInstanceState != null) {
            try { dimuat = web.restoreState(savedInstanceState) != null; }
            catch (Throwable ignored) {}
        }
        if (!dimuat) {
            web.loadUrl("file:///android_asset/index.html");
        }

        siapkanAdzan();
    }

    /** Izin notifikasi + jadwal alarm adzan; gagal pun aplikasi tetap jalan. */
    private void siapkanAdzan() {
        try {
            AdzanScheduler.buatChannel(this);
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
            }
            pakaiLokasiTerakhir();
            AdzanScheduler.jadwalkanBerikutnya(this);
        } catch (Throwable ignored) {}
    }

    private void pakaiLokasiTerakhir() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                        != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return;
            Location terbaik = null;
            for (String provider : new String[]{
                    LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
                try {
                    Location loc = lm.getLastKnownLocation(provider);
                    if (loc != null && (terbaik == null
                            || loc.getTime() > terbaik.getTime())) {
                        terbaik = loc;
                    }
                } catch (Exception ignored) {}
            }
            if (terbaik != null) {
                AdzanScheduler.simpanLokasi(this,
                        terbaik.getLatitude(), terbaik.getLongitude());
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 1 && geoCallback != null) {
            boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            geoCallback.invoke(geoOrigin, granted, false);
            geoCallback = null;
            geoOrigin = null;
        }
        try { AdzanScheduler.jadwalkanBerikutnya(this); } catch (Throwable ignored) {}
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (web != null) web.saveState(outState);
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.setVisibility(View.GONE);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
