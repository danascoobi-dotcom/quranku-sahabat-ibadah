package id.tirta.alquran;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Terima alarm waktu sholat lalu putar adzan. Juga menjadwalkan ulang
 * setelah HP menyala, aplikasi diperbarui, atau jam/zona waktu berubah.
 * Tidak pernah melempar exception: kegagalan di sini dulu membuat
 * aplikasi "terus berhenti" di HP Tirta.
 */
public class AdzanReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        try {
            String action = intent != null ? intent.getAction() : null;
            if ("id.tirta.alquran.ADZAN".equals(action)) {
                String nama = intent.getStringExtra(AdzanScheduler.EXTRA_NAMA);
                long waktu = intent.getLongExtra(AdzanScheduler.EXTRA_WAKTU, 0);
                long sekarang = System.currentTimeMillis();
                // Alarm basi / kepagian (mis. sisa jadwal lama): jangan
                // bunyikan, cukup jadwalkan ulang yang benar.
                if (!"Tes".equals(nama) && waktu > 0 && (waktu < sekarang - 10 * 60_000L
                        || waktu > sekarang + 10 * 60_000L)) {
                    AdzanScheduler.jadwalkanBerikutnya(ctx);
                    return;
                }
                Intent putar = new Intent(ctx, AdzanService.class)
                        .setAction(AdzanService.ACTION_PUTAR)
                        .putExtra(AdzanScheduler.EXTRA_NAMA, nama)
                        .putExtra(AdzanScheduler.EXTRA_WAKTU, waktu);
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        ctx.startForegroundService(putar);
                    } else {
                        ctx.startService(putar);
                    }
                } catch (Throwable ditolak) {
                    // Foreground service ditolak sistem/MIUI di latar
                    // belakang: bunyikan lewat notifikasi cadangan,
                    // lalu siapkan alarm berikutnya.
                    AdzanScheduler.notifikasiAdzanCadangan(ctx, nama);
                    AdzanScheduler.jadwalkanBerikutnya(ctx);
                }
            } else {
                // BOOT_COMPLETED / MY_PACKAGE_REPLACED / TIME_SET /
                // TIMEZONE_CHANGED
                AdzanScheduler.jadwalkanBerikutnya(ctx);
            }
        } catch (Throwable ignored) {}
    }
}
