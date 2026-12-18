#!/usr/bin/env bash
# Build 7 separate agent APKs (Omega, Alpha, Beta, Gamma, Teta, Kuanta, Penta),
# each with a native 3D galaxy shell centered on its own planet and the
# muse.ai session as the chat panel, with a distinct applicationId so
# Android keeps separate storage/cookies/login per APK. Same icon design
# for all; only the icon/planet color differs. Per-variant shell config
# lives in src/com/musegalaxy/wrapper/AgentConfig.java.
#
# Toolchain (no Gradle): JDK 17 + Android build-tools 34 (aapt2, d8,
# zipalign, apksigner) + platform android-34, expected under
# ~/workspace/tools/ (override with JAVA_HOME / ANDROID_HOME).
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk17}"
ANDROID_HOME="${ANDROID_HOME:-$HOME/workspace/tools/android-sdk}"
BUILD_TOOLS="$ANDROID_HOME/build-tools/34.0.0"
ANDROID_JAR="$ANDROID_HOME/platforms/android-34/android.jar"
OUT_DIR="${OUT_DIR:-$HOME/workspace/goals/pengembangan-muse-galaxy/files}"
WORK="$PROJECT_DIR/build"
KEYSTORE="$PROJECT_DIR/musegalaxy-release.keystore"
SIGNING_PROPS="$PROJECT_DIR/signing.properties"

export PATH="$JAVA_HOME/bin:$PATH"

