package id.tirta.alquran;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Hitung jadwal sholat lokal (rumus astronomi PrayTimes), sama persis
 * dengan hitungan di www/shim.js: sudut Subuh 20 derajat, Isya 18 derajat
 * (metode Kemenag), Ashar bayangan 1x. Tanpa internet.
 */
final class PrayerTimes {
    static final String[] NAMA = {"Subuh", "Dzuhur", "Ashar", "Maghrib", "Isya"};

    private PrayerTimes() {}

    private static double rad(double d) { return d * Math.PI / 180.0; }
    private static double deg(double r) { return r * 180.0 / Math.PI; }
    private static double fix(double a, double n) { return a - n * Math.floor(a / n); }

    private static double julian(int y, int m, int d) {
        if (m <= 2) { y -= 1; m += 12; }
        int a = y / 100;
        int b = 2 - a + a / 4;
        return Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + d + b - 1524.5;
    }

    /** Posisi matahari: [deklinasi derajat, equation of time jam]. */
    private static double[] posisiMatahari(double jd) {
        double d = jd - 2451545.0;
        double g = fix(357.529 + 0.98560028 * d, 360);
        double q = fix(280.459 + 0.98564736 * d, 360);
        double l = fix(q + 1.915 * Math.sin(rad(g)) + 0.020 * Math.sin(rad(2 * g)), 360);
        double e = 23.439 - 0.00000036 * d;
        double ra = fix(deg(Math.atan2(Math.cos(rad(e)) * Math.sin(rad(l)), Math.cos(rad(l)))) / 15.0, 24);
        double decl = deg(Math.asin(Math.sin(rad(e)) * Math.sin(rad(l))));
        double eqt = q / 15.0 - ra;
        if (eqt > 12) eqt -= 24;
        return new double[]{decl, eqt};
    }

    /**
     * Waktu 5 sholat pada tanggal kalender {@code hari} (jam lokal HP),
     * dalam milidetik epoch, dibulatkan ke menit terdekat seperti tampilan
     * jadwal di aplikasi. Urutan sesuai {@link #NAMA}.
     */
    static long[] hitung(Calendar hari, double lat, double lon) {
        int tahun = hari.get(Calendar.YEAR);
        int bulan = hari.get(Calendar.MONTH) + 1;
        int tanggal = hari.get(Calendar.DAY_OF_MONTH);
        TimeZone tz = hari.getTimeZone();
        Calendar tengahHari = (Calendar) hari.clone();
        tengahHari.set(Calendar.HOUR_OF_DAY, 12);
        tengahHari.set(Calendar.MINUTE, 0);
        tengahHari.set(Calendar.SECOND, 0);
        tengahHari.set(Calendar.MILLISECOND, 0);
        double tzJam = tz.getOffset(tengahHari.getTimeInMillis()) / 3600000.0;
        double jd = julian(tahun, bulan, tanggal);

        double[] jam = sekali(jd, tzJam, lat, lon, 12);
        // satu iterasi ulang dengan posisi matahari di jam masing-masing waktu
        double[] hasil = new double[jam.length];
        for (int i = 0; i < jam.length; i++) {
            hasil[i] = sekali(jd, tzJam, lat, lon, jam[i])[i];
        }

        long[] millis = new long[hasil.length];
        for (int i = 0; i < hasil.length; i++) {
            long menit = Math.round(fix(hasil[i], 24) * 60.0) % 1440;
            Calendar c = (Calendar) hari.clone();
            c.set(Calendar.HOUR_OF_DAY, (int) (menit / 60));
            c.set(Calendar.MINUTE, (int) (menit % 60));
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            millis[i] = c.getTimeInMillis();
        }
        return millis;
    }

    /** Jam desimal lokal: Subuh, Dzuhur, Ashar, Maghrib, Isya. */
    private static double[] sekali(double jd, double tzJam, double lat, double lon, double jamPerkiraan) {
        double[] sun = posisiMatahari(jd + (jamPerkiraan - tzJam) / 24.0);
        double decl = sun[0], eqt = sun[1];
        double noon = 12 + tzJam - lon / 15.0 - eqt;
        double asrAlt = deg(Math.atan(1.0 / (1.0 + Math.tan(rad(Math.abs(lat - decl))))));
        return new double[]{
                noon - sudut(-20, decl, lat),   // Subuh
                noon,                            // Dzuhur
                noon + sudut(asrAlt, decl, lat), // Ashar
                noon + sudut(-0.833, decl, lat), // Maghrib
                noon + sudut(-18, decl, lat)     // Isya
        };
    }

    private static double sudut(double alt, double decl, double lat) {
        double c = (Math.sin(rad(alt)) - Math.sin(rad(decl)) * Math.sin(rad(lat)))
                / (Math.cos(rad(decl)) * Math.cos(rad(lat)));
        return deg(Math.acos(Math.max(-1, Math.min(1, c)))) / 15.0;
    }
}
