package com.musegalaxy.wrapper;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.webkit.CookieManager;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Live agent-avatar sync (Alpha v3.3; hardened v4.4).
 *
 * Source of truth is the real Muse account avatar shown by the
 * logged-in muse.ai session inside this APK's WebView.
 *
 * v4.4 fix (Joe's screenshot 2026-12-15: avatar visible in Panel
 * Muse, but Ruang Hampa showed the letter fallback): v4.2's
 * one-time cache reset deleted the last-good avatar before a
 * replacement was verified, and the scanner then never captured
 * the new tall avatar — the header avatar is a plain circular
 * <img> next to the agent name (not in header/nav chrome, not
 * interactive, no avatar keyword metadata), which the old "ok"
 * gate rejected, and the large avatar card image exceeded the
 * old 420px visibility cap. Canvas PNG extraction of a tall
 * image also blew the old data-URL size cap, and native URL
 * download had no UA/referer and rejected non-image content
 * types. Layers now:
 *  - scanner accepts circular imgs near the agent name, tall
 *    avatar-card imgs, aspect 0.25-2.5, srcset largest;
 *  - extraction: canvas at natural size (PNG, else JPEG),
 *    in-page fetch(credentials) -> canvas for tainted/blob
 *    images (polled back in chunks), native download with
 *    WebView cookies + UA + referer + manual redirects;
 *  - last-good cache is never cleared before a validated
 *    replacement (dimensions + non-blank variance) exists;
 *  - bundled fallback image (assets/avatar_fallback.jpg, the
 *    A2 picture Joe supplied, Alpha build only) shows whenever
 *    no live-cached avatar exists yet, so she is never a letter;
 *    live capture overrides it and persists.
 * v4.5 fix (Joe's screenshot 2026-12-15 08:38 WIB): the v4.4
 * broadened scanner captured a giant white "MD" document-file
 * icon from a chat attachment and cached it as the avatar.
 * Layers now: scanner hard-rejects file/document/attachment/
 * icon candidates and imgs inside message/attachment containers
 * unless explicit avatar keywords ("tampilan baru", "bagikan
 * avatar", "avatar") are nearby; tall non-header images need
 * those keywords; candidates carry a confidence ("high" =
 * header circle near the name or explicit avatar card).
 * Native content validation rejects near-monochrome document
 * icons (gray-white >92%, colored <2%, dark <1% — measured:
 * MD icon 93-95%/0%/0% vs real A2/chibi/plush avatars
 * 33-73% gray-white, 17-56% colored, 14-19% dark); genuinely
 * grayscale avatars pass only from high-confidence candidates,
 * low-confidence ones must be colorful. On upgrade the cached
 * avatar is revalidated once (cache epoch 4): a failing cache
 * (the MD icon) is deleted, bundled fallback shows, resync
 * is forced.
 * v5.2 fix (Joe's screenshot 2026-12-16 00:35 WIB: Ruang Hampa
 * showed the OLD beige plush avatar huge and pixelated after a
 * fresh login, "ini kok avanya ga sinkron"; Joe: "bikin jadi
 * auto sinkron dong"). Root cause: the scanner accepted the
 * first decodable candidate of ANY confidence — small round
 * avatars repeated beside old chat-history messages (the plush
 * from before the avatar changes) score like a header avatar
 * (round + square + agent name nearby), the history-container
 * selectors did not match muse.ai's real DOM, there was no
 * minimum natural resolution (a ~96px thumbnail was cached and
 * upscaled full-width in the void), and the source-URL
 * short-circuit then kept it. Layers now:
 *  - identity tiers: header avatar beside the agent name (top
 *    of page / chrome, not in history) outranks an explicit
 *    current-avatar card, which outranks an explicit card
 *    inside chat history (possibly a PREVIOUS avatar); ties
 *    break toward later DOM order (newer);
 *  - hard-reject imgs inside message/history containers and
 *    imgs whose URL repeats >=3 times on the page (message
 *    avatars repeat; the current identity avatar does not),
 *    unless explicit avatar keywords are nearby;
 *  - ONLY high-confidence candidates (header identity or
 *    explicit non-history card) may replace the bundled
 *    fallback / last-good cache; low-confidence ones are
 *    ignored entirely, so a wrong-but-plausible image can
 *    never win again;
 *  - minimum natural resolution 160x160 for a replacement
 *    (largest srcset/original URL preferred), so thumbnails
 *    are never cached and upscaled;
 *  - cache epoch 5: the existing cache is distrusted once on
 *    upgrade (deleted, bundled A2 fallback shows immediately,
 *    source URL/hash forgotten) and only a validated
 *    high-confidence capture replaces it;
 *  - auto-sync: MainActivity drives scanIn() on a hidden
 *    WebView sharing the logged-in cookies (app start,
 *    foreground, login detection, periodic foreground
 *    recheck) so Joe never has to open Panel Muse; the
 *    visible WebView is never navigated and nothing is
 *    clicked in the hidden view. URL/hash change detection
 *    swaps Ruang Hampa/header/bubbles/sidebar live.
 * Only the avatar image is read — never passwords, tokens, or
 * chat content.
 * Omega v3.4 (Joe: "kenapa avatarmu ga sinkron"): the scanner
 * had cached a fluffy beige creature for Omega instead of the
 * NieR: Automata final-boss avatar Joe chose. Omega (center)
 * is now PINNED to the bundled boss portrait
 * (assets/team/omega-full.png full-body for Ruang Hampa,
 * assets/team/omega.jpg portrait for badges): the cached
 * scanner avatar is deleted/ignored on upgrade, scans are
 * no-ops, and nothing live can overwrite it. Alpha/Beta/Gamma
 * live sync is untouched; login/token sync unchanged.
 */
final class AvatarSync {

    private static final String PREFS = "agent_avatar";
    private static final String CACHE_FILE = "agent_avatar.png";
    private static final long MAX_DOWNLOAD_BYTES = 6291456L;
    private static final int MAX_DATA_URL_CHARS = 2600000;
    /** Minimum natural size for a live-avatar replacement:
     *  smaller images are thumbnails and must never be cached
     *  and upscaled in Ruang Hampa (v5.2 plush bug). */
    static final int MIN_AVATAR_PX = 160;

    private final Context context;
    private final WebView webView;
    private final AgentConfig config;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<WeakReference<AvatarBadge>> badges =
            new ArrayList<>();
    /** Omega v3.4: center APK pins the bundled NieR boss. */
    private final boolean pinned;
    private Bitmap bitmap;          // live-captured avatar
    private Bitmap bundled;         // bundled fallback (lazy)
    private boolean bundledTried;
    private String sourceUrl = "";
    private String contentHash = "";
    private boolean scanInFlight;
    private Runnable onChange;

    /** Notified (UI thread) when a new live avatar lands. */
    void setOnChange(Runnable listener) {
        onChange = listener;
    }

    interface ScanCallback {
        /** found=true when a validated high-confidence avatar
         *  is now cached (new or already current). */
        void onDone(boolean found);
    }

    AvatarSync(Context context, WebView webView, AgentConfig config) {
        this.context = context.getApplicationContext();
        this.webView = webView;
        this.config = config;
        this.pinned = config.isCenter();
        SharedPreferences prefs =
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        sourceUrl = prefs.getString("source_url", "");
        contentHash = prefs.getString("content_hash", "");
        File cache = new File(context.getFilesDir(), CACHE_FILE);
        if (pinned) {
            // Omega v3.4: drop the wrong scanner cache (fluffy
            // creature) for good; the bundled boss shows instead.
            if (cache.isFile()) {
                //noinspection ResultOfMethodCallIgnored
                cache.delete();
            }
            bitmap = null;
            sourceUrl = "";
            contentHash = "";
            prefs.edit().remove("source_url")
                    .remove("content_hash").apply();
        } else if (cache.isFile()) {
            try {
                Bitmap cached = BitmapFactory.decodeFile(
                        cache.getAbsolutePath());
                if (isUsable(cached, true)) {
                    bitmap = cached;
                }
            } catch (Exception ignored) {
                bitmap = null;
            }
        }
        // Cache epoch 5 (v5.2): distrust the existing cache once
        // on upgrade. v5.1 and earlier could cache a WRONG avatar
        // (Joe's screenshot: the old plush from chat history,
        // huge and pixelated) and the source-URL short-circuit
        // kept it forever. The cache is deleted, the bundled A2
        // fallback shows immediately, and only a validated
        // high-confidence current-avatar capture (auto-sync runs
        // on start/login) replaces it. Supersedes epoch 4.
        if (!pinned && prefs.getInt("cache_v", 1) < 5) {
            if (cache.isFile()) {
                //noinspection ResultOfMethodCallIgnored
                cache.delete();
            }
            bitmap = null;
            sourceUrl = "";
            contentHash = "";
            prefs.edit().putInt("cache_v", 5)
                    .remove("source_url")
                    .remove("content_hash").apply();
        }
    }

    /** Live avatar if captured, else the bundled fallback.
     *  Omega (pinned): always the bundled NieR boss full-body. */
    Bitmap bitmap() {
        if (pinned) {
            if (!bundledTried) {
                bundledTried = true;
                try (InputStream in = context.getAssets()
                        .open("team/omega-full.png")) {
                    bundled = BitmapFactory.decodeStream(in);
                } catch (Exception ignored) {
                    bundled = null;
                }
            }
            return bundled;
        }
        if (bitmap != null) {
            return bitmap;
        }
        if (!bundledTried) {
            bundledTried = true;
            if (!config.hasVoice()) {
                // No bundled fallback outside Alpha: letter badge /
                // empty void until the live avatar syncs.
                return null;
            }
            try (InputStream in = context.getAssets()
                    .open("avatar_fallback.jpg")) {
                bundled = BitmapFactory.decodeStream(in);
            } catch (Exception ignored) {
                bundled = null;
            }
        }
        return bundled;
    }

    boolean hasLiveAvatar() {
        // Pinned Omega always has its boss avatar (no sync hint).
        return pinned || bitmap != null;
    }

    /** Portrait for circular badges (Omega: bundled boss head/
     *  upper-body crop; others: same as bitmap()). */
    Bitmap badgeBitmap() {
        if (pinned) {
            Bitmap portrait = TeamAvatars.bitmap(context, "omega");
            return portrait != null ? portrait : bitmap();
        }
        return bitmap();
    }

    void register(AvatarBadge badge) {
        badges.add(new WeakReference<>(badge));
        badge.applyAvatar(badgeBitmap());
    }

    /** Scan the visible muse.ai page for the account avatar. */
    void scan() {
        scanIn(webView, null);
    }

    /**
     * Scan any WebView holding the logged-in muse.ai session
     * (visible panel or the hidden auto-sync view). UI thread.
     * The view is only read (DOM scan); never navigated/clicked.
     */
    void scanIn(WebView view, ScanCallback callback) {
        if (pinned) {
            // Omega v3.4: pinned boss avatar; scanner never runs.
            if (callback != null) {
                callback.onDone(true);
            }
            return;
        }
        if (scanInFlight || view == null) {
            if (callback != null) {
                callback.onDone(bitmap != null);
            }
            return;
        }
        String url = view.getUrl();
        if (url == null || !(url.startsWith("https://muse.ai/")
                || url.startsWith("https://www.muse.ai/"))) {
            if (callback != null) {
                callback.onDone(false);
            }
            return;
        }
        scanInFlight = true;
        try {
            view.evaluateJavascript(scanJs(), value -> {
                try {
                    handleCandidates(view, unquote(value), callback);
                } catch (Exception ignored) {
                    scanInFlight = false;
                    if (callback != null) {
                        callback.onDone(false);
                    }
                }
            });
        } catch (Exception e) {
            scanInFlight = false;
            if (callback != null) {
                callback.onDone(false);
            }
        }
    }

    /** Scanner JS with this agent's name in the identity regex
     *  (Alpha/Beta/...), so the header avatar beside the agent's
     *  own name scores as current identity. */
    private String scanJs() {
        return SCAN_JS.replace("\\balpha\\b",
                "\\b" + config.suffix + "\\b");
    }

    private void handleCandidates(WebView view, String json,
                                  ScanCallback callback) {
        final JSONArray candidates;
        try {
            candidates = new JSONArray(json);
        } catch (Exception e) {
            scanInFlight = false;
            if (callback != null) {
                callback.onDone(false);
            }
            return;
        }
        // Only high-confidence current-identity candidates may
        // replace the fallback/last-good cache (v5.2). Low ones
        // (history cards, repeated message avatars, generic
        // round imgs) are ignored entirely.
        java.util.List<JSONObject> high = new ArrayList<>();
        for (int i = 0; i < candidates.length(); i++) {
            JSONObject cand = candidates.optJSONObject(i);
            if (cand == null
                    || !"high".equals(cand.optString("conf", ""))) {
                continue;
            }
            int natW = cand.optInt("natW", 0);
            int natH = cand.optInt("natH", 0);
            if (natW > 0 && natH > 0
                    && (natW < MIN_AVATAR_PX || natH < MIN_AVATAR_PX)) {
                continue; // thumbnail: never cache/upscale it
            }
            high.add(cand);
        }
        if (high.isEmpty()) {
            scanInFlight = false;
            if (callback != null) {
                callback.onDone(false);
            }
            return;
        }
        // Best candidate already cached by URL: nothing changed.
        String bestUrl = high.get(0).optString("url", "");
        if (bitmap != null && !bestUrl.isEmpty()
                && bestUrl.equals(sourceUrl)) {
            scanInFlight = false;
            if (callback != null) {
                callback.onDone(true);
            }
            return;
        }
        new Thread(() -> {
            boolean applied = false;
            try {
                for (JSONObject cand : high) {
                    Bitmap found = decodeCandidate(cand, true);
                    if (found != null) {
                        applyFound(found, cand.optString("url", ""),
                                true);
                        applied = true;
                        return;
                    }
                }
            } finally {
                if (!applied) {
                    // In-page fetch extraction may still be running
                    // (tainted canvas / blob URL): poll it back.
                    ui.post(() -> pollPageFetch(view, 0, callback));
                } else {
                    ui.post(() -> {
                        scanInFlight = false;
                        if (callback != null) {
                            callback.onDone(true);
                        }
                    });
                }
            }
        }, "avatar-sync").start();
    }

    /** Poll window.__mgAvatarData (set by the scanner's async
     *  fetch extraction) in chunks, up to ~6s. UI thread. */
    private void pollPageFetch(WebView view, int attempt,
                               ScanCallback callback) {
        if (view == null || attempt > 9) {
            scanInFlight = false;
            if (callback != null) {
                callback.onDone(false);
            }
            return;
        }
        try {
            view.evaluateJavascript(
                    "(window.__mgAvatarData||'').length",
                    value -> {
                        int len = 0;
                        try {
                            len = Integer.parseInt(
                                    String.valueOf(value).trim());
                        } catch (Exception ignored) {
                        }
                        if (len <= 0 || len > MAX_DATA_URL_CHARS) {
                            ui.postDelayed(
                                    () -> pollPageFetch(view, attempt + 1, callback),
                                    650L);
                            return;
                        }
                        fetchChunks(view, len, 0, new StringBuilder(), callback);
                    });
        } catch (Exception e) {
            scanInFlight = false;
            if (callback != null) {
                callback.onDone(false);
            }
        }
    }

    private void fetchChunks(WebView view, int total, int offset,
                             StringBuilder acc,
                             ScanCallback callback) {
        if (offset >= total) {
            scanInFlight = false;
            String dataUrl = acc.toString();
            // The scanner parks the candidate confidence next to
            // the data URL (window.__mgAvatarConf).
            try {
                view.evaluateJavascript(
                        "window.__mgAvatarConf||''", value -> {
                            boolean highConf =
                                    "high".equals(unquote(value));
                            if (!highConf) {
                                if (callback != null) {
                                    callback.onDone(false);
                                }
                                return;
                            }
                            new Thread(() -> {
                                Bitmap found = decodeDataUrl(
                                        dataUrl, true);
                                boolean ok = found != null;
                                if (ok) {
                                    applyFound(found, "", true);
                                }
                                if (callback != null) {
                                    ui.post(() -> callback.onDone(ok));
                                }
                            }, "avatar-sync-fetch").start();
                        });
            } catch (Exception ignored) {
                if (callback != null) {
                    callback.onDone(false);
                }
            }
            return;
        }
        int end = Math.min(total, offset + 300000);
        try {
            webView.evaluateJavascript(
                    "(window.__mgAvatarData||'').substring("
                            + offset + "," + end + ")",
                    value -> {
                        acc.append(unquote(value));
                        fetchChunks(view, total, end, acc, callback);
                    });
        } catch (Exception e) {
            scanInFlight = false;
            if (callback != null) {
                callback.onDone(false);
            }
        }
    }

    private Bitmap decodeCandidate(JSONObject cand,
                                   boolean highConf) {
        // Prefer the original image URL (full aspect/resolution);
        // canvas/fetch data URL is the fallback.
        Bitmap fromUrl = decodeUrl(cand.optString("url", ""),
                highConf);
        if (fromUrl != null) {
            return fromUrl;
        }
        return decodeDataUrl(cand.optString("dataUrl", ""),
                highConf);
    }

    private Bitmap decodeDataUrl(String dataUrl,
                                 boolean highConf) {
        if (dataUrl == null || !dataUrl.startsWith("data:image/")) {
            return null;
        }
        int comma = dataUrl.indexOf(',');
        if (comma <= 0 || dataUrl.length() > MAX_DATA_URL_CHARS) {
            return null;
        }
        try {
            byte[] bytes = Base64.decode(
                    dataUrl.substring(comma + 1), Base64.DEFAULT);
            Bitmap bmp = scaled(BitmapFactory.decodeByteArray(
                    bytes, 0, bytes.length));
            return isUsable(bmp, highConf) ? bmp : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private Bitmap decodeUrl(String url, boolean highConf) {
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            return null;
        }
        String current = url;
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(current)
                        .openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);
                conn.setRequestProperty("Accept",
                        "image/png,image/jpeg,image/webp,image/gif,"
                                + "image/avif,*/*;q=0.8");
                String ua = webView != null
                        ? webView.getSettings().getUserAgentString()
                        : null;
                if (ua != null && !ua.isEmpty()) {
                    conn.setRequestProperty("User-Agent", ua);
                }
                conn.setRequestProperty("Referer", "https://muse.ai/");
                String cookie = CookieManager.getInstance()
                        .getCookie(current);
                if (cookie != null && !cookie.isEmpty()) {
                    conn.setRequestProperty("Cookie", cookie);
                }
                int code = conn.getResponseCode();
                if (code >= 300 && code < 400) {
                    String location = conn.getHeaderField("Location");
                    if (location == null || location.isEmpty()) {
                        return null;
                    }
                    current = new URL(new URL(current), location)
                            .toString();
                    continue;
                }
                if (code != 200) {
                    return null;
                }
                String type = conn.getContentType();
                if (type != null
                        && !type.toLowerCase().startsWith("image/")
                        && !type.toLowerCase()
                                .startsWith("application/octet-stream")) {
                    return null;
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (InputStream in = conn.getInputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        if (out.size() > MAX_DOWNLOAD_BYTES) {
                            return null;
                        }
                    }
                }
                byte[] bytes = out.toByteArray();
                Bitmap bmp = scaled(BitmapFactory.decodeByteArray(
                        bytes, 0, bytes.length));
                return isUsable(bmp, highConf) ? bmp : null;
            } catch (Exception e) {
                return null;
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }
        return null;
    }

    private static Bitmap scaled(Bitmap bmp) {
        if (bmp == null || bmp.getWidth() < 8 || bmp.getHeight() < 8) {
            return null;
        }
        int max = Math.max(bmp.getWidth(), bmp.getHeight());
        if (max <= 1024) {
            return bmp;
        }
        float scale = 1024f / max;
        return Bitmap.createScaledBitmap(bmp,
                Math.max(1, Math.round(bmp.getWidth() * scale)),
                Math.max(1, Math.round(bmp.getHeight() * scale)), true);
    }

    /** A replacement must be a real, non-blank picture before it
     *  may displace the last-good cache. Content rules (v4.5,
     *  thresholds measured on Joe's A2 picture, the chibi and
     *  plush avatars, and a synthetic MD document icon; mirrored
     *  by tests/avatar-content-test.py):
     *   - document-icon-like images are always rejected:
     *     gray-white >92% of opaque samples, colored <2%,
     *     dark <1% (MD icon: 93-95% / 0% / 0%; real avatars:
     *     33-73% / 17-56% / 14-19%; grayscale A2: 79% / 0% /
     *     14%, so it passes);
     *   - low-confidence candidates must also be colorful
     *     (colored >=3%); a genuinely grayscale avatar is only
     *     accepted from a high-confidence context (header circle
     *     near the name / explicit avatar card). */
    private static boolean isUsable(Bitmap bmp, boolean highConf) {
        if (bmp == null || bmp.getWidth() < MIN_AVATAR_PX
                || bmp.getHeight() < MIN_AVATAR_PX) {
            return false;
        }
        float aspect = bmp.getWidth() / (float) bmp.getHeight();
        if (aspect < 0.18f || aspect > 3.0f) {
            return false;
        }
        // Sampled stats over opaque pixels (~64x64 grid).
        int stepX = Math.max(1, bmp.getWidth() / 64);
        int stepY = Math.max(1, bmp.getHeight() / 64);
        double sum = 0;
        double sumSq = 0;
        int count = 0;
        int colored = 0;
        int grayWhite = 0;
        int dark = 0;
        for (int y = stepY / 2; y < bmp.getHeight(); y += stepY) {
            for (int x = stepX / 2; x < bmp.getWidth(); x += stepX) {
                int c = bmp.getPixel(x, y);
                if (Color.alpha(c) < 16) {
                    continue;
                }
                int r = Color.red(c);
                int g = Color.green(c);
                int b = Color.blue(c);
                int max = Math.max(r, Math.max(g, b));
                int min = Math.min(r, Math.min(g, b));
                double sat = max == 0 ? 0 : (max - min) / (double) max;
                double lum = 0.299 * r + 0.587 * g + 0.114 * b;
                if (sat > 0.18) {
                    colored++;
                }
                if (sat < 0.08 && lum > 180) {
                    grayWhite++;
                }
                if (lum < 80) {
                    dark++;
                }
                sum += lum;
                sumSq += lum * lum;
                count++;
            }
        }
        if (count < 20) {
            return false;
        }
        double mean = sum / count;
        double variance = sumSq / count - mean * mean;
        if (variance <= 60.0) {
            return false;
        }
        double coloredFrac = colored / (double) count;
        double grayWhiteFrac = grayWhite / (double) count;
        double darkFrac = dark / (double) count;
        // Near-monochrome document/file icon (white page, gray
        // letters): never an avatar, whatever the context.
        if (grayWhiteFrac > 0.92 && coloredFrac < 0.02
                && darkFrac < 0.01) {
            return false;
        }
        // Low-confidence candidates must pass colorfulness;
        // grayscale is only trusted from high-confidence context.
        if (!highConf && coloredFrac < 0.03) {
            return false;
        }
        return true;
    }

    private void applyFound(Bitmap found, String url,
                            boolean highConf) {
        if (pinned || !isUsable(found, highConf)) {
            return;
        }
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        found.compress(Bitmap.CompressFormat.PNG, 100, png);
        String hash = sha256(png.toByteArray());
        if (hash.equals(contentHash) && bitmap != null) {
            sourceUrl = url;
            savePrefs();
            return;
        }
        // Write the new cache first; only swap in-memory state
        // after the validated replacement exists on disk.
        File tmp = new File(context.getFilesDir(), CACHE_FILE + ".tmp");
        File cache = new File(context.getFilesDir(), CACHE_FILE);
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(png.toByteArray());
        } catch (Exception ignored) {
            // Cache write is best-effort; the avatar still shows now.
        }
        if (tmp.isFile() && tmp.length() > 0) {
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(cache);
        }
        bitmap = found;
        contentHash = hash;
        sourceUrl = url;
        savePrefs();
        ui.post(() -> {
            Iterator<WeakReference<AvatarBadge>> it = badges.iterator();
            while (it.hasNext()) {
                AvatarBadge badge = it.next().get();
                if (badge == null) {
                    it.remove();
                } else {
                    badge.applyAvatar(badgeBitmap());
                }
            }
            if (onChange != null) {
                onChange.run();
            }
        });
    }

    private void savePrefs() {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("source_url", sourceUrl)
                .putString("content_hash", contentHash)
                .apply();
    }

    private static String sha256(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(bytes);
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String unquote(String value) {
        if (value == null || "null".equals(value)) {
            return "";
        }
        try {
            return new JSONObject("{\"v\":" + value + "}")
                    .optString("v", "");
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * DOM avatar scanner (v5.2). Synchronous candidate pass:
     * circular header img near the agent name, tall avatar-card
     * img, keyword metadata, nearby text ("Tampilan baru Alpha",
     * "Bagikan avatar"). Extraction per candidate: canvas at
     * natural size (PNG, JPEG when PNG is too large); when the
     * canvas is tainted or the URL is blob:, an async in-page
     * fetch(credentials:'include') re-draws it and parks the data
     * URL on window.__mgAvatarData for native chunked polling.
     * File/document/attachment/icon candidates, imgs inside
     * message/history containers, and imgs whose URL repeats
     * >=3 times (old message avatars) are hard-rejected unless
     * explicit avatar keywords are nearby; tall non-header
     * images need those keywords. Identity tiers: header
     * avatar beside the name (4) > explicit non-history card
     * (3) > explicit history card (2, possibly a previous
     * avatar) > other (1); confidence "high" = tier >=3 and
     * only high candidates may replace the cache/fallback.
     * Candidates carry natural size for the native resolution
     * gate; the page-fetch path parks confidence on
     * window.__mgAvatarConf. Returns up to 8 candidates as
     * JSON, best tier/score/newest first.
     * Kept in sync with the node fixture test in
     * tests/avatar-scanner-test.js (same function body).
     */
    static final String SCAN_JS = "(function(){try{"
            + "function meta(el,url){var p=[url||''];var n=el;"
            + "for(var i=0;n&&i<6;i++){['alt','title','aria-label','id','data-testid','role','href'].forEach(function(a){"
            + "var v=n.getAttribute&&n.getAttribute(a);if(v)p.push(v);});"
            + "if(typeof n.className==='string'&&n.className)p.push(n.className);"
            + "if(n.tagName)p.push(n.tagName);n=n.parentElement;}"
            + "var own=p.join(' ').toLowerCase();"
            + "var t='';n=el;for(var j=0;n&&j<5;j++){"
            + "if(n.textContent&&n.textContent.length<=800)t+=' '+n.textContent.slice(0,300);"
            + "n=n.parentElement;}"
            + "return{own:own,all:(own+' '+t).toLowerCase()};}"
            + "function chrome(el){return !!(el.closest&&el.closest("
            + "\"header,nav,aside,[role='banner'],[role='navigation'],[class*='sidebar' i],[class*='header' i]\"));}"
            + "function inHistory(el){return !!(el.closest&&el.closest("
            + "\"[class*='attachment' i],[class*='file-card' i],[class*='filecard' i],[data-testid*='attachment' i],[data-testid*='file' i],[class*='message' i],[data-testid*='message' i],[role='article'],[role='log'],[class*='bubble' i],[class*='prose' i],[class*='markdown' i],[class*='transcript' i],[class*='history' i],[class*='conversation-turn' i],[data-testid*='turn' i]\"));}"
            + "function score(el,r,m){var s=10;"
            + "var explicit=/tampilan baru|bagikan avatar|\\bavatar\\b/.test(m.all);"
            + "var kw=/avatar|profile|profil|foto[- ]profil|profile[-_ ]picture|user[-_ ]picture|account[-_ ]picture|profile[-_ ]photo|user[-_ ]photo|bagikan avatar|tampilan baru/.test(m.all);"
            + "var named=/\\balpha\\b/.test(m.all);"
            + "var fileRe=/\\bfile\\b|document|attachment|lampiran|berkas|download|unduh|\\.(md|pdf|docx?|txt|xlsx?|pptx?|zip|csv)\\b|\\bicon\\b|emoji|logo|sprite|favicon|sticker|wallpaper|banner|hero|badge|thumbnail|preview|screenshot|artifact|og-image|cover|upload/;"
            + "var fileOwn=fileRe.test(m.own);"
            + "var fileNear=fileRe.test(m.all);"
            + "var ratio=r.width/Math.max(1,r.height);"
            + "var square=ratio>0.75&&ratio<1.33;"
            + "var tall=ratio>=0.3&&ratio<=0.9&&r.height>=180;"
            + "var rt=String(getComputedStyle(el).borderTopLeftRadius||'0');"
            + "var rad=parseFloat(rt)||0;"
            + "var round=rt.indexOf('%')>=0?rad>=40:rad>=Math.min(r.width,r.height)*0.4;"
            + "var hist=inHistory(el);"
            + "var dup=el._mgDup||0;"
            + "var headerish=round&&(chrome(el)||r.top<240);"
            + "var headerId=headerish&&(named||kw)&&!hist&&dup<3;"
            + "if(explicit)s+=70;"
            + "if(kw)s+=60;else if(/account|akun|user|agent|pengguna|member|persona|character/.test(m.all))s+=30;"
            + "if(named)s+=45;"
            + "if(square)s+=15;"
            + "if(tall)s+=35;"
            + "if(round)s+=25;"
            + "if(r.width>=18&&r.width<=220&&r.height>=18&&r.height<=220)s+=15;"
            + "if(chrome(el)||r.top<240)s+=15;else if(r.left<340)s+=8;"
            + "var inter=!!(el.closest&&el.closest(\"button,a,[role='button']\"));"
            + "if(inter)s+=10;"
            + "var reject=false;"
            + "if(!explicit&&(fileOwn||hist||(fileNear&&!headerish)))reject=true;"
            + "if(hist&&!explicit)reject=true;"
            + "if(dup>=3&&!explicit&&!chrome(el))reject=true;"
            + "if(tall&&!headerish&&!explicit)reject=true;"
            + "var ok=!reject&&(explicit||headerish||(kw&&(square||round))||(named&&round));"
            + "var tier=headerId?4:(explicit&&!hist?3:(explicit?2:1));"
            + "var conf=tier>=3?'high':'low';"
            + "return{score:s,ok:ok,conf:conf,tier:tier};}"
            + "function visible(el,r){"
            + "if(r.width<14||r.height<14||r.width>950||r.height>1300)return false;"
            + "if(r.bottom<-40||r.right<0||r.top>innerHeight+240||r.left>innerWidth+80)return false;"
            + "var g=getComputedStyle(el);"
            + "return g.display!=='none'&&g.visibility!=='hidden'&&parseFloat(g.opacity)>0.05;}"
            + "function srcsetUrl(ss){var best='',bw=-1;"
            + "String(ss||'').split(',').forEach(function(part){"
            + "var bits=part.trim().split(/\\s+/);if(!bits[0])return;"
            + "var w=parseInt((bits[1]||'').replace(/[^0-9]/g,''),10)||0;"
            + "var v=w&&w<=1024?w:(w?1024-Math.min(900,w-1024):1);"
            + "if(v>bw){bw=v;best=bits[0];}});return best;}"
            + "function drawData(img,maxDim){"
            + "var sc=Math.min(1,maxDim/Math.max(img.naturalWidth||img.width,img.naturalHeight||img.height));"
            + "var c=document.createElement('canvas');"
            + "c.width=Math.max(1,Math.round((img.naturalWidth||img.width)*sc));"
            + "c.height=Math.max(1,Math.round((img.naturalHeight||img.height)*sc));"
            + "var x=c.getContext('2d');"
            + "x.drawImage(img,0,0,c.width,c.height);"
            + "var d=c.toDataURL('image/png');"
            + "if(d.length>750000){x.globalCompositeOperation='destination-over';"
            + "x.fillStyle='#ffffff';x.fillRect(0,0,c.width,c.height);"
            + "d=c.toDataURL('image/jpeg',0.88);}"
            + "return d;}"
            + "function canvasData(img){try{"
            + "if(!img.naturalWidth||!img.naturalHeight)return '';"
            + "var d=drawData(img,1024);"
            + "if(d.length>1900000)d=drawData(img,640);"
            + "return d.length<2400000?d:'';}catch(e){return '';}}"
            + "function pageFetch(url,conf){try{"
            + "if(window.__mgAvatarFetchUrl===url)return;"
            + "window.__mgAvatarFetchUrl=url;window.__mgAvatarData='';window.__mgAvatarConf=conf||'low';"
            + "fetch(url,{credentials:'include'}).then(function(r){"
            + "if(!r.ok)throw 0;return r.blob();}).then(function(b){"
            + "var u=URL.createObjectURL(b);var im=new Image();"
            + "im.onload=function(){try{window.__mgAvatarData=drawData(im,1024);}catch(e){}URL.revokeObjectURL(u);};"
            + "im.src=u;}).catch(function(){"
            + "window.__mgAvatarFetchUrl='';});}catch(e){}}"
            + "var allImgs=document.querySelectorAll('img');"
            + "var counts={};"
            + "allImgs.forEach(function(img){"
            + "var u=srcsetUrl(img.getAttribute('srcset'))||img.currentSrc||img.src||'';"
            + "if(u)counts[u]=(counts[u]||0)+1;});"
            + "allImgs.forEach(function(img){"
            + "var u=srcsetUrl(img.getAttribute('srcset'))||img.currentSrc||img.src||'';"
            + "img._mgDup=u?(counts[u]||0):0;});"
            + "var out=[];var seen={};var order=0;"
            + "function add(el,url,dataUrl){var r=el.getBoundingClientRect();"
            + "if(!visible(el,r))return;"
            + "var res=score(el,r,meta(el,url));"
            + "if(!res.ok||res.score<45)return;"
            + "var key=url||('data:'+(dataUrl||'').length);"
            + "var rank=res.tier*10000+res.score;"
            + "if(seen[key]&&seen[key]>=rank)return;"
            + "seen[key]=rank;"
            + "out.push({url:url||'',dataUrl:dataUrl||'',score:res.score,conf:res.conf,"
            + "tier:res.tier,idx:order++,natW:el.naturalWidth||0,natH:el.naturalHeight||0});}"
            + "allImgs.forEach(function(img){"
            + "var url=srcsetUrl(img.getAttribute('srcset'))||img.currentSrc||img.src||'';"
            + "if(img.naturalWidth&&img.naturalHeight){"
            + "var ar=img.naturalWidth/img.naturalHeight;"
            + "if(ar<0.25||ar>2.5)return;}"
            + "add(img,url,canvasData(img));});"
            + "document.querySelectorAll('video[poster]').forEach(function(v){"
            + "add(v,v.getAttribute('poster')||'','');});"
            + "document.querySelectorAll('svg image').forEach(function(im){"
            + "add(im,im.getAttribute('href')||im.getAttribute('xlink:href')||'','');});"
            + "document.querySelectorAll('div,span,button,a,li,figure,header,nav,aside')"
            + ".forEach(function(el){"
            + "var bg=getComputedStyle(el).backgroundImage||'';"
            + "var m=bg.match(/url\\([\"']?([^\"')]+)[\"']?\\)/);"
            + "if(m)add(el,m[1],'');});"
            + "out.sort(function(a,b){return b.tier-a.tier||b.score-a.score||(b.natW*b.natH)-(a.natW*a.natH)||b.idx-a.idx;});"
            + "out=out.slice(0,8);"
            + "for(var i=0;i<out.length;i++){"
            + "if(out[i].conf==='high'&&!out[i].dataUrl&&out[i].url){"
            + "pageFetch(out[i].url,out[i].conf);break;}}"
            + "return JSON.stringify(out);"
            + "}catch(e){return '[]';}})()";

    /**
     * Circular avatar badge: the synced account avatar when known,
     * otherwise a red letter fallback. Registered badges update in
     * place when a rescan finds a changed avatar.
     */
    static final class AvatarBadge extends FrameLayout {
        private final ImageView image;
        private final TextView fallback;
        private final int ringColor;

        AvatarBadge(Context context, int sizePx, String letter,
                    int accentColor) {
            super(context);
            ringColor = accentColor;
            fallback = new TextView(context);
            fallback.setText(letter);
            fallback.setTextColor(Color.WHITE);
            fallback.setTypeface(Typeface.create("sans-serif-medium",
                    Typeface.NORMAL));
            fallback.setTextSize(sizePx * 0.42f
                    / context.getResources().getDisplayMetrics().density);
            fallback.setGravity(Gravity.CENTER);
            GradientDrawable bg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{Color.rgb(Color.red(accentColor) * 2 / 3,
                            Color.green(accentColor) * 2 / 3,
                            Color.blue(accentColor) * 2 / 3),
                            accentColor});
            bg.setShape(GradientDrawable.OVAL);
            bg.setStroke(Math.max(1, sizePx / 24),
                    Color.argb(190, Color.red(accentColor),
                            Color.green(accentColor),
                            Color.blue(accentColor)));
            fallback.setBackground(bg);
            addView(fallback, new LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

            image = new ImageView(context);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setVisibility(GONE);
            image.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setOval(0, 0, view.getWidth(),
                            view.getHeight());
                }
            });
            image.setClipToOutline(true);
            addView(image, new LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            setLayoutParams(new LayoutParams(sizePx, sizePx));
        }

        void applyAvatar(Bitmap bmp) {
            if (bmp != null) {
                image.setImageBitmap(bmp);
                image.setVisibility(VISIBLE);
                fallback.setVisibility(GONE);
            } else {
                image.setVisibility(GONE);
                fallback.setVisibility(VISIBLE);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            // Thin accent ring over the circular photo.
            if (image.getVisibility() == VISIBLE) {
                Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
                ring.setStyle(Paint.Style.STROKE);
                ring.setStrokeWidth(Math.max(1f, getWidth() / 24f));
                ring.setColor(Color.argb(200, Color.red(ringColor),
                        Color.green(ringColor),
                        Color.blue(ringColor)));
                float inset = ring.getStrokeWidth() / 2f;
                canvas.drawOval(new RectF(inset, inset,
                        getWidth() - inset, getHeight() - inset), ring);
            }
        }
    }
}
