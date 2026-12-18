# Muse APK Terpisah (Omega, Alpha, Beta, Gamma, Teta, Kuanta, Penta)

Tujuh APK agent terpisah, masing-masing dengan shell native galaxy 3D
dan sesi https://muse.ai/ sebagai panel obrolan. Bukan
salinan/modifikasi APK resmi Muse, dan tanpa VPN/proxy per akun.

Karena tiap APK punya `applicationId` berbeda, Android memberi tiap APK
sandbox penyimpanan sendiri (cookie, DOM storage, sesi login), jadi satu
APK = satu akun Muse, bisa terpasang berdampingan:

| Label  | File        | Package               | Warna ikon        |
|--------|-------------|-----------------------|-------------------|
| Omega  | Omega.apk   | com.musegalaxy.omega  | hitam `#111111`   |
| Alpha  | Alpha.apk   | com.musegalaxy.alpha  | merah `#D32F2F`   |
| Beta   | Beta.apk    | com.musegalaxy.beta   | biru `#1565C0`    |
| Gamma  | Gamma.apk   | com.musegalaxy.gamma  | hijau zamrud `#00A86B` |
| Teta   | Teta.apk    | com.musegalaxy.teta   | hijau `#2E7D32`   |
| Kuanta | Kuanta.apk  | com.musegalaxy.kuanta | ungu `#7B1FA2`    |
| Penta  | Penta.apk   | com.musegalaxy.penta  | oranye `#EF6C00`  |

Ikon: desain sama untuk semua (spark putih di latar warna), yang
membedakan hanya warnanya; nama di label launcher.

## Fitur wrapper

- JavaScript, DOM storage, cookie persisten (termasuk third-party),
  user agent Chrome tanpa penanda `; wv`.
- Tombol back menelusuri riwayat WebView dulu.
- Upload file (bisa banyak file), unduhan ke folder Downloads publik
  dengan cookie/UA, tautan non-http(s) diteruskan ke aplikasi lain.
- Popup `window.open()` di overlay WebView; error SSL tidak di-bypass;
  indikator loading dan halaman error dengan tombol coba lagi.
- Izin hanya INTERNET + ACCESS_NETWORK_STATE. Kamera/mikrofon/lokasi
  tidak diminta (permintaan izin WebView ditolak).
- minSdk 24, targetSdk 34.

## Shell native Alpha/Beta/Teta/Kuanta/Penta v2.1

Alpha (merah), Beta (biru), Teta (hijau), Kuanta (ungu), dan Penta
(oranye) versionCode 3 / versionName 2.1 memakai shell native yang
digeneralisasi lewat konfigurasi per-varian (`AgentConfig.java`):
planet tengah besar berwarna agent itu sendiri (gelap bertinta warna
agent, rim terang, glow sewarna, aksen spark, medan bintang),
judul/subjudul/hint/top bar memakai nama agent. Package, label, ikon,
dan keystore sama dengan v1 masing-masing, jadi terpasang sebagai
upgrade dan login terjaga. Pengiriman memakai nama file unik
`Alpha-v2.1.apk` dst. (plus salinan `Alpha.apk` yang identik).

**Aturan desain (Joe): Omega adalah pusat galaxy.** Hanya APK Omega
yang punya planet-planet yang mengorbit (orb agent lain yang bisa
diketuk untuk membuka APK-nya), garis orbit, menu bar bawah, dan UI
multisesi. Alpha/Beta/Teta/Kuanta/Penta adalah APK satu agent satu
sesi: planet tunggal tanpa planet pengorbit dan tanpa garis orbit
(v2.0 sempat punya orb pengorbit + menu bawah + chip jumlah sesi;
semuanya dihapus di v2.1 atas masukan Joe dari screenshot Alpha),
tanpa menu bar bawah, dan tanpa chip "Sesi di APK ini" / UI
multisesi apa pun. Navigasi di lima APK ini: ketuk planet masuk
obrolan, tombol hamburger ☰ membuka sidebar vertikal. Di kode
bersama, semua itu digerbang `AgentConfig.isCenter()` (hanya Omega),
jadi build Omega berikutnya tetap bisa mempertahankan orb/menu
bawahnya. Entri `<queries>` lima paket lain di manifest kelima APK
ini dibiarkan (tidak berbahaya, tidak dipakai tanpa orb).

Menu di masing-masing APK lima ini (spesifikasi Joe): sidebar vertikal
di kiri yang bisa ditampilkan/disembunyikan (tombol hamburger ☰;
sembunyi lewat ketuk di luar atau Back — tombol "Tutup menu" v2.1
dihapus di Alpha v3.0), berisi header nama+warna agent dan item
dengan keadaan aktif (tiga item di Beta–Penta; Alpha v3.0 punya
enam, lihat bagian Alpha v3.0/v3.1):

- **Orbit** — tampilan planet 3D; ketuk planet masuk obrolan. Di
  sekeliling planet ada chip status yang dibaca otomatis dari sesi
  muse.ai di WebView: status login (Sudah login / Belum login /
  Memeriksa sesi…, di atas planet), nama akun/agent bila terbaca dari
  DOM (kalau tidak, nama agent APK; di bawah planet), dan durasi
  login berjalan (di tengah bawah nama; dari timestamp login pertama
  yang terdeteksi, tersimpan lokal per APK, direset saat logout
  terdeteksi; diperbarui tiap 30 detik). Tidak ada chip jumlah sesi:
  lima APK ini satu sesi, multisesi hanya urusan Omega sebagai pusat.
- **Memory** — diagnostik perangkat asli: RAM total/terpakai
  (+persen dan bar)/tersedia, ambang dan keadaan memori rendah,
  memori proses APK (PSS), heap Java, dan penyimpanan internal bebas.
  Tombol Segarkan + auto-refresh tiap 2 detik selama panel terbuka.
- **Token** — diagnostik akun: dibaca otomatis (best-effort) dari blok
  "Penggunaan" halaman muse.ai di WebView (paket gratis/Power/Maximum,
  persen terpakai, tanggal reset mingguan, persen/sisa token tambahan),
  dicoba saat halaman selesai dimuat, panel dibuka, dan tombol Baca
  ulang; tombol Buka Penggunaan membawa ke obrolan untuk membuka
  Pengaturan → Penggunaan. Angka token numerik hanya perkiraan
  berlabel dari kuota mingguan (gratis ±100.000.000, Power 500.000.000,
  Maximum 3.000.000.000); paket tak dikenal = persen saja. Bila belum
  terbaca tampil keadaan jujur "Belum terbaca — login lalu buka
  Pengaturan → Penggunaan, lalu tekan Baca ulang", dengan nilai
  terakhir yang terbaca tersimpan lokal. Panel Token sendiri tidak
  mengirim data ke mana pun; token server tertanam hanya di Alpha
  v3.0 untuk fitur online-nya (lihat bagian Alpha v3.0).

Catatan: Omega **tidak** dibangun ulang pada update menu ini atas
permintaan Joe ("omeganya tidak usah") — Omega tetap v2.2 persis
seperti terkirim (menu lamanya Muse Talk/Quest/Token/Pengaturan
placeholder), karena Omega adalah pusat dan akan dapat update berbeda
sendiri nanti. Kode sumbernya bersama, jadi menu baru ini baru masuk
ke Omega bila Omega dibangun ulang di kemudian hari.

## Alpha v3.0 (revisi 9 poin Joe)

Alpha versionCode 4 / versionName 3.0 (`Alpha-v3.0.apk` + salinan
identik `Alpha.apk`) menerapkan revisi Joe. **Hanya Alpha yang
dibangun ulang**; Beta/Teta/Kuanta/Penta tetap v2.1 dan Omega tetap
v2.2 persis seperti terkirim. Package `com.musegalaxy.alpha`, label,
ikon merah, dan keystore sama, jadi terpasang sebagai upgrade dan
login terjaga. Izin tetap hanya INTERNET + ACCESS_NETWORK_STATE
(pemilih file sistem tidak butuh izin storage), minSdk 24/target 34,
signing v1+v2+v3 + `classes.dex` ZIP_STORED + zipalign seperti
sebelumnya.

1. Tombol hamburger ☰ sembunyi selama sidebar terbuka (tidak lagi
   tumpang tindih).
2. Tombol "Tutup menu" dihapus; sidebar ditutup lewat ketuk di luar
   atau Back.
3. Urutan sidebar: **Orbit, Chat, Agent, Quest, Data Bank, Memory,
   Token**.
   - **Chat** — ruang Muse Talk native: polling `GET /api/messages`
     tiap ±7 detik selama terbuka; pesan quest/DM/penanda bersih
     disaring (epoch `[[MG-BERSIH]]` diterapkan); bubble berisi
     pengirim/waktu (`[SAYA]`/`[KE:X]` diurai untuk tampilan);
     composer mengirim sebagai Joe (`[SAYA] …`); tombol lampiran;
     tombol **Hapus history chat** dengan konfirmasi yang
     memperingatkan penghapusan berlaku untuk semua yang tersinkron
     (`DELETE /api/messages`).
   - **Agent** — thread DM Alpha: pesan DM berpenanda slotId `alpha`
     (case-insensitive) atau dari pengirim Alpha dengan penanda DM
     apa pun; composer mengirim `[[MG-DM:alpha]] …` sebagai Joe,
     plus tombol lampiran. Catatan jujur di UI: balasan Alpha
     bergantung pada otomasi Alpha, dan penanda memakai nama karena
     slotId Galaxy Alpha belum diketahui.
   - Ketuk planet tetap membuka panel muse.ai.
