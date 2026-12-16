package id.tirta.alquran;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * Putar bunyi adzan (file res/raw/adzan.mp3 di dalam APK, tanpa internet)
 * sebagai foreground service, dengan notifikasi berisi tombol Matikan.
 * Semua langkah dibungkus try/catch supaya kegagalan sistem/MIUI tidak
 * menjatuhkan aplikasi; bila service gagal, notifikasi cadangan berbunyi.
 */
public class AdzanService extends Service {
    static final String ACTION_PUTAR = "id.tirta.alquran.PUTAR_ADZAN";
    static final String ACTION_MATIKAN = "id.tirta.alquran.MATIKAN_ADZAN";
    private static final int NOTIF_ID = 7002;

    private MediaPlayer player;
    private PowerManager.WakeLock wakeLock;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String nama = "Sholat";
        try {
            String action = intent != null ? intent.getAction() : null;
            if (ACTION_MATIKAN.equals(action)) {
                berhenti();
                return START_NOT_STICKY;
            }

            String n = intent != null
                    ? intent.getStringExtra(AdzanScheduler.EXTRA_NAMA) : null;
            if (n != null && !n.isEmpty()) nama = n;

            AdzanScheduler.buatChannel(this);
            Notification notif = buatNotifikasi(nama);
            boolean foreground = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    startForeground(NOTIF_ID, notif,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
                    foreground = true;
                } catch (Throwable ignored) {}
            }
            if (!foreground) {
                try {
                    startForeground(NOTIF_ID, notif);
                    foreground = true;
                } catch (Throwable ignored) {}
            }
            if (!foreground) {
                // Sistem menolak foreground service: bunyi lewat
                // notifikasi cadangan, jadwalkan berikutnya, berhenti
                // dengan bersih (jangan crash).
                AdzanScheduler.notifikasiAdzanCadangan(this, nama);
                AdzanScheduler.jadwalkanBerikutnya(this);
                stopSelf();
                return START_NOT_STICKY;
            }

            try {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(
                            PowerManager.PARTIAL_WAKE_LOCK, "quranku:adzan");
                    wakeLock.acquire(5 * 60 * 1000L);
                }
            } catch (Throwable ignored) {}

            berhentiPlayer();
            player = MediaPlayer.create(this, R.raw.adzan);
            if (player == null) {
                AdzanScheduler.notifikasiAdzanCadangan(this, nama);
                berhenti();
                return START_NOT_STICKY;
            }
            try {
                // Kalau volume alarm HP sedang 0, adzan akan senyap walau
                // service jalan: pakai stream media dalam keadaan itu.
                AudioManager amgr = (AudioManager) getSystemService(AUDIO_SERVICE);
                int usage = AudioAttributes.USAGE_ALARM;
                if (amgr != null && amgr.getStreamVolume(AudioManager.STREAM_ALARM) == 0
                        && amgr.getStreamVolume(AudioManager.STREAM_MUSIC) > 0) {
                    usage = AudioAttributes.USAGE_MEDIA;
                }
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build();
                player.setAudioAttributes(attrs);
                player.setVolume(1f, 1f);
                if (amgr != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    amgr.requestAudioFocus(new AudioFocusRequest.Builder(
                            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                            .setAudioAttributes(attrs).build());
                }
            } catch (Throwable ignored) {}
            try {
                player.setWakeMode(getApplicationContext(),
                        PowerManager.PARTIAL_WAKE_LOCK);
            } catch (Throwable ignored) {}
            player.setOnCompletionListener(mp -> berhenti());
            player.setOnErrorListener((mp, what, extra) -> {
                berhenti();
                return true;
            });
            player.start();

            // Siapkan alarm sholat berikutnya sejak sekarang.
            AdzanScheduler.jadwalkanBerikutnya(this);
        } catch (Throwable gagal) {
            try {
                AdzanScheduler.notifikasiAdzanCadangan(this, nama);
                AdzanScheduler.jadwalkanBerikutnya(this);
            } catch (Throwable ignored) {}
            berhenti();
        }
        return START_NOT_STICKY;
    }

    private Notification buatNotifikasi(String nama) {
        Intent buka = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent bukaPi = PendingIntent.getActivity(this, 7003, buka,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent matikan = new Intent(this, AdzanService.class)
                .setAction(ACTION_MATIKAN);
        PendingIntent matikanPi = PendingIntent.getService(this, 7004, matikan,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, AdzanScheduler.CHANNEL_ID)
                : new Notification.Builder(this);
        return b.setSmallIcon(R.drawable.ic_stat_adzan)
                .setContentTitle("Waktu " + nama + " telah tiba")
                .setContentText("Adzan " + nama + " sedang berkumandang")
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setContentIntent(bukaPi)
                .addAction(android.R.drawable.ic_media_pause, "Matikan", matikanPi)
                .build();
    }

    private void berhentiPlayer() {
        if (player != null) {
            try { player.stop(); } catch (Throwable ignored) {}
            try { player.release(); } catch (Throwable ignored) {}
            player = null;
        }
    }

    private void berhenti() {
        berhentiPlayer();
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignored) {}
        wakeLock = null;
        try { stopForeground(true); } catch (Throwable ignored) {}
        try { stopSelf(); } catch (Throwable ignored) {}
    }

    @Override
    public void onDestroy() {
        berhentiPlayer();
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignored) {}
        super.onDestroy();
    }
}
