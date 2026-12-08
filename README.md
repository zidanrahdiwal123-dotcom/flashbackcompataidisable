# Flashback Actors x Danny's AOT Compat (0.2.1)

Addon Fabric 1.21.1 (client) yang membuat hook/kawat, animasi swing, animasi bilah, dan pose torpedo
dari Danny's AOT ikut terekam di take Flashback Actors dan diputar ulang pada actor.

Diuji terhadap: Danny's AOT 2.5.4, Flashback 0.39.10, Flashback Actors 0.11.4.
Tetap pasang `daot-flashback-bridge` (dia yang membekukan animasi saat replay di-pause).

## Yang ditangani
- Hook/kawat, boost, tilt tali, orbit (state ODM).
- Animasi bilah: aksi yang sama yang DAOT kirim ke pemain lain, diputar lewat `ODMAnimationHandler.applyRemoteAction`.
  Hanya diputar saat playback maju normal, tidak saat scrub/seek.
- Pose torpedo (on/off).
- Posisi kawat ikut bergeser kalau path actor dipindah/ditranslasi di Actors. Addon menyimpan posisi frame
  asli saat take berhenti, lalu membandingkannya dengan posisi frame sekarang. Selisihnya ditambahkan ke
  titik kait. Pergeseran di bawah 0,1 blok dianggap "tidak dipindah".
- Data take yang dihapus di Actors ikut dihapus.

- Titan dan mob Danny's AOT tidak lagi dijalankan AI-nya oleh Actors saat playback. Tanpa ini, titan yang
  direkam bisa meraung, menyerang, dan memakai kemampuan sendiri di replay. Untuk mematikan perbaikan ini:
  argumen JVM `-Dfbactorsdaot.tickDaotMobs=true`.

## Cara kerja singkat
- Rekam: state ODM, aksi bilah, dan perubahan torpedo performer diambil dari titik yang sama dengan bridge
  (handler server DAOT), dengan cadangan dari `ClientPlayNetworking.send` dan `TorpedoHitbox.set`.
- Simpan: saat take dihentikan ke `<folder game>/flashback/fbactors_daot/<id take>.json`.
  Kalau replay dipindah ke komputer lain, salin juga folder `fbactors_daot`.
- Putar: tiap tick replay, data di tick take itu dimasukkan ke DAOT dengan entity id actor.

## Build (tanpa install apa pun)
1. Upload semua isi folder ke repository GitHub (workflow ada di `.github/workflows/build.yml`).
2. Tab **Actions**, tunggu build selesai, unduh jar dari **Artifacts**.

## Cara menguji
Rekam take BARU (take lama tidak punya data bilah/torpedo/posisi asli). Cek `latest.log`:
- `Bound to Danny's AOT hook state internals.`, `... blade animation internals.`, `... torpedo state.`
- `Take ... stopped: N hook states (updates seen: server X, client Y), M blade events (server A, client B), K torpedo changes.`
- Saat putar ulang: `Applying ODM state to actor entity ...`
- Setelah dihapus: `Removed ODM data of deleted take ...`

## Penyetelan
`-Dfbactorsdaot.heartbeat=4` : kirim ulang state aktif tiap N tick (0 = mati).

## Batasan
- File data take yang sudah dihapus sebelum versi ini tetap ada di `fbactors_daot`; aman dihapus manual.
- Pembersihan saat take dihapus bergantung pada `TakeStore.delete(UUID, UUID)` milik Actors.
- Dibuat dari analisis bytecode tanpa menjalankan game, jadi perlu diuji.
