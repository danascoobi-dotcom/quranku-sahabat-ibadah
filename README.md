# Quranku Sahabat Ibadah

Aplikasi Al-Qur'an Bahasa Indonesia yang bisa dipakai tanpa internet,
dibuat oleh **Swardana Tirta Isfandi**.

- 114 surat: Arab, latin, terjemahan Bahasa Indonesia (offline)
- Arti kata per kata, pencarian ayat, penanda terakhir dibaca
- Jadwal sholat dihitung di HP dari GPS, arah kiblat, kalender Hijriah
- Adzan otomatis saat waktu sholat tiba, walau aplikasi tertutup
- Tuntunan sholat bergambar, dzikir langkah demi langkah, tahlil, doa harian
- Tanpa iklan, tanpa pelacak

Catatan: suara tilawah per ayat/per surat diputar dari internet.

## Build

Butuh JDK 17 dan Android SDK (build-tools 35, platform android-35):

```sh
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./build-apk.sh            # APK debug-signed
UNSIGNED=1 ./build-apk.sh # APK tanpa tanda tangan
```

Package `id.tirta.alquran`, minimal Android 7 (API 24).

## Lisensi

Kode aplikasi: GPL-3.0-or-later, lihat `LICENSE`.

Data dan aset pihak ketiga (dicatat di sini untuk kepatuhan lisensi;
tidak ditampilkan di dalam aplikasi atas permintaan pembuat):

- Teks Al-Qur'an, latin, terjemahan, dan audio tilawah daring:
  equran.id (terjemahan Kementerian Agama Republik Indonesia).
- Arti kata per kata Bahasa Indonesia: Quran.com.
- Rekaman adzan `android/res/raw/adzan.mp3`: "Beautiful adhan" oleh
  Adam-synagda, Wikimedia Commons, lisensi CC0.
- Logo: dibuat untuk proyek ini.