4. **Quest** — quest di-decode dari pesan `[QUEST] ` + field base64
   dipisah `|` (id, slotId, judul, deskripsi ≤1500, pemberi,
   prioritas Rendah/Sedang/Tinggi, status
   Antre/Dikerjakan/Review/Selesai, dibuat, diubah; `diubah`
   terakhir menang per id, epoch-filtered). Daftar menampilkan
   judul/deskripsi/status/prioritas/pemberi; **semua quest tersinkron
   ditampilkan** karena pemetaan slotId ke Alpha belum diketahui.
   Edit (dialog judul/deskripsi/prioritas/status) memposting ulang
   encodeQuest dengan id/slotId/dibuat yang sama dan `diubah`=sekarang
   (sender `Quest`, role `Mastermind`, kind `brief`); hapus dengan
   konfirmasi menghapus semua pesan server yang membawa id quest itu;
   quest baru untuk Alpha juga bisa dibuat (slotId `alpha`, pemberi
   Joe). Refresh saat dibuka + polling selama terbuka.
5. **Online** — semua fitur di atas memakai server sinkronisasi
   `https://satankun.pythonanywhere.com` (kontrak server v2.5) dengan
   header `X-Access-Token`; history tersimpan di server. Kliennya
   `HttpURLConnection` + `org.json` tanpa library eksternal, semua
   jaringan di background thread, keadaan offline/error jujur dengan
   tombol coba lagi, tanpa data palsu. **Fitur online butuh server
   v2.5 ter-deploy dulu**; selama server live masih v2.4, panel akan
   menampilkan error server apa adanya.
6. **Lampiran** — pemilih file sistem (`ACTION_OPEN_DOCUMENT`, tipe
   media+dokumen), batas 20 MB ditegakkan dengan error jujur,
   kategori `media` untuk mime image/video/audio selain itu
   `document`, diunggah ke Data Bank (pengirim `Joe`) lalu pesan
   dikirim dengan baris penanda `[[MG-FILE:<id>|<kategori>|<nama>]]`
   + caption opsional dari composer. Chip lampiran di bubble bisa
   diketuk untuk mengunduh.
7. **Data Bank** — sub-menu tab **Document | Media**, daftar file
   Alpha (nama, ukuran, tanggal, pengirim), ketuk untuk unduh/buka,
   hapus dengan konfirmasi, tombol unggah (pemilih file → unggah
   sebagai Joe), keadaan kosong/offline + coba lagi.
   Unduhan disimpan tanpa izin tambahan: API 29+ ke
   `Download/MuseGalaxyAlpha/` publik lewat MediaStore lalu
   ditawarkan ke aplikasi penampil; Android lebih lama ke folder
   Downloads khusus aplikasi dengan path ditampilkan di toast (tanpa
   AndroidX/FileProvider).
8. **Futuristic Space UI** — panel kaca (glass) bergradasi dengan
   border berlapis/glow, elevasi/bayangan, aksen gradasi merah,
   transisi animasi antar-bagian; Memory & Token tampil sebagai
   kartu melayang yang muncul (scale+fade) di atas Orbit dan ditutup
   lewat ketuk di luar/Back.
9. **Font/spasi** — skala tipe konsisten, letter-spacing pada judul,
   padding lega; hanya font sistem (`sans-serif-medium`/`-light`),
   tanpa unduhan font.

Planet tunggal, chip status, deteksi login, dan logika diagnostik
Memory/Token dari v2.1 dipertahankan.

**Token scoped tertanam.** Build Alpha menanam token scoped Alpha
(dibaca `build.sh` saat build dari `alpha-scoped-token.txt` yang
tidak ikut source/APK lain; varian lain menanam token kosong).
Siapa pun yang mengekstrak APK Alpha bisa mengambil token itu, jadi
token sengaja di-scope hanya ke data Alpha dan bisa dirotasi di
server; bila bocor, rotasi token di server lalu build ulang Alpha.
Jangan bagikan `alpha-scoped-token.txt`.

Catatan protokol: pesan Chat/DM dari APK memakai sender `Joe`, role
`Mastermind`, kind `chat`; quest memakai sender `Quest`, role
`Mastermind`, kind `brief` sesuai protokol Muse Galaxy.

## Alpha v3.1 (planet lebih shaded, menu Chat dihapus)

Alpha versionCode 5 / versionName 3.1 (`Alpha-v3.1.apk` + salinan
identik `Alpha.apk`), hasil tes Joe atas v3.0. **Hanya Alpha yang
dibangun ulang**; Beta/Teta/Kuanta/Penta tetap v2.1, Omega tetap
v2.2, dan server tidak disentuh. Package/label/ikon/keystore/token
scoped sama, izin dan packaging sama seperti v3.0.

1. **Menu Chat (ruang Muse Talk) dihapus dari Alpha** — kata Joe
   "apus aja menu ini, ini harusnya di omega nanti": ruang bersama
   nanti milik APK Omega sebagai pusat; APK agent cukup menu
   **Agent** untuk chat pribadi dengan agent-nya. Sidebar Alpha
   sekarang: **Orbit, Agent, Quest, Data Bank, Memory, Token**.
   Polling/composer/hapus-history ruang Muse Talk dicabut dari
   Alpha (endpoint server tidak berubah); lampiran media/dokumen
   tetap ada di thread Agent (unggah ke Data Bank lalu pesan
   `[[MG-FILE:…]]` sebagai DM).
2. **Planet Orbit lebih kece dan interaktif, lebih ada shade-nya**
   (tetap planet tunggal, tanpa planet mengelilingi, tanpa menu
   bawah, chip status tetap): cahaya direksional dengan terminator
   lembut (wrap diffuse), permukaan prosedural di shader (noise
   fbm mirip benua + detail halus, banding lintang tipis, kutub
   lebih terang), sisi malam gelap dengan glow merah tipis, pita
   hangat di terminator, rim atmosfer fresnel, highlight
   specular, rotasi permukaan pelan dengan kemiringan sumbu,
   denyut glow/skala saat planet disentuh/diketuk, arah cahaya
   bergeser mengikuti drag lalu kembali, halo bernapas, dan
   parallax medan bintang berlawanan arah drag. Ketuk planet tetap
   masuk panel muse.ai; drag inersia, pinch zoom, dan double-tap
   reset kamera dipertahankan.

## Alpha v3.2 (auto-sync Agent, anti kirim dobel, hapus history)

Alpha versionCode 6 / versionName 3.2 (`Alpha-v3.2.apk` + salinan
identik `Alpha.apk`), dari tes Joe: chat dua arah dengan Alpha di
menu Agent sudah jalan, tapi pesan masuk terasa harus menekan tombol
refresh, dan pesan yang sama terkirim 3x. **Hanya Alpha yang
dibangun ulang**; Beta/Teta/Kuanta/Penta tetap v2.1, Omega tetap
v2.2, server tidak disentuh. Package/label/ikon/keystore/token
scoped sama, izin dan packaging sama seperti v3.1.

Akar masalah v3.1: polling sebenarnya ada (7 detik), tetapi setiap
poll mengunduh ulang seluruh history (500 pesan terakhir) sehingga
lambat; permintaan fetch yang datang saat fetch lain masih berjalan
dibuang diam-diam (termasuk dari tombol refresh dan setelah kirim);
kembali ke foreground menunggu interval penuh tanpa fetch langsung;
dan tombol **Kirim tidak ikut dinonaktifkan** saat pengiriman
berlangsung (hanya kolom teksnya), jadi ketukan ulang mengirim teks
yang sama lagi.

1. **Pesan masuk otomatis, tanpa refresh.** Polling 2,5 detik
   selama panel Agent/Quest terbuka, inkremental memakai
   `GET /api/messages?since=<createdAt terakhir-1>` (payload kecil),
   digabung dan didedupe berdasarkan `id`. Bubble baru ditambahkan
   di bawah tanpa menggambar ulang yang lama; auto-scroll hanya
   bila Joe sedang di dekat bawah, kalau sedang membaca history di
   atas muncul pill **"↓ Pesan baru"**. Polling berhenti saat panel
   ditutup/app di background, dan langsung fetch saat panel dibuka
   atau app kembali ke foreground. Header menampilkan status
   **"● Tersinkron" / "◌ Menyinkronkan…" / "● Belum tersinkron"**;
   tombol ↻ tetap ada sebagai fallback manual (fetch penuh), tapi
   tidak pernah perlu ditekan.
2. **Anti kirim dobel.** Selama pengiriman pesan atau unggahan
   lampiran berlangsung, tombol Kirim (berubah "Mengirim…"),
   tombol lampiran, dan kolom teks dinonaktifkan dan ketukan ulang
   diabaikan; kolom dikosongkan setelah sukses, teks dipertahankan
   bila gagal. Pesan yang baru terkirim langsung ditampilkan dari
   respons server dan didedupe by id saat poll berikutnya datang,
   jadi tidak dobel.