# Label : package suffix : icon background color : versionCode : versionName
# All six share the native-shell 3D galaxy (same package + keystore per
# agent, so each installs as an upgrade over its v1 and preserves login
# data). Omega: v2.1 (code 3) was a compatibility-hardened rebuild
# (v1+v2+v3 signing, stored dex); v2.2 (code 4) made the small colored
# galaxy orbs tappable to launch each agent's own APK. Alpha/Beta/Teta/
# Kuanta/Penta got the same shell in their v2.0 (code 2), each centered
# on its own colored planet, plus Joe's vertical sidebar menu (Orbit
# with auto-read login status/name/login duration around the planet,
# Memory device diagnostics, Token account diagnostics). Their v2.1
# (code 3) applies Joe's design rule: Omega is the center of the
# galaxy, so ONLY the Omega APK has orbiting planets/orbit lines, a
# bottom menu bar, and multi-session UI. Alpha-Penta are single-agent,
# single-session APKs: lone planet, no orbiting orbs or orbit lines,
# no bottom bar, no session-count chip (navigation = planet tap +
# hamburger sidebar). The shared source gates all of that on
# AgentConfig.isCenter().
# Omega was NOT rebuilt for the menu/v2.1 updates (Joe: "omeganya
# tidak usah") and stays v2.2 as delivered; build the five variants
# individually (./build.sh alpha etc.) so Omega.apk is not touched.
# Alpha v3.0 (code 4) adds Joe's 9-point revision: hamburger hidden
# while the sidebar is open, no "Tutup menu" button (tap-outside/
# Back), sidebar Orbit/Chat/Agent/Quest/Data Bank/Memory/Token with
# native online panels against the Muse Galaxy sync server
# (satankun.pythonanywhere.com, server v2.5 contract), attachment
# upload/download via Data Bank, Futuristic Space glass UI with
# floating Memory/Token cards. Alpha ONLY was rebuilt for v3.0;
# Beta/Teta/Kuanta/Penta stay v2.1 and Omega v2.2 as delivered.
# Alpha v3.1 (code 5): Joe removed the Chat (Muse Talk room) menu
# from Alpha ("apus aja menu ini, ini harusnya di omega nanti") —
# the room belongs in the Omega center APK later; agent APKs keep
# only the private Agent chat (attachments stay in the Agent
# thread). Sidebar is now Orbit/Agent/Quest/Data Bank/Memory/Token.
# The lone Orbit planet also got much richer shading/interactivity
# (soft terminator, procedural surface, atmosphere rim, specular,
# touch pulse, drag-following light, star parallax). Alpha ONLY;
# server untouched.
# Alpha v3.2 (code 6): Agent thread auto-syncs without manual
# refresh (2.5s incremental ?since= polling, dedupe by id,
# append-only bubbles, "Pesan baru" pill when scrolled up, sync
# status in header, instant fetch on open/foreground), duplicate
# sends guarded (Kirim disabled + repeat taps ignored while a send
# or attachment upload is in flight), and a confirmed "Hapus
# history" action deletes only the [[MG-DM:alpha]] thread messages
# one by one via DELETE /api/messages/<id> (never the mass delete;
# tombstones + watermark stop auto-sync resurrecting them).
# Alpha ONLY; server untouched.
# Alpha v3.3 (code 7): Alpha's real muse.ai account avatar shows
# in the Agent chat (header + beside Alpha's bubbles + sidebar
# header) and syncs live: DOM scan of the logged-in WebView session
# (Galaxy Windows scanner heuristics; canvas extraction, else URL
# download with WebView cookies), rescanned on page finish, Agent
# open, return from chat panel, and every 30s foreground; cached
# app-private, hash/URL short-circuit avoids flicker/re-download,
# red letter-"A" fallback until detected. Alpha ONLY; server
# untouched.
# Alpha v3.4 (code 8): agent-sent files are first-class in the
# Agent DM thread. Every [[MG-FILE:id|kategori|nama]] marker (sent
# by Alpha or Joe; several per message allowed) renders as a file
# card (type icon, filename, kategori/size/sender from Data Bank
# metadata, cached image thumbnail for images <=4MB) instead of a
# plain chip; text/markdown and images preview in-app (scrollable
# selectable dialog / full-width image, content cached per file),
# download still saves to Download/MuseGalaxyAlpha, and a file
# missing on the server (HTTP 404) says "File tidak ditemukan di
# server" on the card. Data Bank rows gain the same preview.
# Long-pressing a bubble copies its clean text (no markers/header)
# to the clipboard with haptic + "Teks disalin" toast; tap on a
# file card still previews/downloads. Alpha ONLY; server untouched
# (Alpha still needs the Data Bank + marker spec on her side).
# Alpha v3.5 (code 9): Ruang Hampa stage 1 (Joe's idea). Tapping
# the Orbit planet now enters a deep-space void where Alpha lives
# as an animated 2D avatar from the live-synced profile photo
# (float/breathe/sway/blink-squash, glow pulse, tap bounce +
# ripples, drag parallax starfield/nebula/dust), with Berbicara
# (Agent DM), Beri Brief (Quest create dialog), and Panel Muse
# (muse.ai, returns to Ruang Hampa on close) options; sidebar
# gains Ruang Hampa + Panel Muse entries, Back returns to Orbit.
# Stage 2/3 later: generated 3D model + rigging/lip-sync. Alpha
# ONLY; server untouched.
# Alpha v3.6 (code 10): Ruang Hampa overlap fix (Joe's screenshot:
# "banyak teks yang menimpa avatar"). Orbit overlay (title, hint,
# hamburger, status/name/duration chips) stayed visible over the
# void because chip/hamburger elevation draws above later siblings
# regardless of z-order. updateOrbitOverlayVisibility() is now the
# single source of truth: overlay shows only on the plain Orbit
# view, hidden in Ruang Hampa, Agent/Quest/Data Bank panels,
# floating Memory/Token cards, sidebar, and Panel Muse; scrims and
# the void also get explicit elevations. Void header/avatar get
# breathing room; generic muse.ai labels ("Cari") no longer pass
# as the account name. Alpha ONLY; server untouched.
# Alpha v3.7 (code 11): Ruang Hampa stage 2 — Alpha as a real 3D
# character. Joe chose a MANUAL procedural model over Tripo/Meshy
# (fully his, no public/commercial limits): named parts
# body/head/face/eyeL/eyeR/blushL/blushR/mouth/armL/armR/legL/legR
# generated to model-alpha-3d.glb by model-alpha/generate_model.py
# (preview renders from the same geometry), mirrored in-app by
# AlphaModel3D (OpenGL ES, lambert+specular+rim over the void
# starfield; drag rotates with inertia + ease-back, pinch zoom,
# tap bounce + arm wave, idle float/breathe/blink/head tilt;
# 2D avatar fallback if GL fails). Stage 3 next: rig/blendshapes
# + TTS lip-sync. Alpha ONLY; server untouched.
# Alpha v3.9 (code 13): Ruang Hampa mode toggle (Joe approved).
# Segmented glass pill below the header: "3D" (manual model, fixed
# shape) | "Avatar Live" (living 2D avatar from AvatarSync, so
# changing Alpha's muse.ai profile avatar updates the void).
# Choice persists in SharedPreferences (default 3D); resync on
# entering the void and on switching to Live, crossfade when the
# synced image changes, GL surface paused/hidden in Live mode,
# hint text per mode, free-area framing shared by both modes.
# Alpha ONLY; server untouched.
# Alpha v3.8 (code 12): Ruang Hampa camera framing fix (Joe's
# screenshot: "alphanya terlalu maju bro, tolong mundurin. jadi ga
# keliatan semua badannya"). The 38-degree vertical FOV made the
# model 115% of screen width in portrait. RuangHampaView layout now
# feeds the real free area (below header, above name/status/buttons)
# to AlphaModel3D, which fits the whole 1.61x1.94 model inside it
# (max 72% screen width, ~0.63x v3.7 size on 9:19.5, head ~20% /
# feet ~60% of screen height); red glow disc shrunk to a soft halo
# (alpha 0.08), shadow under the feet, pinch zoom 0.75-1.65x around
# the new full-body default. Alpha ONLY; server untouched.
# Alpha v4.0 (code 14): 3D model rebuilt to match Alpha's NEW
# muse.ai avatar (Joe changed it 2026-12-15 and screenshot-tested
# Avatar Live: silver-haired chibi girl, black high-collar sleeveless
# top with metal studs, shorts, gloves, bare thighs, thigh-high
# boots). New procedural model model-alpha/generate_model_v2.py ->
# model-alpha-3d-v2.glb (29 named parts, ~58k tris, preview renders;
# reference crop avatar-alpha-live-sumber-3d.png), mirrored in
# AlphaModel3D with hair sway + glove wave; framing fits the taller
# 0.92x2.78 model in the free area. Plush model v1 kept in Data
# Bank. Avatar Live toggle unchanged. Alpha ONLY; server untouched.
# Alpha v4.1 (code 15): 3D model refined for closer likeness to
# Alpha's live avatar (Joe: "diperhalus dan lebih dimiripkan lagi
# ... mulai dari postur dan struktur tubuhnya"). v4.0 was too chibi
# (big round head, short stocky body/legs, tube hair locks, thick
# brows/studs, faceted shading). New generator
# model-alpha/generate_model_v3.py -> model-alpha-3d-v3.glb
# (31 named parts, ~90k tris): ~5.3 heads tall, small oval head with
# tapered chin, narrow shoulders, defined waist, long slim legs,
# thin arms close to the body, flat center-part hair sheets with
# strand grooves, fitted outfit, slim boots, high-segment smooth
# surfaces; side-by-side compare render iterated vs the reference
# crop. AlphaModel3D mirrors it (loft/tube/head/hair-cap helpers),
# framing fits the taller/slimmer 0.80x3.27 model; drag/pinch/tap
# wave/idle/blink/hair sway and the Avatar Live toggle unchanged.
# v1/v2 models kept. Alpha ONLY; server untouched.
# Alpha v4.2 (code 16): 3D option REMOVED (Joe, 2026-12-15:
# "hilangkan saja opsi 3D"). Joe changed Alpha's avatar to a tall
# full-body illustration (long white hair, black outfit, white
# background); Tripo free export was paywalled and its face
# likeness was medium-low, so Ruang Hampa is Avatar Live only,
# re-fitted full-body: no toggle pill, no AlphaModel3D usage (the
# manual models stay in the Data Bank), saved mode preference
# cleared. The synced avatar is contained head-to-feet in the
# free area with the near-white background keyed out at runtime
# (border-connected flood fill + 1px feather, so white hair
# highlights survive; rounded-rect card fallback when removal
# looks unsafe), soft glow/shadow, subtle breathe/sway (no
# squash-blink). AvatarSync now keeps full aspect up to 1024px
# (tall avatars allowed, original URL preferred over the canvas
# crop, one-time cache reset). Alpha talks in the void: poking
# her shows an annoyed cold-A2 speech bubble (12 lines, 3
# escalation levels on rapid pokes, dodge + angry shake, ~2.5s),
# and 10s idle triggers a help-offer bubble (10 lines, ~4s,
# repeats every ~18s while idle; any interaction resets).
# Alpha ONLY; server untouched.
# Alpha v4.3 (code 17): A2 English voice in Ruang Hampa from clips
# Joe supplied himself (A2_English_V2.0 RAR -> Wwise .nbnk bank,
# 91 embedded WEM clips decoded/transcribed; 19 fitting clips
# trimmed/normalized to assets/voice/*.ogg, Alpha build only via
# aapt2 -A). Annoyed clips per poke escalation level, calm clips
# in the idle pool, greeting on entering, short acknowledgements
# on Berbicara/Beri Brief/Panel Muse; bubble shows the English
# line + small Indonesian translation (grunts keep an Indonesian
# annoyed line), stays clip duration + 0.5s (min 2.5s touch /
# 4s idle). SoundPool, new interaction interrupts, stop on
# leaving/background, persisted mute toggle in the void header.
# Alpha ONLY; server untouched.
# Alpha v4.4 (code 18): avatar-missing fix. Joe's screenshot showed
# the A2 avatar in Panel Muse but only the letter fallback in
# Ruang Hampa: v4.2's one-time cache reset deleted the last-good
# avatar and the scanner never recaptured the tall image (plain
# circular header img rejected by the old ok-gate, avatar card
# over the 420px cap, canvas PNG over the data-URL cap). Scanner
# now accepts circular imgs near the agent name + tall avatar
# cards (aspect 0.25-2.5), canvas PNG/JPEG at natural size,
# in-page fetch extraction for tainted/blob images, native
# download with cookies+UA+referer+redirects; last-good cache is
# never cleared before a validated replacement; bundled fallback
# assets/avatar_fallback.jpg (Joe's A2 picture) shows until live
# capture succeeds; 15s resync until live, then 30s; tiny
# "avatar belum tersinkron" hint while bundled. Fixture test:
# tests/avatar-scanner-test.js. Alpha ONLY; server untouched.
# Alpha v4.5 (code 19): avatar false-positive fix. Joe's
# screenshot (2026-12-15 08:38 WIB) showed a giant white "MD"
# document-file icon as Alpha in Ruang Hampa: the v4.4 scanner
# captured a .md attachment icon from the chat page and cached
# it over the bundled fallback. Scanner now hard-rejects
# file/document/attachment/icon candidates and imgs inside
# message/attachment containers unless explicit avatar keywords
# ("tampilan baru"/"bagikan avatar"/"avatar") are nearby, and
# tall non-header images need those keywords; candidates carry
# a confidence (high = explicit avatar card / header circle
# near the name). Native content validation rejects
# near-monochrome document icons (gray-white >92%, colored
# <2%, dark <1%; MD icon measured 93-95%/0%/0% vs real
# A2/chibi/plush avatars 33-73%/17-56%/14-19%) and requires
# colorfulness (colored >=3%) from low-confidence candidates,
# so grayscale avatars only pass from high-confidence context.
# Cache epoch 4 revalidates the cached avatar once on upgrade:
# a failing cache (the MD icon) is deleted, bundled fallback
# shows, resync forced. Tests: tests/avatar-scanner-test.js
# (MD decoys) + tests/avatar-content-test.py (thresholds).
# Alpha ONLY; server untouched.
# Alpha v5.0 (code 20): Joe's final pre-launch revision
# (2026-12-15, "semoga jadi revisi final kita ya sebelum
# launching"). (1) Typography/layout tidy: Memory/Token popups
# rebuilt as stat cards (spaced-caps eyebrow, big title, accent
# rule, hero value, label-left/value-right rows, accent progress
# bar); all panel/pill buttons single-line so labels never wrap
# or clip; Data Bank row actions weighted (Unduh/buka widest,
# Pratinjau, Hapus compact, icon+text one line); Token primary
# "Baca ulang" full-width with Buka Penggunaan/Tutup below.
# (2) Automatic token reading: hidden second WebView sharing the
# logged-in muse.ai cookies walks Settings/Pengaturan >
# Penggunaan in the background (adapted from Muse Galaxy
# Windows windows/main.js; never clicks upgrade/manage/purchase/
# log-out, visible WebView never navigated), parses only the
# usage block; triggers on login detection, Token panel open
# when stale, every 15 min foreground, and Baca ulang (forced,
# with progress + toast feedback — previously it only scanned
# the visible page and appeared dead). Last-good values stay on
# failure with an error note; estimates labelled as before.
# (3) Ruang Hampa speech bubble no longer covers Alpha's face:
# character eases left while a dialog shows, bubble sits right
# of the face region (center +-20% char width, <=62% screen),
# tail to the side of her head; preview mock
# ruang-hampa-dialog-preview.png. Alpha ONLY; server untouched.
# Alpha v5.1 (code 21): launcher icon from Alpha's current A2
# avatar (Joe: "terakhir bro, buat icon appnya dengan avatar
# alpha saat ini"). gen_alpha_icon.py cuts the head/upper-body
# portrait out of icon-src/alpha-avatar.webp (Joe-supplied) onto
# a dark space background with Alpha-red glow/ring + small white
# spark accent; adaptive icon (background/foreground, face in
# the safe zone) + legacy mipmaps + round icon, Alpha only.
# Other variants keep the colored spark (gen_icons.py now also
# emits round/adaptive equivalents so the shared manifest's
# roundIcon resolves; their delivered APKs are not rebuilt).
# Alpha ONLY; server untouched.
# Alpha v5.2 (code 22): avatar sync fix + auto-sync. Joe's
# screenshot (2026-12-16 00:35 WIB, fresh login) showed the OLD
# beige plush avatar huge/pixelated in Ruang Hampa ("ini kok
# avanya ga sinkron"), then "bikin jadi auto sinkron dong".
# Root cause: scanner accepted the first decodable candidate of
# any confidence — small round avatars repeated beside old
# chat-history messages score like a header avatar, history
# selectors missed muse.ai's DOM, no minimum natural
# resolution (thumbnail cached + upscaled full-width), and the
# source-URL short-circuit kept it. Now: identity tiers (header
# avatar beside name > explicit non-history card > explicit
# history card > other), hard-reject history-container imgs and
# URLs repeating >=3x (message avatars) unless explicit avatar
# keywords, ONLY high-confidence candidates may replace the
# bundled A2 fallback/cache, minimum natural 160x160, cache
# epoch 5 distrusts the old cache once (bundled fallback shows
# immediately), Ruang Hampa caps low-res display at ~2.2x
# natural pixels centered with smoothing. Auto-sync: hidden
# WebView sharing the logged-in cookies loads muse.ai home in
# the background (nothing clicked, visible WebView never
# navigated) on app start, foreground, login detection,
# entering Ruang Hampa/Agent, returning from Panel Muse, and
# periodic foreground recheck (visible scan 15s unsynced/30s
# synced; hidden recheck throttled 60s unsynced/5min synced);
# URL/hash change swaps Ruang Hampa/header/bubbles/sidebar
# live with crossfade and clears the "belum tersinkron" hint.
# Tests: tests/avatar-scanner-test.js (plush-history fixture)
# + tests/avatar-content-test.py. Alpha ONLY; server untouched.
# The scoped Alpha token is read at build time from
# alpha-scoped-token.txt and generated into the Alpha build's
# ServerConfig.java ONLY (never printed/logged; other variants get an
# empty token). It is extractable from the APK, so it is scoped to
# Alpha's data and rotatable server-side.
# Beta v5.2 (code 22): Joe asked to bring Beta to Alpha's patch
# level ("samain patchnya dengan alpha"). Same online panels
# (Agent DM [[MG-DM:beta]]/Quest/Data Bank agent Beta), Ruang
# Hampa live avatar + auto-sync, Memory/Token stat cards + auto
# token reading, blue identity + blue spark icon (avatar icon
# later, once Beta's avatar exists). NO A2 voice clips and no
# bundled avatar fallback in Beta (generic text dialog, letter-B
# fallback until synced). Server v2.6 adds a scoped Beta token
# (beta-scoped-token.txt -> Beta build only; hash in server.py;
# messages + Data Bank Beta only, 403 accounts/katalog).
# Gamma v5.3 (code 23): Joe asked for a new Gamma agent ("buatkan
# versi gamma") at Beta v5.3/Alpha v5.2 patch level. New package
# com.musegalaxy.gamma, emerald-green identity + green spark icon
# (avatar icon later, once Gamma's avatar exists — same pattern as
# Beta). Full online panels (Agent DM [[MG-DM:gamma]]/Quest slot
# gamma/Data Bank agent Gamma), Ruang Hampa live avatar auto-sync
# (letter-G green fallback, generic text dialog, no voice, no other
# agent's avatar/token/assets), Memory/Token stat cards + auto
# token reading. Server v2.7 adds a scoped Gamma token
# (gamma-scoped-token.txt -> Gamma build only; hash in server.py;
# messages + Data Bank Gamma only, 403 accounts/katalog/cross-agent)
# — ready to deploy, NOT deployed by this build. Other APKs are
# not rebuilt.
# Beta v5.3 (code 23): launcher icon from Beta's current 2B avatar
# (Joe screenshot-tested Beta connected + avatar live 2026-12-16;
# "tinggal ubah ikon appnya saja"). gen_beta_icon.py crops the
# head/upper-body portrait from Joe's Ruang Hampa screenshot
# (icon-src/beta-avatar-screenshot.jpg, dialog bubble painted out,
# dark-blue background keyed away) onto a dark blue-nebula
# background with blue ring + spark accent; adaptive + legacy +
# round, Beta only. Server untouched.
# Gamma v5.4 (code 24): launcher icon from Gamma's current 9S
# avatar (Joe screenshot-tested Gamma logged in + avatar synced
# 2026-12-17). gen_gamma_icon.py crops the head/upper-body portrait
# from Joe's Ruang Hampa screenshot
# (icon-src/gamma-avatar-screenshot.jpg, dark green-navy starfield
# keyed away border-connected so the black uniform/white trim and
# silver hair survive) onto a dark emerald-nebula background with
# emerald ring + spark accent; adaptive + legacy + round, Gamma
# only. Server untouched.
# Omega v3.0 (code 5): Pusat Orbit center update (Joe: "kita
# siapkan aplikasi omega dulu"). Black identity + black spark icon
# kept. Orbit home: dark Omega planet, ONLY Alpha/Beta/Gamma orbs
# orbiting FAST (~6-8s/rev, orbit time crawls while finger down so
# taps land), green installed dot, tap orb launches that APK,
# long-press status card (installed + last opened from Omega),
# planet tap = Ruang Hampa Omega (live avatar auto-sync, generic
# touch/idle dialog, Berbicara=Panel Muse, Beri Brief=Quest).
# Bottom dock Obrolan/Orbit/Pusat; Pusat Kendali panel + sidebar
# Orbit/Ruang Hampa/Muse Talk/Agent/Quest/Data Bank/Panel Muse/
# Memory/Token. Muse Talk native room (non-DM non-brief, sender
# Joe/Mastermind "[SAYA]", 2.5s auto-sync, file cards via Data
# Bank Omega, delete room history only). Agent menu = Alpha/Beta/
# Gamma cards (installed + last DM activity, tap opens APK).
# Quest slot selectable Omega/Alpha/Beta/Gamma only. Data Bank
# agent Omega. Memory/Token stat cards + auto token reading.
# Server v2.8 adds scoped Omega token (omega-scoped-token.txt ->
# Omega build only; hash in server.py; messages + Data Bank Omega
# only, 403 accounts/katalog/cross-agent) — ready to deploy, NOT
# deployed by this build. Other APKs are not rebuilt.
# Gamma v5.5 (code 25) + Omega v3.1 (code 6): token auto-read fix.
# Joe screenshot 2026-12-17: Gamma Token panel stuck "Membaca
# token..." with no values (reader never confirmed on phone). The
# hidden WebView was INVISIBLE (empty innerText/dead SPA clicks)
# with desktop-era selectors and a 40s deadline. Now: rendered
# alpha-0.01 WebView behind everything, structural Penggunaan
# collect + meter values ported from Muse Galaxy Windows,
# TokenTextParser (ID/EN, JVM unit tests), broader mobile menu
# navigation (exact Pengaturan item, avatar/profile/menu buttons,
# pointer dispatch, /subscriptions fallback), stage status line,
# hard 25s watchdog with plain failure reason, last-good kept.
# Never clicks upgrade/manage/purchase/subscribe/log-out. Gamma
# (9S icon kept) + Omega (center intact) only; server untouched.
# Omega v3.2 (code 7): Joe's revision batch 2026-12-17 night.
# Sun system on Orbit home: glowing sun at center, Omega planet
# revolves around it (visible orbit path, faster spin, sunlight
# direction) while Alpha/Beta/Gamma keep orbiting the moving
# Omega fast (slow-on-touch, green dots, tap/long-press kept);
# planet tap = Ruang Hampa (moving hit-test). "Panel Muse"
# buttons (Ruang Hampa/sidebar/Pusat) renamed "Buka App Muse"
# and launch the official Muse Android app (com.facebook.aura,
# <queries> added), falling back to the internal muse.ai panel
# with a toast; Berbicara in Ruang Hampa also opens the official
# app. Dock "Obrolan" still opens the internal panel for the
# one-time sync login (avatar/token); Ruang Hampa hint says so.
# Muse Talk room unchanged. Omega ONLY; server untouched.
# Omega v3.3 (code 8): team avatars in Muse Talk (Joe: "avatar
# ga sinkron, ganti avatar room muse talk menjadi avatar tim").
# Bundled Alpha A2 / Beta 2B / Gamma 9S portraits
# (assets-team/team/*.jpg, 256px head/upper-body crops of the
# icon masters, Omega APK ONLY via -A assets-team) render as
# circular badges with red/blue/emerald rings beside Muse Talk
# bubbles; Omega sender keeps its live-synced avatar, Joe gets a
# gold letter-"J", unknown senders keep letter fallback. Muse
# Talk header shows an overlapping team stack (Omega/Alpha/Beta/
# Gamma) instead of the single avatar; Agent menu cards and the
# Pusat Kendali panel show the portraits/stack too. AvatarBadge
# ring now uses the badge accent color. No other behavior change
# (sun orbit / Buka App Muse intact). Omega ONLY; server
# untouched.
# Omega v3.4 (code 9): Joe's 3 revisions 2026-12-18.
# 1) Omega avatar PINNED to the NieR: Automata final boss Joe
# chose (bundled assets-team/team/omega-full.png full-body for
# Ruang Hampa + omega.jpg portrait for badges/stack/sidebar/
# Pusat): the scanner had cached a fluffy beige creature, so
# for the center variant the cache is deleted/ignored, scans
# and hidden-WebView auto-sync are no-ops, and nothing live can
# overwrite it. Alpha/Beta/Gamma live sync, login and token
# sync untouched.
# 2) Bottom dock (Obrolan/Orbit/Pusat) removed entirely from
# Orbit home; hint sits cleanly at the bottom. Sidebar gains
# "Panel Internal" (internal muse.ai panel, one-time sync
# login) distinct from "Buka App Muse" (official app), plus
# "Pusat Kendali"; Pusat panel also lists Panel Internal.
# 3) Muse Talk typography eye-catching: bold sender-colored
# names (Alpha red/Beta blue/Gamma emerald/Omega silver-gold/
# Joe gold), muted timestamp, 15sp body at 1.35 line spacing,
# paragraph breaks preserved, sender-tinted gradient bubble
# with accent bar + asymmetric corners, max width ~82%, date
# separator chips, long ids/URLs wrap via zero-width breaks,
# file cards unchanged. Same bubble code serves Agent DM.
# Omega ONLY; server untouched.
# Omega v3.5 (code 10): Joe (screenshot sidebar): "menu panel
# internal sama pusat kendali gausah ada". "Panel Internal" and
# "Pusat Kendali" sidebar entries removed, Pusat panel UI and
# its entry points deleted entirely. Final Omega sidebar:
# Orbit, Ruang Hampa, Muse Talk, Agent, Quest, Data Bank,
# Buka App Muse, Memory, Token (rows back to roomier 48dp).
# Internal muse.ai panel code stays only as the Buka App
# Muse fallback when the official app is missing; login/
# token/avatar sync machinery unchanged. Everything else
# v3.4 intact (pinned NieR boss, no dock, Muse Talk
# typography, sun orbit). Omega ONLY; server untouched.
# Omega v3.6 (code 11): Joe: "panel menunya dibikin lebih
# eyecatching dong". Omega sidebar redesigned (agent APK
# sidebars unchanged): deep-space nebula backdrop (violet-to-
# blue gradient, glow blobs, tiny stars, rounded right corners,
# accent edge line), header with larger pinned NieR boss
# portrait in a silver-gold glow ring + bold "Omega" +
# "Agent utama • Muse Galaxy" subtitle, login status pill
# (green dot + duration, color follows state), team avatar
# mini-stack under the header, grouped rows ORBIT (Orbit/
# Ruang Hampa) / TIM (Muse Talk/Agent/Quest/Data Bank) /
# SISTEM (Buka App Muse/Memory/Token) with per-menu colored
# rounded icon chips, semibold labels, chevrons, translucent
# rows, bright silver-blue gradient selected row with dark
# text + glow border, press-scale feedback, scrollable row
# area, footer hint + "Omega v3.6". Same 9 entries/navigation
# as v3.5. Omega ONLY; server untouched.
# Omega v3.7 (code 12): Joe (screenshot Ruang Hampa): "para agent
# sedang bekerja menggunakan komputernya di meja kerja masing2 dan
# kamu memiliki meja kerja sendiri yang diposisikan berada
# dibelakang para agent untuk mengawasi pekerjaan mereka. buat
# dalam konsep 3D free camera yang bisa digeser dan dizoom in
# serta out sebebas mungkin". Omega Ruang Hampa is now a 3D
# office (OfficeSceneView, OpenGL ES 2.0, procedural low-poly):
# Alpha/Beta/Gamma chibi figures (A2 long white hair, 2B silver
# bob + blindfold, 9S messy silver hair + blindfold) seated at
# front-row desks typing at glowing monitors with scrolling code
# bars, accent mug/lamp/keyboard lights, nameplates + green
# status dots; Omega (long white hair, red eyes, tribal torso)
# at a larger gold-trim executive desk on a raised platform
# behind them with a triple-monitor array, looking left/right
# supervising. Cozy dark room: starfield window + moon/planet,
# glowing MUSE GALAXY sign, shelves with books, plants, floor +
# hanging lamps, rug, wall clock, whiteboard chart, drifting
# dust. Free camera: one-finger drag orbit yaw/pitch, pinch
# zoom 2.0-26 (close-up to whole room), two-finger drag pan,
# double-tap reset, inertia. Header/buttons unchanged, hint
# text updated, name compact. Agent Ruang Hampa unchanged.
# Omega ONLY; server untouched.
# Deliver every APK under a UNIQUE versioned filename (e.g.
# Alpha-v2.0.apk, copied next to Alpha.apk below): duplicate downloads
# get a " (1)" suffix AFTER the .apk extension on Joe's phone, which
# breaks Android file-type recognition.
VARIANTS=(
    "Omega:omega:#111111:12:3.7"
    "Alpha:alpha:#D32F2F:22:5.2"
    "Beta:beta:#1565C0:23:5.3"
    "Gamma:gamma:#00A86B:25:5.5"
    "Teta:teta:#2E7D32:3:2.1"
    "Kuanta:kuanta:#7B1FA2:3:2.1"
    "Penta:penta:#EF6C00:3:2.1"
)
ALL_SUFFIXES=(omega alpha beta gamma teta kuanta penta)

