package id.tirta.alquran;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;

import java.util.Calendar;

/**
 * Jadwalkan alarm adzan dari koordinat GPS terakhir (dihitung lokal).
 *
 * v1.6 (perbaikan adzan tidak bunyi di Redmi/MIUI):
 * - SEMUA 5 waktu hari ini + besok dijadwalkan sekaligus dengan kode
 *   berbeda, bukan rantai satu alarm. Dulu kalau satu alarm diblokir
 *   MIUI/penghemat baterai, rantai putus dan adzan berikutnya ikut hilang.
 * - Channel notifikasi baru v3 (channel lama bisa saja sudah dimatikan
 *   pengguna/sistem; channel baru mulai lagi dari keadaan menyala).
 * - Notifikasi cadangan memakai full-screen intent supaya layar bangun.
 * Semua jalur dibungkus try/catch: kegagalan tidak boleh menjatuhkan app.
 */
final class AdzanScheduler {
    static final String CHANNEL_ID = "adzan_v3";
    static final String CHANNEL_BUNYI_ID = "adzan_bunyi_v3";
    static final String EXTRA_NAMA = "nama_sholat";
    static final String EXTRA_WAKTU = "waktu_sholat";
    static final String ACTION_ADZAN = "id.tirta.alquran.ADZAN";
    private static final String PREFS = "adzan";
    private static final int REQ_DASAR = 7100; // + hari(0/1)*10 + indeks sholat
    private static final int REQ_TES = 7199;
    private static final double LAT_CADANGAN = 1.1301;  // Batam
    private static final double LON_CADANGAN = 104.0529;

    private AdzanScheduler() {}

    static void simpanLokasi(Context ctx, double lat, double lon) {
        try {
            if (lat == 0 && lon == 0) return;
            if (lat < -90 || lat > 90 || lon < -180 || lon > 180) return;
            prefs(ctx).edit().putFloat("lat", (float) lat)
                    .putFloat("lon", (float) lon).apply();
        } catch (Throwable ignored) {}
    }