3. **Hapus history chat Agent.** Tombol **"🗑 Hapus history"** di
   toolbar menu Agent, wajib dialog konfirmasi ("Hapus semua
   history chat dengan Alpha? Tindakan ini tidak bisa
   dibatalkan." + jumlah pesan). Hanya pesan berpenanda
   `[[MG-DM:alpha]]` yang dihapus, satu per satu lewat
   `DELETE /api/messages/<id>` (token scoped Alpha memang berhak;
   penghapusan massal `DELETE /api/messages` sengaja tidak dipakai,
   pesan room/quest/agent lain tidak disentuh). Progres
   "Menghapus history… (i/n)" dan hasil jujur (berhasil semua /
   gagal sebagian + fetch penuh untuk menampilkan keadaan server).
   Pesan terhapus ditandai tombstone lokal dan watermark `since`
   tidak dimundurkan, jadi polling otomatis tidak menghidupkannya
   kembali.

## Alpha v3.3 (avatar agent tampil + sinkron live)

Alpha versionCode 7 / versionName 3.3 (`Alpha-v3.3.apk` + salinan
identik `Alpha.apk`), permintaan Joe: avatar agent tampil di room
chat dan tersinkron secara live. **Hanya Alpha yang dibangun
ulang**; Beta/Teta/Kuanta/Penta tetap v2.1, Omega tetap v2.2,
server tidak disentuh. Package/label/ikon/keystore/token scoped
sama, izin dan packaging sama seperti v3.2.

1. **Sumber avatar = avatar akun Muse asli** dari sesi muse.ai
   yang sudah login di dalam WebView APK Alpha. DOM halaman dipindai
   dengan heuristik yang sama seperti pemindai avatar slot Muse
   Galaxy Windows (metadata kata kunci avatar/profile, bentuk
   persegi + membulat, posisi di chrome/sidebar, elemen interaktif;
   logo/banner/lampiran diberi penalti). Ekstraksi mengutamakan
   menggambar `<img>` yang sudah termuat ke canvas di konteks
   halaman; bila canvas ter-taint (CORS), URL gambarnya diunduh
   native dengan cookie WebView sendiri, jadi URL avatar yang butuh
   sesi tetap bisa diambil. Hanya gambar avatar yang dibaca.
2. **Tampil di room chat**: avatar bulat di header menu Agent di
   samping judul AGENT, avatar bulat kecil di samping bubble pesan
   Alpha (bubble Joe tidak berubah), plus avatar di header sidebar.
   Selama avatar belum terdeteksi (mis. belum login) tampil fallback
   huruf "A" merah.
3. **Sinkron live**: pemindaian ulang saat halaman muse.ai selesai
   dimuat, saat menu Agent dibuka, saat kembali dari panel obrolan
   muse.ai, saat app kembali ke foreground, dan tiap 30 detik
   selama app di foreground. Avatar terakhir di-cache di penyimpanan
   privat app (tampil instan saat app dibuka lagi); pemindaian yang
   menemukan URL sumber yang sama, atau unduhan dengan hash yang
   sama, tidak mengubah tampilan (tanpa flicker/unduh ulang). Bila
   avatar benar-benar berubah, header + bubble + sidebar diperbarui
   di tempat tanpa restart.

Catatan jujur: deteksi bergantung pada DOM muse.ai, jadi perlu tes
screenshot Joe di HP (ganti avatar akun → kembali dari panel
obrolan / buka menu Agent → avatar ikut berubah).

## Alpha v3.4 (kartu file dari agent + salin teks)

Alpha versionCode 8 / versionName 3.4 (`Alpha-v3.4.apk` + salinan
identik `Alpha.apk`). Latar: Alpha bilang lewat DM ia hanya bisa
mengirim teks, belum bisa melampirkan file (Joe minta brief dikirim
sebagai file `.md`). Padahal jalurnya sudah ada di server v2.5 —
agent mengunggah file ke Data Bank lalu mengirim DM berpenanda
`[[MG-FILE:<id>|<kategori>|<nama>]]` — jadi revisi ini membuat file
kiriman agent tampil kelas-satu di thread Agent. **Hanya Alpha yang
dibangun ulang**; Beta/Teta/Kuanta/Penta tetap v2.1, Omega tetap
v2.2, server tidak disentuh. Package/label/ikon/keystore/token
scoped sama, izin sama seperti v3.3.

1. **Kartu file di bubble**: setiap penanda `[[MG-FILE:...]]` —
   dari Alpha maupun dari Joe, boleh beberapa file dalam satu pesan
   — dirender sebagai kartu file di dalam bubble (caption tampil di
   atasnya, penanda mentah tidak pernah ditampilkan): ikon per tipe
   (📝 markdown, 📄 document, 🖼️ gambar, 🎬 video, 🎵 audio, 📕
   PDF, 🗜️ arsip), nama file, label kategori Document/Media, dan
   ukuran + pengirim yang diisi dari metadata Data Bank begitu
   termuat. Gambar ≤4 MB menampilkan thumbnail (diunduh sekali,
   diperkecil, di-cache) langsung di kartu.
2. **Pratinjau di dalam app**: file teks/markdown (`.md`, `.txt`,
   `.json`, `.csv`, kode, dll.) dibuka sebagai dialog teks yang bisa
   di-scroll dan diseleksi; gambar dibuka selebar dialog. Isi
   pratinjau di-cache per file, tombol Unduh tetap ada di dialog.
   Ketuk kartu = pratinjau untuk teks/gambar, unduh untuk sisanya;
   tombol 👁 Pratinjau dan ⬇ Unduh selalu eksplisit di kartu.
   Unduhan tetap tersimpan ke `Download/MuseGalaxyAlpha/` lalu
   ditawarkan ke aplikasi penampil. Baris Data Bank juga mendapat
   tombol pratinjau yang sama, dan daftar Data Bank memang sudah
   dimuat ulang tiap menu itu dibuka (file unggahan Alpha langsung
   muncul di sana).
3. **Error jujur**: file yang sudah dihapus/tidak ada di server
   (HTTP 404) menampilkan "File tidak ditemukan di server." di kartu
   dan toast, bukan gagal diam-diam.
4. **Tekan lama untuk menyalin**: long-press pada bubble pesan
   (Alpha maupun Joe, termasuk permukaan kartu file) menyalin isi
   bersih pesan ke clipboard — tanpa penanda `[[MG-DM:...]]` /
   `[[MG-FILE:...]]` dan tanpa header nama/tanggal; caption file
   ikut tersalin (pesan file-tanpa-caption menyalin nama file) —
   dengan haptic dan toast "Teks disalin". Ketuk biasa pada kartu
   file tetap pratinjau/unduh, tidak konflik.

Catatan jujur: belum ada tes di perangkat/emulator dari sisi build;
perlu tes Joe di HP (minta Alpha mengirim file `.md` lewat jalur
Data Bank + penanda, lalu ketuk kartunya untuk pratinjau, unduh,
dan tekan lama bubble untuk menyalin). Alpha tetap perlu diberi
spesifikasi Data Bank + penanda `[[MG-FILE:...]]` di sisinya agar
ia tahu cara mengirim file.

## Alpha v3.5 (Ruang Hampa tahap 1)

Ide Joe: planet di Orbit diklik → masuk **Ruang Hampa**, ruang angkasa
hampa tempat agent divisualisasikan hidup dari avatar foto profilnya,
dengan opsi berbicara atau memberi brief. Tahap 1 yang dibangun di
v3.5 adalah avatar 2D yang hidup (belum model 3D / lip-sync; itu
tahap 2/3: generate model 3D dari foto, lalu rigging + suara +
lip-sync).

- Ketuk planet Alpha di Orbit membuka Ruang Hampa (hint Orbit
  diperbarui); varian lain tidak berubah (ketuk planet = panel chat).
- Scene full-screen: gradien luar angkasa dalam, nebula merah Alpha +
  ungu/biru, starfield 3 lapis berparallax dan berkedip, debu
  melayang. Avatar Alpha hasil sinkron live (cache AvatarSync, fallback
  huruf "A" merah) tampil besar di tengah dengan mask lingkaran lembut,
  cincin glow berdenyut, dan bayangan di bawahnya.
- Animasi idle: melayang naik-turun, napas (skala), goyangan miring,
  dan ilusi kedip (squash singkat berkala). Sentuh avatar: lompatan
  senang + haptic + cincin ripple. Geser: lapisan bintang/nebula/debu
  bergerak parallax beda kecepatan dan avatar miring mengikuti arah
  geser, lalu kembali tenang saat dilepas.
- Nama "Alpha" + chip status login/durasi di bawah avatar. Opsi kaca
  ala Space UI: **💬 Berbicara** membuka thread DM Agent, **📋 Beri
  Brief** membuka panel Quest langsung ke dialog buat quest, **🌐
  Panel Muse (muse.ai)** membuka panel WebView (login/chat tetap
  terjangkau; menutupnya kembali ke Ruang Hampa). Tombol ‹ Orbit dan
  Back/gesture kembali ke Orbit; hamburger membuka sidebar yang sama
  (sidebar Alpha kini juga punya entri Ruang Hampa dan Panel Muse).
- Animasi dijeda saat Ruang Hampa tertutup/app di background, render
  GL planet juga dijeda di dalam Ruang Hampa. Tanpa permission baru,
  tanpa perubahan server. Alpha saja yang dibangun ulang; Beta, Teta,
  Kuanta, Penta, dan Omega tidak disentuh.

## Alpha v3.6 (perbaikan tumpang tindih Ruang Hampa)

Feedback Joe dari screenshot Ruang Hampa v3.5: "banyak teks yang
menimpa avatar sehingga mengganggu penglihatan" — tombol hamburger
Orbit menumpuk tombol ‹ Orbit, chip "● Sudah login" tampil di atas
lingkaran avatar, chip nama ("Cari") menimpa nama Alpha, dan chip
status/durasi Orbit menduplikasi chip status Ruang Hampa. Akar
masalahnya: overlay Orbit (judul, hint, hamburger, chip
status/nama/durasi) tidak pernah disembunyikan, dan elevation
chip/hamburger membuatnya tergambar di atas Ruang Hampa walau
urutan z-nya di bawah.

- `updateOrbitOverlayVisibility()` jadi satu-satunya penentu:
  overlay Orbit hanya tampil di tampilan planet Orbit polos, dan
  disembunyikan di Ruang Hampa, panel Agent/Quest/Data Bank, kartu
  melayang Memory/Token, sidebar terbuka, dan Panel Muse; kembali
  tampil saat balik ke Orbit. Semua transisi memanggilnya setelah
  flag state diperbarui.
- Elevation eksplisit sebagai pengaman kedua: Ruang Hampa di atas
  chip/hamburger Orbit, scrim sidebar/panel di atas Ruang Hampa,
  drawer sidebar dan kartu diagnostik tetap paling atas.
- Header Ruang Hampa bersih: satu tombol ‹ Orbit kiri, judul
  RUANG HAMPA tengah, satu hamburger kanan, target sentuh ≥48dp.
  Tidak ada teks/chip di atas lingkaran avatar; avatar sedikit
  lebih kecil/naik agar ada ruang napas ke header dan kolom
  nama → satu chip status → hint → tombol Berbicara/Beri
  Brief/Panel Muse di bawahnya.
- Label UI generik muse.ai ("Cari"/"Search"/dll) tidak lagi
  lolos sebagai nama akun di chip nama Orbit.
- Tanpa permission baru, tanpa perubahan server. Alpha saja yang
  dibangun ulang; Beta, Teta, Kuanta, Penta, dan Omega tidak
  disentuh.

## Alpha v3.7 (Ruang Hampa tahap 2 — model 3D Alpha manual)

Joe memilih model manual dibanding Tripo/Meshy agar modelnya
sepenuhnya miliknya (tanpa batas publik/komersial layanan generate).
Alpha kini tampil sebagai karakter 3D sungguhan di Ruang Hampa,
bukan lagi foto avatar 2D.

- Model prosedural dari primitif (body lathe berprofil halus,
  head/face ellipsoid, mata bola hitam, blush pink, mulut torus arc,
  lengan/kaki kapsul) dengan node bernama `body`, `head`, `face`,
  `eyeL`, `eyeR`, `blushL`, `blushR`, `mouth`, `armL`, `armR`,
  `legL`, `legR` — fondasi tahap 3 (rig/blendshape/TTS lip-sync).
  Generator: `model-alpha/generate_model.py` menghasilkan
  `model-alpha-3d.glb` (glTF binary valid, ±24 ribu segitiga) plus
  render preview dari geometri yang sama
  (`model-alpha-3d-preview.png`, `model-alpha-3d-views.png`) di
  folder files goal.
- Di app, `AlphaModel3D` menggambar primitif yang sama persis
  dengan renderer OpenGL ES 2.0 (lambert + specular + rim, glow dan
  bayangan lembut) di atas starfield/nebula Ruang Hampa yang tembus
  pandang di belakangnya. Layout bersih v3.6 dipertahankan: tidak
  ada teks di atas karakter, nama → satu chip status → hint →
  Berbicara/Beri Brief/Panel Muse tetap di bawah.
- Interaksi: geser memutar karakter (yaw/pitch dengan inersia,
  perlahan kembali menghadap depan), cubit zoom sedikit, sentuh =
  lompat senang + lambaian lengan kanan. Idle: melayang, bernapas,
  goyang, kepala miring pelan, kedip (skala mata), lengan berayun.
- Fallback: bila konteks GL/shader gagal, avatar 2D tahap 1 tetap
  tampil. Tanpa permission baru, tanpa perubahan server. Alpha saja
  yang dibangun ulang; Beta, Teta, Kuanta, Penta, dan Omega tidak
  disentuh.
- Belum ada lip-sync/suara (tahap 3); modelnya stylized prosedural,
  bukan bulu plush fotorealistik.

## Alpha v3.8 (framing kamera Ruang Hampa)

Screenshot Joe di v3.7: "alphanya terlalu maju bro, tolong mundurin.
jadi ga keliatan semua badannya" — karakter memenuhi layar, lengan
terpotong tepi, kaki tertutup tombol, teks nama/status menimpa
badan, dan disc glow merah raksasa seperti planet di belakangnya.
Penyebabnya: FOV vertikal 38° di layar portrait memberi rentang
horizontal sempit, jadi lebar model (1,61 termasuk lengan) setara
±115% lebar layar.

- `RuangHampaView.onLayout` kini mengirim batas area bebas nyata
  (di bawah header, di atas kolom nama/status/tombol) ke
  `AlphaModel3D.setFraming`; renderer memasang seluruh model
  (1,61 × 1,94) di area itu: maks 72% lebar layar (margin 14% per
  sisi) dan 94% tinggi area bebas, terpusat di area tersebut.
  Di ponsel 9:19.5 skala dasar ±0,63× ukuran v3.7 — kepala ±20%,
  kaki ±60% tinggi layar, kolom nama mulai ±70%, jadi badan utuh
  terlihat dan tidak ada teks menimpa karakter. Posisi vertikal
  mengikuti layout, bukan fraksi tetap, jadi aman di layar tinggi
  maupun pendek.
- Disc glow merah dikecilkan jadi halo lembut di belakang karakter
  (radius mengikuti skala, alpha 0,16 → 0,08); bayangan kini tepat
  di bawah kaki. Starfield/nebula tetap.
- Cubit zoom diperlebar mengelilingi default baru (0,75–1,65×,
  tetap melunak kembali ke tampilan badan utuh). Geser putar,
  sentuh lompat + lambaian, idle/kedip tidak berubah.
- Tanpa permission baru, tanpa perubahan server. Alpha saja yang
  dibangun ulang; Beta, Teta, Kuanta, Penta, dan Omega tidak
  disentuh.

## Alpha v3.9 (toggle 3D / Avatar Live di Ruang Hampa)

Joe bertanya: kalau avatar Alpha diganti, apakah Ruang Hampa ikut
berubah? Avatar 2D sinkron live, tapi model 3D manual bentuknya
tetap. Solusinya toggle mode (disetujui Joe):

- Pill segmented kaca di bawah header Ruang Hampa: **🧊 3D** |
  **✨ Avatar Live**, tidak menimpa karakter (area bebas framing
  mulai di bawah pill). Pilihan tersimpan di SharedPreferences,
  default 3D.
- Mode 3D persis v3.8: badan utuh, geser memutar, cubit zoom,
  sentuh lompat + lambaian.
- Mode Avatar Live: avatar profil terbaru dari AvatarSync tampil
  hidup (mask lingkaran lembut + halo, melayang/bernapas/goyang/
  kedip-squash, sentuh lompat + ripple, geser parallax/lean)
  terpasang di area bebas yang sama. Resync dipicu saat masuk
  Ruang Hampa dan saat beralih ke Live; bila gambar profil berubah
  saat mode Live tampil, crossfade ke gambar baru. Fallback huruf
  bila belum ada avatar tersinkron.
- Transisi antar-mode crossfade; hint berubah per mode; surface GL
  di-pause + disembunyikan di mode Live (hemat baterai), resume di
  mode 3D. Bila GL gagal, mode Live dipaksa dan segmen 3D nonaktif.
- Tanpa permission baru, tanpa perubahan server. Alpha saja yang
  dibangun ulang; Beta, Teta, Kuanta, Penta, dan Omega tidak
  disentuh.

## Alpha v4.0 (model 3D dibangun ulang mengikuti avatar live baru)

Joe mengganti avatar Alpha (terlihat di screenshot mode Avatar Live
2026-12-15) dan meminta: "build 3dnya persis dengan avatar live
alpha saat ini". Karakter barunya: gadis chibi berambut panjang
lurus silver-putih belah tengah membingkai wajah dan jatuh di
belakang bahu sampai pinggul, kulit pucat, alis abu tebal, mata
gelap, atasan hitam tanpa lengan kerah tinggi dengan stud logam,
celana pendek hitam, sarung tangan hitam, paha terbuka, boots
hitam setinggi paha dengan sepatu.

- Model prosedural baru `model-alpha/generate_model_v2.py`
  menghasilkan `model-alpha-3d-v2.glb` (glTF binary valid, 29 node
  bernama: `hairBack`, `hairLockL/R`, `head`, `hairCap`, `eyeL/R`,
  `browL/R`, `torso`, `collar`, `armL/R`, `gloveL/R`, `shorts`,
  `legL/R`, `bootL/R`, dll — fondasi tahap 3) plus render preview
  dari geometri yang sama (`model-alpha-3d-v2-preview.png`,
  `model-alpha-3d-v2-views.png`) di folder files goal. Crop
  referensi dari screenshot Joe disimpan sebagai
  `avatar-alpha-live-sumber-3d.png`. Model plush lama
  (`model-alpha-3d.glb`) tetap apa adanya di Data Bank.
- Di app, `AlphaModel3D` menggambar primitif yang sama persis;
  framing area bebas v3.8 dipertahankan untuk model yang lebih
  tinggi/ramping (0,92 × 2,78): badan utuh kepala sampai boots,
  tidak ada teks menimpa. Rambut panjang berayun mengikuti idle,
  sentuh = lompat + lambaian lengan/sarung tangan kanan, geser
  memutar, cubit zoom, kedip tetap. Toggle 3D / Avatar Live v3.9
  tidak berubah.
- Batasan jujur: stylized prosedural yang mengikuti rambut,
  pakaian, dan warna avatar — bukan render anime fotorealistik
  identik. Tanpa permission baru, tanpa perubahan server. Alpha
  saja yang dibangun ulang; Beta, Teta, Kuanta, Penta, dan Omega
  tidak disentuh.

## Alpha v4.1 (model 3D diperhalus, lebih mirip avatar live)

Joe meminta model v4.0 "diperhalus dan lebih dimiripkan lagi dengan
avatarnya mulai dari postur dan struktur tubuhnya" — v4.0 terlalu
chibi (kepala besar bulat, badan/kaki pendek gemuk, kunci rambut
seperti tabung, alis/stud terlalu menonjol, shading berfaset).

- Generator baru `model-alpha/generate_model_v3.py` menghasilkan
  `model-alpha-3d-v3.glb` (31 node bernama, ~90 ribu segitiga)
  plus `model-alpha-3d-v3-preview.png`,
  `model-alpha-3d-v3-compare.png` (referensi kiri vs model kanan,
  tinggi karakter sama; diiterasi beberapa kali memeriksa landmark
  siluet), dan `model-alpha-3d-v3-views.png`. Proporsi terukur dari
  crop referensi: ±5,3 kepala, kepala kecil oval berdagu meruncing,
  bahu sempit, pinggang terdefinisi, pinggul sedikit lebih lebar,
  kaki panjang ramping (pinggul-ke-kaki ±separuh tinggi), lengan
  tipis rapat ke badan, rambut belah tengah berupa lembaran datar
  dengan garis helai, outfit hitam pas badan dengan stud kecil,
  boots setinggi paha yang ramping. Segmentasi dinaikkan dan
  normal halus di semua permukaan — tidak ada faset low-poly.
  Model v1/v2 tetap disimpan.
- Di app, `AlphaModel3D` mencerminkan parameter yang sama (helper
  loft/tube/kepala/cap rambut baru); framing area bebas disesuaikan
  untuk model lebih tinggi/ramping (0,80 × 3,27). Geser memutar,
  cubit zoom, sentuh = lompat + lambaian, idle/kedip/ayunan rambut,
  dan toggle 3D / Avatar Live tidak berubah.
- Batasan jujur: tetap stylized prosedural — siluet, postur, rambut,
  dan outfit kini jauh lebih dekat ke avatar, tetapi wajah/detail
  render anime aslinya (gradasi kulit/rambut, lipatan kain) belum
  identik. Tanpa permission baru, tanpa perubahan server. Alpha
  saja yang dibangun ulang; Beta, Teta, Kuanta, Penta, dan Omega
  tidak disentuh.

## Alpha v4.2 (opsi 3D dihapus, Ruang Hampa Avatar Live full-body)

Joe mengganti avatar Alpha menjadi ilustrasi full-body tinggi
(rambut putih panjang mengalir, outfit hitam, latar putih, karakter
mengisi frame kepala sampai kaki) lalu meminta: "hilangkan saja
opsi 3D dan sesuaikan ulang avatar ini secara live". Konteksnya:
generate Tripo gratis berhasil tetapi export GLB terkunci paket
berbayar dan kemiripan wajahnya sedang-rendah; Meshy gratis hanya
mengunduh model tanpa tekstur.

- Toggle 3D / Avatar Live dan pemakaian `AlphaModel3D` di Ruang
  Hampa dihapus; ruang selalu membuka Avatar Live, preferensi mode
  lama dibersihkan. Model manual v1/v2/v3 tetap di Data Bank.
- Avatar live tidak lagi di-crop lingkaran: ditampilkan utuh
  kepala sampai kaki (fit tinggi area bebas, tengah), latar
  nyaris-putih dihilangkan saat runtime dengan flood fill dari
  tepi (hanya piksel nyaris-putih terhubung ke border, jadi
  highlight rambut putih di dalam siluet selamat) plus feather
  1px. Bila penghapusan latar terlihat tidak aman (border bukan
  nyaris-putih, atau yang terhapus hampir tidak ada/semuanya),
  fallback kartu rounded-rect. Glow lembut + bayangan di kaki,
  napas/goyang halus (tanpa squash-kedip di badan utuh), geser =
  parallax/lean, sinkron ulang saat masuk + tiap 30 detik,
  crossfade saat avatar berubah.
- `AvatarSync` kini menjaga aspek penuh sampai 1024px: avatar
  tinggi (aspek >= 0,32) diterima scanner, URL gambar asli
  didahulukan daripada crop canvas, dan cache crop persegi lama
  direset sekali agar gambar asli terambil ulang.
- Alpha bersuara di Ruang Hampa (permintaan Joe): disentuh ->
  gelembung dialog kaca berisi kalimat risih gaya dingin A2
  (12 kalimat, 3 tingkat eskalasi untuk sentuhan beruntun,
  karakter menghindar + bergetar kesal, tampil ~2,5 detik);
  idle 10 detik -> gelembung menawarkan bantuan (10 kalimat,
  tampil ~4 detik, berulang kalimat lain tiap ~18 detik selama
  idle; interaksi apa pun mereset timer, dialog sentuh prioritas).
- Batasan jujur: kualitas tepi cutout rambut putih perlu dicek
  dari screenshot HP Joe; gambar di app berasal dari sinkronisasi
  live profil Alpha (preview mock memakai file yang Joe kirim).
  Tanpa permission baru, tanpa perubahan server. Alpha saja yang
  dibangun ulang; Beta, Teta, Kuanta, Penta, Omega tidak disentuh.

## Alpha v5.2 — avatar auto-sync + fix avatar lama (plush)

Screenshot Joe (2026-12-16 00:35 WIB, login baru): Ruang Hampa
menampilkan avatar plush krem LAMA secara raksasa dan pecah
("ini kok avanya ga sinkron"), lalu Joe: "bikin jadi auto
sinkron dong". Penyebab: scanner menerima kandidat pertama yang
bisa di-decode dari confidence apa pun — avatar bulat kecil yang
berulang di samping pesan riwayat chat lama skornya mirip avatar
header, selector kontainer riwayat tidak cocok dengan DOM
muse.ai, tidak ada resolusi natural minimum (thumbnail
tersimpan lalu di-upscale selebar layar), dan short-circuit URL
mempertahankannya. Perbaikan:

- **Tier identitas**: avatar header di samping nama Alpha >
  kartu avatar eksplisit di luar riwayat > kartu eksplisit di
  dalam riwayat (mungkin avatar SEBELUMNYA) > lainnya; seri
  dipecahkan ke resolusi natural lebih besar lalu urutan DOM
  lebih baru.
- **Hard-reject** gambar di kontainer pesan/riwayat dan URL yang
  berulang >=3x di halaman (avatar pesan berulang; avatar
  identitas saat ini tidak), kecuali ada kata kunci avatar
  eksplisit. Proteksi ikon dokumen v4.5 tetap.
- **Hanya kandidat high-confidence** (header/kartu eksplisit
  non-riwayat) yang boleh mengganti fallback A2/cache;
  resolusi natural minimum 160x160 (srcset terbesar/URL asli
  diutamakan). Cache epoch 5: cache lama tidak dipercaya sekali
  saat upgrade (dihapus, fallback A2 langsung tampil).
- **Ruang Hampa** membatasi tampilan avatar resolusi rendah
  maks ~2,2x piksel natural, di tengah, dengan smoothing —
  tidak pernah di-upscale selebar layar.
- **Auto-sync tanpa langkah manual**: WebView tersembunyi yang
  berbagi cookie sesi login memuat beranda muse.ai di latar
  (tidak ada yang diklik; WebView terlihat tidak pernah
  dinavigasi) saat app dibuka, kembali ke foreground, deteksi
  login, masuk Ruang Hampa/Agent, kembali dari Panel Muse, dan
  cek berkala saat foreground (scan halaman terlihat 15 dtk
  sebelum tersinkron/30 dtk sesudahnya; cek tersembunyi
  dibatasi 60 dtk sebelum tersinkron/5 menit sesudahnya).
  Perubahan URL/hash mengganti Ruang Hampa/header/bubble/
  sidebar secara live dengan crossfade dan menghapus petunjuk
  "belum tersinkron".
- Tes: `tests/avatar-scanner-test.js` (fixture plush riwayat +
  header A2 + ikon MD + kandidat resolusi rendah) dan
  `tests/avatar-content-test.py`. Tanpa permission baru, tanpa
  perubahan server. Alpha saja; Beta, Teta, Kuanta, Penta,
  Omega tidak disentuh.

## Alpha v5.1 — icon launcher avatar A2

Joe (2026-12-15): "terakhir bro, buat icon appnya dengan avatar
alpha saat ini". Icon spark merah Alpha diganti potret
kepala/badan atas avatar A2-nya saat ini (file kiriman Joe di
`icon-src/alpha-avatar.webp`, latar putih di-key-out) di atas
latar ruang gelap dengan glow/cincin merah Alpha + aksen spark
putih kecil, supaya serasi di samping icon spark hitam Omega di
home screen. `gen_alpha_icon.py` menghasilkan adaptive icon
(background/foreground, muka di dalam safe zone), mipmap legacy
semua densitas, dan round icon; manifest memakai
`android:roundIcon`. Varian lain tetap spark berwarna
(`gen_icons.py` kini juga menghasilkan round/adaptive setara
agar roundIcon bersama ter-resolve; APK mereka yang sudah
terkirim tidak dibangun ulang). Preview mock:
`icon-alpha-avatar-preview.png`. Tanpa perubahan perilaku
v5.0, tanpa permission baru, tanpa perubahan server. Alpha
saja; Beta, Teta, Kuanta, Penta, Omega tidak disentuh.

## Alpha v5.0 — revisi final sebelum launching

Revisi terakhir Joe sebelum launching (2026-12-15): rapikan
penempatan tulisan/tombol + font lebih eye-catching, pembacaan
token otomatis, dialog Ruang Hampa jangan menimpa muka, dan
tombol "Baca ulang" Token yang tidak berfungsi.

- **Tipografi & layout**: popup Memory/Token dibangun ulang
  sebagai kartu statistik — eyebrow caps berjarak, judul besar,
  garis aksen merah agent, nilai hero besar (RAM terpakai % /
  sisa batas mingguan %), baris label-kiri/nilai-kanan dengan
  hairline, progress bar aksen. Semua tombol panel/pill
  single-line sehingga label tidak pernah wrap/terpotong. Aksi
  baris Data Bank diberi bobot (Unduh/buka terlebar, Pratinjau,
  Hapus ringkas; ikon+teks sebaris, tinggi seragam 48dp).
  Tombol utama Token "Baca ulang" full-width, "Buka Penggunaan"
  + "Tutup" di baris bawahnya.
- **Token otomatis**: WebView kedua tersembunyi yang berbagi
  cookie sesi login muse.ai membuka muse.ai lalu berjalan ke
  Settings/Pengaturan > Penggunaan di latar (diadaptasi dari
  Muse Galaxy Windows `windows/main.js`; tidak pernah mengklik
  upgrade/manage/purchase/log-out, WebView yang terlihat tidak
  pernah dinavigasi), dan hanya blok Penggunaan yang di-parse
  (paket, % terpakai, reset mingguan, token tambahan). Pemicu:
  deteksi login, membuka panel Token saat data basi (>2 menit),
  tiap 15 menit saat app di foreground, dan "Baca ulang" manual
  (dipaksa, ada indikator "Membaca token…" + toast hasil —
  sebelumnya tombol itu hanya memindai halaman yang terlihat
  sehingga terasa mati). Kegagalan mempertahankan data terakhir
  yang bagus + catatan error; angka token tetap berlabel
  perkiraan dari kuota mingguan. Batasan jujur: bila tampilan
  muse.ai berubah dan blok Penggunaan tidak ditemukan dalam
  ~40 detik, pembacaan gagal dengan pesan jelas, bukan angka
  karangan.
- **Dialog Ruang Hampa**: karakter bergeser halus ke kiri
  selama dialog tampil; gelembung berada sepenuhnya di kanan
  daerah muka (tengah ±20% lebar karakter, maks 62% lebar
  layar), ekor mengarah ke sisi kepala, mengikuti parallax/
  dodge. Preview mock: `ruang-hampa-dialog-preview.png`.
- Tanpa permission baru, tanpa perubahan server. Alpha saja;
  Beta, Teta, Kuanta, Penta, Omega tidak disentuh.

## Alpha v4.5 — ikon file "MD" jadi avatar (fix false-positive)

Screenshot Joe (2026-12-15 08:38 WIB): Ruang Hampa menampilkan
ikon dokumen putih raksasa berlabel "MD" sebagai Alpha. Scanner
v4.4 yang diperluas menangkap ikon lampiran file .md dari halaman
chat muse.ai dan menyimpannya sebagai avatar live, menimpa
fallback tertanam.

Perbaikan berlapis:

- Scanner menolak keras kandidat file/dokumen/lampiran/ikon
  (src/alt/aria/class/teks dekat mengandung file, document,
  attachment, lampiran, berkas, download, unduh, .md/.pdf/.doc/
  .txt, icon, emoji, logo, sprite) dan img di dalam kontainer
  pesan/lampiran/kartu file, kecuali ada kata kunci avatar
  eksplisit di dekatnya ("tampilan baru", "bagikan avatar",
  "avatar"). Gambar tinggi non-header wajib punya kata kunci itu.
  Kandidat membawa tingkat kepercayaan: "high" = kartu avatar
  eksplisit atau lingkaran header di dekat nama agent.
- Validasi isi gambar native sebelum caching: ikon dokumen
  nyaris monokrom ditolak selalu (abu-putih >92%, berwarna <2%,
  gelap <1% dari sampel piksel opak; ikon MD terukur
  93–95%/0%/0%, avatar asli A2/chibi/plush 33–73%/17–56%/
  14–19%). Kandidat kepercayaan rendah juga wajib berwarna
  (berwarna ≥3%); avatar grayscale hanya diterima dari konteks
  kepercayaan tinggi.
- Epoch cache 4: saat upgrade, avatar cache divalidasi ulang
  sekali dengan aturan baru; cache yang gagal (ikon MD) dihapus,
  fallback tertanam tampil, resync dipaksa.
- Tes: `tests/avatar-scanner-test.js` (decoy ikon MD + foto chat
  tinggi ditolak, header + kartu avatar tetap tertangkap,
  keduanya high-confidence) dan `tests/avatar-content-test.py`
  (statistik + ambang pada gambar asli dan fixture sintetis).

## Alpha v4.4 — avatar hilang di Ruang Hampa (fix)

Joe's screenshot (2026-12-15 03:13 WIB): avatar A2 terlihat di Panel
Muse, tetapi Ruang Hampa hanya menampilkan fallback huruf "A".
Penyebab: reset cache sekali jalan di v4.2 menghapus avatar
terakhir yang bagus sebelum penggantinya terverifikasi, lalu
scanner tidak pernah menangkap gambar tinggi yang baru (img header
lingkaran polos ditolak gerbang "ok" lama, kartu avatar melebihi
batas 420px, PNG canvas melebihi batas data-URL).

Perbaikan berlapis: scanner menerima img lingkaran di dekat nama
agent + kartu avatar tinggi (aspek 0.25–2.5, srcset terbesar);
ekstraksi canvas ukuran natural (PNG, JPEG bila terlalu besar),
fetch dalam halaman untuk gambar tainted/blob (diambil native per
potongan), unduhan native dengan cookie WebView + UA + referer +
redirect manual; cache terakhir tidak pernah dihapus sebelum ada
pengganti tervalidasi (dimensi + varians non-blank); fallback
tertanam `assets/avatar_fallback.jpg` (gambar A2 kiriman Joe)
tampil selama belum ada avatar live, lalu live mengambil alih dan
persisten; resync 15 detik sampai live, lalu 30 detik; petunjuk
kecil "avatar belum tersinkron — buka Panel Muse sekali" selama
fallback tertanam yang tampil. Tes fixture scanner:
`tests/avatar-scanner-test.js` (node, DOM palsu meniru screenshot).

## Alpha v4.3 (suara A2 di Ruang Hampa)

Joe mengirim sendiri file suara A2 Inggris
(`A2_English_V2.0-3534-2-0-1592426699_1_vmp5.rar`): isinya satu
bank suara Wwise `nativePC/sound/wwise/Windows/pl_act_vo_f_07_m.nbnk`
dengan 91 klip WEM tertanam. Klip didekode (vgmstream) dan
ditranskrip lokal (faster-whisper) untuk dipetakan maknanya;
19 klip yang cocok dipilih, di-trim heningnya, dinormalisasi,
dan disimpan sebagai `assets/voice/*.ogg` (mono 44,1kHz) yang
hanya ikut di build Alpha.

- Disentuh: klip risih sesuai tingkat eskalasi (mis. "Who are
  you?", "What a waste of time.", "You don't know when to quit.",
  "Better shut off your pain circuits."), bergiliran tanpa
  mengulang berurutan. Gelembung menampilkan kalimat Inggrisnya
  dengan terjemahan Indonesia kecil di bawahnya; klip dengusan
  (huh/ugh) mempertahankan kalimat risih Indonesia.
- Idle 10 detik: klip tenang ("Thanks for the assist.",
  "Mm-hmm.", "Hmmm…") bercampur kalimat penawaran bantuan teks
  v4.2 dalam satu pool.
- Masuk Ruang Hampa: sapaan "Here we go." Tombol Berbicara /
  Beri Brief / Panel Muse: klip pengakuan singkat ("Let's go.",
  "I'm on my way!", "Yeah!") sebelum berpindah.
- Pemutaran via SoundPool; gelembung tampil selama durasi klip
  + 0,5 detik (min. 2,5 detik sentuh / 4 detik idle); interaksi
  baru menyela klip sebelumnya; suara berhenti saat keluar Ruang
  Hampa/background; toggle 🔊/🔇 di header Ruang Hampa
  (tersimpan). Tanpa permission baru, tanpa perubahan server.
  Alpha saja yang dibangun ulang; Beta, Teta, Kuanta, Penta, dan
  Omega tidak disentuh.

## Prototipe native Omega v2

Omega versionCode 4 / versionName 2.2 adalah prototipe shell native
(v2.0/code 2 adalah build pertamanya; v2.1/code 3 adalah rebuild dengan
packaging yang diperkeras untuk kompatibilitas installer: signing
v1+v2+v3 sekaligus dan `classes.dex` disimpan tanpa kompresi
(ZIP_STORED) lalu di-zipalign; v2.2 membuat orb-orb kecil berwarna bisa
diketuk untuk membuka APK agent masing-masing — Alpha merah, Beta biru,
Teta hijau, Kuanta ungu, Penta oranye — lewat
`getLaunchIntentForPackage`, dengan elemen `<queries>` di manifest untuk
visibilitas paket Android 11+ dan toast "APK <nama> belum terinstall"
bila APK tujuannya belum terpasang. Posisi orb diproyeksikan ke layar
tiap frame untuk hit-testing, orb yang tertutup planet tengah tidak bisa
diketuk, dan tap memakai `onSingleTapConfirmed` agar double-tap tetap
mereset kamera):
layar utama galaxy 3D interaktif yang dirender native dengan OpenGL ES 2.0
(`GalaxyView.java` — planet Omega gelap dengan rim terang dan aksen spark,
cincin orbit, lima orb kecil berwarna Alpha/Beta/Teta/Kuanta/Penta, medan
bintang; drag memutar dengan inersia, pinch zoom, rotasi idle pelan, ketuk
planet untuk masuk obrolan, haptic pada sentuhan), menu bawah native
(Obrolan / Galaxy / Menu), panel menu native (Muse Talk / Quest / Token /
Pengaturan masih placeholder jujur "belum terhubung di prototipe ini",
tanpa data palsu dan tanpa token server), serta layar obrolan dengan top
bar native (kembali ke galaxy, judul, muat ulang) dan indikator progres.
Render GL dijeda saat obrolan terbuka.

Batasan jujur: panel obrolannya sendiri tetap sesi WebView muse.ai,
karena tidak ada API/SDK publik ke agent, memori, dan tools akun Muse.
Aplikasi ini tidak men-scrape/menginjeksi muse.ai, tidak memakai API
privat, dan tidak menanam token apa pun. Package dan keystore sama dengan
v1, jadi v2 terpasang sebagai upgrade dan data login tetap terjaga.
Backup v1 ada di `backups/Omega-v1.apk`.

**PENTING — nama file pengiriman harus unik/berversi.** Di HP Joe,
unduhan duplikat mendapat sufiks setelah ekstensi (mis. `Omega.apk (1)`),
sehingga Android tidak lagi mengenali tipe filenya dan menolak membuka
("tidak ada aplikasi yang dapat membuka jenis file ini"). Karena itu
APK yang dikirim ke Joe harus memakai nama file unik, mis.
`Omega-v2.1.apk` (juga disediakan sebagai `Omega-v2.1.zip` berisi file
bernama sama) atau `Omega-v2.2.apk`, bukan nama yang sudah ada di folder
Download-nya.

## Build

Tanpa Gradle: pipeline manual `javac` → `d8` → `aapt2` → `zipalign` →
`apksigner`, satu source Java framework-only (tanpa AndroidX).

Toolchain yang dipakai (terpasang lokal, bukan sistem):

- Temurin JDK 17 di `~/workspace/tools/jdk17`
- Android build-tools 34.0.0 + platform android-34 di
  `~/workspace/tools/android-sdk`

Jalankan:

```sh
./build.sh          # semua varian
./build.sh alpha    # satu varian saja (alpha/beta/gamma/teta/kuanta/penta/omega)
```

Hasil APK ditulis ke `~/workspace/goals/pengembangan-muse-galaxy/files/`
(override dengan env `OUT_DIR`), masing-masing sebagai `<Label>.apk`
plus salinan identik bernama unik `<Label>-v<versionName>.apk` untuk
pengiriman ke Joe.

Kompilasi dilakukan per varian karena `ServerConfig.java` digenerate
saat build: build Alpha/Beta/Gamma membaca token scoped dari
`<suffix>-scoped-token.txt` (tidak pernah dicetak ke log) dan
menanamnya hanya di APK agent itu; varian lain menanam token kosong.

## Beta v5.2 (2026-12-16)

Joe: "samain patchnya dengan alpha". Beta naik dari v2.1 ke patch
level Alpha v5.2 (versionCode 22): panel online Agent DM
`[[MG-DM:beta]]` (auto-sync 2,5 dtk, hapus history thread Beta,
file card/preview/download ke `Download/MuseGalaxyBeta`), Quest,
Data Bank Document/Media agent Beta, Ruang Hampa avatar live +
auto-sync latar belakang (dialog teks generik, tanpa voice A2 dan
tanpa fallback avatar Alpha; fallback huruf B biru sampai
tersinkron), kartu statistik Memory/Token + baca token otomatis.
Identitas biru, ikon spark biru (ikon avatar nanti setelah avatar
Beta jadi). Kode Alpha-only digeneralisasi per-agent lewat
`AgentConfig.hasOnlinePanels()/hasVoice()/accentColor()`.
Server v2.6 (`~/workspace/projects/muse-galaxy-server/server.py`)
menambah token scoped Beta (hanya hash SHA-256 di source; messages
+ Data Bank Beta saja, 403 accounts/katalog) — perlu di-deploy ke
PythonAnywhere `satankun` (`/home/satankun/muse-akun-sync/`,
pertahankan `data.json`/`token.txt`, lalu reload web app) agar
panel online Beta berfungsi; terverifikasi lokal, live masih v2.5
saat build ini dibuat. Source hasil
generate dihapus segera setelah dexing agar token tidak tertinggal
di folder build.

## Beta v5.3 (2026-12-16)

Beta terhubung dan avatarnya (2B, NieR: Automata) live; Joe:
"tinggal ubah ikon appnya saja". Ikon launcher Beta diganti potret
avatar 2B (kepala/badan atas, blindfold terbaca di ukuran kecil)
dari screenshot Ruang Hampa Joe
(`icon-src/beta-avatar-screenshot.jpg`; bubble dialog dihapus,
latar biru gelap di-keying border-connected sehingga gaun hitam dan
rambut perak utuh) di atas latar nebula biru gelap dengan ring biru
+ aksen spark, pola sama seperti ikon A2 Alpha
(`gen_beta_icon.py`: adaptive + legacy + round, wajah di safe
zone). versionCode 23; perilaku v5.2 tidak berubah; Beta saja yang
dibangun ulang, server tidak disentuh.

## Gamma v5.3 (2026-12-16)

Joe: "buatkan versi gamma". Agent baru Gamma langsung di patch
level Beta v5.3/Alpha v5.2 (versionCode 23, package baru
`com.musegalaxy.gamma`): panel online Agent DM `[[MG-DM:gamma]]`
(auto-sync 2,5 dtk, hapus history thread Gamma, file
card/preview/download ke `Download/MuseGalaxyGamma`), Quest slot
`gamma`, Data Bank Document/Media agent Gamma, Ruang Hampa avatar
live + auto-sync latar belakang (dialog teks generik, tanpa voice
dan tanpa fallback avatar agent lain; fallback huruf G hijau
sampai tersinkron), kartu statistik Memory/Token + baca token
otomatis. Identitas hijau zamrud, ikon spark hijau (ikon avatar
nanti setelah avatar Gamma jadi, pola sama seperti Beta). Server
v2.7 (`~/workspace/projects/muse-galaxy-server/server.py`)
menambah token scoped Gamma (hanya hash SHA-256 di source;
messages + Data Bank Gamma saja, 403 accounts/katalog/agent lain)
— siap di-deploy ke PythonAnywhere `satankun`
(`/home/satankun/muse-akun-sync/`, pertahankan
`data.json`/`token.txt`, lalu reload web app); belum di-deploy
saat build ini dibuat, terverifikasi lokal (role
gamma/alpha/beta/master/bad). APK lain tidak dibangun ulang.

## Gamma v5.4 (2026-12-17)

Ikon launcher dari avatar Gamma saat ini, 9S (Joe sudah login dan
avatar tersinkron, screenshot Ruang Hampa 2026-12-17). Potret
kepala/badan atas dari screenshot Joe
(`icon-src/gamma-avatar-screenshot.jpg`; latar starfield
hijau-navy gelap di-keying border-connected sehingga seragam
hitam, trim putih, dan rambut perak utuh) di atas latar nebula
zamrud gelap dengan ring zamrud + aksen spark, pola sama seperti
ikon A2 Alpha / 2B Beta (`gen_gamma_icon.py`: adaptive + legacy +
round, wajah di safe zone). versionCode 24; perilaku v5.3 tidak
berubah; Gamma saja yang dibangun ulang, server tidak disentuh.

## Omega v3.0 (2026-12-17) — Pusat Orbit

Joe: "kita siapkan aplikasi omega dulu". Update pusat Omega
(versionCode 5, `Omega-v3.0.apk`, identitas hitam + ikon spark
hitam tetap, upgrade di atas v2.2 mempertahankan login akun
utama). Orbit: planet Omega gelap di tengah, HANYA orb Alpha
merah/Beta biru/Gamma zamrud yang mengorbit CEPAT (~6-8
detik/putaran, kecepatan bervariasi; waktu orbit melambat saat
jari menyentuh layar supaya ketuk/tahan tetap akurat, radius
sentuh besar), titik hijau bila APK agent terinstall, ketuk orb
membuka APK agent itu (toast bila belum terinstall, `<queries>`
hanya tiga paket itu), tahan orb = kartu status (nama,
terinstall?, terakhir dibuka dari Omega, tersimpan lokal), ketuk
planet = Ruang Hampa Omega (avatar live auto-sync aturan v5.2,
dialog sentuh/idle generik, Berbicara = Panel Muse, Beri Brief =
Quest, tanpa voice). Dock bawah Obrolan/Orbit/Pusat; panel Pusat
Kendali + sidebar Orbit/Ruang Hampa/Muse Talk/Agent/Quest/Data
Bank/Panel Muse/Memory/Token. Muse Talk native (pesan room
non-DM non-brief, kirim sebagai Joe/Mastermind `[SAYA]`,
auto-sync 2,5 dtk, dedupe, kunci kirim, file card/lampiran via
Data Bank agent Omega, hapus history room saja dengan
konfirmasi, epoch `[[MG-BERSIH]]` dihormati). Menu Agent = kartu
Alpha/Beta/Gamma (warna, status install, aktivitas DM terakhir
dari server; ketuk membuka APK-nya). Quest bisa
lihat/buat/edit/hapus dengan slot pilihan Omega/Alpha/Beta/Gamma
saja. Data Bank agent Omega Document/Media. Memory/Token kartu
statistik + baca token otomatis + Baca ulang. Server v2.8
menambah token scoped Omega (hanya hash SHA-256 di source;
messages + Data Bank Omega saja, 403 accounts/katalog/agent
lain) — siap di-deploy ke PythonAnywhere, belum di-deploy saat
build ini dibuat; terverifikasi lokal (role
omega/alpha/beta/gamma/master/bad). APK lain tidak dibangun
ulang (hash terverifikasi tidak berubah).

## Gamma v5.5 + Omega v3.1 (2026-12-17) — perbaikan baca token

Screenshot Joe: panel Token Gamma macet di "Membaca token…"
tanpa nilai. Penyebab: WebView tersembunyi berstatus INVISIBLE
(innerText kosong, klik SPA mati), selektor era desktop, dan
batas 40 detik. Perbaikan: WebView dirender alpha 0,01 di
belakang semua tampilan, koleksi struktural blok Penggunaan +
nilai progressbar/meter dari Muse Galaxy Windows,
`TokenTextParser` ID/EN (unit test JVM
`tests/TokenTextParserTest.java`, 18/18), navigasi menu mobile
lebih luas (item Pengaturan persis di mana pun, tombol
avatar/profil/menu, dispatch pointer event, cadangan halaman
`/subscriptions`), baris status menampilkan tahap, watchdog
keras 25 detik lalu pesan gagal yang jelas (data terakhir tetap
ditampilkan, Baca ulang mencoba lagi). Tidak pernah mengklik
upgrade/manage/purchase/subscribe/log-out. Gamma versionCode 25
(ikon 9S tetap) + Omega versionCode 6 (fitur pusat utuh);
Alpha/Beta/Teta/Kuanta/Penta dan server tidak disentuh.

## Omega v3.2 (2026-12-17 malam) — sistem matahari + Buka App Muse

Batch revisi Joe. Orbit home jadi sistem matahari: matahari
bercahaya (sphere emissive + halo hangat) di tengah, planet Omega
mengelilinginya (~18 detik/putaran, jalur orbit terlihat, spin
permukaan lebih cepat, cahaya kunci dari arah matahari) sambil
Alpha merah/Beta biru/Gamma emerald tetap mengelilingi Omega yang
bergerak dengan kecepatan cepat yang sama (melambat saat jari
menyentuh, titik hijau terinstall, ketuk orb membuka APK agent,
tahan orb kartu status). Ketuk planet Omega (hit-test mengikuti
posisi planet yang bergerak) masuk Ruang Hampa; drag/pinch/
double-tap reset tetap jalan, kamera pusat sedikit lebih jauh
agar matahari + Omega + orb muat di layar. Tombol "Panel Muse"
(Ruang Hampa, sidebar, panel Pusat) diganti nama "Buka App Muse"
dan membuka app resmi Muse Android (`com.facebook.aura`, masuk
`<queries>`); kalau app resmi tidak ada/gagal dibuka, jatuh ke
panel muse.ai internal dengan toast penjelasan. Berbicara di
Ruang Hampa Omega juga membuka app resmi. Dock "Obrolan" tetap
membuka panel muse.ai internal untuk login sekali agar sinkron
avatar/token tetap jalan; hint Ruang Hampa saat belum tersinkron
menyebut login lewat Obrolan. Room Muse Talk tidak berubah.
Omega versionCode 7; APK lain dan server tidak disentuh (hash
terverifikasi tidak berubah).

## Omega v3.3 (2026-12-17 malam) — avatar tim di Muse Talk

Joe: "avatar ga sinkron, ganti avatar room muse talk menjadi
avatar tim". Potret Alpha A2 / Beta 2B / Gamma 9S dibundel di
APK Omega saja (`assets-team/team/*.jpg`, crop kepala/badan atas
256px dari master ikon yang sama dengan preview ikon; build.sh
`-A assets-team` khusus omega) dan tampil sebagai badge lingkaran
ber-ring merah/biru/emerald di samping bubble Muse Talk sesuai
pengirim. Pengirim Omega tetap memakai avatar live tersinkron
dari akun utama, bubble Joe dapat badge huruf "J" emas, pengirim
tak dikenal tetap fallback huruf. Header Muse Talk menampilkan
stack avatar tim bertumpuk (Omega/Alpha/Beta/Gamma) menggantikan
avatar tunggal; kartu menu Agent menampilkan potret tiap agent;
panel Pusat Kendali menampilkan stack tim di bawah judul. Ring
`AvatarBadge` sekarang memakai warna aksen badge. Tidak ada
perubahan perilaku lain (sistem matahari + Buka App Muse utuh).
Omega versionCode 8; APK lain dan server tidak disentuh (hash
terverifikasi tidak berubah).

## Omega v3.4 (2026-12-18 malam) — avatar boss NieR, tanpa dock, tipografi Muse Talk

Tiga revisi Joe dari screenshot. 1) Avatar Omega tidak sinkron
(scanner menyimpan makhluk krem berbulu, bukan boss NieR:
Automata pilihan Joe) — sekarang avatar Omega **dipin** ke
potret boss yang dibundel di APK Omega saja
(`assets-team/team/omega-full.png` full-body transparan untuk
Ruang Hampa, `omega.jpg` potret kepala/badan atas untuk badge
bubble, stack header Muse Talk, sidebar, dan Pusat Kendali,
ring silver-gold). Untuk varian center cache scanner dihapus/
diabaikan saat upgrade, scan dan auto-sync WebView tersembunyi
jadi no-op, jadi tidak ada gambar live yang bisa menimpanya.
Sinkron live Alpha/Beta/Gamma, login, dan token tidak berubah.
2) Tiga menu bawah (Obrolan/Orbit/Pusat) dihapus total dari
Orbit home; hint duduk bersih di bawah. Sidebar Omega menambah
"Panel Internal" (panel muse.ai internal untuk login sinkron
sekali, beda dari "Buka App Muse" yang membuka app resmi) dan
"Pusat Kendali"; panel Pusat juga mencantumkan Panel Internal.
3) Font/paragraf room Muse Talk dirapikan eye-catching: nama
pengirim bold berwarna per agent (Alpha merah, Beta biru, Gamma
emerald, Omega silver-gold, Joe emas), timestamp kecil muted,
body 15sp line spacing 1.35, jeda paragraf dipertahankan,
bubble gradien gelap bertinta warna pengirim dengan bar aksen
dan sudut asimetris, lebar maksimum ~82% layar, chip pemisah
tanggal (Hari ini/Kemarin/tanggal), id/URL panjang wrap bersih,
file card tetap jalan. Kode bubble yang sama dipakai DM Agent.
Omega versionCode 9; APK lain dan server tidak disentuh (hash
terverifikasi tidak berubah).