# Optional argument: build only one variant, e.g. ./build.sh omega
ONLY="${1:-}"

mkdir -p "$WORK/classes" "$WORK/dex" "$OUT_DIR"

# --- Signing key (generated once; keep private, needed for updates) ---
if [ ! -f "$SIGNING_PROPS" ]; then
    PASS="$(head -c 24 /dev/urandom | base64 | tr -d '/+=' | head -c 24)"
    printf 'storePassword=%s\nkeyAlias=musegalaxy\nkeyPassword=%s\n' "$PASS" "$PASS" > "$SIGNING_PROPS"
    chmod 600 "$SIGNING_PROPS"
fi
# shellcheck disable=SC1090
source "$SIGNING_PROPS"
if [ ! -f "$KEYSTORE" ]; then
    keytool -genkeypair -keystore "$KEYSTORE" -alias "$keyAlias" \
        -storepass "$storePassword" -keypass "$keyPassword" \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Muse Galaxy, OU=Personal, O=Muse Galaxy, C=US" >/dev/null
    chmod 600 "$KEYSTORE"
fi

# --- Compile Java per variant ---
# ServerConfig.java is generated per variant: the Alpha build embeds
# the scoped Alpha token (read from alpha-scoped-token.txt, never
# echoed); every other variant embeds an empty token, so no other
# APK carries it. The generated source is deleted right after dexing
# so the token does not linger in the build tree.
compile_variant() {
    local suffix="$1" label="$2"
    rm -rf "$WORK/classes" "$WORK/dex" "$WORK/gen"
    mkdir -p "$WORK/classes" "$WORK/dex" \
        "$WORK/gen/com/musegalaxy/wrapper"
    SCOPED_TOKEN_FILE="$PROJECT_DIR/$suffix-scoped-token.txt" \
    VARIANT_SUFFIX="$suffix" VARIANT_LABEL="$label" \
    GEN_OUT="$WORK/gen/com/musegalaxy/wrapper/ServerConfig.java" \
    python3 - <<'PYEOF'
import json, os
suffix = os.environ["VARIANT_SUFFIX"]
label = os.environ["VARIANT_LABEL"]
token = ""
if suffix in ("alpha", "beta", "gamma", "omega"):
    with open(os.environ["SCOPED_TOKEN_FILE"]) as f:
        token = f.read().strip()
    if not token:
        raise SystemExit(suffix + "-scoped-token.txt is empty")
source = (
    "package com.musegalaxy.wrapper;\n\n"
    "/** Generated by build.sh per variant; do not edit or commit.\n"
    " * Alpha/Beta/Gamma embed their scoped server token; other variants\n"
    " * embed an empty token. */\n"
    "final class ServerConfig {\n"
    "    static final String BASE_URL = "
    + json.dumps("https://satankun.pythonanywhere.com") + ";\n"
    "    static final String ACCESS_TOKEN = " + json.dumps(token) + ";\n"
    "    static final String AGENT_NAME = " + json.dumps(label) + ";\n"
    "    private ServerConfig() {}\n"
    "}\n"
)
with open(os.environ["GEN_OUT"], "w") as f:
    f.write(source)
PYEOF
    find "$PROJECT_DIR/src" "$WORK/gen" -name '*.java' > "$WORK/sources.txt"
    javac -encoding UTF-8 -source 8 -target 8 -cp "$ANDROID_JAR" \
        -d "$WORK/classes" @"$WORK/sources.txt"
    "$BUILD_TOOLS/d8" --release --min-api 24 --lib "$ANDROID_JAR" \
        --output "$WORK/dex" $(find "$WORK/classes" -name '*.class')
    rm -rf "$WORK/gen"
}

