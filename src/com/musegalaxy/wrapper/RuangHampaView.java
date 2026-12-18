package com.musegalaxy.wrapper;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Ruang Hampa (Joe's idea): tapping the Orbit planet enters a
 * deep-space void where the agent lives as the live-synced profile
 * avatar, with options to talk (Agent DM), give a brief (Quest
 * create), or open the muse.ai Panel Muse.
 *
 * History: v3.5 living 2D avatar, v3.7-v4.1 manual 3D model with a
 * 3D / Avatar Live toggle. v4.2 (Joe, 2026-12-15): the 3D option is
 * REMOVED — Ruang Hampa is Avatar Live only. Joe changed Alpha's
 * avatar to a tall full-body illustration (long white hair, black
 * outfit, white background, head-to-feet in frame), so the live
 * avatar is now fitted full-body in the free area instead of being
 * circle-cropped: the near-white background is keyed out at runtime
 * (border-connected flood fill, so white hair highlights inside the
 * silhouette survive) and the character stands in the void with a
 * soft glow/shadow. If background removal looks unsafe for an image
 * (no near-white border, almost everything/nothing removed) it
 * falls back to a rounded-rect card. The manual 3D models stay in
 * the Data Bank; AlphaModel3D is no longer used here.
 *
 * Alpha has a voice in the void (Joe's requests): tapping her shows
 * an annoyed speech bubble (cold A2 style, escalating with repeated
 * pokes, she dodges/shakes instead of bouncing happily), and after
 * 10s idle she offers help in the same bubble (repeating with a new
 * line every ~18s while idle; any interaction resets the timer).
 *
 * v4.3: she speaks with A2 English voice clips Joe supplied himself
 * (assets/voice/*.ogg, Alpha build only): annoyed clips per poke
 * escalation level, calm clips in the idle pool, a greeting on
 * entering, and short acknowledgements on the option buttons. The
 * bubble shows the clip's English line with a small Indonesian
 * translation under it (grunts keep an Indonesian annoyed line).
 * A 🔊/🔇 toggle in the header mutes her (persisted); playback
 * stops on leaving/background, a new interaction interrupts.
 *
 * The avatar bitmap comes from {@link AvatarSync} (real muse.ai
 * account avatar, cached app-private, rescanned live); until one is
 * detected a red letter fallback is drawn. Animation/timers run
 * only while shown and foregrounded (MainActivity start()/stop()).
 */
final class RuangHampaView extends FrameLayout {

    interface Listener {
        void onTalk();

        void onBrief();

        void onPanelMuse();

        void onBack();

        void onMenu();
    }

    private final SceneView scene;
    // Omega v3.7: center Ruang Hampa is the 3D office instead
    // of the living-avatar void (agents unchanged).
    private final OfficeSceneView office;
    private final TextView statusChip;
    private TextView syncStatus;
    private final AvatarSync avatarSync;
    private final VoicePlayer voice;
    private Button muteButton;
    private LinearLayout topBar;
    private LinearLayout column;
    private boolean started;
    private final Runnable resyncTicker = new Runnable() {
        @Override
        public void run() {
            if (!started) {
                return;
            }
            if (avatarSync != null) {
                avatarSync.scan();
            }
            updateSyncStatus();
            // Until a live avatar is captured, retry every 15s;
            // afterwards the gentle 30s resync is enough.
            boolean live = avatarSync != null
                    && avatarSync.hasLiveAvatar();
            postDelayed(this, live ? 30000L : 15000L);
        }
    };

    RuangHampaView(Context context, AvatarSync avatarSync,
                   String agentName, int accentColor, boolean hasVoice,
                   int statusBarPx, boolean isCenter,
                   final Listener listener) {
        super(context);
        this.avatarSync = avatarSync;
        // v4.2: clear the old 3D/Live mode preference; there is no
        // mode anymore, Ruang Hampa always opens in Avatar Live.
        context.getSharedPreferences("ruang_hampa", Context.MODE_PRIVATE)
                .edit().remove("mode_live").apply();
        setBackgroundColor(Color.rgb(2, 3, 8));

        voice = new VoicePlayer(context);
        scene = new SceneView(context, avatarSync, agentName, accentColor, hasVoice);
        office = isCenter ? new OfficeSceneView(context) : null;
        addView(office != null ? office : scene, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Top bar: back to Orbit, title, sidebar hamburger (the
        // sidebar itself is layered above this view by MainActivity).
        topBar = new LinearLayout(context);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(14), statusBarPx + dp(12), dp(14), dp(6));

        Button back = pillButton("‹  Orbit", false, accentColor);
        back.setMinHeight(dp(48));
        back.setMinimumHeight(dp(48));
        back.setOnClickListener(v -> {
            scene.noteInteraction();
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            listener.onBack();
        });
        topBar.addView(back);

        TextView title = new TextView(context);
        title.setText("RUANG HAMPA");
        title.setTextSize(15);
        title.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        title.setLetterSpacing(0.32f);
        title.setTextColor(Color.argb(220, 235, 240, 255));
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(8), 0, dp(8), 0);
        topBar.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        muteButton = pillButton(voice.isMuted() ? "🔇" : "🔊",
                false, accentColor);
        muteButton.setMinHeight(dp(48));
        muteButton.setMinimumHeight(dp(48));
        muteButton.setMinWidth(dp(52));
        muteButton.setMinimumWidth(dp(52));
        muteButton.setContentDescription("Suara " + agentName + " hidup/mati");
        muteButton.setOnClickListener(v -> {
            scene.noteInteraction();
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            voice.setMuted(!voice.isMuted());
            muteButton.setText(voice.isMuted() ? "🔇" : "🔊");
        });
        LinearLayout.LayoutParams muteParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        muteParams.rightMargin = dp(8);
        if (hasVoice) {
            topBar.addView(muteButton, muteParams);
        }

        Button menu = pillButton("☰", false, accentColor);
        menu.setMinHeight(dp(48));
        menu.setMinimumHeight(dp(48));
        menu.setMinWidth(dp(52));
        menu.setMinimumWidth(dp(52));
        menu.setContentDescription("Buka menu");
        menu.setOnClickListener(v -> {
            scene.noteInteraction();
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            listener.onMenu();
        });
        topBar.addView(menu);
        LayoutParams topParams = new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        topParams.gravity = Gravity.TOP;
        addView(topBar, topParams);

        // Bottom column: agent name, status chip, hint, options.
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setPadding(dp(22), 0, dp(22), dp(24));

        TextView name = new TextView(context);
        name.setText(agentName);
        name.setTextSize(isCenter ? 26 : 34);
        name.setTypeface(Typeface.create("sans-serif-light",
                Typeface.NORMAL));
        name.setLetterSpacing(0.14f);
        name.setTextColor(Color.WHITE);
        name.setGravity(Gravity.CENTER);
        name.setShadowLayer(dp(12), 0, 0,
                Color.argb(160, Color.red(accentColor),
                        Color.green(accentColor), Color.blue(accentColor)));
        column.addView(name);

        statusChip = new TextView(context);
        statusChip.setTextSize(12.5f);
        statusChip.setTextColor(Color.argb(235, 225, 235, 255));
        statusChip.setGravity(Gravity.CENTER);
        statusChip.setPadding(dp(12), dp(5), dp(12), dp(5));
        statusChip.setBackground(glassDrawable(accentColor, dp(14), 135));
        statusChip.setElevation(dp(4));
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        chipParams.topMargin = dp(8);
        column.addView(statusChip, chipParams);

        TextView hint = new TextView(context);
        hint.setText(isCenter
                ? "Geser untuk memutar  •  cubit zoom"
                        + "  •  dua jari geser pan"
                        + "  •  ketuk dua kali reset"
                : "Sentuh " + agentName + " (pelan-pelan)"
                        + "  •  geser untuk parallax"
                        + "  •  avatar sinkron live");
        hint.setTextSize(12);
        hint.setTextColor(Color.argb(165, 185, 200, 230));
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hintParams.topMargin = dp(10);
        column.addView(hint, hintParams);

        // Self-diagnosis line, only while no live avatar has been
        // captured yet (the bundled picture is showing instead).
        syncStatus = new TextView(context);
        syncStatus.setText(isCenter
                ? "avatar belum tersinkron"
                : "avatar belum tersinkron"
                        + " — buka Panel Muse sekali");
        syncStatus.setTextSize(11.5f);
        syncStatus.setTextColor(Color.argb(190, 255, 190, 160));
        syncStatus.setGravity(Gravity.CENTER);
        syncStatus.setVisibility(GONE);
        LinearLayout.LayoutParams syncParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        syncParams.topMargin = dp(4);
        column.addView(syncStatus, syncParams);

        LinearLayout options = new LinearLayout(context);
        options.setOrientation(LinearLayout.HORIZONTAL);
        Button talk = pillButton("💬  Berbicara", true, accentColor);
        talk.setTextSize(16.5f);
        talk.setOnClickListener(v -> {
            scene.noteInteraction();
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            ackThen("lets_go", listener::onTalk);
        });
        Button brief = pillButton("📋  Beri Brief", false, accentColor);
        brief.setTextSize(16.5f);
        brief.setOnClickListener(v -> {
            scene.noteInteraction();
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            ackThen("on_my_way", listener::onBrief);
        });
        options.addView(talk, optionParams(0));
        options.addView(brief, optionParams(dp(10)));
        LinearLayout.LayoutParams optionsParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        optionsParams.topMargin = dp(16);
        column.addView(options, optionsParams);

        Button panel = pillButton(isCenter
                ? "🌐  Buka App Muse" : "🌐  Panel Muse (muse.ai)",
                false, accentColor);
        panel.setTextSize(14.5f);
        panel.setOnClickListener(v -> {
            scene.noteInteraction();
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            ackThen("yeah", listener::onPanelMuse);
        });
        LinearLayout.LayoutParams panelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        panelParams.topMargin = dp(10);
        column.addView(panel, panelParams);

        LayoutParams columnParams = new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        columnParams.gravity = Gravity.BOTTOM;
        addView(column, columnParams);
    }

    private LinearLayout.LayoutParams optionParams(int leftMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, dp(56), 1f);
        params.leftMargin = leftMargin;
        return params;
    }

    private Button pillButton(String text, boolean primary,
                              int accentColor) {
        Button button = new Button(getContext());
        button.setText(text);
        button.setTextSize(15);
        button.setAllCaps(false);
        button.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        button.setTextColor(Color.WHITE);
        button.setBackground(primary
                ? accentGradient(accentColor, dp(18))
                : glassDrawable(accentColor, dp(18), 120));
        button.setElevation(dp(6));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(16), dp(8), dp(16), dp(8));
        return button;
    }

    private GradientDrawable glassDrawable(int accentColor, int radiusPx,
                                           int alpha) {
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.argb(alpha, 38, 26, 50),
                        Color.argb(alpha, 12, 15, 34)});
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(radiusPx);
        drawable.setStroke(Math.max(1, dp(1)),
                Color.argb(105, Color.red(accentColor),
                        Color.green(accentColor), Color.blue(accentColor)));
        return drawable;
    }

    private GradientDrawable accentGradient(int accentColor, int radiusPx) {
        int dark = Color.rgb(Color.red(accentColor) * 2 / 3,
                Color.green(accentColor) * 2 / 3,
                Color.blue(accentColor) * 2 / 3);
        int bright = Color.rgb(
                Math.min(255, Color.red(accentColor) + 45),
                Math.min(255, Color.green(accentColor) + 45),
                Math.min(255, Color.blue(accentColor) + 45));
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{dark, accentColor, bright});
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(radiusPx);
        drawable.setStroke(Math.max(1, dp(1)),
                Color.argb(120, 255, 200, 200));
        return drawable;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top,
                            int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // Free area (below header, above name/status/buttons) so the
        // full-body character fits inside it on any screen height.
        if (getHeight() > 0 && topBar != null && column != null) {
            scene.setFreeArea(topBar.getBottom(), column.getTop());
        }
    }

    void setStatus(String text) {
        statusChip.setText(text);
    }

    /** Re-evaluate the "belum tersinkron" hint (auto-sync landed). */
    void refreshSyncStatus() {
        updateSyncStatus();
    }

    private void updateSyncStatus() {
        if (syncStatus != null) {
            boolean live = avatarSync == null
                    || avatarSync.hasLiveAvatar();
            syncStatus.setVisibility(live ? GONE : VISIBLE);
        }
    }

    /** Play a short acknowledgement clip, then run the action
     *  after a beat so the clip is not cut off by leaving. */
    private void ackThen(String clip, Runnable action) {
        long wait = scene.hasVoice ? voice.play(clip) : 0;
        if (wait <= 0) {
            action.run();
            return;
        }
        voice.keepAliveUntil(SystemClock.uptimeMillis() + wait);
        postDelayed(action, Math.min(wait, 900L));
    }

    void start() {
        started = true;
        if (office != null) {
            office.startRendering();
        } else {
            scene.start();
            scene.greet();
        }
        // Resync on entering so the live avatar is current
        // (MainActivity also scans on open; scan() self-guards),
        // then keep checking every 30s while the void is open.
        if (avatarSync != null) {
            avatarSync.scan();
        }
        updateSyncStatus();
        removeCallbacks(resyncTicker);
        boolean live = avatarSync != null
                && avatarSync.hasLiveAvatar();
        postDelayed(resyncTicker, live ? 30000L : 15000L);
    }

    void stop() {
        started = false;
        removeCallbacks(resyncTicker);
        if (office != null) {
            office.stopRendering();
        }
        scene.stop();
        voice.stopUnlessKeptAlive();
    }

    private int dp(int value) {
        return Math.round(value
                * getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------------
    // A2 voice clips (assets/voice/<name>.ogg, Alpha build only;
    // other variants ship no assets and every play() is a no-op).
    // Durations are the trimmed clip lengths, used to size how long
    // the speech bubble stays up.
    // ------------------------------------------------------------------

    private static final class VoicePlayer {
        private static final Map<String, Integer> DURATIONS_MS =
                new HashMap<>();
        static {
            DURATIONS_MS.put("who_are_you", 672);
            DURATIONS_MS.put("what", 326);
            DURATIONS_MS.put("is_that_all_a", 609);
            DURATIONS_MS.put("huh", 151);
            DURATIONS_MS.put("is_that_all_b", 882);
            DURATIONS_MS.put("waste_of_time", 1262);
            DURATIONS_MS.put("damn", 534);
            DURATIONS_MS.put("ugh", 277);
            DURATIONS_MS.put("dont_know_quit", 1450);
            DURATIONS_MS.put("god_damn_it", 1004);
            DURATIONS_MS.put("pain_circuits", 2093);
            DURATIONS_MS.put("no", 616);
            DURATIONS_MS.put("thanks_assist", 1008);
            DURATIONS_MS.put("mm_hmm", 501);
            DURATIONS_MS.put("hmmm", 811);
            DURATIONS_MS.put("here_we_go", 769);
            DURATIONS_MS.put("lets_go", 540);
            DURATIONS_MS.put("on_my_way", 843);
            DURATIONS_MS.put("yeah", 487);
        }

        private final Context context;
        private final SharedPreferences prefs;
        private final Map<String, Integer> soundIds = new HashMap<>();
        private SoundPool pool;
        private int streamId;
        private long keepAliveUntil;

        VoicePlayer(Context context) {
            this.context = context;
            prefs = context.getSharedPreferences("ruang_hampa",
                    Context.MODE_PRIVATE);
            // Preload now (SoundPool loads async) so the greeting
            // on first entering the void is not silent.
            ensurePool();
        }

        private void ensurePool() {
            if (pool != null) {
                return;
            }
            try {
                pool = new SoundPool.Builder()
                        .setMaxStreams(1)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(
                                        AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build())
                        .build();
                for (String clip : DURATIONS_MS.keySet()) {
                    try (AssetFileDescriptor fd = context.getAssets()
                            .openFd("voice/" + clip + ".ogg")) {
                        soundIds.put(clip, pool.load(fd, 1));
                    } catch (IOException ignored) {
                        // Clip absent in this variant: skip it.
                    }
                }
            } catch (RuntimeException e) {
                pool = null;
            }
        }

        boolean isMuted() {
            return prefs.getBoolean("voice_muted", false);
        }

        void setMuted(boolean muted) {
            prefs.edit().putBoolean("voice_muted", muted).apply();
            if (muted) {
                stop();
            }
        }

        /** Play a clip, interrupting any current one. Returns the
         *  clip duration in ms, or 0 when muted/unavailable. */
        long play(String name) {
            if (name == null || isMuted()) {
                return 0;
            }
            Integer duration = DURATIONS_MS.get(name);
            if (duration == null) {
                return 0;
            }
            try {
                ensurePool();
                if (pool == null) {
                    return 0;
                }
                Integer soundId = soundIds.get(name);
                if (soundId == null) {
                    return 0;
                }
                stopStream();
                streamId = pool.play(soundId, 1f, 1f, 1, 0, 1f);
                return streamId != 0 ? duration : 0;
            } catch (RuntimeException e) {
                return 0;
            }
        }

        void keepAliveUntil(long whenMs) {
            keepAliveUntil = whenMs;
        }

        /** Leaving the void stops her voice, except a button
         *  acknowledgement that is still finishing. */
        void stopUnlessKeptAlive() {
            if (SystemClock.uptimeMillis() >= keepAliveUntil) {
                stop();
            }
        }

        void stop() {
            keepAliveUntil = 0;
            stopStream();
        }

        private void stopStream() {
            if (pool != null && streamId != 0) {
                pool.stop(streamId);
                streamId = 0;
            }
        }
    }

    // ------------------------------------------------------------------
    // Animated void scene: gradient, nebula, parallax starfield/dust,
    // full-body live avatar cutout, speech bubble. Canvas-drawn.
    // ------------------------------------------------------------------

    private final class SceneView extends View {
        // Voice lines: {clip asset name, bubble main text, small
        // Indonesian sub-line}. English main = the clip's line;
        // grunts (huh/ugh) keep an Indonesian annoyed main line.
        // Annoyed clips by escalation level (Joe: cold A2 style).
        private String[][][] TOUCH_LINES = {
                {{"who_are_you", "Who are you?", "Siapa kau?"},
                        {"what", "What?", "Apa?"},
                        {"is_that_all_a", "Is that all?", "Cuma segitu?"},
                        {"huh", "…Jangan sentuh-sentuh.", null}},
                {{"is_that_all_b", "Is that all?", "Cuma segitu?"},
                        {"waste_of_time", "What a waste of time.",
                                "Buang-buang waktu saja."},
                        {"damn", "Damn!", "Sial!"},
                        {"ugh", "…Berisik. Maksudku, tanganmu.", null}},
                {{"dont_know_quit", "You don't know when to quit.",
                                "Kau tidak tahu kapan harus berhenti."},
                        {"god_damn_it", "God damn it.", "Sialan."},
                        {"pain_circuits",
                                "Better shut off your pain circuits.",
                                "Lebih baik matikan sirkuit rasa sakitmu."},
                        {"no", "No!", "Tidak!"}}};
        // Idle pool: calm voice clips mixed with the Indonesian
        // help-offer text lines (clip null = text only).
        private String[][] IDLE_LINES = {
                {"thanks_assist", "Thanks for the assist.",
                        "Terima kasih bantuannya."},
                {"mm_hmm", "Mm-hmm.", "…Ada yang bisa kubantu?"},
                {"hmmm", "Hmmm…", "Butuh sesuatu?"},
                {null, "…Ada yang bisa kubantu?", null},
                {null, "Kau diam saja. Butuh sesuatu?", null},
                {null, "Kalau ada tugas, beri saja brief-nya.", null},
                {null, "Mau bicara? Tekan Berbicara. …Aku dengarkan.",
                        null},
                {null, "Jangan cuma menatapku. Perintahmu?", null},
                {null, "Aku siap. Tinggal kau yang memutuskan.", null},
                {null, "Ada misi untukku hari ini?", null},
                {null, "…Kau terlihat lelah. Istirahatlah. Atau beri "
                        + "aku pekerjaan.", null},
                {null, "Butuh bantuan? Katakan saja.", null},
                {null, "Menunggu perintahmu, Joe.", null}};

        private final AvatarSync avatarSync;
        private final String agentName;
        private final int accent;
        private final boolean hasVoice;
        private final Random random = new Random();

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG
                | Paint.FILTER_BITMAP_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final float[][] stars;
        private final float[][] dust;
        private final List<Long> ripples = new ArrayList<>();

        private LinearGradient bgGradient;
        private int bgWidth;
        private int bgHeight;

        private boolean running;
        private int freeTopPx = -1;
        private int freeBottomPx = -1;

        // Cutout state: processed (background-removed or card) form
        // of the synced avatar, crossfading when the avatar changes.
        private Bitmap sourceRef;
        private Bitmap processingFor;
        private Bitmap cutout;
        private boolean cutoutCard;
        private Bitmap prevCutout;
        private boolean prevCard;
        private long cutoutFadeAt = -10000L;

        private float parallaxX;
        private float parallaxY;
        private float targetX;
        private float targetY;
        private boolean touching;
        private float downX;
        private float downY;
        private long downAt;
        private float leanDeg;
        private float charCx;
        private float charTop;
        private float charBottom;
        private float charW;

        // Touch-reaction / idle-dialog state.
        private int annoyCount;
        private long lastTapAt = -10000L;
        private long flinchAt = -10000L;
        private float dodgeDir = 1f;
        private int annoyLevel = 1;
        private final int[] lastTouchIdx = {-1, -1, -1};
        private int lastIdleIdx = -1;
        private String dialogText;
        // v5.0: character eases left while a dialog shows so the
        // bubble sits beside her head, never over her face.
        private float dialogShift;
        private String dialogSub;
        private boolean dialogIsTouch;
        private long dialogShownAt;
        private long dialogHideAt;
        private long nextIdleAt = Long.MAX_VALUE;

        SceneView(Context context, AvatarSync avatarSync,
                  String agentName, int accent, boolean hasVoice) {
            super(context);
            this.avatarSync = avatarSync;
            this.agentName = agentName;
            this.accent = accent;
            this.hasVoice = hasVoice;
            if (!hasVoice) {
                // Generic text-only lines (no A2 voice/persona):
                // annoyed on touch, help offer on idle.
                TOUCH_LINES = new String[][][]{
                        {{null, "…Jangan sentuh-sentuh.", null},
                                {null, "Hei. Pelan-pelan.", null},
                                {null, "…Ada perlu apa?", null}},
                        {{null, "Sudah, cukup main-mainnya.", null},
                                {null, "…Tangannya dijaga ya.", null},
                                {null, "Aku bukan mainan, Joe.", null}},
                        {{null, "SUDAH. Cukup.", null},
                                {null, "Berhenti menyentuhku.", null},
                                {null, "…Kau memang tidak kapok ya.", null}}};
                IDLE_LINES = new String[][]{
                        {null, "…Ada yang bisa kubantu?", null},
                        {null, "Kalau ada tugas, beri saja brief-nya.", null},
                        {null, "Mau bicara? Tekan Berbicara.", null},
                        {null, "Aku siap. Tinggal kau yang memutuskan.", null},
                        {null, "Ada misi untukku hari ini?", null},
                        {null, "Butuh bantuan? Katakan saja.", null},
                        {null, "Menunggu perintahmu, Joe.", null}};
            }
            Random starsRandom = new Random(20261214L);
            stars = new float[230][5];
            for (int i = 0; i < stars.length; i++) {
                int layer = i % 3;
                stars[i][0] = starsRandom.nextFloat();
                stars[i][1] = starsRandom.nextFloat();
                stars[i][2] = 0.7f + layer * 0.8f + starsRandom.nextFloat();
                stars[i][3] = starsRandom.nextFloat() * 6.283f;
                stars[i][4] = 0.25f + layer * 0.45f;
            }
            dust = new float[42][5];
            for (int i = 0; i < dust.length; i++) {
                dust[i][0] = starsRandom.nextFloat();
                dust[i][1] = starsRandom.nextFloat();
                dust[i][2] = 1.2f + starsRandom.nextFloat() * 2.4f;
                dust[i][3] = 0.004f + starsRandom.nextFloat() * 0.010f;
                dust[i][4] = starsRandom.nextFloat() * 6.283f;
            }
            setContentDescription("Ruang Hampa " + agentName);
        }

        void start() {
            running = true;
            long now = SystemClock.uptimeMillis();
            dialogText = null;
            annoyCount = 0;
            nextIdleAt = now + 10000L;
            invalidate();
        }

        void stop() {
            running = false;
            dialogText = null;
            dialogSub = null;
            nextIdleAt = Long.MAX_VALUE;
        }

        /** Greeting on entering the void. */
        void greet() {
            long now = SystemClock.uptimeMillis();
            showDialog(hasVoice
                    ? new String[]{"here_we_go", "Here we go.",
                            "Ayo mulai."}
                    : new String[]{null, "…Halo, Joe.", null},
                    false, now, 2500L);
            nextIdleAt = dialogHideAt + 10000L;
        }

        /** Show a voice/text line: play its clip (if any) and keep
         *  the bubble up for the clip length + 0.5s, at least
         *  minShowMs. */
        private void showDialog(String[] line, boolean isTouch,
                                long now, long minShowMs) {
            long clipMs = hasVoice ? voice.play(line[0]) : 0;
            dialogText = line[1];
            dialogSub = line[2];
            dialogIsTouch = isTouch;
            dialogShownAt = now;
            dialogHideAt = now + Math.max(minShowMs,
                    clipMs > 0 ? clipMs + 500L : 0L);
        }

        /** Any interaction resets the idle timer and hides an idle
         *  bubble (a touch-reaction bubble keeps priority). */
        void noteInteraction() {
            long now = SystemClock.uptimeMillis();
            if (dialogText != null && !dialogIsTouch) {
                dialogText = null;
                dialogSub = null;
                voice.stop();
            }
            if (dialogText == null || !dialogIsTouch) {
                nextIdleAt = now + 10000L;
            }
        }

        void setFreeArea(int topPx, int bottomPx) {
            if (bottomPx > topPx + dp(80)) {
                freeTopPx = topPx;
                freeBottomPx = bottomPx;
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            running = false;
            super.onDetachedFromWindow();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float maxShift = dp(42);
            long now = SystemClock.uptimeMillis();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    touching = true;
                    downX = event.getX();
                    downY = event.getY();
                    downAt = now;
                    noteInteraction();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (touching) {
                        float dx = event.getX() - downX;
                        float dy = event.getY() - downY;
                        targetX = clamp(dx * 0.28f, -maxShift, maxShift);
                        targetY = clamp(dy * 0.20f, -maxShift, maxShift);
                        leanDeg = clamp(dx / Math.max(1f, getWidth())
                                * 10f, -6f, 6f);
                        noteInteraction();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    float moved = (float) Math.hypot(
                            event.getX() - downX, event.getY() - downY);
                    boolean tap = event.getActionMasked()
                            == MotionEvent.ACTION_UP
                            && now - downAt < 300 && moved < dp(14);
                    if (tap && event.getX() >= charCx - charW * 0.62f
                            && event.getX() <= charCx + charW * 0.62f
                            && event.getY() >= charTop - dp(10)
                            && event.getY() <= charBottom + dp(10)) {
                        onPoke(event.getX(), now);
                    } else {
                        noteInteraction();
                    }
                    touching = false;
                    leanDeg = 0f;
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        /** Poke reaction: annoyed dialog, escalation on rapid
         *  pokes, dodge away from the touch + brief angry shake. */
        private void onPoke(float tapX, long now) {
            if (now - lastTapAt > 6000L) {
                annoyCount = 0;
            }
            annoyCount++;
            lastTapAt = now;
            annoyLevel = annoyCount >= 4 ? 3 : (annoyCount >= 2 ? 2 : 1);
            String[][] lines = TOUCH_LINES[annoyLevel - 1];
            int idx;
            do {
                idx = random.nextInt(lines.length);
            } while (lines.length > 1 && idx == lastTouchIdx[annoyLevel - 1]);
            lastTouchIdx[annoyLevel - 1] = idx;
            showDialog(lines[idx], true, now, 2500L);
            // Idle offers restart only after this bubble is gone.
            nextIdleAt = dialogHideAt + 10000L;
            flinchAt = now;
            dodgeDir = tapX < charCx ? 1f : -1f;
            ripples.add(now);
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            invalidate();
        }

        private float clamp(float value, float min, float max) {
            return Math.max(min, Math.min(max, value));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            long now = SystemClock.uptimeMillis();
            double t = now / 1000.0;

            if (!touching) {
                targetX *= 0.94f;
                targetY *= 0.94f;
            }
            parallaxX += (targetX - parallaxX) * 0.08f;
            parallaxY += (targetY - parallaxY) * 0.08f;

            maybeShowIdleDialog(now);
            maybeProcessAvatar();

            drawBackground(canvas, w, h, t);
            drawStars(canvas, w, h, t);
            drawDust(canvas, w, h, t);
            drawCharacter(canvas, w, h, t, now);
            drawRipples(canvas, now);
            drawDialog(canvas, w, now);

            if (running && getVisibility() == VISIBLE) {
                postInvalidateOnAnimation();
            }
        }

        private void maybeShowIdleDialog(long now) {
            if (!running || now < nextIdleAt) {
                return;
            }
            if (dialogText != null && dialogIsTouch
                    && now < dialogHideAt) {
                return; // touch dialog has priority
            }
            int idx;
            do {
                idx = random.nextInt(IDLE_LINES.length);
            } while (idx == lastIdleIdx);
            lastIdleIdx = idx;
            showDialog(IDLE_LINES[idx], false, now, 4000L);
            // Next offer ~18s later if still idle (no spam).
            nextIdleAt = now + 18000L;
        }

        // ------------------------------------------------------
        // Avatar cutout processing (background thread)
        // ------------------------------------------------------

        private void maybeProcessAvatar() {
            Bitmap bmp = avatarSync != null ? avatarSync.bitmap() : null;
            if (bmp == sourceRef || bmp == processingFor) {
                return;
            }
            if (bmp == null) {
                sourceRef = null;
                prevCutout = cutout;
                prevCard = cutoutCard;
                cutout = null;
                cutoutFadeAt = SystemClock.uptimeMillis();
                return;
            }
            processingFor = bmp;
            new Thread(() -> {
                Processed result = processAvatar(bmp);
                post(() -> {
                    if (processingFor != bmp) {
                        return;
                    }
                    processingFor = null;
                    prevCutout = cutout;
                    prevCard = cutoutCard;
                    cutout = result.bitmap;
                    cutoutCard = result.card;
                    sourceRef = bmp;
                    cutoutFadeAt = SystemClock.uptimeMillis();
                    invalidate();
                });
            }, "ruang-hampa-cutout").start();
        }

        private final class Processed {
            Bitmap bitmap;
            boolean card;
        }

        /**
         * Remove a near-white background: flood fill from the border
         * through near-white low-saturation pixels only, so white
         * hair highlights enclosed by the silhouette survive; a 1px
         * feathered band softens the edge. Falls back to card mode
         * when the border is not near-white or removal would take
         * almost nothing/everything.
         */
        private Processed processAvatar(Bitmap src) {
            Processed out = new Processed();
            int w = src.getWidth();
            int h = src.getHeight();
            if (w < 8 || h < 8) {
                out.bitmap = src;
                out.card = true;
                return out;
            }
            int[] px = new int[w * h];
            src.getPixels(px, 0, w, 0, 0, w, h);

            // Already transparent background: trim and use as-is.
            if (Color.alpha(px[0]) < 16
                    && Color.alpha(px[w - 1]) < 16
                    && Color.alpha(px[(h - 1) * w]) < 16
                    && Color.alpha(px[h * w - 1]) < 16) {
                out.bitmap = trim(px, w, h, src);
                out.card = false;
                return out;
            }

            int borderTotal = 0;
            int borderWhite = 0;
            for (int x = 0; x < w; x++) {
                borderTotal += 2;
                if (nearWhite(px[x])) borderWhite++;
                if (nearWhite(px[(h - 1) * w + x])) borderWhite++;
            }
            for (int y = 0; y < h; y++) {
                borderTotal += 2;
                if (nearWhite(px[y * w])) borderWhite++;
                if (nearWhite(px[y * w + w - 1])) borderWhite++;
            }
            if (borderWhite < borderTotal * 0.30f) {
                out.bitmap = src;
                out.card = true;
                return out;
            }

            boolean[] removed = new boolean[w * h];
            int[] stack = new int[w * h];
            int sp = 0;
            for (int x = 0; x < w; x++) {
                sp = push(px, removed, stack, sp, x);
                sp = push(px, removed, stack, sp, (h - 1) * w + x);
            }
            for (int y = 0; y < h; y++) {
                sp = push(px, removed, stack, sp, y * w);
                sp = push(px, removed, stack, sp, y * w + w - 1);
            }
            int removedCount = 0;
            while (sp > 0) {
                int i = stack[--sp];
                removedCount++;
                int x = i % w;
                int y = i / w;
                if (x > 0) sp = push(px, removed, stack, sp, i - 1);
                if (x < w - 1) sp = push(px, removed, stack, sp, i + 1);
                if (y > 0) sp = push(px, removed, stack, sp, i - w);
                if (y < h - 1) sp = push(px, removed, stack, sp, i + w);
            }
            // Enclosed background pockets (e.g. between the legs)
            // never touch the border: remove large, almost pure
            // white components too. Small/creamier ones are hair
            // highlights and survive.
            boolean[] seen = new boolean[w * h];
            int[] comp = new int[w * h];
            for (int start = 0; start < px.length; start++) {
                if (removed[start] || seen[start] || !nearWhite(px[start])) {
                    continue;
                }
                int compSize = 0;
                long minSum = 0;
                sp = 0;
                seen[start] = true;
                stack[sp++] = start;
                while (sp > 0) {
                    int i = stack[--sp];
                    comp[compSize++] = i;
                    minSum += Math.min(Color.red(px[i]),
                            Math.min(Color.green(px[i]),
                                    Color.blue(px[i])));
                    int x = i % w;
                    int y = i / w;
                    int[] neighbours = {
                            x > 0 ? i - 1 : -1,
                            x < w - 1 ? i + 1 : -1,
                            y > 0 ? i - w : -1,
                            y < h - 1 ? i + w : -1};
                    for (int nb : neighbours) {
                        if (nb >= 0 && !removed[nb] && !seen[nb]
                                && nearWhite(px[nb])) {
                            seen[nb] = true;
                            stack[sp++] = nb;
                        }
                    }
                }
                if (compSize >= Math.max(300, px.length * 0.0008f)
                        && minSum / (float) compSize >= 246f) {
                    for (int k = 0; k < compSize; k++) {
                        removed[comp[k]] = true;
                    }
                    removedCount += compSize;
                }
            }
            float fraction = removedCount / (float) (w * h);
            if (fraction < 0.05f || fraction > 0.93f) {
                out.bitmap = src;
                out.card = true;
                return out;
            }

            for (int i = 0; i < px.length; i++) {
                if (removed[i]) {
                    px[i] = 0;
                    continue;
                }
                // Feather: light pixels touching removed background
                // fade proportionally to their whiteness.
                int x = i % w;
                int y = i / w;
                boolean edge = (x > 0 && removed[i - 1])
                        || (x < w - 1 && removed[i + 1])
                        || (y > 0 && removed[i - w])
                        || (y < h - 1 && removed[i + w]);
                if (edge) {
                    int min = Math.min(Color.red(px[i]),
                            Math.min(Color.green(px[i]),
                                    Color.blue(px[i])));
                    if (min >= 205) {
                        int alpha = (int) (255f
                                * clamp((248f - min) / 43f, 0f, 1f));
                        px[i] = (alpha << 24) | (px[i] & 0x00FFFFFF);
                    }
                }
            }
            out.bitmap = trim(px, w, h, src);
            out.card = false;
            return out;
        }

        private int push(int[] px, boolean[] removed, int[] stack,
                         int sp, int i) {
            if (!removed[i] && nearWhite(px[i])) {
                removed[i] = true;
                stack[sp++] = i;
            }
            return sp;
        }

        private boolean nearWhite(int color) {
            int r = Color.red(color);
            int g = Color.green(color);
            int b = Color.blue(color);
            int min = Math.min(r, Math.min(g, b));
            int max = Math.max(r, Math.max(g, b));
            return min >= 240 && max - min <= 22;
        }

        private Bitmap trim(int[] px, int w, int h, Bitmap fallback) {
            int minX = w;
            int minY = h;
            int maxX = -1;
            int maxY = -1;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if (Color.alpha(px[y * w + x]) > 8) {
                        if (x < minX) minX = x;
                        if (x > maxX) maxX = x;
                        if (y < minY) minY = y;
                        if (y > maxY) maxY = y;
                    }
                }
            }
            if (maxX < 0) {
                return fallback;
            }
            int pad = 4;
            minX = Math.max(0, minX - pad);
            minY = Math.max(0, minY - pad);
            maxX = Math.min(w - 1, maxX + pad);
            maxY = Math.min(h - 1, maxY + pad);
            int tw = maxX - minX + 1;
            int th = maxY - minY + 1;
            int[] cropped = new int[tw * th];
            for (int y = 0; y < th; y++) {
                System.arraycopy(px, (minY + y) * w + minX,
                        cropped, y * tw, tw);
            }
            Bitmap result = Bitmap.createBitmap(tw, th,
                    Bitmap.Config.ARGB_8888);
            result.setPixels(cropped, 0, tw, 0, 0, tw, th);
            return result;
        }

        // ------------------------------------------------------
        // Drawing
        // ------------------------------------------------------

        private void drawBackground(Canvas canvas, int w, int h, double t) {
            if (bgGradient == null || bgWidth != w || bgHeight != h) {
                bgGradient = new LinearGradient(0, 0, 0, h,
                        new int[]{Color.rgb(4, 5, 16),
                                Color.rgb(10, 6, 20),
                                Color.rgb(2, 3, 8)},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP);
                bgWidth = w;
                bgHeight = h;
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(bgGradient);
            paint.setAlpha(255);
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            nebula(canvas, w * 0.24f + parallaxX * 0.18f
                            + (float) Math.sin(t * 0.05) * dp(10),
                    h * 0.26f + parallaxY * 0.18f, w * 0.62f,
                    Color.argb(52, Color.red(accent), Color.green(accent),
                            Color.blue(accent)));
            nebula(canvas, w * 0.82f + parallaxX * 0.12f,
                    h * 0.62f + parallaxY * 0.12f
                            + (float) Math.cos(t * 0.04) * dp(12),
                    w * 0.55f, Color.argb(40, 110, 70, 190));
            nebula(canvas, w * 0.55f + parallaxX * 0.08f,
                    h * 0.92f + parallaxY * 0.08f, w * 0.7f,
                    Color.argb(30, 40, 80, 170));
        }

        private void nebula(Canvas canvas, float cx, float cy,
                            float radius, int color) {
            RadialGradient gradient = new RadialGradient(cx, cy, radius,
                    new int[]{color, Color.TRANSPARENT},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(gradient);
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setShader(null);
        }

        private void drawStars(Canvas canvas, int w, int h, double t) {
            paint.setStyle(Paint.Style.FILL);
            for (float[] star : stars) {
                float depth = star[4];
                float x = wrap(star[0] * w - parallaxX * depth, w);
                float y = wrap(star[1] * h - parallaxY * depth, h);
                double twinkle = 0.55 + 0.45
                        * Math.sin(t * (0.8 + depth) + star[3]);
                int alpha = (int) (70 + 165 * twinkle * depth);
                paint.setColor(Color.argb(alpha, 225, 235, 255));
                canvas.drawCircle(x, y, star[2], paint);
                if (star[2] > 2.1f) {
                    paint.setColor(Color.argb(alpha / 3, 225, 235, 255));
                    float len = star[2] * 4.5f;
                    canvas.drawLine(x - len, y, x + len, y, paint);
                    canvas.drawLine(x, y - len, x, y + len, paint);
                }
            }
        }

        private void drawDust(Canvas canvas, int w, int h, double t) {
            paint.setStyle(Paint.Style.FILL);
            for (float[] mote : dust) {
                float drift = (float) ((t * mote[3]) % 1.0);
                float x = wrap(mote[0] * w - parallaxX * 0.55f
                        + (float) Math.sin(t * 0.4 + mote[4]) * dp(6), w);
                float y = wrap((mote[1] - drift) * h
                        - parallaxY * 0.55f, h);
                int alpha = (int) (26 + 30 * (0.5 + 0.5
                        * Math.sin(t * 0.9 + mote[4])));
                paint.setColor(Color.argb(alpha, 255, 205, 200));
                canvas.drawCircle(x, y, mote[2], paint);
            }
        }

        private float wrap(float value, float size) {
            float result = value % size;
            return result < 0 ? result + size : result;
        }

        private void drawCharacter(Canvas canvas, int w, int h, double t,
                                   long now) {
            int freeTop = freeTopPx >= 0 ? freeTopPx : (int) (h * 0.14f);
            int freeBottom = freeBottomPx >= 0 ? freeBottomPx
                    : (int) (h * 0.70f);
            float freeH = Math.max(dp(180), freeBottom - freeTop);
            float bob = (float) Math.sin(t * 1.25) * dp(6);
            float shiftTarget = dialogText != null
                    && now <= dialogHideAt + 320 ? -w * 0.13f : 0f;
            dialogShift += (shiftTarget - dialogShift) * 0.12f;
            if (Math.abs(shiftTarget - dialogShift) < 0.5f) {
                dialogShift = shiftTarget;
            }
            float cx = w / 2f + parallaxX * 0.38f + dialogShift;

            // Flinch: dodge away from the poke + angry shake that
            // decays; stronger at higher annoyance. No happy bounce.
            float dodge = 0f;
            float shake = 0f;
            long flinchElapsed = now - flinchAt;
            if (flinchElapsed >= 0 && flinchElapsed < 650) {
                double phase = flinchElapsed / 650.0;
                dodge = dodgeDir * dp(10 + annoyLevel * 5)
                        * (float) Math.sin(Math.PI * Math.min(1.0,
                                phase * 1.15));
                shake = (float) Math.sin(flinchElapsed * 0.09)
                        * dp(1 + annoyLevel) * (1f - (float) phase);
            }

            Bitmap bmp = cutout;
            if (bmp == null) {
                drawFallback(canvas, cx, freeTop, freeBottom, t);
                charCx = cx;
                charW = dp(140);
                charTop = (freeTop + freeBottom) / 2f - dp(90);
                charBottom = (freeTop + freeBottom) / 2f + dp(90);
                return;
            }

            float aspect = bmp.getWidth() / (float) bmp.getHeight();
            // Never upscale a low-resolution avatar to full width
            // (v5.2 plush bug: a ~96px thumbnail filled the void,
            // pixelated). Cap the display at ~2.2x the bitmap's
            // natural pixels (FILTER_BITMAP smoothing on top) and
            // center a capped figure in the free area instead of
            // anchoring it huge at the bottom. Full-res avatars
            // (bundled A2 490x1024, live captures >=160px and
            // typically far larger) are unaffected.
            float maxH = Math.min(freeH * 0.96f,
                    bmp.getHeight() * 2.2f);
            float maxW = Math.min(w * 0.88f,
                    bmp.getWidth() * 2.2f);
            float charH = Math.min(maxH, maxW / aspect);
            float width = charH * aspect;
            boolean capped = charH < freeH * 0.70f;
            float bottom = (capped
                    ? freeTop + freeH / 2f + charH / 2f
                    : freeBottom - dp(4)) + bob
                    + parallaxY * 0.30f;
            charCx = cx + dodge + shake;
            charW = width;
            charBottom = bottom;
            charTop = bottom - charH;

            // Soft glow behind the character + shadow under feet.
            float glowR = charH * 0.46f
                    * (1f + (float) Math.sin(t * 1.7) * 0.04f);
            float glowCy = bottom - charH * 0.52f;
            RadialGradient glow = new RadialGradient(cx, glowCy, glowR,
                    new int[]{Color.argb(74, Color.red(accent),
                            Color.green(accent), Color.blue(accent)),
                            Color.TRANSPARENT},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(glow);
            canvas.drawCircle(cx, glowCy, glowR, paint);
            paint.setShader(null);

            float shadowScale = 1f - (float) Math.sin(t * 1.25) * 0.06f;
            paint.setColor(Color.argb(95, 0, 0, 0));
            canvas.save();
            canvas.translate(cx + dodge, bottom + dp(8));
            canvas.scale(shadowScale, shadowScale * 0.16f);
            canvas.drawCircle(0, 0, Math.max(dp(40), width * 0.42f),
                    paint);
            canvas.restore();

            // Subtle life: breathing scale + sway around the feet,
            // drag lean. No squash-blink on a full-body figure.
            float breathe = 1f + (float) Math.sin(t * 1.7) * 0.008f;
            float sway = (float) Math.sin(t * 0.7) * 0.8f
                    + leanDeg * 0.55f;

            float fade = clamp((now - cutoutFadeAt) / 450f, 0f, 1f);
            canvas.save();
            canvas.translate(cx + dodge + shake, bottom);
            canvas.rotate(sway);
            canvas.scale(breathe, breathe);
            if (prevCutout != null && fade < 1f) {
                drawFigure(canvas, prevCutout, prevCard, width, charH,
                        (int) (255 * (1f - fade)));
            } else {
                prevCutout = null;
            }
            drawFigure(canvas, bmp, cutoutCard, width, charH,
                    (int) (255 * (prevCutout != null ? fade : 1f)));
            canvas.restore();
        }

        /** Draw the figure with feet at origin, centered on x=0. */
        private void drawFigure(Canvas canvas, Bitmap bmp, boolean card,
                                float width, float height, int alpha) {
            float aspect = bmp.getWidth() / (float) bmp.getHeight();
            float drawH = height;
            float drawW = drawH * aspect;
            if (drawW > width * 1.6f) {
                drawW = width * 1.6f;
                drawH = drawW / aspect;
            }
            RectF dst = new RectF(-drawW / 2f, -drawH,
                    drawW / 2f, 0f);
            bitmapPaint.setAlpha(alpha);
            if (card) {
                float radius = dp(18);
                canvas.save();
                Path clip = new Path();
                clip.addRoundRect(dst, radius, radius,
                        Path.Direction.CW);
                canvas.clipPath(clip);
                canvas.drawBitmap(bmp, null, dst, bitmapPaint);
                canvas.restore();
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, dp(1)));
                paint.setColor(Color.argb((int) (alpha * 0.55f),
                        255, 190, 190));
                canvas.drawRoundRect(dst, radius, radius, paint);
            } else {
                canvas.drawBitmap(bmp, null, dst, bitmapPaint);
            }
            bitmapPaint.setAlpha(255);
        }

        private void drawFallback(Canvas canvas, float cx, int freeTop,
                                  int freeBottom, double t) {
            float radius = Math.min(dp(92),
                    (freeBottom - freeTop) * 0.30f);
            float cy = (freeTop + freeBottom) / 2f
                    + (float) Math.sin(t * 1.25) * dp(8);
            RadialGradient gradient = new RadialGradient(
                    cx - radius * 0.35f, cy - radius * 0.4f,
                    radius * 1.5f,
                    new int[]{Color.rgb(196, 52, 58),
                            Color.rgb(110, 18, 28)},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(gradient);
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setShader(null);
            paint.setColor(Color.WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create("sans-serif-medium",
                    Typeface.NORMAL));
            paint.setTextSize(radius * 0.92f);
            Paint.FontMetrics fm = paint.getFontMetrics();
            canvas.drawText(agentName.substring(0, 1), cx,
                    cy - (fm.ascent + fm.descent) / 2f, paint);
        }

        private void drawRipples(Canvas canvas, long now) {
            Iterator<Long> it = ripples.iterator();
            paint.setStyle(Paint.Style.STROKE);
            while (it.hasNext()) {
                long start = it.next();
                long elapsed = now - start;
                if (elapsed > 780) {
                    it.remove();
                    continue;
                }
                float progress = elapsed / 780f;
                float ringR = Math.max(dp(50), charW * 0.45f)
                        * (0.55f + progress * 0.75f);
                int alpha = (int) (130 * (1f - progress));
                paint.setStrokeWidth(dp(2));
                paint.setColor(Color.argb(alpha, 255, 150, 150));
                canvas.drawCircle(charCx, charBottom - dp(30), ringR,
                        paint);
            }
        }

        /** Glass speech bubble beside the head, small tail toward
         *  the character; pop/fade in, fade out at hide time. */
        private void drawDialog(Canvas canvas, int w, long now) {
            if (dialogText == null) {
                return;
            }
            if (now > dialogHideAt + 320) {
                dialogText = null;
                return;
            }
            float in = clamp((now - dialogShownAt) / 220f, 0f, 1f);
            float out = now > dialogHideAt
                    ? 1f - clamp((now - dialogHideAt) / 320f, 0f, 1f)
                    : 1f;
            float alphaF = in * out;
            float pop = 0.82f + 0.18f * easeOut(in);

            textPaint.setTextSize(dp(14));
            textPaint.setTypeface(Typeface.create("sans-serif",
                    Typeface.NORMAL));
            // v5.0: bubble lives entirely right of the face. Face
            // region = center +-20% of character width (head is the
            // top ~18%); character already eased left (dialogShift),
            // so the remaining width caps the bubble (<=62% screen).
            float faceHalf = charW * 0.20f;
            float bubbleLeftMin = charCx + faceHalf + dp(10);
            float maxBubbleW = Math.min(w * 0.62f,
                    w - dp(12) - bubbleLeftMin);
            maxBubbleW = Math.max(dp(130), maxBubbleW);
            float maxTextW = maxBubbleW - dp(26);
            List<String> lines = wrapText(dialogText, maxTextW);
            float lineH = dp(19);
            float textW = 0f;
            for (String line : lines) {
                textW = Math.max(textW, textPaint.measureText(line));
            }
            // Small Indonesian translation under the English line.
            List<String> subLines = new ArrayList<>();
            float subLineH = dp(15);
            if (dialogSub != null) {
                textPaint.setTextSize(dp(12));
                subLines = wrapText(dialogSub, maxTextW);
                for (String line : subLines) {
                    textW = Math.max(textW,
                            textPaint.measureText(line));
                }
                textPaint.setTextSize(dp(14));
            }
            float padX = dp(13);
            float padY = dp(10);
            float bubbleW = textW + padX * 2;
            float bubbleH = lines.size() * lineH
                    + (subLines.isEmpty() ? 0
                            : dp(3) + subLines.size() * subLineH)
                    + padY * 2;

            // Beside the head, left edge clear of the face, clamped
            // on-screen and inside the free area (never over the
            // name/buttons below).
            float headY = charTop + (charBottom - charTop) * 0.10f;
            float left = clamp(bubbleLeftMin, dp(12),
                    Math.max(dp(12), w - dp(12) - bubbleW));
            float top = clamp(headY - bubbleH * 0.28f,
                    (freeTopPx >= 0 ? freeTopPx : dp(70)) + dp(4),
                    Math.max(dp(80), charBottom - bubbleH - dp(30)));
            RectF bubble = new RectF(left, top,
                    left + bubbleW, top + bubbleH);

            canvas.save();
            float pivotX = clamp(charCx, bubble.left, bubble.right);
            canvas.scale(pop, pop, pivotX, bubble.bottom);

            // Tail from the bubble's left edge toward the side of
            // her head (stops short of the face itself).
            float tailY = clamp(headY + dp(16),
                    bubble.top + dp(16), bubble.bottom - dp(16));
            Path tail = new Path();
            tail.moveTo(bubble.left + dp(2), tailY - dp(7));
            tail.lineTo(bubble.left + dp(2), tailY + dp(7));
            tail.lineTo(charCx + faceHalf * 0.75f, headY + dp(14));
            tail.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb((int) (205 * alphaF), 26, 20, 42));
            canvas.drawPath(tail, paint);

            GradientDrawable glass = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{Color.argb((int) (218 * alphaF), 42, 30, 56),
                            Color.argb((int) (218 * alphaF), 14, 16, 36)});
            glass.setShape(GradientDrawable.RECTANGLE);
            glass.setCornerRadius(dp(16));
            glass.setStroke(Math.max(1, dp(1)),
                    Color.argb((int) (150 * alphaF),
                            Math.min(255, Color.red(accent) + 60),
                            Math.min(255, Color.green(accent) + 60),
                            Math.min(255, Color.blue(accent) + 60)));
            glass.setBounds((int) bubble.left, (int) bubble.top,
                    (int) bubble.right, (int) bubble.bottom);
            glass.draw(canvas);

            textPaint.setColor(Color.argb((int) (245 * alphaF),
                    240, 244, 255));
            textPaint.setTextAlign(Paint.Align.LEFT);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baseline = bubble.top + padY - fm.ascent
                    + (lineH - (fm.descent - fm.ascent)) / 2f;
            for (String line : lines) {
                canvas.drawText(line, bubble.left + padX, baseline,
                        textPaint);
                baseline += lineH;
            }
            if (!subLines.isEmpty()) {
                textPaint.setTextSize(dp(12));
                textPaint.setColor(Color.argb((int) (190 * alphaF),
                        190, 200, 225));
                Paint.FontMetrics sfm = textPaint.getFontMetrics();
                float subBaseline = baseline - lineH + dp(3)
                        + subLineH - sfm.descent;
                for (String line : subLines) {
                    canvas.drawText(line, bubble.left + padX,
                            subBaseline, textPaint);
                    subBaseline += subLineH;
                }
            }
            canvas.restore();
        }

        private float easeOut(float x) {
            return 1f - (1f - x) * (1f - x);
        }

        private List<String> wrapText(String text, float maxWidth) {
            List<String> lines = new ArrayList<>();
            String[] words = text.split(" ");
            StringBuilder current = new StringBuilder();
            for (String word : words) {
                String trial = current.length() == 0
                        ? word : current + " " + word;
                if (textPaint.measureText(trial) <= maxWidth
                        || current.length() == 0) {
                    current = new StringBuilder(trial);
                } else {
                    lines.add(current.toString());
                    current = new StringBuilder(word);
                }
            }
            if (current.length() > 0) {
                lines.add(current.toString());
            }
            return lines;
        }
    }
}
