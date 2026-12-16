#!/usr/bin/env python3
"""Unduh data Quranku Sahabat Ibadah untuk dibundel offline ke APK.

Sumber (sama seperti versi online, ayat tidak dikarang):
- equran.id API v2: 114 surat, teks Arab, latin, terjemahan Indonesia.
- Quran.com API v4: arti kata per kata Bahasa Indonesia.
- API doa: doa-doa-api-ahmadramadhan.fly.dev.
Hasil: www/data/daftar.js, www/data/surat-<n>.js, www/data/doa.js,
www/data/cari.js. Format .js (bukan .json) supaya bisa dimuat lewat
<script> dari file:///android_asset di WebView tanpa internet.
Audio tidak dibundel (terlalu besar); URL CDN dibangun di shim.js.
"""
import concurrent.futures as cf
import json
import os
import sys
import time
import urllib.request

APP = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(APP, "www", "data")
CACHE = "/tmp/quranku-data-raw"
os.makedirs(OUT, exist_ok=True)
os.makedirs(CACHE, exist_ok=True)


def get_json(url, cache_name):
    path = os.path.join(CACHE, cache_name)
    if os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            return json.load(f)
    last = None
    for attempt in range(4):
        try:
            req = urllib.request.Request(url, headers={"accept": "application/json",
                                                        "user-agent": "QurankuSahabatIbadah/1.1"})
            with urllib.request.urlopen(req, timeout=60) as r:
                data = json.load(r)
            with open(path, "w", encoding="utf-8") as f:
                json.dump(data, f, ensure_ascii=False)
            return data
        except Exception as e:  # noqa: BLE001
            last = e
            time.sleep(2 * (attempt + 1))
    raise RuntimeError(f"gagal unduh {url}: {last}")


def tulis_js(nama_file, kode):
    with open(os.path.join(OUT, nama_file), "w", encoding="utf-8") as f:
        f.write(kode)


def dump(obj):
    return json.dumps(obj, ensure_ascii=False, separators=(",", ":"))


def ambil_surat(n):
    surat = get_json(f"https://equran.id/api/v2/surat/{n}", f"surat-{n}.json")["data"]
    kata = get_json(
        f"https://api.quran.com/api/v4/verses/by_chapter/{n}"
        "?language=id&words=true&word_fields=text_uthmani&per_page=300",
        f"kata-{n}.json")["verses"]
    return n, surat, kata


def main():
    daftar = get_json("https://equran.id/api/v2/surat", "daftar.json")["data"]
    assert len(daftar) == 114, len(daftar)
    tulis_js("daftar.js", "window.__QDAFTAR=" + dump([
        {"nomor": s["nomor"], "nama": s["namaLatin"], "arab": s["nama"],
         "arti": s["arti"], "jumlahAyat": s["jumlahAyat"],
         "tempatTurun": s["tempatTurun"]} for s in daftar]) + ";\n")

    total_ayat = 0
    total_kata = 0
    indeks_cari = []
    with cf.ThreadPoolExecutor(max_workers=6) as ex:
        for n, s, verses in ex.map(ambil_surat, range(1, 115)):
            ayat = s["ayat"]
            assert len(ayat) == s["jumlahAyat"], (n, len(ayat))
            assert len(verses) == len(ayat), (n, len(verses), len(ayat))
            kata_per_ayat = []
            for v in verses:
                kata = [[w["text_uthmani"],
                         (w.get("transliteration") or {}).get("text") or "",
                         (w.get("translation") or {}).get("text") or ""]
                        for w in v["words"] if w["char_type_name"] == "word"]
                kata_per_ayat.append(kata)
                total_kata += len(kata)
            data = {
                "nomor": s["nomor"], "nama": s["namaLatin"], "arab": s["nama"],
                "arti": s["arti"], "jumlahAyat": s["jumlahAyat"],
                "tempatTurun": s["tempatTurun"],
                # ayat: [arab, latin, arti]; nomor ayat = indeks + 1
                "ayat": [[a["teksArab"], (a["teksLatin"] or "").strip(),
                          a["teksIndonesia"]] for a in ayat],
                # kata: per ayat daftar [arab, latin, arti]
                "kata": kata_per_ayat,
            }
            tulis_js(f"surat-{n}.js",
                     f"window.__QSURAT=window.__QSURAT||{{}};"
                     f"window.__QSURAT[{n}]={dump(data)};\n")
            for a in ayat:
                indeks_cari.append([n, a["nomorAyat"], a["teksIndonesia"]])
            total_ayat += len(ayat)
            print(f"surat {n} ok ({len(ayat)} ayat)", flush=True)

    assert total_ayat == 6236, total_ayat
    tulis_js("cari.js", "window.__QCARI=" + dump(indeks_cari) + ";\n")

    doa = get_json("https://doa-doa-api-ahmadramadhan.fly.dev/api", "doa.json")
    tulis_js("doa.js", "window.__QDOA=" + dump([
        {"id": str(d["id"]), "judul": d["doa"], "arab": d["ayat"],
         "latin": d["latin"], "arti": d["artinya"]} for d in doa]) + ";\n")

    print(f"SELESAI: 114 surat, {total_ayat} ayat, {total_kata} kata, "
          f"{len(doa)} doa, indeks cari {len(indeks_cari)}")


if __name__ == "__main__":
    sys.exit(main())