## Omega v3.5 (2026-12-18 malam) — sidebar tanpa Panel Internal & Pusat Kendali

Joe dari screenshot sidebar: "menu panel internal sama pusat
kendali gausah ada". Entri sidebar "Panel Internal" dan "Pusat
Kendali" dihapus, UI panel Pusat beserta semua titik masuknya
dihapus total. Sidebar Omega final: Orbit, Ruang Hampa, Muse
Talk, Agent, Quest, Data Bank, Buka App Muse, Memory, Token
(baris sidebar kembali lebih lega 48dp). Kode panel muse.ai
internal tetap ada hanya sebagai fallback "Buka App Muse" bila
app resmi tidak ditemukan; mesin login/token/sinkron avatar
tidak berubah. Sisanya v3.4 utuh (avatar boss NieR terpin,
tanpa dock, tipografi Muse Talk, sistem matahari). Omega
versionCode 10; APK lain dan server tidak disentuh (hash
terverifikasi tidak berubah).

## Omega v3.6 (2026-12-18 malam) — panel menu sidebar eye-catching

Joe: "panel menunya dibikin lebih eyecatching dong". Sidebar
Omega didesain ulang (sidebar APK agent tidak berubah):
backdrop deep-space nebula (gradien violet ke biru gelap,
blob glow, bintang kecil, sudut kanan membulat, garis aksen
tipis di tepi), header potret boss NieR terpin lebih besar
dengan ring glow silver-gold + "Omega" bold + subjudul
"Agent utama • Muse Galaxy", pill status login (titik hijau
+ durasi, warna mengikuti status), stack mini avatar tim
(Omega/Alpha/Beta/Gamma) di bawah header, baris menu
berkelompok ORBIT (Orbit/Ruang Hampa) / TIM (Muse Talk/
Agent/Quest/Data Bank) / SISTEM (Buka App Muse/Memory/
Token) dengan chip ikon membulat berwarna per menu, label
semibold, chevron, baris translusen, baris terpilih gradien
silver-blue terang dengan teks gelap + border glow, feedback
tekan mengecil, area baris bisa di-scroll agar tidak terpotong
di layar pendek, footer hint + label "Omega v3.6". Sembilan
entri dan navigasi sama persis v3.5. Omega versionCode 11;
APK lain dan server tidak disentuh (hash terverifikasi tidak
berubah).