# --- Build each variant ---
for variant in "${VARIANTS[@]}"; do
    IFS=':' read -r label suffix color version_code version_name <<< "$variant"
    if [ -n "$ONLY" ] && [ "$ONLY" != "$suffix" ]; then
        continue
    fi
    pkg="com.musegalaxy.$suffix"
    compile_variant "$suffix" "$label"
    vdir="$WORK/$suffix"
    rm -rf "$vdir"
    mkdir -p "$vdir/res"
    cp -r "$PROJECT_DIR/res/values" "$vdir/res/"
    if [ "$suffix" = "alpha" ]; then
        # Alpha v5.1: launcher icon from her current A2 avatar
        # (gen_alpha_icon.py; adaptive + legacy + round).
        python3 "$PROJECT_DIR/gen_alpha_icon.py" "$vdir/res"
    elif [ "$suffix" = "beta" ]; then
        # Beta v5.3: launcher icon from her current 2B avatar
        # (gen_beta_icon.py; adaptive + legacy + round).
        python3 "$PROJECT_DIR/gen_beta_icon.py" "$vdir/res"
    elif [ "$suffix" = "gamma" ]; then
        # Gamma v5.4: launcher icon from his current 9S avatar
        # (gen_gamma_icon.py; adaptive + legacy + round).
        python3 "$PROJECT_DIR/gen_gamma_icon.py" "$vdir/res"
    else
        python3 "$PROJECT_DIR/gen_icons.py" "$vdir/res" "$color"
    fi
    # Manifest: <queries> lists the OTHER agent packages so the
    # Omega center APK's galaxy orbs can launch their APKs (Android
    # 11+). In Alpha-Penta (no orbs) the entries stay harmless.
    queries=""
    for other in "${ALL_SUFFIXES[@]}"; do
        # Omega v3.0 only launches Alpha/Beta/Gamma (Joe).
        if [ "$suffix" = "omega" ] && [ "$other" != "alpha" ] \
                && [ "$other" != "beta" ] && [ "$other" != "gamma" ]; then
            continue
        fi
        if [ "$other" != "$suffix" ]; then
            printf -v line '        <package android:name="com.musegalaxy.%s" />\n' "$other"
            queries="${queries}${line}"
        fi
    done
    if [ "$suffix" = "omega" ]; then
        # Omega v3.2: "Buka App Muse" launches the official app.
        printf -v aura_line '        <package android:name="com.facebook.aura" />\n'
        queries="${queries}${aura_line}"
    fi
    python3 - "$PROJECT_DIR/AndroidManifest.xml.tmpl" \
        "$vdir/AndroidManifest.xml" "$pkg" "$label" \
        "$version_code" "$version_name" "$queries" <<'PYEOF'
