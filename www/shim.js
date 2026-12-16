// Shim lokal untuk APK/PWA Quranku Sahabat Ibadah — versi OFFLINE.
// Bundle klien memanggil POST ./actions {action,args}; di HP tidak ada server
// artifact, jadi panggilan itu dijawab di sini dari data yang dibundel di
// www/data/ (114 surat Arab+latin+terjemahan, kata per kata,
// doa) tanpa internet. Jadwal sholat dihitung lokal di HP dari
// koordinat GPS (sudut Subuh 20°/Isya 18°), kiblat & kalender Hijriah juga lokal. Yang tetap online hanya
// audio tilawah — terlalu besar untuk dibundel.
// Bookmark & terakhir dibaca disimpan di localStorage HP pengguna.
(function () {
  var BULAN = ["Muharram","Safar","Rabiul Awal","Rabiul Akhir","Jumadil Awal","Jumadil Akhir","Rajab","Syaban","Ramadhan","Syawal","Zulkaidah","Zulhijah"];
  var asli = window.fetch.bind(window);
  function getJson(url) {
    return asli(url, { headers: { accept: "application/json" } }).then(function (r) {
      if (!r.ok) throw new Error("Data sedang tidak bisa dihubungi (" + r.status + "). Coba lagi sebentar.");
      return r.json();
    });
  }
  function baca(key, fallback) { try { var v = localStorage.getItem(key); return v ? JSON.parse(v) : fallback; } catch (e) { return fallback; } }
  function simpan(key, v) { try { localStorage.setItem(key, JSON.stringify(v)); } catch (e) {} }
  function pad3(n) { return ("00" + n).slice(-3); }
  function audioAyat(surat, ayat) {
    return "https://cdn.equran.id/audio-partial/Misyari-Rasyid-Al-Afasi/" + pad3(surat) + pad3(ayat) + ".mp3";
  }
  function audioSurat(surat) {
    return "https://cdn.equran.id/audio-full/Misyari-Rasyid-Al-Afasi/" + pad3(surat) + ".mp3";
  }

  // Muat file data lokal lewat <script> (jalan dari file:///android_asset
  // maupun HTTPS, tanpa internet). Hasilnya menempel di window.__Q*.
  var termuat = {};
  function muatData(nama) {
    if (!termuat[nama]) {
      termuat[nama] = new Promise(function (resolve, reject) {
        var s = document.createElement("script");
        s.src = "data/" + nama + ".js";
        s.onload = function () { resolve(); };
        s.onerror = function () { delete termuat[nama]; reject(new Error("data lokal " + nama + " tidak terbaca")); };
        document.head.appendChild(s);
      });
    }
    return termuat[nama];
  }
  function suratLokal(n) {
    if (window.__QSURAT && window.__QSURAT[n]) return Promise.resolve(window.__QSURAT[n]);
    return muatData("surat-" + n).then(function () { return window.__QSURAT[n]; });
  }
  function ayatDariData(s, dari, sampai) {
    var hasil = [];
    for (var i = dari; i <= sampai && i <= s.ayat.length; i++) {
      var a = s.ayat[i - 1];
      hasil.push({ nomor: i, arab: a[0], latin: a[1], arti: a[2], audio: audioAyat(s.nomor, i) });
    }
    return hasil;
  }

  // ---- Jadwal sholat lokal (rumus astronomi PrayTimes) ----
  function rad(d) { return d * Math.PI / 180; }
  function deg(r) { return r * 180 / Math.PI; }
  function fix(a, n) { return a - n * Math.floor(a / n); }
  function julian(y, m, d) {
    if (m <= 2) { y -= 1; m += 12; }
    var A = Math.floor(y / 100), B = 2 - A + Math.floor(A / 4);
    return Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + d + B - 1524.5;
  }
  function posisiMatahari(jd) {
    var d = jd - 2451545.0;
    var g = fix(357.529 + 0.98560028 * d, 360);
    var q = fix(280.459 + 0.98564736 * d, 360);
    var L = fix(q + 1.915 * Math.sin(rad(g)) + 0.020 * Math.sin(rad(2 * g)), 360);
    var e = 23.439 - 0.00000036 * d;
    var RA = fix(deg(Math.atan2(Math.cos(rad(e)) * Math.sin(rad(L)), Math.cos(rad(L)))) / 15, 24);
    var decl = deg(Math.asin(Math.sin(rad(e)) * Math.sin(rad(L))));
    var eqt = q / 15 - RA;
    if (eqt > 12) eqt -= 24;
    return { decl: decl, eqt: eqt };
  }
  function jamKeTeks(t) {
    t = fix(t, 24);
    var menit = Math.round(t * 60) % 1440;
    return ("0" + Math.floor(menit / 60)).slice(-2) + ":" + ("0" + (menit % 60)).slice(-2);
  }
  function hitungJadwal(tanggal, lat, lon) {
    // tanggal "DD-MM-YYYY" seperti yang dikirim klien
    var p = tanggal.split("-").map(Number);
    var hari = p[0], bulan = p[1], tahun = p[2];
    var tz = -new Date(tahun, bulan - 1, hari).getTimezoneOffset() / 60;
    var jd = julian(tahun, bulan, hari);
    function sekali(jamPerkiraan) {
      var sun = posisiMatahari(jd + (jamPerkiraan - tz) / 24);
      var noon = 12 + tz - lon / 15 - sun.eqt;
      function sudut(alt) {
        var c = (Math.sin(rad(alt)) - Math.sin(rad(sun.decl)) * Math.sin(rad(lat))) /
                (Math.cos(rad(sun.decl)) * Math.cos(rad(lat)));
        return deg(Math.acos(Math.max(-1, Math.min(1, c)))) / 15;
      }
      var asrAlt = deg(Math.atan(1 / (1 + Math.tan(rad(Math.abs(lat - sun.decl))))));
      return {
        Imsak: noon - sudut(-20) - 10 / 60, Subuh: noon - sudut(-20),
        Terbit: noon - sudut(-0.833), Dzuhur: noon, Ashar: noon + sudut(asrAlt),
        Maghrib: noon + sudut(-0.833), Isya: noon + sudut(-18)
      };
    }
    var t = sekali(12);
    // satu iterasi ulang dengan posisi matahari di jam masing-masing waktu
    var hasil = {};
    Object.keys(t).forEach(function (k) { hasil[k] = sekali(t[k])[k]; });
    return hasil;
  }
  function arahKiblat(lat, lon) {
    var kaabaLat = 21.4225, kaabaLon = 39.8262;
    var dLon = rad(kaabaLon - lon);
    var y = Math.sin(dLon);
    var x = Math.cos(rad(lat)) * Math.tan(rad(kaabaLat)) - Math.sin(rad(lat)) * Math.cos(dLon);
    return fix(deg(Math.atan2(y, x)), 360);
  }
  function hijriahDari(tanggalJs) {
    try {
      var parts = new Intl.DateTimeFormat("en-u-ca-islamic",
        { day: "numeric", month: "numeric", year: "numeric" }).formatToParts(tanggalJs);
      var v = {};
      parts.forEach(function (x) { v[x.type] = x.value; });
      return { hari: Number(v.day), bulan: Number(v.month), tahun: Number(v.year) };
    } catch (e) { return null; }
  }

  var aksi = {
    listSurat: function () {
      return muatData("daftar").then(function () { return { surat: window.__QDAFTAR }; })
        .catch(function () {
          return getJson("https://equran.id/api/v2/surat").then(function (j) {
            return { surat: j.data.map(function (s) { return { nomor: s.nomor, nama: s.namaLatin, arab: s.nama, arti: s.arti, jumlahAyat: s.jumlahAyat, tempatTurun: s.tempatTurun }; }) };
          });
        });
    },
    getSurat: function (a) {
      return suratLokal(a.nomor).then(function (s) {
        return { nomor: s.nomor, nama: s.nama, arab: s.arab, arti: s.arti,
          jumlahAyat: s.jumlahAyat, tempatTurun: s.tempatTurun,
          audioSurat: audioSurat(s.nomor), ayat: ayatDariData(s, 1, s.ayat.length) };
      });
    },
    getPotonganAyat: function (a) {
      var unik = Array.from(new Set(a.rentang.map(function (r) { return r.surat; })));
      return Promise.all(unik.map(suratLokal)).then(function () {
        return { potongan: a.rentang.map(function (r) {
          return ayatDariData(window.__QSURAT[r.surat], r.dari, r.sampai);
        }) };
      });
    },
    getKataPerKata: function (a) {
      return suratLokal(a.surat).then(function (s) {
        var kata = (s.kata && s.kata[a.ayat - 1]) || [];
        return { kata: kata.map(function (w) { return { arab: w[0], latin: w[1], arti: w[2] }; }) };
      });
    },
    cariAyat: function (a) {
      var kata = String(a.kata || "").toLowerCase().trim();
      if (!kata) return Promise.resolve({ total: 0, hasil: [] });
      return muatData("cari").then(function () {
        var cocok = window.__QCARI.filter(function (x) {
          return x[2].toLowerCase().indexOf(kata) !== -1;
        });
        var tampil = cocok.slice(0, 20);
        var unik = Array.from(new Set(tampil.map(function (x) { return x[0]; })));
        return Promise.all(unik.map(suratLokal)).then(function () {
          return { total: cocok.length, hasil: tampil.map(function (x) {
            var s = window.__QSURAT[x[0]];
            return { surat: x[0], ayat: x[1],
              arab: (s && s.ayat[x[1] - 1] && s.ayat[x[1] - 1][0]) || "", arti: x[2] };
          }) };
        });
      });
    },
    getJadwal: function (a) {
      // Beri tahu sisi Android koordinat GPS supaya alarm adzan otomatis
      // terjadwal dari lokasi ini, walau aplikasi nanti ditutup.
      try {
        if (window.AndroidAdzan && a.lat && a.lon) {
          window.AndroidAdzan.setLokasi(Number(a.lat), Number(a.lon));
        }
      } catch (e) {}
      var t = hitungJadwal(a.tanggal, Number(a.lat), Number(a.lon));
      var urutan = ["Imsak", "Subuh", "Terbit", "Dzuhur", "Ashar", "Maghrib", "Isya"];
      var p = a.tanggal.split("-").map(Number);
      var h = hijriahDari(new Date(p[2], p[1] - 1, p[0]));
      var zona = "";
      try { zona = Intl.DateTimeFormat().resolvedOptions().timeZone || ""; } catch (e) {}
      return Promise.resolve({
        waktu: urutan.map(function (nama) { return { nama: nama, jam: jamKeTeks(t[nama]) }; }),
        hijriah: h ? h.hari + " " + (BULAN[h.bulan - 1] || "") + " " + h.tahun + " H" : "",
        kiblat: arahKiblat(Number(a.lat), Number(a.lon)), zona: zona
      });
    },
    getKalender: function (a) {
      var hariDalamBulan = new Date(a.tahun, a.bulan, 0).getDate();
      var hari = [];
      for (var d = 1; d <= hariDalamBulan; d++) {
        var tgl = new Date(a.tahun, a.bulan - 1, d);
        var h = hijriahDari(tgl);
        hari.push({ tanggal: d,
          hariMasehi: tgl.toLocaleDateString("en-US", { weekday: "long" }),
          hijriah: h ? h.hari : 0,
          bulanHijriah: h ? (BULAN[h.bulan - 1] || "") : "",
          tahunHijriah: h ? String(h.tahun) : "" });
      }
      return Promise.resolve({ hari: hari });
    },
    getDoa: function () {
      return muatData("doa").then(function () { return { doa: window.__QDOA }; })
        .catch(function () {
          return getJson("https://doa-doa-api-ahmadramadhan.fly.dev/api").then(function (j) {
            return { doa: j.map(function (d) { return { id: String(d.id), judul: d.doa, arab: d.ayat, latin: d.latin, arti: d.artinya }; }) };
          });
        });
    },
    getPustaka: function () {
      return Promise.resolve({ bookmark: baca("quranku-bookmark", []), terakhir: baca("quranku-terakhir", null) });
    },
    toggleBookmark: function (a) {
      var daftar = baca("quranku-bookmark", []);
      var i = daftar.findIndex(function (b) { return b.surat === a.surat && b.ayat === a.ayat; });
      if (i >= 0) { daftar.splice(i, 1); simpan("quranku-bookmark", daftar); return Promise.resolve({ tersimpan: false }); }
      daftar.unshift({ id: Date.now(), surat: a.surat, ayat: a.ayat, namaSurat: a.namaSurat });
      simpan("quranku-bookmark", daftar);
      return Promise.resolve({ tersimpan: true });
    },
    setTerakhirDibaca: function (a) {
      simpan("quranku-terakhir", { surat: a.surat, ayat: a.ayat, namaSurat: a.namaSurat });
      return Promise.resolve({ ok: true });
    }
  };

  window.fetch = function (input, init) {
    var url = typeof input === "string" ? input : (input && input.url) || "";
    if (url.indexOf("/actions") === -1 && !/\/actions(\?|$)/.test(url)) return asli(input, init);
    var body = {};
    try { body = JSON.parse((init && init.body) || "{}"); } catch (e) {}
    var fn = aksi[body.action];
    if (!fn) return Promise.resolve(new Response(JSON.stringify({ error: "aksi tidak dikenal" }), { status: 404, headers: { "content-type": "application/json" } }));
    return fn(body.args || {}).then(function (data) {
      return new Response(JSON.stringify({ data: data }), { status: 200, headers: { "content-type": "application/json" } });
    }).catch(function (err) {
      return new Response(JSON.stringify({ error: String(err && err.message || err) }), { status: 502, headers: { "content-type": "application/json" } });
    });
  };

  // Layar sambutan pertama kali buka (setelah install/update): jelaskan
  // teks Qur'an offline, audio tilawah perlu internet, adzan otomatis.
  function layarSambutan() {
    try { if (localStorage.getItem("quranku-sambutan-adzan-v3")) return; } catch (e) { return; }
    var lapis = document.createElement("div");
    lapis.setAttribute("role", "dialog");
    lapis.style.cssText = "position:fixed;inset:0;z-index:99999;display:flex;align-items:center;" +
      "justify-content:center;padding:16px;background:rgba(6,40,36,.72);box-sizing:border-box";
    // Kartu dibatasi setinggi layar: teks di area gulir, tombol Mulai di
    // kaki kartu yang selalu terlihat (tidak ikut tergulir / keluar layar),
    // termasuk di HP layar pendek atau ukuran huruf sistem besar.
    lapis.innerHTML =
      '<div style="max-width:420px;width:100%;background:#fffaf0;color:#173f3a;border-radius:24px;' +
      'display:flex;flex-direction:column;max-height:calc(100vh - 32px);max-height:calc(100dvh - 32px);' +
      'overflow:hidden;text-align:center;box-shadow:0 18px 50px rgba(0,0,0,.35);' +
      'font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;box-sizing:border-box">' +
      '<div style="flex:1 1 auto;min-height:0;overflow-y:auto;-webkit-overflow-scrolling:touch;' +
      'padding:24px 24px 4px;box-sizing:border-box">' +
      '<img src="logo-512.png" alt="" style="width:72px;height:72px;border-radius:18px">' +
      '<h1 style="font-size:22px;margin:14px 0 8px">Quranku Sahabat Ibadah</h1>' +
      '<p style="font-size:15px;line-height:1.55;margin:0 0 12px">Teks Al-Qur\'an 114 surat, ' +
      'terjemahan, arti kata per kata, doa, tahlil, dzikir, dan tuntunan sholat ' +
      '<b>sudah tersimpan di HP</b> — bisa dibaca <b>tanpa internet</b>. ' +
      'Jadwal sholat dan arah kiblat dihitung di HP dari lokasi GPS.</p>' +
      '<p style="font-size:15px;line-height:1.55;margin:0 0 12px">Yang perlu internet hanya ' +
      '<b>suara tilawah</b>: tombol putar audio per ayat dan per surat memutar suara ' +
      'dari internet, jadi pastikan data/Wi-Fi menyala saat mendengarkan.</p>' +
      '<p style="font-size:15px;line-height:1.55;margin:0 0 20px"><b>Adzan otomatis</b> ' +
      'sekarang berbunyi saat waktu sholat tiba, walau aplikasi tertutup. ' +
      'Izinkan <b>notifikasi</b> dan <b>lokasi</b> supaya jadwalnya sesuai tempatmu. ' +
      'Kalau adzan tidak bunyi (sering di Xiaomi/Redmi), tekan tombol <b>Adzan</b> ' +
      'di kanan bawah: ada tes bunyi dan panduan izinnya. ' +
      'Untuk mematikan adzan yang sedang berbunyi, tekan tombol Matikan di notifikasi.</p>' +
      "</div>" +
      '<div style="flex:0 0 auto;padding:12px 24px calc(20px + env(safe-area-inset-bottom));' +
      'background:#fffaf0;border-top:1px solid rgba(23,63,58,.12);box-sizing:border-box">' +
      '<button id="quranku-mulai" style="width:100%;padding:14px;border:0;border-radius:14px;' +
      'background:#0f766e;color:#fff;font-size:16px;font-weight:700;cursor:pointer">Oke, Mulai</button>' +
      "</div></div>";
    document.body.appendChild(lapis);
    document.getElementById("quranku-mulai").addEventListener("click", function () {
      try { localStorage.setItem("quranku-sambutan-adzan-v3", "1"); } catch (e) {}
      lapis.remove();
    });
  }
  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", layarSambutan);
  } else {
    layarSambutan();
  }

  // Panel Adzan: tombol tes + panduan izin (MIUI sering memblokir alarm
  // latar lewat autostart/penghemat baterai). Hanya tampil di APK.
  function panelAdzan() {
    if (!window.AndroidAdzan) return;
    var tombol = document.createElement("button");
    tombol.textContent = "\uD83D\uDD14 Adzan";
    tombol.style.cssText = "position:fixed;right:14px;bottom:92px;z-index:99998;" +
      "padding:10px 16px;border:0;border-radius:999px;background:#0f766e;color:#fff;" +
      "font:700 14px system-ui,sans-serif;box-shadow:0 6px 18px rgba(0,0,0,.3);cursor:pointer";
    document.body.appendChild(tombol);
    tombol.addEventListener("click", function () {
      var status = "";
      try { status = window.AndroidAdzan.status() || ""; } catch (e) {}
      var lapis = document.createElement("div");
      lapis.style.cssText = "position:fixed;inset:0;z-index:99999;display:flex;" +
        "align-items:flex-end;justify-content:center;background:rgba(6,40,36,.72);box-sizing:border-box";
      function btn(id, teks, warna) {
        return '<button id="' + id + '" style="width:100%;padding:13px;margin:0 0 10px;border:0;' +
          'border-radius:14px;background:' + warna + ';color:#fff;font:700 15px system-ui,sans-serif;cursor:pointer">' +
          teks + "</button>";
      }
      lapis.innerHTML =
        '<div style="max-width:440px;width:100%;background:#fffaf0;color:#173f3a;' +
        'border-radius:24px 24px 0 0;display:flex;flex-direction:column;' +
        'max-height:calc(100dvh - 24px);overflow:hidden;box-sizing:border-box;' +
        'font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif">' +
        '<div style="flex:1 1 auto;min-height:0;overflow-y:auto;padding:20px 20px 4px;box-sizing:border-box">' +
        '<h2 style="font-size:19px;margin:0 0 8px">Adzan Otomatis</h2>' +
        '<pre style="white-space:pre-wrap;font:600 13.5px/1.6 system-ui,sans-serif;' +
        'background:#e7f2ee;border-radius:12px;padding:12px;margin:0 0 14px">' +
        status.replace(/</g, "&lt;") + "</pre>" +
        btn("adzan-tes", "Tes Bunyi Adzan Sekarang", "#0f766e") +
        btn("adzan-tes-alarm", "Tes Alarm 1 Menit (lalu tutup aplikasi)", "#0f766e") +
        '<p style="font-size:14px;line-height:1.55;margin:6px 0 12px">Kalau tes 1 menit tidak bunyi ' +
        'saat aplikasi ditutup, HP-mu memblokirnya. Di <b>Xiaomi/Redmi/Poco</b> nyalakan empat izin ini:</p>' +
        btn("izin-notifikasi", "1. Izinkan Notifikasi", "#b45309") +
        btn("izin-alarm", "2. Izinkan Alarm Tepat Waktu", "#b45309") +
        btn("izin-baterai", "3. Bebaskan Penghemat Baterai", "#b45309") +
        btn("izin-autostart", "4. Nyalakan Mulai Otomatis (Autostart)", "#b45309") +
        '<p style="font-size:13.5px;line-height:1.55;margin:2px 0 14px">Juga pastikan volume ' +
        '<b>alarm</b> HP tidak nol dan mode Jangan Ganggu tidak membisukan alarm. ' +
        'Setelah izin diatur, buka lagi aplikasi ini sebentar supaya jadwal dipasang ulang.</p>' +
        "</div>" +
        '<div style="flex:0 0 auto;padding:12px 20px calc(16px + env(safe-area-inset-bottom));' +
        'border-top:1px solid rgba(23,63,58,.12);box-sizing:border-box">' +
        btn("adzan-tutup", "Tutup", "#475569") + "</div></div>";
      document.body.appendChild(lapis);
      function klik(id, fn) {
        var el = document.getElementById(id);
        if (el) el.addEventListener("click", fn);
      }
      klik("adzan-tes", function () { try { window.AndroidAdzan.tesAdzan(); } catch (e) {} });
      klik("adzan-tes-alarm", function () { try { window.AndroidAdzan.tesAlarm(); } catch (e) {} });
      klik("izin-notifikasi", function () { try { window.AndroidAdzan.bukaIzin("notifikasi"); } catch (e) {} });
      klik("izin-alarm", function () { try { window.AndroidAdzan.bukaIzin("alarm"); } catch (e) {} });
      klik("izin-baterai", function () { try { window.AndroidAdzan.bukaIzin("baterai"); } catch (e) {} });
      klik("izin-autostart", function () { try { window.AndroidAdzan.bukaIzin("autostart"); } catch (e) {} });
      klik("adzan-tutup", function () { lapis.remove(); });
      lapis.addEventListener("click", function (e) { if (e.target === lapis) lapis.remove(); });
    });
  }
  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", panelAdzan);
  } else {
    panelAdzan();
  }

})();