    static double[] lokasi(Context ctx) {
        try {
            SharedPreferences p = prefs(ctx);
            return new double[]{p.getFloat("lat", (float) LAT_CADANGAN),
                    p.getFloat("lon", (float) LON_CADANGAN)};
        } catch (Throwable ignored) {
            return new double[]{LAT_CADANGAN, LON_CADANGAN};
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static void buatChannel(Context ctx) {
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
            NotificationManager nm = ctx.getSystemService(NotificationManager.class);
            if (nm == null) return;
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, "Adzan waktu sholat",
                        NotificationManager.IMPORTANCE_HIGH);
                ch.setDescription("Bunyi adzan otomatis saat waktu sholat tiba");
                ch.setSound(null, null); // suara dari AdzanService
                ch.enableVibration(true);
                ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                nm.createNotificationChannel(ch);
            }
            if (nm.getNotificationChannel(CHANNEL_BUNYI_ID) == null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_BUNYI_ID, "Adzan waktu sholat (bunyi)",
                        NotificationManager.IMPORTANCE_HIGH);
                ch.setDescription("Bunyi adzan otomatis saat waktu sholat tiba");
                Uri suara = Uri.parse("android.resource://" + ctx.getPackageName()
                        + "/" + R.raw.adzan);
                ch.setSound(suara, new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build());
                ch.enableVibration(true);
                ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                nm.createNotificationChannel(ch);
            }
        } catch (Throwable ignored) {}
    }

    private static PendingIntent pendingAlarm(Context ctx, int req, String nama, long trigger) {
        Intent intent = new Intent(ctx, AdzanReceiver.class)
                .setAction(ACTION_ADZAN)
                .putExtra(EXTRA_NAMA, nama)
                .putExtra(EXTRA_WAKTU, trigger);
        return PendingIntent.getBroadcast(ctx, req, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static boolean pasangAlarm(Context ctx, AlarmManager am,
                                       long trigger, PendingIntent pi) {
        Intent buka = new Intent(ctx, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent showPi = PendingIntent.getActivity(ctx, 7101, buka,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(trigger, showPi), pi);
            return true;
        } catch (Throwable ignored) {}
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
                return true;
            }
        } catch (Throwable ignored) {}
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
            return true;
        } catch (Throwable ignored) {}
        return false;
    }

    /** Jadwalkan semua adzan hari ini + besok yang belum lewat. */
    static void jadwalkanBerikutnya(Context ctx) {
        try {
            buatChannel(ctx);
            double[] loc = lokasi(ctx);
            long sekarang = System.currentTimeMillis();
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            String namaBerikut = "";
            long waktuBerikut = 0;
            for (int hariKe = 0; hariKe <= 1; hariKe++) {
                Calendar hari = Calendar.getInstance();
                hari.add(Calendar.DAY_OF_YEAR, hariKe);
                long[] waktu = PrayerTimes.hitung(hari, loc[0], loc[1]);
                for (int i = 0; i < waktu.length; i++) {
                    if (waktu[i] <= sekarang + 30_000) continue;
                    pasangAlarm(ctx, am, waktu[i],
                            pendingAlarm(ctx, REQ_DASAR + hariKe * 10 + i,
                                    PrayerTimes.NAMA[i], waktu[i]));
                    if (waktuBerikut == 0) {
                        waktuBerikut = waktu[i];
                        namaBerikut = PrayerTimes.NAMA[i];
                    }
                }
            }
            if (waktuBerikut > 0) {
                prefs(ctx).edit().putString("berikutnya_nama", namaBerikut)
                        .putLong("berikutnya_waktu", waktuBerikut).apply();
            }
        } catch (Throwable ignored) {}
    }

    /** Alarm tes 1 menit dari sekarang: membuktikan jalur latar belakang. */
    static long jadwalkanTes(Context ctx) {
        try {
            buatChannel(ctx);
            long trigger = System.currentTimeMillis() + 60_000;
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                pasangAlarm(ctx, am, trigger,
                        pendingAlarm(ctx, REQ_TES, "Tes", trigger));
            }
            return trigger;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    static void notifikasiAdzanCadangan(Context ctx, String nama) {
        try {
            buatChannel(ctx);
            if (nama == null || nama.isEmpty()) nama = "Sholat";
            Intent buka = new Intent(ctx, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent bukaPi = PendingIntent.getActivity(ctx, 7005, buka,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? new Notification.Builder(ctx, CHANNEL_BUNYI_ID)
                    : new Notification.Builder(ctx);
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                b.setSound(Uri.parse("android.resource://" + ctx.getPackageName()
                        + "/" + R.raw.adzan));
            }
            Notification notif = b.setSmallIcon(R.drawable.ic_stat_adzan)
                    .setContentTitle("Waktu " + nama + " telah tiba")
                    .setContentText("Adzan " + nama + " sedang berkumandang")
                    .setCategory(Notification.CATEGORY_ALARM)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setAutoCancel(true)
                    .setContentIntent(bukaPi)
                    .setFullScreenIntent(bukaPi, true)
                    .build();
            NotificationManager nm = ctx.getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(7006, notif);
        } catch (Throwable ignored) {}
    }

    static String berikutnyaTeks(Context ctx) {
        try {
            SharedPreferences p = prefs(ctx);
            String nama = p.getString("berikutnya_nama", "");
            long waktu = p.getLong("berikutnya_waktu", 0);
            if (nama.isEmpty() || waktu == 0) return "";
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(waktu);
            return nama + " " + String.format("%02d.%02d",
                    c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** Ringkasan status izin untuk panel panduan di aplikasi. */
    static String statusTeks(Context ctx) {
        StringBuilder sb = new StringBuilder();
        try {
            boolean notif = true;
            if (Build.VERSION.SDK_INT >= 33) {
                notif = ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        == android.content.pm.PackageManager.PERMISSION_GRANTED;
            }
            sb.append("Notifikasi: ").append(notif ? "diizinkan" : "BELUM diizinkan").append("\n");
        } catch (Throwable ignored) {}
        try {
            boolean exact = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
                exact = am != null && am.canScheduleExactAlarms();
            }
            sb.append("Alarm tepat waktu: ").append(exact ? "diizinkan" : "BELUM diizinkan").append("\n");
        } catch (Throwable ignored) {}
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            boolean bebas = pm != null
                    && pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
            sb.append("Bebas penghemat baterai: ")
                    .append(bebas ? "ya" : "BELUM (ini sering penyebab di Xiaomi)").append("\n");
        } catch (Throwable ignored) {}
        String berikut = berikutnyaTeks(ctx);
        sb.append("Adzan berikutnya: ").append(berikut.isEmpty() ? "-" : berikut);
        return sb.toString();
    }
}