import sys
tmpl, out, pkg, label, vcode, vname, queries = sys.argv[1:8]
text = open(tmpl).read()
text = (text.replace("__PACKAGE__", pkg)
            .replace("__LABEL__", label)
            .replace("__VERSION_CODE__", vcode)
            .replace("__VERSION_NAME__", vname)
            .replace("__QUERIES__", queries.rstrip("\n")))
open(out, "w").write(text)
PYEOF

    "$BUILD_TOOLS/aapt2" compile --dir "$vdir/res" -o "$vdir/res.zip"
    # Voice assets ship in the Alpha build only; team avatar
    # portraits (assets-team/team/) ship in the Omega build only.
    assets_args=()
    if [ "$suffix" = "alpha" ] && [ -d "$PROJECT_DIR/assets" ]; then
        assets_args=(-A "$PROJECT_DIR/assets")
    elif [ "$suffix" = "omega" ] && [ -d "$PROJECT_DIR/assets-team" ]; then
        assets_args=(-A "$PROJECT_DIR/assets-team")
    fi
    "$BUILD_TOOLS/aapt2" link -o "$vdir/unsigned.apk" -I "$ANDROID_JAR" \
        --manifest "$vdir/AndroidManifest.xml" \
        --min-sdk-version 24 --target-sdk-version 34 \
        --version-code "$version_code" --version-name "$version_name" \
        "${assets_args[@]}" \
        "$vdir/res.zip"

    # Add classes.dex to the APK zip, stored uncompressed (ZIP_STORED)
    # with a normal timestamp: maximally compatible packaging that
    # zipalign can align and strict package parsers accept.
    python3 - "$vdir/unsigned.apk" "$WORK/dex/classes.dex" <<'PY'