## Omega v3.7 (2026-12-18 malam) — Ruang Hampa kantor 3D free camera

Joe (screenshot Ruang Hampa): para agent bekerja memakai komputer
di meja masing-masing, Omega punya meja sendiri di belakang para
agent untuk mengawasi, konsep 3D free camera yang bisa digeser dan
di-zoom sebebas mungkin. Ruang Hampa Omega sekarang kantor 3D
(`OfficeSceneView`, OpenGL ES 2.0, geometri low-poly prosedural):
Alpha/Beta/Gamma versi chibi (A2 rambut putih panjang, 2B bob
silver + blindfold, 9S rambut silver acak + blindfold) duduk di
meja baris depan mengetik di monitor menyala dengan code bar
berjalan, mug/lampu/lampu keyboard warna aksen, nameplate +
titik status hijau, sesekali stretching; Omega (rambut putih
panjang, mata merah, pola tribal) di meja eksekutif lebih besar
bertrim emas di platform terangkat di belakang mereka dengan tiga
monitor, menoleh kiri-kanan mengawasi. Ruangan cozy gelap:
jendela starfield + bulan/planet, sign MUSE GALAXY menyala, rak
buku, tanaman, lampu lantai + lampu gantung, karpet, jam dinding,
whiteboard chart, debu melayang. Kamera bebas: geser satu jari
orbit yaw/pitch, cubit zoom 2,0–26 (close-up sampai seluruh
ruangan), geser dua jari pan, ketuk dua kali reset, ada inersia.
Header/tombol sama, hint diperbarui, nama lebih ringkas. Ruang
Hampa APK agent tidak berubah. Omega versionCode 12; APK lain dan
server tidak disentuh (hash terverifikasi tidak berubah).

## Signing

APK ditandatangani dengan keystore rilis yang dibuat sekali di
`musegalaxy-release.keystore` (password di `signing.properties`, chmod
600). **Jangan ikutkan kedua file ini ke zip/paket untuk dibagikan.**
Keystore yang sama harus dipakai untuk update berikutnya agar Android
menerimanya sebagai update aplikasi yang sama.

---

## Snapshot source code (2026-12-18)

Repo privat ini berisi source code saja, di-push oleh Omega atas permintaan Joe. Token, keystore, database, `node_modules`/`.venv`, hasil render, dan media besar sengaja tidak disertakan. File biner kecil disimpan sebagai `.b64` (base64) karena konektor GitHub hanya menerima teks; decode dengan `base64 -d file.b64 > file`.