import os, sys, time, zipfile
apk, dex = sys.argv[1], sys.argv[2]
info = zipfile.ZipInfo("classes.dex",
                       time.localtime(os.path.getmtime(dex))[:6])
info.compress_type = zipfile.ZIP_STORED
info.external_attr = 0o644 << 16
with zipfile.ZipFile(apk, "a") as z:
    z.writestr(info, open(dex, "rb").read())
PY

    "$BUILD_TOOLS/zipalign" -f -p 4 "$vdir/unsigned.apk" "$vdir/aligned.apk"
    # v1+v2+v3 signing for maximum installer compatibility.
    # --min-sdk-version 21 here only controls signing parameters (forces a
    # real v1 JAR signature); the manifest minSdk stays 24.
    "$BUILD_TOOLS/apksigner" sign --min-sdk-version 21 \
        --ks "$KEYSTORE" --ks-key-alias "$keyAlias" \
        --ks-pass "pass:$storePassword" --key-pass "pass:$keyPassword" \
        --v1-signing-enabled true \
        --v2-signing-enabled true \
        --v3-signing-enabled true \
        --out "$OUT_DIR/$label.apk" "$vdir/aligned.apk"
    # Unique versioned copy for delivery to Joe (see note above).
    cp "$OUT_DIR/$label.apk" "$OUT_DIR/$label-v$version_name.apk"
    echo "Built $OUT_DIR/$label.apk + $label-v$version_name.apk ($pkg, icon $color)"
done

echo "Done. APKs in $OUT_DIR"
