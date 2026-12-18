package com.musegalaxy.wrapper;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;

import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.List;

/**
 * Muse Galaxy separate-account APKs.
 *
 * Each variant (Omega, Alpha, Beta, Teta, Kuanta, Penta) is built from this
 * same source with a different applicationId / label / icon color, so Android
 * keeps a completely separate storage sandbox (cookies, DOM storage, login
 * session) per installed APK: one APK = one Muse account.
 *
 * Since v2 every variant adds a genuinely native shell around the session:
 * an interactive OpenGL ES 3D galaxy home screen (Orbit, with login
 * status/name/duration chips around the planet, plus a vertical
 * sidebar menu with Memory and Token diagnostic panels) centered on
 * that agent's own planet, and native menus/top bar. Omega is the
 * center of the galaxy: only its APK has the other five agents
 * orbiting as tappable orbs that launch their own APKs, a bottom menu
 * bar, and multi-session UI. Alpha/Beta/Teta/Kuanta/Penta are
 * single-agent, single-session APKs with a lone planet (no orbiting
 * planets, no orbit lines, no bottom bar, no session-count chip);
 * see {@link AgentConfig}. The
 * chat panel itself is still the muse.ai WebView session, because there is
 * no public API/SDK into a Muse account's agent, memory, or tools; this app
 * does not scrape or inject into muse.ai or use any private API.
 *
 * Alpha v3.0 adds native online panels (Agent DM / Quest /
 * Data Bank, see {@link SpacePanels}) against Joe's Muse Galaxy sync
 * server. Alpha v3.1 removes the Chat (Muse Talk room) menu — the
 * room belongs in the Omega center APK later; agent APKs keep only
 * the private Agent chat — and upgrades the Orbit planet shading.
 * Alpha v3.5 adds Ruang Hampa (stage 1): tapping the Orbit planet
 * enters a deep-space void where Alpha lives as an animated 2D
 * avatar (float/breathe/sway/blink-squash, tap bounce, drag
 * parallax) with Berbicara (Agent DM), Beri Brief (Quest create),
 * and Panel Muse (muse.ai) options; see {@link RuangHampaView}.
 * server, authenticated with a scoped Alpha token that build.sh
 * generates into the Alpha build only (other variants embed no token).
 * The embedded token is extractable from the APK by design trade-off:
 * it is scoped to Alpha's data and rotatable server-side.
 *
 * No proxy/VPN, no credential handling: the user logs in on muse.ai itself,
 * exactly like in a browser.
 */
public class MainActivity extends Activity {

    private static final String START_URL = "https://muse.ai/";
    private static final int FILE_CHOOSER_REQUEST = 1001;

    // This APK's own agent (central planet), resolved from the package
    // name. Only Omega (the center) also has the other five agents as
    // orbiting orbs; tapping an orb launches that agent's own separate
    // APK. Agent APKs get an empty orb list (lone planet).
    private AgentConfig selfConfig;
    private List<AgentConfig> orbConfigs;

    private boolean nativeShell = true; // native galaxy shell, all variants
    private String appLabel = "Omega";

    private FrameLayout root;
    private FrameLayout homeContainer;
    private GalaxyView galaxyView;
    private View scrim;
    private FrameLayout sidebar;
    private LinearLayout memoryPanel;
    private LinearLayout tokenPanel;
    private TextView chipStatus;
    private TextView chipName;
    private TextView chipSession;
    private TextView chipDuration;
    private TextView sidebarStatus;
    private LinearLayout memoryContent;
    private ProgressBar memoryBar;
    private LinearLayout tokenContent;
    private ProgressBar tokenBar;
    private TextView tokenStatus;
    private Button tokenReadButton;
    // Automatic token read (v5.0): hidden second WebView sharing the
    // logged-in muse.ai cookies opens Settings > Penggunaan in the
    // background (like Muse Galaxy Windows) so Joe never has to open
    // Pengaturan manually. The visible WebView is never navigated.
    private WebView tokenWebView;
    private boolean tokenReading;
    private boolean tokenManualRead;
    private long tokenReadDeadlineMs;
    private int tokenStep;
    private String tokenReadError = "";
    // v5.5/v3.1 token-read robustness: visible stage, hard 25s
    // watchdog, generation guard against stale callbacks, and a
    // plain diagnostic from the last collect (dialog/login/none).
    private String tokenStage = "";
    private int tokenReadSeq;
    private String tokenLastDiag = "";
    private View sidebarOrbitButton;
    private View sidebarMuseTalkButton;
    private View sidebarAgentButton;
    private View sidebarQuestButton;
    private View sidebarDatabankButton;
    private View sidebarMemoryButton;
    private View sidebarTokenButton;
    private Button hamburgerButton;
    // Orbit-only overlay views (title, hint). The
    // chips/hamburger above join them in
    // updateOrbitOverlayVisibility(): they must never bleed over
    // Ruang Hampa / panels (v3.6 fix — their elevation drew them
    // above the void despite z-order).
    private LinearLayout orbitTitleBlock;
    private TextView orbitHint;
    private View panelScrim;
    private SpacePanels spacePanels;
    private AvatarSync avatarSync;
    // Automatic avatar sync (v5.2, Joe: "bikin jadi auto sinkron
    // dong"): hidden WebView sharing the logged-in muse.ai
    // cookies loads the muse.ai home in the background and the
    // avatar scanner reads the current identity avatar from it,
    // so Joe never has to open Panel Muse / Ruang Hampa for the
    // avatar to sync. Nothing is clicked in the hidden view and
    // the visible WebView is never navigated.
    private WebView avatarWebView;
    private boolean avatarAutoRunning;
    private long avatarAutoLastMs;
    private RuangHampaView ruangHampa;
    private View sidebarRuangButton;
    private View sidebarPanelButton;
    private boolean ruangOpen;
    private boolean returnToRuang;
    private LinearLayout chatContainer;
    private FrameLayout webContainer;
    private WebView webView;
    private ProgressBar progressBar;
    private LinearLayout errorView;
    private TextView errorText;
    private ValueCallback<Uri[]> filePathCallback;

    private boolean chatOpen;
    private boolean sidebarOpen;
    private String openPanel; // null, "memory", or "token"
    private String currentSection = "orbit";

    // Locally persisted orbit status (per APK): current login start,
    // last read account name and token diagnostics (plus a session
    // counter in the Omega center APK only). Nothing is sent anywhere.
    private SharedPreferences prefs;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable durationTicker = new Runnable() {
        @Override
        public void run() {
            updateStatusChips();
            uiHandler.postDelayed(this, 30000);
        }
    };
    // Live avatar sync (Alpha v3.3; auto-sync v5.2): rescan the
    // visible muse.ai page every 15s until a live avatar is
    // captured, then every 30s, while foregrounded; unchanged
    // avatars short-circuit by source URL/hash, changed ones
    // update Ruang Hampa/header/bubbles/sidebar in place. Each
    // tick also offers the hidden-WebView auto-sync, internally
    // throttled (60s while unsynced, 5min once synced), so the
    // avatar stays current even if Joe never opens Panel Muse.
    private final Runnable avatarTicker = new Runnable() {
        @Override
        public void run() {
            if (avatarSync != null) {
                avatarSync.scan();
                autoSyncAvatar(false);
            }
            boolean live = avatarSync != null
                    && avatarSync.hasLiveAvatar();
            uiHandler.postDelayed(this, live ? 30000 : 15000);
        }
    };
    private final Runnable memoryTicker = new Runnable() {
        @Override
        public void run() {
            if ("memory".equals(openPanel)) {
                refreshMemoryPanel();
                uiHandler.postDelayed(this, 2000);
            }
        }
    };
    // Token auto-read every 15 minutes while foregrounded (v5.0).
    private final Runnable tokenTicker = new Runnable() {
        @Override
        public void run() {
            readTokenDiagnostics(false);
            uiHandler.postDelayed(this, 15 * 60 * 1000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        selfConfig = AgentConfig.forPackage(getPackageName());
        // Omega v3.0: only Alpha/Beta/Gamma orbit Omega (Joe).
        orbConfigs = selfConfig.isCenter()
                ? AgentConfig.orbitAgents() : new ArrayList<AgentConfig>();
        appLabel = selfConfig.name;

        prefs = getSharedPreferences("orbit_status", MODE_PRIVATE);
        if (selfConfig.isCenter()) {
            // Multi-session counting lives in the Omega center APK only;
            // Alpha-Penta are single-session and show no session UI.
            prefs.edit()
                    .putInt("session_count",
                            prefs.getInt("session_count", 0) + 1)
                    .apply();
        }
        try {
            CharSequence label = getPackageManager()
                    .getApplicationLabel(getApplicationInfo());
            if (label != null) {
                appLabel = label.toString();
            }
        } catch (Exception ignored) {
            // Keep default label.
        }

        root = new FrameLayout(this);
        root.setBackgroundColor(nativeShell ? Color.rgb(3, 4, 9) : Color.WHITE);

        buildChatContainer();
        if (hasOnlinePanels()) {
            avatarSync = new AvatarSync(this, webView, selfConfig);
        }
        root.addView(chatContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        if (nativeShell) {
            buildHomeContainer();
            root.addView(homeContainer, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            chatContainer.setVisibility(View.GONE);
            chatOpen = false;
            applyDarkSystemBars();
            if (hasOnlinePanels()) {
                spacePanels = new SpacePanels(this, avatarSync, selfConfig, () -> {
                    spacePanels.hide();
                    currentSection = "orbit";
                    refreshSidebarActive();
                    updateOrbitOverlayVisibility();
                }, statusBarHeight());
                spacePanels.setOnOpenAgent(this::openAgentBySuffix);
                root.addView(spacePanels.getView(),
                        new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT));
            }
        } else {
            chatOpen = true;
        }

        setContentView(root);

        configureWebView(webView);
        webView.setWebViewClient(new WrapperWebViewClient());
        webView.setWebChromeClient(new WrapperWebChromeClient());
        webView.setDownloadListener(new WrapperDownloadListener());

        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    this::handleBack);
        }

        // Preload the session behind the native home screen so entering the
        // chat feels instant; cookies/session persist per APK as in v1.
        if (savedInstanceState != null && webView.restoreState(savedInstanceState) != null) {
            // Restored previous page/history.
        } else {
            webView.loadUrl(START_URL);
        }
        uiHandler.post(durationTicker);
        if (avatarSync != null) {
            // New live avatar landed: clear the "belum tersinkron"
            // hint (Ruang Hampa swaps the figure itself with a
            // crossfade via its per-frame avatar check).
            avatarSync.setOnChange(() -> {
                if (ruangHampa != null) {
                    ruangHampa.refreshSyncStatus();
                }
            });
            // Auto-sync on app start (hidden WebView; no manual
            // Panel Muse visit needed) + periodic foreground
            // recheck via avatarTicker.
            uiHandler.postDelayed(() -> autoSyncAvatar(true), 3000);
            uiHandler.postDelayed(avatarTicker, 15000);
        }
    }

    /**
     * Automatic avatar sync (v5.2): a hidden WebView sharing this
     * APK's logged-in muse.ai cookies loads the muse.ai home and
     * AvatarSync scans the current identity avatar from it.
     * Triggers: app start (forced), foreground/onResume, login
     * detection, entering Ruang Hampa / Agent, returning from
     * Panel Muse, and the avatarTicker periodic recheck.
     * Throttle: forced runs always go; unforced runs at most
     * every 60s while no live avatar is captured yet and every
     * 5 minutes once synced (change detection). Skipped while
     * logged out. Nothing is clicked in the hidden view (no
     * settings/purchase/logout controls are ever touched) and
     * the visible WebView is never navigated.
     */
    private void autoSyncAvatar(boolean force) {
        if (selfConfig.isCenter()) {
            // Omega v3.4: avatar pinned to the bundled NieR boss;
            // no hidden-WebView avatar scan (login/token untouched).
            return;
        }
        if (avatarSync == null || avatarAutoRunning) {
            return;
        }
        if (!"in".equals(prefs.getString("login_state", ""))) {
            return; // Login detection re-triggers once logged in.
        }
        long now = System.currentTimeMillis();
        long minGap = avatarSync.hasLiveAvatar()
                ? 5 * 60 * 1000L : 60 * 1000L;
        if (!force && avatarAutoLastMs > 0
                && now - avatarAutoLastMs < minGap) {
            return;
        }
        avatarAutoRunning = true;
        avatarAutoLastMs = now;
        destroyAvatarWebView();
        avatarWebView = new WebView(this);
        configureWebView(avatarWebView);
        avatarWebView.setVisibility(View.INVISIBLE);
        avatarWebView.setWebViewClient(new WebViewClient() {
            private boolean scanned;

            @Override
            public boolean shouldOverrideUrlLoading(WebView view,
                    WebResourceRequest request) {
                String scheme = request.getUrl().getScheme();
                return !("http".equals(scheme)
                        || "https".equals(scheme));
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (scanned || view != avatarWebView) {
                    return;
                }
                scanned = true;
                // Let the SPA settle, then scan the identity
                // avatar; retry once if the header was not ready.
                uiHandler.postDelayed(() -> scanAvatarHidden(0), 2500);
            }

            @Override
            public void onReceivedSslError(WebView view,
                    SslErrorHandler handler, SslError error) {
                handler.cancel();
                finishAvatarAutoSync();
            }
        });
        root.addView(avatarWebView, new FrameLayout.LayoutParams(
                dp(393), dp(800)));
        // Hard timeout: never leave the hidden view running.
        uiHandler.postDelayed(() -> {
            if (avatarAutoRunning) {
                finishAvatarAutoSync();
            }
        }, 30000);
        avatarWebView.loadUrl(START_URL);
    }

    private void scanAvatarHidden(int attempt) {
        if (!avatarAutoRunning || avatarWebView == null
                || avatarSync == null) {
            finishAvatarAutoSync();
            return;
        }
        avatarSync.scanIn(avatarWebView, found -> {
            if (found || attempt >= 1 || !avatarAutoRunning) {
                finishAvatarAutoSync();
            } else {
                uiHandler.postDelayed(
                        () -> scanAvatarHidden(attempt + 1), 3000);
            }
        });
    }

    private void finishAvatarAutoSync() {
        avatarAutoRunning = false;
        destroyAvatarWebView();
        if (ruangHampa != null) {
            ruangHampa.refreshSyncStatus();
        }
    }

    private void destroyAvatarWebView() {
        if (avatarWebView != null) {
            ViewGroup parent = (ViewGroup) avatarWebView.getParent();
            if (parent != null) {
                parent.removeView(avatarWebView);
            }
            avatarWebView.stopLoading();
            avatarWebView.destroy();
            avatarWebView = null;
        }
    }

    // ------------------------------------------------------------------
    // Native home screen (galaxy shell, centered on this agent)
    // ------------------------------------------------------------------

    private void buildHomeContainer() {
        homeContainer = new FrameLayout(this);
        homeContainer.setBackgroundColor(Color.rgb(3, 4, 9));

        galaxyView = new GalaxyView(this, selfConfig, orbConfigs);
        // Alpha v3.5: planet tap enters Ruang Hampa (living avatar
        // void); Panel Muse inside it keeps muse.ai reachable.
        // Other variants keep planet tap = muse.ai chat panel.
        galaxyView.setOnOrbTapListener(
                hasOnlinePanels() ? this::openRuangHampa : this::openChat);
        if (selfConfig.isCenter()) {
            galaxyView.setOnAgentOrbTapListener(this::openAgentApp);
            galaxyView.setOnAgentOrbLongPressListener(
                    this::showAgentStatusCard);
            refreshOrbInstalled();
        }
        homeContainer.addView(galaxyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // Title block.
        LinearLayout titleBlock = new LinearLayout(this);
        orbitTitleBlock = titleBlock;
        titleBlock.setOrientation(LinearLayout.VERTICAL);
        titleBlock.setGravity(Gravity.CENTER_HORIZONTAL);
        int statusBar = statusBarHeight();

        TextView title = new TextView(this);
        title.setText(appLabel);
        title.setTextSize(40);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setTextColor(Color.WHITE);
        title.setGravity(Gravity.CENTER);
        title.setLetterSpacing(0.18f);
        titleBlock.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("omega".equals(selfConfig.suffix)
                ? "Agent utama  •  Muse Galaxy"
                : "Agent " + appLabel + "  •  Muse Galaxy");
        subtitle.setTextSize(14);
        subtitle.setLetterSpacing(0.06f);
        subtitle.setTextColor(Color.argb(200, 190, 205, 235));
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(4);
        titleBlock.addView(subtitle, subtitleParams);

        FrameLayout.LayoutParams titleParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.gravity = Gravity.TOP;
        titleParams.topMargin = statusBar + dp(28);
        homeContainer.addView(titleBlock, titleParams);

        // Hamburger opens the vertical sidebar menu. It hides while
        // the sidebar is open so the two never overlap (v3.0 fix).
        Button hamburger = new Button(this);
        hamburgerButton = hamburger;
        hamburger.setText("\u2630");
        hamburger.setTextSize(20);
        hamburger.setTextColor(Color.WHITE);
        hamburger.setBackground(glassDrawable(dp(16), 130));
        hamburger.setElevation(dp(6));
        hamburger.setContentDescription("Buka menu");
        hamburger.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            toggleSidebar(true);
        });
        FrameLayout.LayoutParams hamburgerParams = new FrameLayout.LayoutParams(
                dp(52), dp(52));
        hamburgerParams.gravity = Gravity.TOP | Gravity.LEFT;
        hamburgerParams.topMargin = statusBar + dp(16);
        hamburgerParams.leftMargin = dp(16);
        homeContainer.addView(hamburger, hamburgerParams);

        // Status chips around the central planet: login status (top)
        // and account/agent name (bottom). Omega (center) also shows
        // the local session count (left) and login duration (right);
        // single-session agent APKs have no session chip, so their
        // login duration sits centered under the name chip instead.
        // Updated by updateStatusChips().
        chipStatus = statusChip();
        addChip(chipStatus, Gravity.CENTER, 0, -dp(168));
        chipName = statusChip();
        addChip(chipName, Gravity.CENTER, 0, dp(168));
        chipDuration = statusChip();
        addChip(chipDuration, Gravity.CENTER, 0, dp(204));

        // Hint at the bottom. Omega v3.4 (Joe): the bottom dock
        // (Obrolan/Orbit/Pusat) is removed entirely; navigation is
        // planet/orb tap + hamburger sidebar.
        TextView hint = new TextView(this);
        orbitHint = hint;
        hint.setText(selfConfig.isCenter()
                ? "Ketuk planet " + appLabel + " untuk Ruang Hampa\n"
                        + "ketuk orb Alpha/Beta/Gamma untuk membuka "
                        + "agentnya • tahan orb untuk status"
                : hasOnlinePanels()
                        ? "Geser untuk memutar galaxy  •  ketuk planet "
                                + appLabel + " untuk masuk Ruang Hampa\n"
                                + "Menu \u2630 untuk Agent "
                                + "\u2022 Quest \u2022 Data Bank"
                        : "Geser untuk memutar galaxy  •  ketuk planet "
                                + appLabel + " untuk obrolan\n"
                                + "Menu \u2630 untuk Orbit \u2022 Memory "
                                + "\u2022 Token");
        hint.setTextSize(12.5f);
        hint.setTextColor(Color.argb(170, 180, 195, 225));
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(24), 0, dp(24), 0);
        FrameLayout.LayoutParams hintParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hintParams.gravity = Gravity.BOTTOM;
        hintParams.bottomMargin = dp(28);
        homeContainer.addView(hint, hintParams);

        if (hasOnlinePanels()) {
            buildRuangHampa();
        }
        buildDiagnosticPanels();
        buildSidebar();
        updateStatusChips();
    }

    private TextView statusChip() {
        TextView chip = new TextView(this);
        chip.setTextSize(12);
        chip.setTextColor(Color.argb(230, 220, 232, 255));
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(10), dp(5), dp(10), dp(5));
        chip.setBackground(glassDrawable(dp(14), 135));
        chip.setElevation(dp(4));
        chip.setLetterSpacing(0.04f);
        return chip;
    }

    private void addChip(TextView chip, int gravity, int xOffset, int yOffset) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.gravity = gravity;
        homeContainer.addView(chip, params);
        chip.setTranslationX(xOffset);
        chip.setTranslationY(yOffset);
    }

    /**
     * Single source of truth for Orbit overlay visibility (v3.6).
     * The Orbit title/hint/hamburger/status chips show
     * ONLY on the plain Orbit planet view. They used to stay visible
     * over Ruang Hampa (Joe's screenshot: hamburger stacked on the
     * void's back button, "Sudah login" chip on the avatar, name/
     * duration chips duplicating the void's own status chip) because
     * their elevation draws them above later siblings regardless of
     * z-order. Same bleed would hit the Agent/Quest/Data Bank panels
     * and the floating Memory/Token cards, so every transition calls
     * this after updating its state flags.
     */
    private void updateOrbitOverlayVisibility() {
        boolean show = nativeShell && !ruangOpen && !chatOpen
                && !sidebarOpen && openPanel == null
                && (spacePanels == null || !spacePanels.isVisible());
        int visibility = show ? View.VISIBLE : View.GONE;
        if (orbitTitleBlock != null) {
            orbitTitleBlock.setVisibility(visibility);
        }
        if (orbitHint != null) {
            orbitHint.setVisibility(visibility);
        }
        if (hamburgerButton != null) {
            hamburgerButton.setVisibility(visibility);
        }
        if (chipStatus != null) {
            chipStatus.setVisibility(visibility);
        }
        if (chipName != null) {
            chipName.setVisibility(visibility);
        }
        if (chipDuration != null) {
            chipDuration.setVisibility(visibility);
        }
        if (chipSession != null) {
            chipSession.setVisibility(visibility);
        }
    }

    // ------------------------------------------------------------------
    // Vertical sidebar menu (Orbit / Memory / Token) + diagnostic panels
    // ------------------------------------------------------------------

    private int agentColor() {
        float[] c = selfConfig.orbColor;
        // Omega's orb color is near-black; use its rim color for accents.
        if ("omega".equals(selfConfig.suffix)) {
            c = selfConfig.planetRimColor;
        }
        return Color.rgb((int) (c[0] * 255), (int) (c[1] * 255),
                (int) (c[2] * 255));
    }

    /** Online panels: Alpha (v3.0+) and Beta (v5.2, same patch). */
    private boolean hasOnlinePanels() {
        return selfConfig.hasOnlinePanels();
    }

    private void buildSidebar() {
        // Scrim: tap outside the drawer to hide it.
        scrim = new View(this);
        scrim.setBackgroundColor(Color.argb(150, 0, 0, 0));
        // Above Orbit chips/hamburger/Ruang Hampa, below the drawer
        // (dp(16)) — elevation, not z-order, decides (v3.6).
        scrim.setElevation(dp(12));
        scrim.setVisibility(View.GONE);
        scrim.setOnClickListener(v -> toggleSidebar(false));
        homeContainer.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        sidebar = new FrameLayout(this);
        sidebar.setElevation(dp(16));
        sidebar.setVisibility(View.GONE);
        if (selfConfig.isCenter()) {
            // Omega v3.6: deep-space nebula backdrop behind the menu.
            sidebar.addView(new SidebarBackdrop(this),
                    new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
        }
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(18), statusBarHeight() + dp(16), dp(18),
                dp(16));
        if (!selfConfig.isCenter()) {
            menu.setBackground(sidebarDrawable());
        }
        sidebar.addView(menu, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        if (selfConfig.isCenter()) {
            buildCenterSidebar(menu);
        } else {
            buildAgentSidebar(menu);
        }

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                dp(280), ViewGroup.LayoutParams.MATCH_PARENT);
        params.gravity = Gravity.LEFT;
        homeContainer.addView(sidebar, params);
        refreshSidebarActive();
    }

    /**
     * Omega v3.6 eye-catching sidebar (Joe: "panel menunya dibikin
     * lebih eyecatching dong"): pinned NieR boss header with
     * silver-gold glow ring, login pill, team mini-stack, grouped
     * menu rows (ORBIT / TIM / SISTEM) with per-menu colored icon
     * chips, chevrons, bright gradient selected row, press-scale
     * feedback, version footer. Same 9 entries and navigation as
     * v3.5; agent APK sidebars are unchanged.
     */
    private void buildCenterSidebar(LinearLayout menu) {
        // Header: boss portrait + name/subtitle.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout portraitWrap = new FrameLayout(this);
        View glow = new View(this);
        GradientDrawable glowBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.argb(150, 232, 214, 170),
                        Color.argb(40, 120, 150, 255)});
        glowBg.setShape(GradientDrawable.OVAL);
        glow.setBackground(glowBg);
        portraitWrap.addView(glow, new FrameLayout.LayoutParams(
                dp(66), dp(66)));
        AvatarSync.AvatarBadge boss = TeamAvatars.badgeForSender(
                this, dp(58), "Omega");
        FrameLayout.LayoutParams bossParams = new FrameLayout.LayoutParams(
                dp(58), dp(58));
        bossParams.gravity = Gravity.CENTER;
        portraitWrap.addView(boss, bossParams);
        header.addView(portraitWrap, new LinearLayout.LayoutParams(
                dp(66), dp(66)));

        LinearLayout titleBlock = new LinearLayout(this);
        titleBlock.setOrientation(LinearLayout.VERTICAL);
        titleBlock.setPadding(dp(12), 0, 0, 0);
        TextView headerName = new TextView(this);
        headerName.setText("Omega");
        headerName.setTextSize(27);
        headerName.setTypeface(Typeface.create("sans-serif",
                Typeface.BOLD));
        headerName.setLetterSpacing(0.06f);
        headerName.setTextColor(Color.WHITE);
        titleBlock.addView(headerName);
        TextView subtitle = new TextView(this);
        subtitle.setText("Agent utama • Muse Galaxy");
        subtitle.setTextSize(12);
        subtitle.setTextColor(Color.argb(190, 190, 205, 235));
        titleBlock.addView(subtitle);
        header.addView(titleBlock);
        menu.addView(header);

        // Login status pill (text/color refreshed in
        // updateStatusChips).
        sidebarStatus = new TextView(this);
        sidebarStatus.setTextSize(12.5f);
        sidebarStatus.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        sidebarStatus.setTextColor(Color.rgb(134, 239, 172));
        sidebarStatus.setPadding(dp(12), dp(5), dp(12), dp(5));
        GradientDrawable pill = new GradientDrawable();
        pill.setShape(GradientDrawable.RECTANGLE);
        pill.setCornerRadius(dp(20));
        pill.setColor(Color.argb(46, 34, 197, 94));
        pill.setStroke(Math.max(1, dp(1)),
                Color.argb(120, 74, 222, 128));
        sidebarStatus.setBackground(pill);
        LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        pillParams.topMargin = dp(12);
        menu.addView(sidebarStatus, pillParams);

        // Team mini-stack under the header.
        LinearLayout teamRow = new LinearLayout(this);
        teamRow.setOrientation(LinearLayout.HORIZONTAL);
        teamRow.setGravity(Gravity.CENTER_VERTICAL);
        teamRow.addView(TeamAvatars.stack(this, dp(30), avatarSync));
        TextView teamLabel = new TextView(this);
        teamLabel.setText("  Alpha • Beta • Gamma");
        teamLabel.setTextSize(12);
        teamLabel.setTextColor(Color.argb(175, 190, 205, 235));
        teamRow.addView(teamLabel);
        LinearLayout.LayoutParams teamParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        teamParams.topMargin = dp(12);
        teamParams.bottomMargin = dp(4);
        menu.addView(teamRow, teamParams);

        // Scrollable grouped rows so short screens never clip.
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(0, dp(4), 0, dp(4));

        rows.addView(sidebarGroupHeader("ORBIT"));
        sidebarOrbitButton = centerSidebarItem("🪐", "Orbit", "orbit",
                Color.rgb(245, 196, 81));
        rows.addView(sidebarOrbitButton);
        sidebarRuangButton = centerSidebarItem("🌌", "Ruang Hampa",
                "ruang", Color.rgb(155, 123, 255));
        rows.addView(sidebarRuangButton);

        rows.addView(sidebarGroupHeader("TIM"));
        sidebarMuseTalkButton = centerSidebarItem("💬", "Muse Talk",
                "musetalk", Color.rgb(56, 189, 248));
        rows.addView(sidebarMuseTalkButton);
        sidebarAgentButton = centerSidebarItem("🤖", "Agent", "agent",
                Color.rgb(251, 113, 133));
        rows.addView(sidebarAgentButton);
        sidebarQuestButton = centerSidebarItem("🎯", "Quest", "quest",
                Color.rgb(251, 146, 60));
        rows.addView(sidebarQuestButton);
        sidebarDatabankButton = centerSidebarItem("🗄", "Data Bank",
                "databank", Color.rgb(45, 212, 191));
        rows.addView(sidebarDatabankButton);

        rows.addView(sidebarGroupHeader("SISTEM"));
        sidebarPanelButton = centerSidebarItem("🌐", "Buka App Muse",
                "panel", Color.rgb(96, 165, 250));
        rows.addView(sidebarPanelButton);
        sidebarMemoryButton = centerSidebarItem("💾", "Memory",
                "memory", Color.rgb(244, 114, 182));
        rows.addView(sidebarMemoryButton);
        sidebarTokenButton = centerSidebarItem("🎟", "Token", "token",
                Color.rgb(250, 204, 21));
        rows.addView(sidebarTokenButton);

        scroll.addView(rows, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        menu.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Footer: hint + version.
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(0, dp(8), 0, 0);
        TextView sidebarHint = new TextView(this);
        sidebarHint.setText("Ketuk di luar menu atau Back");
        sidebarHint.setTextSize(11);
        sidebarHint.setTextColor(Color.argb(140, 190, 205, 235));
        footer.addView(sidebarHint, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView version = new TextView(this);
        version.setText("Omega v3.7");
        version.setTextSize(11);
        version.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        version.setTextColor(Color.argb(190, 216, 196, 150));
        footer.addView(version);
        menu.addView(footer);
    }

    /** Tiny muted section header for the Omega sidebar groups. */
    private TextView sidebarGroupHeader(String text) {
        TextView header = new TextView(this);
        header.setText(text);
        header.setTextSize(11);
        header.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        header.setLetterSpacing(0.22f);
        header.setTextColor(Color.argb(165, 170, 190, 230));
        header.setPadding(dp(4), dp(12), 0, dp(6));
        return header;
    }

    /** Views of one Omega sidebar row, kept in the row's tag. */
    private static final class SidebarRow {
        TextView label;
        TextView chevron;
        int accent;
    }

    /**
     * One Omega v3.6 menu row: colored rounded icon chip, semibold
     * label, chevron, translucent background, press-scale feedback.
     * Selected styling is applied in styleSidebarItem.
     */
    private View centerSidebarItem(String icon, String label,
            final String section, int accent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), 0, dp(12), 0);
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(label);

        TextView chip = new TextView(this);
        chip.setText(icon);
        chip.setTextSize(17);
        chip.setGravity(Gravity.CENTER);
        GradientDrawable chipBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.argb(235,
                                Math.min(255, Color.red(accent) + 30),
                                Math.min(255, Color.green(accent) + 30),
                                Math.min(255, Color.blue(accent) + 30)),
                        Color.argb(215, Color.red(accent) * 3 / 5,
                                Color.green(accent) * 3 / 5,
                                Color.blue(accent) * 3 / 5)});
        chipBg.setShape(GradientDrawable.RECTANGLE);
        chipBg.setCornerRadius(dp(12));
        chipBg.setStroke(Math.max(1, dp(1)),
                Color.argb(150, 255, 255, 255));
        chip.setBackground(chipBg);
        row.addView(chip, new LinearLayout.LayoutParams(dp(38), dp(38)));

        TextView labelView = new TextView(this);
        labelView.setText(label);
        labelView.setTextSize(15.5f);
        labelView.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        labelView.setLetterSpacing(0.02f);
        labelView.setTextColor(Color.WHITE);
        labelView.setPadding(dp(12), 0, 0, 0);
        row.addView(labelView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(20);
        chevron.setTextColor(Color.argb(150, 200, 214, 245));
        row.addView(chevron);

        SidebarRow holder = new SidebarRow();
        holder.label = labelView;
        holder.chevron = chevron;
        holder.accent = accent;
        row.setTag(holder);

        row.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.98f).scaleY(0.98f)
                        .setDuration(80).start();
            } else if (event.getAction() == MotionEvent.ACTION_UP
                    || event.getAction() == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(120).start();
            }
            return false;
        });
        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            toggleSidebar(false);
            showSection(section);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        params.bottomMargin = dp(7);
        row.setLayoutParams(params);
        return row;
    }

    /**
     * Omega v3.6 sidebar backdrop: deep-space vertical gradient
     * (near-black violet to dark blue), subtle nebula glow blobs,
     * tiny deterministic stars, rounded right corners and a thin
     * silver-blue accent edge line.
     */
    private static final class SidebarBackdrop extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();

        SidebarBackdrop(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            float density = getResources().getDisplayMetrics().density;
            float radius = 28f * density;
            clip.reset();
            clip.moveTo(0, 0);
            clip.lineTo(w - radius, 0);
            clip.quadTo(w, 0, w, radius);
            clip.lineTo(w, h - radius);
            clip.quadTo(w, h, w - radius, h);
            clip.lineTo(0, h);
            clip.close();
            canvas.save();
            canvas.clipPath(clip);

            paint.setShader(new LinearGradient(0, 0, w * 0.35f, h,
                    new int[]{Color.rgb(24, 14, 44),
                            Color.rgb(13, 16, 40),
                            Color.rgb(6, 12, 34)},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);

            // Nebula glow blobs.
            blob(canvas, w * 0.85f, h * 0.10f, w * 0.95f,
                    Color.argb(88, 124, 92, 255));
            blob(canvas, w * 0.05f, h * 0.42f, w * 0.80f,
                    Color.argb(62, 56, 140, 248));
            blob(canvas, w * 0.90f, h * 0.78f, w * 0.85f,
                    Color.argb(52, 216, 170, 92));
            blob(canvas, w * 0.20f, h * 0.96f, w * 0.75f,
                    Color.argb(48, 45, 212, 191));

            // Tiny deterministic stars.
            paint.setShader(null);
            long seed = 0x5DEECE66DL;
            for (int i = 0; i < 90; i++) {
                seed = (seed * 25214903917L + 11L) & ((1L << 48) - 1);
                float x = (seed % 1000) / 1000f * w;
                seed = (seed * 25214903917L + 11L) & ((1L << 48) - 1);
                float y = (seed % 1000) / 1000f * h;
                seed = (seed * 25214903917L + 11L) & ((1L << 48) - 1);
                int alpha = 60 + (int) (seed % 140);
                paint.setColor(Color.argb(alpha, 220, 232, 255));
                float r = (seed % 3 == 0 ? 1.5f : 0.9f) * density;
                canvas.drawCircle(x, y, r, paint);
            }
            canvas.restore();

            // Thin accent edge line along the rounded right side.
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, density));
            paint.setColor(Color.argb(150, 150, 185, 255));
            Path edge = new Path();
            edge.moveTo(w - radius, density * 0.5f);
            edge.quadTo(w - density * 0.5f, density * 0.5f,
                    w - density * 0.5f, radius);
            edge.lineTo(w - density * 0.5f, h - radius);
            edge.quadTo(w - density * 0.5f, h - density * 0.5f,
                    w - radius, h - density * 0.5f);
            canvas.drawPath(edge, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void blob(Canvas canvas, float cx, float cy,
                float radius, int color) {
            paint.setShader(new RadialGradient(cx, cy, radius,
                    new int[]{color, Color.TRANSPARENT},
                    null, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setShader(null);
        }
    }

    /** Agent APK sidebar (unchanged pre-v3.6 layout). */
    private void buildAgentSidebar(LinearLayout menu) {
        // Header: agent color dot + name + login status.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        if (avatarSync != null) {
            // Live-synced account avatar (letter fallback until the
            // muse.ai session avatar is detected).
            AvatarSync.AvatarBadge badge = new AvatarSync.AvatarBadge(
                    this, dp(38), appLabel.substring(0, 1), agentColor());
            avatarSync.register(badge);
            header.addView(badge);
        } else {
            TextView dot = new TextView(this);
            dot.setText("●");
            dot.setTextSize(22);
            dot.setTextColor(agentColor());
            header.addView(dot);
        }
        TextView headerName = new TextView(this);
        headerName.setText("  " + appLabel);
        headerName.setTextSize(24);
        headerName.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        headerName.setLetterSpacing(0.1f);
        headerName.setTextColor(Color.WHITE);
        header.addView(headerName);
        menu.addView(header);

        sidebarStatus = new TextView(this);
        sidebarStatus.setTextSize(13);
        sidebarStatus.setTextColor(Color.argb(200, 190, 205, 235));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(4);
        statusParams.bottomMargin = dp(18);
        menu.addView(sidebarStatus, statusParams);

        // Alpha order (Joe, v3.1): Orbit, Agent, Quest, Data Bank,
        // Memory, Token. No Chat/Muse Talk room menu in Alpha: the
        // room belongs in the Omega center APK later; Alpha keeps
        // only the private Agent chat. Other agent APKs keep
        // Orbit/Memory/Token. No "Tutup menu" button: close via
        // tap-outside/Back.
        sidebarOrbitButton = sidebarItem("🪐  Orbit", "orbit");
        menu.addView(sidebarOrbitButton);
        if (hasOnlinePanels()) {
            sidebarRuangButton = sidebarItem("🌌  Ruang Hampa", "ruang");
            sidebarAgentButton = sidebarItem("🤖  Agent", "agent");
            sidebarQuestButton = sidebarItem("🎯  Quest", "quest");
            sidebarDatabankButton = sidebarItem("🗄  Data Bank",
                    "databank");
            sidebarPanelButton = sidebarItem("🌐  Panel Muse", "panel");
            menu.addView(sidebarRuangButton);
            menu.addView(sidebarAgentButton);
            menu.addView(sidebarQuestButton);
            menu.addView(sidebarDatabankButton);
            menu.addView(sidebarPanelButton);
        }
        sidebarMemoryButton = sidebarItem("💾  Memory", "memory");
        sidebarTokenButton = sidebarItem("🎟  Token", "token");
        menu.addView(sidebarMemoryButton);
        menu.addView(sidebarTokenButton);

        View spacer = new View(this);
        menu.addView(spacer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView sidebarHint = new TextView(this);
        sidebarHint.setText("Ketuk di luar menu atau Back untuk menutup");
        sidebarHint.setTextSize(11.5f);
        sidebarHint.setTextColor(Color.argb(150, 190, 205, 235));
        menu.addView(sidebarHint);
    }

    private Button sidebarItem(String text, final String section) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(16.5f);
        button.setAllCaps(false);
        button.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        button.setLetterSpacing(0.03f);
        button.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        button.setPadding(dp(18), 0, dp(18), 0);
        button.setElevation(dp(3));
        button.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            toggleSidebar(false);
            showSection(section);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                hasOnlinePanels() ? dp(48) : dp(56));
        params.bottomMargin = dp(9);
        button.setLayoutParams(params);
        return button;
    }

    private void refreshSidebarActive() {
        styleSidebarItem(sidebarOrbitButton, "orbit".equals(currentSection));
        styleSidebarItem(sidebarRuangButton, "ruang".equals(currentSection));
        styleSidebarItem(sidebarMuseTalkButton,
                "musetalk".equals(currentSection));
        styleSidebarItem(sidebarPanelButton, false);
        styleSidebarItem(sidebarAgentButton, "agent".equals(currentSection));
        styleSidebarItem(sidebarQuestButton, "quest".equals(currentSection));
        styleSidebarItem(sidebarDatabankButton,
                "databank".equals(currentSection));
        styleSidebarItem(sidebarMemoryButton, "memory".equals(currentSection));
        styleSidebarItem(sidebarTokenButton, "token".equals(currentSection));
    }

    private void styleSidebarItem(View item, boolean active) {
        if (item == null) {
            return;
        }
        if (item instanceof Button) {
            Button button = (Button) item;
            button.setTextColor(Color.WHITE);
            button.setBackground(active
                    ? accentGradient(dp(16))
                    : glassDrawable(dp(16), 95));
            return;
        }
        // Omega v3.6 custom row.
        SidebarRow holder = (SidebarRow) item.getTag();
        if (holder == null) {
            return;
        }
        if (active) {
            GradientDrawable bg = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{Color.rgb(238, 245, 255),
                            Color.rgb(168, 203, 255),
                            Color.rgb(110, 168, 254)});
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dp(16));
            bg.setStroke(Math.max(1, dp(1)),
                    Color.argb(220, 255, 255, 255));
            item.setBackground(bg);
            item.setElevation(dp(6));
            holder.label.setTextColor(Color.rgb(11, 18, 38));
            holder.chevron.setTextColor(Color.argb(190, 11, 18, 38));
        } else {
            GradientDrawable bg = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{Color.argb(44, 255, 255, 255),
                            Color.argb(20, 190, 210, 255)});
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dp(16));
            bg.setStroke(Math.max(1, dp(1)),
                    Color.argb(105, Color.red(holder.accent),
                            Color.green(holder.accent),
                            Color.blue(holder.accent)));
            item.setBackground(bg);
            item.setElevation(dp(2));
            holder.label.setTextColor(Color.WHITE);
            holder.chevron.setTextColor(Color.argb(150, 200, 214, 245));
        }
    }

    private void toggleSidebar(boolean open) {
        sidebarOpen = open;
        // Hamburger hides while the sidebar is open (v3.0), and the
        // whole Orbit overlay stays hidden if the sidebar was opened
        // from Ruang Hampa/a panel (v3.6) — the central manager
        // decides from the current state flags.
        updateOrbitOverlayVisibility();
        if (open) {
            updateStatusChips();
            scrim.setVisibility(View.VISIBLE);
            sidebar.setTranslationX(-dp(280));
            sidebar.setVisibility(View.VISIBLE);
            sidebar.animate().translationX(0f).setDuration(240).start();
        } else {
            scrim.setVisibility(View.GONE);
            sidebar.animate().translationX(-dp(280)).setDuration(200)
                    .withEndAction(() -> {
                        if (!sidebarOpen) {
                            sidebar.setVisibility(View.GONE);
                        }
                    }).start();
        }
    }

    // ------------------------------------------------------------------
    // Ruang Hampa (Alpha v3.5): living-avatar void, stage 1
    // ------------------------------------------------------------------

    private void buildRuangHampa() {
        ruangHampa = new RuangHampaView(this, avatarSync, appLabel,
                agentColor(), selfConfig.hasVoice(), statusBarHeight(),
                selfConfig.isCenter(),
                new RuangHampaView.Listener() {
                    @Override
                    public void onTalk() {
                        if (selfConfig.isCenter()) {
                            // Omega v3.2: Berbicara opens the
                            // official Muse app (fallback panel).
                            returnToRuang = true;
                            openOfficialMuseApp();
                        } else {
                            showSection("agent");
                        }
                    }

                    @Override
                    public void onBrief() {
                        hideRuangHampa();
                        closePanels();
                        currentSection = "quest";
                        refreshSidebarActive();
                        if (spacePanels != null) {
                            spacePanels.showQuestCreate();
                        }
                        updateOrbitOverlayVisibility();
                    }

                    @Override
                    public void onPanelMuse() {
                        returnToRuang = true;
                        openOfficialMuseApp();
                    }

                    @Override
                    public void onBack() {
                        showSection("orbit");
                    }

                    @Override
                    public void onMenu() {
                        toggleSidebar(true);
                    }
                });
        ruangHampa.setVisibility(View.GONE);
        // Belt-and-braces with updateOrbitOverlayVisibility(): the
        // void sits above the Orbit chips (dp(4)) and hamburger
        // (dp(6)) by elevation, below the sidebar scrim/drawer and
        // diagnostic cards, which must layer above it (v3.6).
        ruangHampa.setElevation(dp(7));
        // Added before the diagnostic panels and sidebar so both
        // layer above the void.
        homeContainer.addView(ruangHampa, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void openRuangHampa() {
        if (ruangHampa == null) {
            openChat();
            return;
        }
        // Flag first so every visibility update below already sees
        // the void as open and keeps the Orbit overlay hidden.
        ruangOpen = true;
        if (sidebarOpen) {
            toggleSidebar(false);
        }
        closePanels();
        if (spacePanels != null && spacePanels.isVisible()) {
            spacePanels.hide();
        }
        currentSection = "ruang";
        refreshSidebarActive();
        updateStatusChips();
        ruangHampa.setAlpha(0f);
        ruangHampa.setScaleX(1.04f);
        ruangHampa.setScaleY(1.04f);
        ruangHampa.setVisibility(View.VISIBLE);
        ruangHampa.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(320).start();
        updateOrbitOverlayVisibility();
        ruangHampa.start();
        if (galaxyView != null) {
            galaxyView.onPause(); // save battery inside the void
        }
        if (avatarSync != null) {
            avatarSync.scan();
            autoSyncAvatar(false);
        }
    }

    private void hideRuangHampa() {
        if (ruangHampa == null || !ruangOpen) {
            return;
        }
        ruangOpen = false;
        ruangHampa.stop();
        // Restore the Orbit overlay (unless the caller is heading
        // straight into a panel/chat, whose own update re-hides it
        // in the same frame).
        updateOrbitOverlayVisibility();
        ruangHampa.animate().alpha(0f).setDuration(200)
                .withEndAction(() -> {
                    if (!ruangOpen) {
                        ruangHampa.setVisibility(View.GONE);
                        ruangHampa.setAlpha(1f);
                    }
                }).start();
        if (galaxyView != null && !chatOpen) {
            galaxyView.onResume();
        }
    }

    /**
     * Switch the home section: orbit planet view, a floating
     * Memory/Token card, or (Alpha) a native online panel.
     */
    private void showSection(String section) {
        if ("ruang".equals(section)) {
            openRuangHampa();
            return;
        }
        if ("panel".equals(section)) {
            if (selfConfig.isCenter()) {
                // Omega v3.2: official Muse app; keep the current
                // view underneath so Back returns here. Fallback
                // (app missing) opens the internal panel instead.
                returnToRuang = ruangOpen;
                openOfficialMuseApp();
            } else {
                returnToRuang = false;
                hideRuangHampa();
                openChat();
            }
            return;
        }
        hideRuangHampa();
        currentSection = section;
        refreshSidebarActive();
        if ("agent".equals(section) || "musetalk".equals(section)
                || "quest".equals(section) || "databank".equals(section)) {
            closePanels();
            currentSection = section;
            refreshSidebarActive();
            if (spacePanels != null) {
                spacePanels.show(section);
            }
            if ("agent".equals(section) && avatarSync != null) {
                avatarSync.scan();
                autoSyncAvatar(false);
            }
            updateOrbitOverlayVisibility();
            return;
        }
        if (spacePanels != null && spacePanels.isVisible()) {
            spacePanels.hide();
        }
        if ("orbit".equals(section)) {
            closePanels();
            galaxyView.resetCamera();
        } else if ("memory".equals(section)) {
            openPanel(memoryPanel, "memory");
            currentSection = "memory";
            refreshSidebarActive();
            refreshMemoryPanel();
            uiHandler.removeCallbacks(memoryTicker);
            uiHandler.postDelayed(memoryTicker, 2000);
        } else if ("token".equals(section)) {
            openPanel(tokenPanel, "token");
            currentSection = "token";
            refreshSidebarActive();
            renderTokenPanel();
            // Auto-read on open when stale (>2 min); Baca ulang forces.
            if (System.currentTimeMillis()
                    - prefs.getLong("token_last_read_ms", 0L)
                    > 2 * 60 * 1000L) {
                readTokenDiagnostics(false, true);
            }
        }
        updateOrbitOverlayVisibility();
    }

    private void openPanel(LinearLayout panel, String name) {
        closePanels();
        openPanel = name;
        if (panelScrim != null) {
            panelScrim.setVisibility(View.VISIBLE);
        }
        panel.setAlpha(0f);
        panel.setScaleX(0.92f);
        panel.setScaleY(0.92f);
        panel.setTranslationY(dp(18));
        panel.setVisibility(View.VISIBLE);
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(240).start();
        updateOrbitOverlayVisibility();
    }

    private void closePanels() {
        openPanel = null;
        uiHandler.removeCallbacks(memoryTicker);
        if (panelScrim != null) {
            panelScrim.setVisibility(View.GONE);
        }
        if (memoryPanel != null) {
            memoryPanel.setVisibility(View.GONE);
        }
        if (tokenPanel != null) {
            tokenPanel.setVisibility(View.GONE);
        }
        if (!"orbit".equals(currentSection)) {
            currentSection = "orbit";
            refreshSidebarActive();
        }
        updateOrbitOverlayVisibility();
    }

    // ------------------------------------------------------------------
    // Diagnostic panels (Memory / Token) — v5.0 type system: spaced
    // caps eyebrow + big title, muted small labels, large bold accent
    // values, stat rows label-left/value-right, single-line buttons
    // that can never wrap/clip (Joe's final-revision screenshots).
    // ------------------------------------------------------------------

    private LinearLayout diagnosticPanel(String eyebrow, String title) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(22), dp(20), dp(22), dp(20));
        panel.setBackground(glassDrawable(dp(26), 238));
        panel.setElevation(dp(18));
        panel.setVisibility(View.GONE);

        TextView eye = new TextView(this);
        eye.setText(eyebrow);
        eye.setTextSize(11);
        eye.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        eye.setLetterSpacing(0.32f);
        eye.setTextColor(agentColor());
        panel.addView(eye);

        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextSize(24);
        heading.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        heading.setLetterSpacing(0.04f);
        heading.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams headParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        headParams.topMargin = dp(3);
        panel.addView(heading, headParams);

        View rule = new View(this);
        rule.setBackground(accentGradient(dp(2)));
        LinearLayout.LayoutParams ruleParams = new LinearLayout.LayoutParams(
                dp(56), dp(3));
        ruleParams.topMargin = dp(10);
        ruleParams.bottomMargin = dp(4);
        panel.addView(rule, ruleParams);
        return panel;
    }

    private Button panelButton(String text, boolean primary,
                               View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setSingleLine(true);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(10), 0, dp(10), 0);
        button.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        button.setTextColor(Color.WHITE);
        button.setBackground(primary
                ? accentGradient(dp(16)) : glassDrawable(dp(16), 120));
        button.setElevation(dp(3));
        button.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            listener.onClick(v);
        });
        return button;
    }

    /** Buttons in one row, equal weight, fixed height, no wrap. */
    private void addPanelButtonRow(LinearLayout panel, int topMarginDp,
                                   Button... buttons) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < buttons.length; i++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, dp(48), 1f);
            if (i > 0) {
                params.leftMargin = dp(8);
            }
            row.addView(buttons[i], params);
        }
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = dp(topMarginDp);
        panel.addView(row, rowParams);
    }

    private void addPanelToHome(LinearLayout panel) {
        // Floating card popping up over the Orbit planet (v3.0):
        // centered, dismissed by tap-outside (panelScrim) or Back.
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.CENTER;
        params.leftMargin = dp(20);
        params.rightMargin = dp(20);
        homeContainer.addView(panel, params);
    }

    private ProgressBar accentProgressBar() {
        ProgressBar bar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        GradientDrawable track = new GradientDrawable();
        track.setShape(GradientDrawable.RECTANGLE);
        track.setCornerRadius(dp(5));
        track.setColor(Color.argb(70, 150, 165, 200));
        GradientDrawable fill = accentGradient(dp(5));
        LayerDrawable layers = new LayerDrawable(new android.graphics
                .drawable.Drawable[]{track,
                new ClipDrawable(fill, Gravity.LEFT,
                        ClipDrawable.HORIZONTAL)});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        bar.setProgressDrawable(layers);
        return bar;
    }

    /** Hero value block: huge accent number + muted caption. */
    private void addHeroValue(LinearLayout parent, String value,
                              String caption) {
        TextView hero = new TextView(this);
        hero.setText(value);
        hero.setTextSize(40);
        hero.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        hero.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams heroParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        heroParams.topMargin = dp(8);
        parent.addView(hero, heroParams);
        TextView cap = new TextView(this);
        cap.setText(caption.toUpperCase(Locale.US));
        cap.setTextSize(10.5f);
        cap.setLetterSpacing(0.22f);
        cap.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        cap.setTextColor(Color.argb(200, 175, 192, 225));
        parent.addView(cap);
    }

    /** Stat row: muted label left, bold value right, hairline below. */
    private void addStatRow(LinearLayout parent, String label,
                            String value, boolean accentValue) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(7), 0, dp(7));
        TextView labelView = new TextView(this);
        labelView.setText(label);
        labelView.setTextSize(13);
        labelView.setTextColor(Color.argb(205, 185, 200, 230));
        row.addView(labelView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView valueView = new TextView(this);
        valueView.setText(value);
        valueView.setTextSize(14.5f);
        valueView.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        valueView.setTextColor(accentValue
                ? agentColor() : Color.WHITE);
        valueView.setGravity(Gravity.RIGHT);
        row.addView(valueView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        View hair = new View(this);
        hair.setBackgroundColor(Color.argb(36, 190, 205, 240));
        parent.addView(hair, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
    }

    private TextView panelNote(String text) {
        TextView note = new TextView(this);
        note.setText(text);
        note.setTextSize(12.5f);
        note.setTextColor(Color.argb(200, 195, 210, 238));
        note.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        note.setLayoutParams(params);
        return note;
    }

    private void buildDiagnosticPanels() {
        // Tap-outside scrim for the floating Memory/Token cards.
        panelScrim = new View(this);
        panelScrim.setBackgroundColor(Color.argb(140, 0, 0, 0));
        // Above Orbit chips/hamburger/Ruang Hampa, below the
        // floating cards (dp(18)) and sidebar drawer (dp(16)) —
        // elevation, not z-order, decides (v3.6).
        panelScrim.setElevation(dp(12));
        panelScrim.setVisibility(View.GONE);
        panelScrim.setOnClickListener(v -> showSection("orbit"));
        homeContainer.addView(panelScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // Memory panel.
        memoryPanel = diagnosticPanel("DIAGNOSTIK PERANGKAT", "Memory");
        memoryContent = new LinearLayout(this);
        memoryContent.setOrientation(LinearLayout.VERTICAL);
        memoryPanel.addView(memoryContent);
        memoryBar = accentProgressBar();
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        barParams.topMargin = dp(12);
        barParams.bottomMargin = dp(6);
        memoryPanel.addView(memoryBar, barParams);
        addPanelButtonRow(memoryPanel, 14,
                panelButton("↻  Segarkan", true,
                        v -> refreshMemoryPanel()),
                panelButton("Tutup", false, v -> showSection("orbit")));
        addPanelToHome(memoryPanel);

        // Token panel.
        tokenPanel = diagnosticPanel("DIAGNOSTIK AKUN", "Token");
        tokenContent = new LinearLayout(this);
        tokenContent.setOrientation(LinearLayout.VERTICAL);
        tokenPanel.addView(tokenContent);
        tokenBar = accentProgressBar();
        LinearLayout.LayoutParams tokenBarParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        tokenBarParams.topMargin = dp(12);
        tokenBarParams.bottomMargin = dp(6);
        tokenPanel.addView(tokenBar, tokenBarParams);
        tokenStatus = panelNote("");
        tokenPanel.addView(tokenStatus);
        // Primary action full-width so its label can never clip;
        // secondary actions share the row below (v5.0 layout fix).
        tokenReadButton = panelButton("↻  Baca ulang", true,
                v -> readTokenDiagnostics(true));
        addPanelButtonRow(tokenPanel, 14, tokenReadButton);
        addPanelButtonRow(tokenPanel, 8,
                panelButton("Buka Penggunaan", false, v -> {
                    openChat();
                    Toast.makeText(this,
                            "Panel Muse dibuka. Pembacaan token "
                                    + "sebenarnya otomatis — tombol ini "
                                    + "hanya untuk melihat halamannya.",
                            Toast.LENGTH_LONG).show();
                }),
                panelButton("Tutup", false, v -> showSection("orbit")));
        addPanelToHome(tokenPanel);
    }

    // ------------------------------------------------------------------
    // Orbit status: login detection and login duration (session count
    // chip exists in the Omega center APK only)
    // ------------------------------------------------------------------

    private void updateStatusChips() {
        if (chipStatus == null || prefs == null) {
            return;
        }
        String state = prefs.getString("login_state", "unknown");
        long loginStart = prefs.getLong("login_start_ms", 0L);
        String accountName = prefs.getString("account_name", "");
        if ("in".equals(state)) {
            chipStatus.setText("● Sudah login");
            chipDuration.setText("Login: " + formatDuration(
                    loginStart > 0 ? System.currentTimeMillis() - loginStart : 0));
        } else if ("out".equals(state)) {
            chipStatus.setText("○ Belum login");
            chipDuration.setText("Login: —");
        } else {
            chipStatus.setText("Memeriksa sesi…");
            chipDuration.setText("Login: —");
        }
        // Generic muse.ai UI labels (e.g. the "Cari" search button)
        // were misread as the account name and stored; never show
        // them as the agent's name (v3.6, Joe's screenshot).
        boolean genericName = accountName.matches(
                "(?i)cari|search|telusuri|menu|pengaturan|settings");
        chipName.setText(accountName.isEmpty() || genericName
                ? appLabel : accountName);
        if (chipSession != null) {
            chipSession.setText("Sesi di APK ini: "
                    + prefs.getInt("session_count", 0));
        }
        if (sidebarStatus != null) {
            sidebarStatus.setText(chipStatus.getText() + "  •  "
                    + chipDuration.getText());
            if (selfConfig != null && selfConfig.isCenter()) {
                // Omega v3.6 login pill color follows the state.
                sidebarStatus.setTextColor("in".equals(state)
                        ? Color.rgb(134, 239, 172)
                        : "out".equals(state)
                                ? Color.rgb(252, 211, 106)
                                : Color.argb(200, 190, 205, 235));
            }
        }
        if (ruangHampa != null) {
            ruangHampa.setStatus(chipStatus.getText() + "  •  "
                    + chipDuration.getText());
        }
    }

    private static String formatDuration(long ms) {
        if (ms <= 0) {
            return "baru saja";
        }
        long minutes = ms / 60000L;
        long days = minutes / 1440L;
        long hours = (minutes % 1440L) / 60L;
        long mins = minutes % 60L;
        if (days > 0) {
            return days + "h " + hours + "j";
        }
        if (hours > 0) {
            return hours + "j " + mins + "m";
        }
        if (mins > 0) {
            return mins + "m";
        }
        return "baru saja";
    }

    /**
     * Best-effort login detection from the muse.ai WebView DOM. Login
     * page (password field / login texts / auth URL) vs logged-in UI
     * (composer / new-chat). Also tries to read the account display name.
     * Nothing is invented: unknown stays "Memeriksa sesi…".
     */
    private void checkLoginState() {
        if (webView == null) {
            return;
        }
        String js = "(function(){try{"
                + "var t=(document.body?document.body.innerText:'')||'';"
                + "var path=location.pathname||'';"
                + "var loginUrl=/login|auth|sign-?in/i.test(path);"
                + "var pw=!!document.querySelector('input[type=password]');"
                + "var loginText=/Nomor ponsel atau email|Masuk dengan|Log in|Sign in/.test(t);"
                + "var composer=!!document.querySelector('textarea,[contenteditable=true]');"
                + "var newChat=/Obrolan baru|New chat|Percakapan baru/.test(t);"
                + "var name='';"
                + "var cands=document.querySelectorAll('button[aria-label],img[alt],[data-testid]');"
                + "for(var i=0;i<cands.length;i++){var el=cands[i];"
                + "var label=(el.getAttribute('aria-label')||el.getAttribute('alt')||'').trim();"
                + "if(label&&label.length>=2&&label.length<=40"
                + "&&!/muse|menu|pengaturan|settings|obrolan|chat|kirim|send|baru|new|tutup|close|cari|search|telusuri/i.test(label))"
                + "{name=label;break;}}"
                + "return JSON.stringify({loginUrl:loginUrl,pw:pw,loginText:loginText,"
                + "composer:composer,newChat:newChat,name:name});"
                + "}catch(e){return '{}';}})()";
        webView.evaluateJavascript(js, value -> {
            boolean loggedIn = false;
            boolean wasLoggedIn = "in".equals(
                    prefs.getString("login_state", ""));
            try {
                JSONObject json = new JSONObject(unquoteJs(value));
                boolean loginPage = json.optBoolean("loginUrl")
                        || json.optBoolean("pw")
                        || (json.optBoolean("loginText")
                                && !json.optBoolean("composer"));
                loggedIn = !loginPage
                        && (json.optBoolean("composer")
                                || json.optBoolean("newChat"));
                SharedPreferences.Editor editor = prefs.edit();
                if (loggedIn) {
                    editor.putString("login_state", "in");
                    if (prefs.getLong("login_start_ms", 0L) <= 0L) {
                        editor.putLong("login_start_ms",
                                System.currentTimeMillis());
                    }
                    String name = json.optString("name", "").trim();
                    if (!name.isEmpty()) {
                        editor.putString("account_name", name);
                    }
                } else if (loginPage) {
                    editor.putString("login_state", "out");
                    editor.putLong("login_start_ms", 0L);
                }
                editor.apply();
            } catch (Exception ignored) {
                // Keep previous state; detection is best-effort.
            }
            updateStatusChips();
            // Logged in: kick the automatic token read if stale,
            // and auto-sync the avatar right away on a fresh login
            // (or while it has never synced) — no manual steps.
            readTokenDiagnostics(false);
            if (loggedIn && (!wasLoggedIn || avatarSync == null
                    || !avatarSync.hasLiveAvatar())) {
                autoSyncAvatar(true);
            }
        });
    }

    private static String unquoteJs(String value) {
        if (value == null || "null".equals(value)) {
            return "{}";
        }
        try {
            return new JSONObject("{\"v\":" + value + "}").optString("v", "{}");
        } catch (Exception e) {
            return "{}";
        }
    }

    // ------------------------------------------------------------------
    // Memory diagnostics (real device/process numbers)
    // ------------------------------------------------------------------

    private void refreshMemoryPanel() {
        if (memoryContent == null) {
            return;
        }
        ActivityManager manager =
                (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        if (manager != null) {
            manager.getMemoryInfo(info);
        }
        long total = info.totalMem;
        long available = info.availMem;
        long used = Math.max(0L, total - available);
        int usedPct = total > 0 ? (int) Math.round(used * 100.0 / total) : 0;
        memoryBar.setProgress(usedPct);

        Debug.MemoryInfo processInfo = new Debug.MemoryInfo();
        Debug.getMemoryInfo(processInfo);
        long pssKb = processInfo.getTotalPss();
        Runtime runtime = Runtime.getRuntime();
        long heapUsed = runtime.totalMemory() - runtime.freeMemory();

        memoryContent.removeAllViews();
        addHeroValue(memoryContent, usedPct + "%",
                "RAM terpakai dari " + formatBytes(total));
        addStatRow(memoryContent, "RAM terpakai",
                formatBytes(used), false);
        addStatRow(memoryContent, "RAM tersedia",
                formatBytes(available), true);
        addStatRow(memoryContent, "Ambang memori rendah",
                formatBytes(info.threshold)
                        + (info.lowMemory ? "  •  RENDAH" : ""), false);
        addStatRow(memoryContent, "Memori proses APK ini (PSS)",
                formatBytes(pssKb * 1024L), false);
        addStatRow(memoryContent, "Heap Java",
                formatBytes(heapUsed) + " / "
                        + formatBytes(runtime.maxMemory()), false);
        try {
            StatFs statFs = new StatFs(
                    Environment.getDataDirectory().getAbsolutePath());
            addStatRow(memoryContent, "Penyimpanan bebas",
                    formatBytes(statFs.getAvailableBytes()) + " / "
                            + formatBytes(statFs.getTotalBytes()), true);
        } catch (Exception ignored) {
            // Storage row is optional.
        }
    }

    private static String formatBytes(long bytes) {
        if (bytes <= 0) {
            return "0 MB";
        }
        double mb = bytes / (1024.0 * 1024.0);
        if (mb >= 1024.0) {
            return String.format(Locale.US, "%.2f GB", mb / 1024.0);
        }
        return String.format(Locale.US, "%.0f MB", mb);
    }

    // ------------------------------------------------------------------
    // Token diagnostics — automatic read (v5.0)
    // ------------------------------------------------------------------

    /**
     * Automatic token read, mirroring Muse Galaxy Windows: a hidden
     * second WebView sharing this APK's logged-in muse.ai cookies
     * opens muse.ai, clicks through to Settings/Pengaturan >
     * Penggunaan, and only the usage block text is parsed (plan,
     * percent used, weekly reset, additional tokens). The visible
     * WebView is never navigated or disturbed, Joe never has to open
     * Pengaturan manually, and nothing is sent anywhere. Only values
     * actually found are stored/shown; numeric token amounts are
     * labelled estimates from the known weekly quotas. If muse.ai
     * changes its layout and the block is not found, the read fails
     * honestly and the last good values stay on screen.
     *
     * Triggers: app start/resume ticker (every 15 min foreground),
     * opening the Token panel when data is stale, and the manual
     * "Baca ulang" button (forced, with feedback).
     */
    private void readTokenDiagnostics(boolean manual) {
        readTokenDiagnostics(manual, manual);
    }

    private void readTokenDiagnostics(boolean manual, boolean force) {
        if (tokenReading) {
            if (manual) {
                Toast.makeText(this, "Sedang membaca token…",
                        Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (!force) {
            long lastRead = prefs.getLong("token_last_read_ms", 0L);
            if (System.currentTimeMillis() - lastRead < 10 * 60 * 1000L
                    && lastRead > 0) {
                return; // Fresh enough; ticker/panel stay cheap.
            }
            if (!"in".equals(prefs.getString("login_state", ""))) {
                return; // Not logged in (yet); login check re-triggers.
            }
        }
        tokenReading = true;
        tokenManualRead = manual;
        tokenReadError = "";
        tokenLastDiag = "";
        tokenStage = "Memeriksa halaman saat ini\u2026";
        final int seq = ++tokenReadSeq;
        tokenReadDeadlineMs = System.currentTimeMillis() + 25000L;
        // Hard watchdog: the panel must never sit on "Membaca..."
        // forever, even if a WebView callback never returns.
        uiHandler.postDelayed(() -> {
            if (tokenReading && seq == tokenReadSeq) {
                finishTokenRead(null,
                        "Waktu baca habis (25 detik) pada tahap: "
                                + tokenStage);
            }
        }, 25500);
        renderTokenPanel();
        // Fast path: usage block may already be on the visible page.
        collectTokenText(webView, parsed -> {
            if (seq != tokenReadSeq || !tokenReading) {
                return;
            }
            if (parsed != null) {
                finishTokenRead(parsed, null);
            } else {
                startHiddenTokenRead();
            }
        });
    }

    private interface TokenParseCallback {
        void onResult(JSONObject parsed);
    }

    /**
     * Collect usage-relevant text from a WebView and parse it.
     * Structural collect ported from Muse Galaxy Windows: the
     * Penggunaan/Usage container plus keyword lines (label + next
     * line) and progressbar/meter values. textContent fallback
     * matters because innerText is empty in a non-rendered WebView.
     */
    private void collectTokenText(WebView view,
                                  TokenParseCallback callback) {
        if (view == null) {
            callback.onResult(null);
            return;
        }
        String js = "(function(){try{"
                + "var dialog=document.querySelector(\"[role='dialog'],"
                + "[aria-modal='true']\");"
                + "var src=dialog||document.body;"
                + "function tx(el){return ((el&&(el.innerText"
                + "||el.textContent))||'').replace(/[ \\t]+/g,' ')"
                + ".replace(/\\n{3,}/g,'\\n\\n').trim();}"
                + "function lines(t){return t.split(/\\n+/)"
                + ".map(function(b){return b.replace(/\\s+/g,' ')"
                + ".trim();}).filter(Boolean);}"
                + "var container='';var heads=[];"
                + "src.querySelectorAll('h1,h2,h3,h4,div,span,p')"
                + ".forEach(function(el){var t=tx(el)"
                + ".replace(/\\s+/g,' ');"
                + "if(/^(penggunaan|usage)$/i.test(t))heads.push(el);});"
                + "heads.sort(function(a,b){var ra=a"
                + ".getBoundingClientRect(),rb=b"
                + ".getBoundingClientRect();return (ra.width*ra.height)"
                + "-(rb.width*rb.height);});"
                + "for(var ji=0;ji<heads.length&&!container;ji++){"
                + "var node=heads[ji],best='';"
                + "for(var lv=0;node&&lv<9;lv++){var t=tx(node);"
                + "if(t.length>4000)break;"
                + "if(/paket\\s+(gratis|power|maximum|plus|pro"
                + "|premium|ultimate)|(?:free|power|maximum)\\s+plan"
                + "|token tambahan|additional tokens?/i.test(t)){"
                + "best=t;if(/diatur ulang|resets?/i.test(t)&&"
                + "/token tambahan|additional tokens?/i.test(t))break;}"
                + "node=node.parentElement;}"
                + "if(best)container=best;}"
                + "var kw=/usage|limit|allowance|token|reset|plan"
                + "|subscription|penggunaan|batas|kuota|paket"
                + "|berlangganan|terpakai|digunakan|tambahan"
                + "|diatur ulang|kedaluwarsa|sisa|power|maximum/i;"
                + "var all=lines(tx(src));var rel=[],seen={};"
                + "function add(b){var k=b.toLowerCase();"
                + "if(!b||seen[k])return;seen[k]=true;rel.push(b);}"
                + "lines(container).forEach(add);"
                + "all.forEach(function(b,i){if(!kw.test(b))return;"
                + "add(b);if(all[i+1])add(all[i+1]);});"
                + "var meters=[];"
                + "src.querySelectorAll(\"[role='progressbar'],"
                + "[role='meter'],progress,meter\")"
                + ".forEach(function(el){if(meters.length>=12)return;"
                + "var ctx=[el.getAttribute('aria-label')||''];"
                + "var n=el;for(var lv=0;n&&lv<4;lv++){"
                + "var t=(n.innerText||n.textContent||'')"
                + ".replace(/\\s+/g,' ').trim();"
                + "if(t&&t.length<=240)ctx.push(t);"
                + "n=n.parentElement;}"
                + "var now=el.getAttribute('aria-valuenow');"
                + "if(now==null)now=el.value;"
                + "var mn=el.getAttribute('aria-valuemin');"
                + "if(mn==null)mn=el.min;"
                + "var mx=el.getAttribute('aria-valuemax');"
                + "if(mx==null)mx=el.max;"
                + "meters.push(now+'|'+mn+'|'+mx+'|'"
                + "+ctx.join(' ').slice(0,300));});"
                + "var login=false;"
                + "document.querySelectorAll('button,a')"
                + ".forEach(function(el){var t=(el.innerText"
                + "||el.textContent||'').replace(/\\s+/g,' ').trim();"
                + "if(/^(sign in|log in|masuk|login)$/i.test(t))"
                + "login=true;});"
                + "return JSON.stringify({text:rel.join('\\n')"
                + ".slice(0,12000),meter:meters.join('\\n'),"
                + "dialog:!!dialog,login:login,url:location.href});"
                + "}catch(e){return '{}';}})()";
        view.evaluateJavascript(js, value -> {
            JSONObject parsed = null;
            try {
                JSONObject json = new JSONObject(unquoteJs(value));
                tokenLastDiag = json.optBoolean("login")
                        ? "login" : json.optBoolean("dialog")
                                ? "dialog" : "page";
                TokenTextParser.Result result = TokenTextParser.parse(
                        json.optString("text", ""),
                        json.optString("meter", ""));
                if (result != null) {
                    parsed = new JSONObject()
                            .put("plan", result.plan)
                            .put("pct", result.pct)
                            .put("reset", result.reset)
                            .put("addPct", result.addPct)
                            .put("addLeft", result.addLeft);
                }
            } catch (Exception ignored) {
                // Parse failure = not found; caller tries next step.
            }
            callback.onResult(parsed);
        });
    }

    // Hidden-WebView navigation scripts. Broadened for the mobile
    // muse.ai layout (v5.5/v3.1): exact-text items anywhere,
    // avatar/profile/menu buttons, pointer-event dispatch. Never
    // click upgrade/manage/purchase/subscribe/log-out style actions.
    private static final String TOKEN_JS_BAD =
            "var bad=/upgrade|tingkatkan|manage|purchase|buy|beli"
            + "|bayar|checkout|subscribe|berlangganan|top[- ]?up"
            + "|log ?out|sign ?out|delete|hapus|keluar/i;"
            + "function tap(el){try{var r=el"
            + ".getBoundingClientRect();var x=r.left+r.width/2,"
            + "y=r.top+r.height/2;"
            + "['pointerdown','mousedown','pointerup','mouseup']"
            + ".forEach(function(t){try{el.dispatchEvent("
            + "new (t.indexOf('pointer')===0?PointerEvent"
            + ":MouseEvent)(t,{bubbles:true,cancelable:true,"
            + "clientX:x,clientY:y,pointerId:1}));}catch(e){}});"
            + "}catch(e){}el.click();}"
            + "function vis(el){var r=el.getBoundingClientRect();"
            + "if(r.width<8||r.height<8)return null;"
            + "var st=getComputedStyle(el);"
            + "if(st.display==='none'||st.visibility==='hidden')"
            + "return null;return r;}";

    private static final String TOKEN_JS_CLICK_SETTINGS =
            "(function(){try{" + TOKEN_JS_BAD
            + "var best=null,bestScore=0;"
            + "document.querySelectorAll(\"button,a,[role='button'],"
            + "[role='menuitem'],[role='tab'],[tabindex]\")"
            + ".forEach(function(el){var r=vis(el);if(!r)return;"
            + "var label=[el.getAttribute('aria-label'),"
            + "el.getAttribute('title'),el.getAttribute('data-testid'),"
            + "el.innerText||el.textContent||''].filter(Boolean)"
            + ".join(' ').replace(/\\s+/g,' ').trim();"
            + "if(bad.test(label))return;"
            + "var score=0;"
            + "if(/settings|pengaturan/i.test(label))score+=100;"
            + "else if(/\\bmenu\\b|navigasi|navigation/i.test(label))"
            + "score+=60;"
            + "else if(/account|akun|profile|profil|avatar/i"
            + ".test(label))score+=50;"
            + "if(el.querySelector('img'))score+=25;"
            + "if(!label&&el.querySelector('svg'))score+=15;"
            + "if(!score)return;"
            + "if(r.left<100)score+=15;"
            + "if(r.right>innerWidth-100)score+=15;"
            + "if(r.top>innerHeight*0.55)score+=15;"
            + "if(r.top<120)score+=10;"
            + "if(r.width<=80&&r.height<=80)score+=10;"
            + "if(score>bestScore){bestScore=score;best=el;}});"
            + "if(!best||bestScore<45)return false;"
            + "tap(best);return true;"
            + "}catch(e){return false;}})()";

    private static final String TOKEN_JS_CLICK_ITEM =
            "(function(){try{" + TOKEN_JS_BAD
            + "var best=null,bestArea=1e18;"
            + "document.querySelectorAll(\"button,a,[role='menuitem'],"
            + "[role='button'],[role='tab'],li,div,span\")"
            + ".forEach(function(el){"
            + "var t=(el.innerText||el.textContent||'')"
            + ".replace(/\\s+/g,' ').trim();"
            + "var label=(el.getAttribute('aria-label')||'').trim();"
            + "var hit=/^(pengaturan|settings)$/i.test(t)"
            + "||/^(pengaturan|settings)$/i.test(label)"
            + "||(t.length<=30&&/\\b(pengaturan|settings)\\b/i"
            + ".test(t));"
            + "if(!hit||bad.test(t))return;"
            + "var r=vis(el);if(!r)return;"
            + "var area=r.width*r.height;"
            + "if(area<bestArea){bestArea=area;best=el;}});"
            + "if(!best)return false;"
            + "var target=best.closest?best.closest(\"button,a,"
            + "[role='menuitem'],[role='button'],[role='tab'],li\")"
            + ":null;"
            + "tap(target||best);return true;"
            + "}catch(e){return false;}})()";

    private static final String TOKEN_JS_GENERAL_AND_SCROLL =
            "(function(){try{" + TOKEN_JS_BAD
            + "var clicked=false;"
            + "document.querySelectorAll(\"button,a,[role='tab'],"
            + "[role='menuitem'],li,div,span\").forEach(function(el){"
            + "if(clicked)return;"
            + "var t=(el.innerText||el.textContent||'')"
            + ".replace(/\\s+/g,' ').trim();"
            + "if(!/^(general|umum|penggunaan|usage)$/i.test(t)"
            + "||bad.test(t))return;"
            + "var r=vis(el);"
            + "if(r&&r.width<=460&&r.height<=100){"
            + "var target=el.closest?el.closest(\"button,a,"
            + "[role='tab'],[role='menuitem'],li\"):null;"
            + "tap(target||el);clicked=true;}});"
            + "var best=null,bestArea=1e18;"
            + "document.querySelectorAll('h1,h2,h3,h4,div,span,p')"
            + ".forEach(function(el){"
            + "var t=(el.innerText||el.textContent||'')"
            + ".replace(/\\s+/g,' ').trim();"
            + "if(!/^(penggunaan|usage|token tambahan"
            + "|additional tokens?)$/i.test(t))return;"
            + "var r=el.getBoundingClientRect();"
            + "if(r.width<8||r.height<8)return;"
            + "var area=r.width*r.height;"
            + "if(area<bestArea){bestArea=area;best=el;}});"
            + "if(best){try{best.scrollIntoView({block:'center'});}"
            + "catch(e){best.scrollIntoView();}}"
            + "var root=document.querySelector(\"[role='dialog'],"
            + "[aria-modal='true']\")||document.body;"
            + "root.querySelectorAll('div,section').forEach("
            + "function(el){if(el.scrollHeight>el.clientHeight+40"
            + "&&el.clientHeight>120){el.scrollTop=Math.min("
            + "el.scrollHeight,el.scrollTop+Math.max(300,"
            + "el.clientHeight*0.8));}});"
            + "window.scrollBy(0,600);"
            + "return clicked||!!best;"
            + "}catch(e){return false;}})()";

    private void startHiddenTokenRead() {
        if (!tokenReading) {
            return;
        }
        final int seq = tokenReadSeq;
        tokenStage = "Membuka muse.ai di latar\u2026";
        renderTokenPanel();
        destroyTokenWebView();
        tokenWebView = new WebView(this);
        configureWebView(tokenWebView);
        // Rendered (alpha ~0, behind everything) instead of
        // INVISIBLE: a non-rendered WebView gives empty innerText
        // and dead clicks in the SPA, which left the panel stuck.
        tokenWebView.setAlpha(0.01f);
        tokenWebView.setClickable(false);
        tokenWebView.setFocusable(false);
        tokenWebView.setWebViewClient(new WebViewClient() {
            private boolean stepped;

            @Override
            public boolean shouldOverrideUrlLoading(WebView view,
                    WebResourceRequest request) {
                String scheme = request.getUrl().getScheme();
                return !("http".equals(scheme)
                        || "https".equals(scheme));
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (view != tokenWebView || seq != tokenReadSeq
                        || !tokenReading) {
                    return;
                }
                if (!stepped) {
                    stepped = true;
                    // Let the SPA settle, then walk the menu.
                    uiHandler.postDelayed(() -> tokenStep(0), 1800);
                } else if (tokenStep >= 7) {
                    // Fallback /subscriptions page finished loading.
                    uiHandler.postDelayed(() -> tokenStep(8), 1500);
                }
            }

            @Override
            public void onReceivedSslError(WebView view,
                    SslErrorHandler handler, SslError error) {
                handler.cancel();
                if (seq == tokenReadSeq) {
                    finishTokenRead(null, "Koneksi tidak aman (SSL).");
                }
            }
        });
        root.addView(tokenWebView, 0, new FrameLayout.LayoutParams(
                dp(393), dp(800)));
        tokenWebView.onResume();
        tokenWebView.loadUrl(START_URL);
    }

    /** Step machine: collect, act, collect, act... (25s watchdog). */
    private void tokenStep(int step) {
        if (!tokenReading || tokenWebView == null) {
            return;
        }
        final int seq = tokenReadSeq;
        if (System.currentTimeMillis() > tokenReadDeadlineMs) {
            finishTokenRead(null, tokenFailureReason());
            return;
        }
        tokenStep = step;
        collectTokenText(tokenWebView, parsed -> {
            if (seq != tokenReadSeq || !tokenReading) {
                return;
            }
            if (parsed != null) {
                finishTokenRead(parsed, null);
                return;
            }
            String script;
            String stage;
            long delay = 1400;
            switch (step) {
                case 0:
                    script = TOKEN_JS_CLICK_ITEM;
                    stage = "Mencari menu Pengaturan\u2026";
                    break;
                case 1:
                    script = TOKEN_JS_CLICK_SETTINGS;
                    stage = "Membuka menu akun\u2026";
                    break;
                case 2:
                    script = TOKEN_JS_CLICK_ITEM;
                    stage = "Membuka Pengaturan\u2026";
                    break;
                case 3:
                    script = TOKEN_JS_GENERAL_AND_SCROLL;
                    stage = "Mencari blok Penggunaan\u2026";
                    break;
                case 4:
                    script = TOKEN_JS_GENERAL_AND_SCROLL;
                    stage = "Menggulir blok Penggunaan\u2026";
                    break;
                case 5:
                    script = TOKEN_JS_CLICK_SETTINGS;
                    stage = "Mencoba menu akun lagi\u2026";
                    break;
                case 6:
                    script = TOKEN_JS_CLICK_ITEM;
                    stage = "Membuka Pengaturan lagi\u2026";
                    break;
                case 7:
                    // Fallback route used by Muse Galaxy Windows.
                    stage = "Mencoba halaman langganan\u2026";
                    tokenStage = stage;
                    renderTokenPanel();
                    if (tokenWebView != null) {
                        tokenWebView.loadUrl(
                                "https://muse.ai/subscriptions");
                    }
                    uiHandler.postDelayed(() -> {
                        if (seq == tokenReadSeq && tokenReading
                                && tokenStep == 7) {
                            tokenStep(8);
                        }
                    }, 6000);
                    return;
                case 8:
                    script = TOKEN_JS_GENERAL_AND_SCROLL;
                    stage = "Mencari blok Penggunaan\u2026";
                    break;
                case 9:
                    script = TOKEN_JS_GENERAL_AND_SCROLL;
                    stage = "Menggulir blok Penggunaan\u2026";
                    break;
                case 10:
                    script = TOKEN_JS_CLICK_ITEM;
                    stage = "Membuka Pengaturan\u2026";
                    break;
                case 11:
                    script = TOKEN_JS_GENERAL_AND_SCROLL;
                    stage = "Pemeriksaan terakhir\u2026";
                    delay = 1800;
                    break;
                default:
                    finishTokenRead(null, tokenFailureReason());
                    return;
            }
            tokenStage = stage;
            renderTokenPanel();
            if (tokenWebView == null) {
                return;
            }
            final long waitMs = delay;
            tokenWebView.evaluateJavascript(script, value ->
                    uiHandler.postDelayed(() -> {
                        if (seq == tokenReadSeq) {
                            tokenStep(step + 1);
                        }
                    }, waitMs));
        });
    }

    /** Plain failure reason from the last collect diagnostic. */
    private String tokenFailureReason() {
        if ("login".equals(tokenLastDiag)) {
            return "Sesi muse.ai belum login di APK ini.";
        }
        if ("dialog".equals(tokenLastDiag)) {
            return "Dialog Pengaturan terbuka, tapi blok Penggunaan "
                    + "tidak ditemukan.";
        }
        return "Blok Penggunaan tidak ditemukan "
                + "(menu Pengaturan tidak ketemu di tampilan "
                + "muse.ai).";
    }

    private void finishTokenRead(JSONObject parsed, String error) {
        boolean manual = tokenManualRead;
        tokenReadSeq++;
        tokenStage = "";
        tokenReading = false;
        tokenManualRead = false;
        destroyTokenWebView();
        if (parsed != null) {
            prefs.edit()
                    .putString("token_plan",
                            parsed.optString("plan", ""))
                    .putString("token_pct",
                            parsed.optString("pct", ""))
                    .putString("token_reset",
                            parsed.optString("reset", ""))
                    .putString("token_add_pct",
                            parsed.optString("addPct", ""))
                    .putString("token_add_left",
                            parsed.optString("addLeft", ""))
                    .putLong("token_last_read_ms",
                            System.currentTimeMillis())
                    .apply();
            tokenReadError = "";
            if (manual) {
                Toast.makeText(this, "Token berhasil dibaca ulang.",
                        Toast.LENGTH_SHORT).show();
            }
        } else {
            tokenReadError = error == null
                    ? "Pembacaan gagal." : error;
            if (manual) {
                Toast.makeText(this,
                        "Baca ulang gagal: " + tokenReadError,
                        Toast.LENGTH_LONG).show();
            }
        }
        renderTokenPanel();
    }

    private void destroyTokenWebView() {
        if (tokenWebView != null) {
            ViewGroup parent = (ViewGroup) tokenWebView.getParent();
            if (parent != null) {
                parent.removeView(tokenWebView);
            }
            tokenWebView.stopLoading();
            tokenWebView.destroy();
            tokenWebView = null;
        }
    }

    private void renderTokenPanel() {
        if (tokenContent == null) {
            return;
        }
        if (tokenReadButton != null) {
            tokenReadButton.setEnabled(!tokenReading);
            tokenReadButton.setText(tokenReading
                    ? "Membaca token…" : "↻  Baca ulang");
            tokenReadButton.setAlpha(tokenReading ? 0.65f : 1f);
        }
        String plan = prefs.getString("token_plan", "");
        String pctText = prefs.getString("token_pct", "");
        long lastRead = prefs.getLong("token_last_read_ms", 0L);
        tokenContent.removeAllViews();
        if (plan.isEmpty() && pctText.isEmpty()) {
            tokenBar.setProgress(0);
            tokenContent.addView(panelNote(tokenReading
                    ? "Membaca token otomatis dari sesi muse.ai…"
                    : "Belum terbaca. Pembacaan berjalan otomatis "
                            + "setelah login — atau tekan Baca ulang.\n\n"
                            + "Angka token dibaca dari halaman muse.ai "
                            + "di APK ini; tidak ada data yang dikirim "
                            + "ke mana pun."));
        } else {
            double pct = parsePercent(pctText);
            if (pct >= 0) {
                double left = Math.max(0, 100 - pct);
                addHeroValue(tokenContent,
                        formatPercent(left) + "%",
                        "Sisa batas mingguan"
                                + (plan.isEmpty() ? ""
                                        : "  •  Paket " + plan));
                tokenBar.setProgress((int) Math.round(pct));
                addStatRow(tokenContent, "Terpakai minggu ini",
                        formatPercent(pct) + "%", false);
                long quota = weeklyQuota(plan);
                if (quota > 0) {
                    long usedEst = Math.round(quota * pct / 100.0);
                    addStatRow(tokenContent,
                            "Perkiraan token terpakai",
                            "±" + formatNumber(usedEst) + " / ±"
                                    + formatNumber(quota), false);
                    addStatRow(tokenContent, "Perkiraan sisa token",
                            "±" + formatNumber(
                                    Math.max(0, quota - usedEst)),
                            true);
                }
            } else {
                tokenBar.setProgress(0);
                if (!plan.isEmpty()) {
                    addStatRow(tokenContent, "Paket", plan, true);
                }
            }
            String reset = prefs.getString("token_reset", "");
            if (!reset.isEmpty()) {
                addStatRow(tokenContent, "Diatur ulang pada",
                        reset, false);
            }
            String addPct = prefs.getString("token_add_pct", "");
            String addLeft = prefs.getString("token_add_left", "");
            if (!addPct.isEmpty() || !addLeft.isEmpty()) {
                StringBuilder add = new StringBuilder();
                if (!addPct.isEmpty()) {
                    add.append(addPct).append("%");
                }
                if (!addLeft.isEmpty()) {
                    add.append(addPct.isEmpty() ? "" : "  •  ")
                            .append("sisa ").append(addLeft);
                }
                addStatRow(tokenContent, "Token tambahan",
                        add.toString(), false);
            }
        }
        if (tokenStatus != null) {
            StringBuilder status = new StringBuilder();
            if (tokenReading) {
                status.append("● ").append(tokenStage.isEmpty()
                        ? "Membaca otomatis di latar…"
                        : tokenStage);
            } else if (!tokenReadError.isEmpty()) {
                status.append("⚠ ").append(tokenReadError)
                        .append(" Data terakhir tetap ditampilkan.");
            }
            if (lastRead > 0) {
                if (status.length() > 0) {
                    status.append('\n');
                }
                status.append("Terakhir dibaca: ")
                        .append(new SimpleDateFormat(
                                "d MMM yyyy HH:mm",
                                new Locale("id", "ID"))
                                .format(new Date(lastRead)))
                        .append("  •  otomatis tiap 15 menit");
            }
            tokenStatus.setText(status.toString());
            tokenStatus.setVisibility(status.length() == 0
                    ? View.GONE : View.VISIBLE);
        }
    }

    private static long weeklyQuota(String plan) {
        String p = plan.toLowerCase(Locale.US);
        if (p.contains("maximum")) {
            return 3000000000L;
        }
        if (p.contains("power")) {
            return 500000000L;
        }
        if (p.contains("gratis") || p.contains("free")) {
            return 100000000L;
        }
        return 0L;
    }

    private static double parsePercent(String text) {
        try {
            return Double.parseDouble(text.replace(',', '.'));
        } catch (Exception e) {
            return -1;
        }
    }

    private static String formatPercent(double pct) {
        if (pct == Math.floor(pct)) {
            return String.valueOf((long) pct);
        }
        return String.format(Locale.US, "%.1f", pct);
    }

    private static String formatNumber(long value) {
        return String.format(new Locale("id", "ID"), "%,d", value);
    }

    /**
     * Orb tap in the galaxy (Omega center APK only): launch that agent's
     * own APK so Joe lands in its separate login session. The other five
     * packages are declared in the manifest <queries> element for
     * Android 11+ package visibility. Agent APKs have no orbs and never
     * call this; their <queries> entries stay harmless.
     */
    /** Green installed dots on the fast Alpha/Beta/Gamma orbs. */
    private void refreshOrbInstalled() {
        if (galaxyView == null) {
            return;
        }
        boolean[] installed = new boolean[orbConfigs.size()];
        for (int i = 0; i < orbConfigs.size(); i++) {
            installed[i] = getPackageManager().getLaunchIntentForPackage(
                    orbConfigs.get(i).packageName()) != null;
        }
        galaxyView.setOrbInstalled(installed);
    }

    private void openAgentBySuffix(String suffix) {
        for (int i = 0; i < orbConfigs.size(); i++) {
            if (orbConfigs.get(i).suffix.equals(suffix)) {
                openAgentApp(i);
                return;
            }
        }
    }

    /** Long-press orb: name, installed?, last opened from Omega. */
    private void showAgentStatusCard(int orbIndex) {
        if (orbIndex < 0 || orbIndex >= orbConfigs.size()) {
            return;
        }
        AgentConfig target = orbConfigs.get(orbIndex);
        boolean installed = getPackageManager()
                .getLaunchIntentForPackage(target.packageName()) != null;
        long last = prefs.getLong("last_opened_" + target.suffix, 0L);
        String lastText = last > 0
                ? new SimpleDateFormat("d MMM yyyy HH:mm",
                        new Locale("id", "ID")).format(new Date(last))
                : "belum pernah dari Omega";
        new android.app.AlertDialog.Builder(this)
                .setTitle(target.name)
                .setMessage((installed
                        ? "● APK terinstall" : "○ APK belum terinstall")
                        + "\nTerakhir dibuka dari Omega: " + lastText)
                .setNegativeButton("Tutup", null)
                .setPositiveButton("Buka " + target.name,
                        (dialog, which) -> openAgentApp(orbIndex))
                .show();
    }

    private void openAgentApp(int orbIndex) {
        if (orbIndex < 0 || orbIndex >= orbConfigs.size()) {
            return;
        }
        AgentConfig target = orbConfigs.get(orbIndex);
        String name = target.name;
        Intent launch = getPackageManager()
                .getLaunchIntentForPackage(target.packageName());
        if (launch == null) {
            Toast.makeText(this, "APK " + name + " belum terinstall",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "Membuka " + name + "…",
                Toast.LENGTH_SHORT).show();
        try {
            prefs.edit().putLong("last_opened_" + target.suffix,
                    System.currentTimeMillis()).apply();
            startActivity(launch);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, "APK " + name + " belum terinstall",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private GradientDrawable roundedPanel(int fillColor, int radiusPx, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(fillColor);
        drawable.setCornerRadius(radiusPx);
        if (strokeColor != Color.TRANSPARENT) {
            drawable.setStroke(Math.max(1, dp(1)), strokeColor);
        }
        return drawable;
    }

    /** Glassy Futuristic Space panel: translucent gradient + glow edge. */
    private GradientDrawable glassDrawable(int radiusPx, int alpha) {
        int accent = agentColor();
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.argb(alpha, 36, 26, 48),
                        Color.argb(alpha, 12, 15, 32)});
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(radiusPx);
        drawable.setStroke(Math.max(1, dp(1)),
                Color.argb(95, Color.red(accent), Color.green(accent),
                        Color.blue(accent)));
        return drawable;
    }

    /** Agent-accent gradient (red for Alpha) for active/primary UI. */
    private GradientDrawable accentGradient(int radiusPx) {
        int accent = agentColor();
        int dark = Color.rgb(Color.red(accent) * 2 / 3,
                Color.green(accent) * 2 / 3, Color.blue(accent) * 2 / 3);
        int bright = Color.rgb(Math.min(255, Color.red(accent) + 45),
                Math.min(255, Color.green(accent) + 45),
                Math.min(255, Color.blue(accent) + 45));
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{dark, accent, bright});
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(radiusPx);
        drawable.setStroke(Math.max(1, dp(1)),
                Color.argb(110, 255, 200, 200));
        return drawable;
    }

    private GradientDrawable sidebarDrawable() {
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.argb(248, 26, 12, 26),
                        Color.argb(248, 8, 11, 24)});
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadii(new float[]{0, 0, dp(28), dp(28),
                dp(28), dp(28), 0, 0});
        int accent = agentColor();
        drawable.setStroke(Math.max(1, dp(1)),
                Color.argb(90, Color.red(accent), Color.green(accent),
                        Color.blue(accent)));
        return drawable;
    }

    private void applyDarkSystemBars() {
        Window window = getWindow();
        window.setStatusBarColor(Color.rgb(3, 4, 9));
        window.setNavigationBarColor(Color.rgb(3, 4, 9));
        View decor = window.getDecorView();
        decor.setSystemUiVisibility(
                decor.getSystemUiVisibility()
                        & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }

    private int statusBarHeight() {
        int id = getResources().getIdentifier(
                "status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : dp(24);
    }

    // ------------------------------------------------------------------
    // Chat screen (native top bar + muse.ai WebView panel)
    // ------------------------------------------------------------------

    private void buildChatContainer() {
        chatContainer = new LinearLayout(this);
        chatContainer.setOrientation(LinearLayout.VERTICAL);
        chatContainer.setBackgroundColor(nativeShell ? Color.rgb(3, 4, 9) : Color.WHITE);

        if (nativeShell) {
            LinearLayout topBar = new LinearLayout(this);
            topBar.setOrientation(LinearLayout.HORIZONTAL);
            topBar.setGravity(Gravity.CENTER_VERTICAL);
            topBar.setPadding(dp(8), statusBarHeight() + dp(6), dp(8), dp(6));
            topBar.setBackgroundColor(Color.rgb(8, 11, 22));

            Button back = topBarButton("‹  Galaxy");
            back.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                closeChat();
            });
            topBar.addView(back);

            TextView title = new TextView(this);
            title.setText(appLabel);
            title.setTextSize(18);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setTextColor(Color.WHITE);
            title.setGravity(Gravity.CENTER);
            topBar.addView(title, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Button reload = topBarButton("↻");
            reload.setContentDescription("Muat ulang");
            reload.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                errorView.setVisibility(View.GONE);
                webView.reload();
            });
            topBar.addView(reload);

            chatContainer.addView(topBar, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        progressBar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        chatContainer.addView(progressBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        webContainer = new FrameLayout(this);
        webContainer.setBackgroundColor(Color.WHITE);
        chatContainer.addView(webContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        webView = new WebView(this);
        webContainer.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        errorView = buildErrorView();
        errorView.setVisibility(View.GONE);
        webContainer.addView(errorView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private Button topBarButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(16);
        button.setAllCaps(false);
        button.setTextColor(Color.rgb(205, 220, 250));
        button.setBackground(roundedPanel(
                Color.argb(90, 45, 60, 98), dp(14), Color.TRANSPARENT));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(14), dp(6), dp(14), dp(6));
        return button;
    }

    /**
     * Omega v3.2 (Joe): "Panel Muse" opens the official Muse
     * Android app (com.facebook.aura) instead of the internal
     * WebView. The internal muse.ai panel remains only as the
     * fallback when the official app is missing or refuses to
     * launch (with a toast); login/token sync machinery is
     * unchanged. Agent APKs keep the internal panel.
     */
    private void openOfficialMuseApp() {
        if (!selfConfig.isCenter()) {
            openChat();
            return;
        }
        Intent launch = getPackageManager()
                .getLaunchIntentForPackage("com.facebook.aura");
        if (launch != null) {
            try {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
                return;
            } catch (Exception ignored) {
                // fall through to the internal panel
            }
        }
        Toast.makeText(this,
                "App Muse resmi tidak ditemukan — membuka panel muse.ai",
                Toast.LENGTH_LONG).show();
        hideRuangHampa();
        openChat();
    }

    private void openChat() {
        if (chatOpen) {
            return;
        }
        chatOpen = true;
        if (sidebarOpen) {
            toggleSidebar(false);
        }
        closePanels();
        hideRuangHampa();
        if (spacePanels != null && spacePanels.isVisible()) {
            spacePanels.hide();
        }
        updateOrbitOverlayVisibility();
        chatContainer.setAlpha(0f);
        chatContainer.setTranslationY(dp(36));
        chatContainer.setVisibility(View.VISIBLE);
        chatContainer.animate().alpha(1f).translationY(0f).setDuration(260).start();
        homeContainer.animate().alpha(0f).setDuration(220)
                .withEndAction(() -> {
                    if (chatOpen) {
                        homeContainer.setVisibility(View.GONE);
                        homeContainer.setAlpha(1f);
                        if (galaxyView != null) {
                            galaxyView.onPause(); // save battery while chatting
                        }
                    }
                }).start();
    }

    private void closeChat() {
        if (!chatOpen || !nativeShell) {
            return;
        }
        chatOpen = false;
        homeContainer.setAlpha(0f);
        homeContainer.setVisibility(View.VISIBLE);
        if (galaxyView != null) {
            galaxyView.onResume();
        }
        homeContainer.animate().alpha(1f).setDuration(240).start();
        chatContainer.animate().alpha(0f).translationY(dp(36)).setDuration(220)
                .withEndAction(() -> {
                    if (!chatOpen) {
                        chatContainer.setVisibility(View.GONE);
                        chatContainer.setAlpha(1f);
                        chatContainer.setTranslationY(0f);
                    }
                }).start();
        CookieManager.getInstance().flush();
        // Returning from the muse.ai chat panel: Joe may have just
        // changed the account avatar there, so rescan right away.
        if (avatarSync != null) {
            uiHandler.postDelayed(() -> {
                avatarSync.scan();
                autoSyncAvatar(false);
            }, 600);
        }
        if (returnToRuang) {
            returnToRuang = false;
            openRuangHampa();
        }
        updateOrbitOverlayVisibility();
    }

    private LinearLayout buildErrorView() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setBackgroundColor(Color.WHITE);
        layout.setPadding(dp(32), dp(32), dp(32), dp(32));

        errorText = new TextView(this);
        errorText.setText("Tidak bisa memuat muse.ai.\nPeriksa koneksi internet, lalu coba lagi.");
        errorText.setTextSize(16);
        errorText.setGravity(Gravity.CENTER);
        errorText.setTextColor(Color.DKGRAY);
        layout.addView(errorText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        Button retry = new Button(this);
        retry.setText("Coba lagi");
        retry.setOnClickListener(v -> {
            errorView.setVisibility(View.GONE);
            if (webView.getUrl() == null) {
                webView.loadUrl(START_URL);
            } else {
                webView.reload();
            }
        });
        LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        retryParams.topMargin = dp(16);
        layout.addView(retry, retryParams);
        return layout;
    }

    private void configureWebView(WebView view) {
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);

        // Present as a normal Chrome browser (strip the WebView "; wv"
        // marker) so login pages render and behave properly.
        String ua = settings.getUserAgentString();
        if (ua != null) {
            settings.setUserAgentString(ua.replace("; wv", ""));
        }

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(view, true);

        view.setBackgroundColor(Color.WHITE);
    }

    private void handleBack() {
        if (sidebarOpen) {
            toggleSidebar(false);
            return;
        }
        if (ruangOpen) {
            showSection("orbit");
            return;
        }
        if (openPanel != null) {
            showSection("orbit");
            return;
        }
        if (spacePanels != null && spacePanels.isVisible()) {
            spacePanels.hide();
            currentSection = "orbit";
            refreshSidebarActive();
            updateOrbitOverlayVisibility();
            return;
        }
        if (chatOpen) {
            if (webView != null && webView.canGoBack()) {
                webView.goBack();
            } else if (nativeShell) {
                closeChat();
            } else {
                finish();
            }
        } else {
            finish();
        }
    }

    @Override
    @Deprecated
    public void onBackPressed() {
        handleBack();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (ruangHampa != null) {
            ruangHampa.stop();
        }
        uiHandler.removeCallbacks(avatarTicker);
        uiHandler.removeCallbacks(tokenTicker);
        finishAvatarAutoSync();
        if (spacePanels != null) {
            spacePanels.onPause();
        }
        if (webView != null) {
            webView.onPause();
        }
        if (galaxyView != null && !chatOpen) {
            galaxyView.onPause();
        }
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ruangHampa != null && ruangOpen) {
            ruangHampa.start();
        }
        if (avatarSync != null) {
            avatarSync.scan();
            autoSyncAvatar(false);
            uiHandler.removeCallbacks(avatarTicker);
            uiHandler.postDelayed(avatarTicker, 15000);
        }
        uiHandler.removeCallbacks(tokenTicker);
        uiHandler.postDelayed(tokenTicker, 20000);
        if (spacePanels != null) {
            spacePanels.onResume();
        }
        if (webView != null) {
            webView.onResume();
        }
        if (galaxyView != null && !chatOpen && !ruangOpen) {
            galaxyView.onResume();
        }
        if (selfConfig != null && selfConfig.isCenter()) {
            refreshOrbInstalled();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) {
            webView.saveState(outState);
        }
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacksAndMessages(null);
        destroyTokenWebView();
        destroyAvatarWebView();
        if (spacePanels != null) {
            spacePanels.onPause();
        }
        if (webView != null) {
            ViewGroup parent = (ViewGroup) webView.getParent();
            if (parent != null) {
                parent.removeView(webView);
            }
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (spacePanels != null
                && spacePanels.handleActivityResult(requestCode, resultCode,
                        data)) {
            return;
        }
        if (requestCode != FILE_CHOOSER_REQUEST || filePathCallback == null) {
            return;
        }
        Uri[] results = null;
        if (resultCode == RESULT_OK && data != null) {
            ClipData clipData = data.getClipData();
            if (clipData != null && clipData.getItemCount() > 0) {
                List<Uri> uris = new ArrayList<>();
                for (int i = 0; i < clipData.getItemCount(); i++) {
                    uris.add(clipData.getItemAt(i).getUri());
                }
                results = uris.toArray(new Uri[0]);
            } else if (data.getData() != null) {
                results = new Uri[]{data.getData()};
            }
        }
        filePathCallback.onReceiveValue(results);
        filePathCallback = null;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private class WrapperWebViewClient extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            String scheme = url.getScheme();
            if ("http".equals(scheme) || "https".equals(scheme)) {
                return false;
            }
            // mailto:, tel:, intent:, market:, etc. -> hand to external apps.
            try {
                Intent intent;
                if ("intent".equals(scheme)) {
                    intent = Intent.parseUri(url.toString(), Intent.URI_INTENT_SCHEME);
                } else {
                    intent = new Intent(Intent.ACTION_VIEW, url);
                }
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(MainActivity.this,
                        "Tidak ada aplikasi untuk membuka tautan ini.",
                        Toast.LENGTH_SHORT).show();
            }
            return true;
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            uiHandler.postDelayed(() -> {
                checkLoginState();
                // Token auto-read is triggered by login detection +
                // the 15-min ticker, never by page loads (v5.0).
                if (avatarSync != null) {
                    avatarSync.scan();
                }
            }, 1500);
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            // Never bypass SSL errors.
            handler.cancel();
            showError("Koneksi tidak aman (sertifikat SSL bermasalah), halaman tidak dimuat.");
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request,
                                    WebResourceError error) {
            super.onReceivedError(view, request, error);
            if (request.isForMainFrame()) {
                showError("Tidak bisa memuat muse.ai.\nPeriksa koneksi internet, lalu coba lagi.");
            }
        }

        private void showError(String message) {
            runOnUiThread(() -> {
                errorText.setText(message);
                errorView.setVisibility(View.VISIBLE);
            });
        }
    }

    private class WrapperWebChromeClient extends WebChromeClient {
        @Override
        public void onProgressChanged(WebView view, int newProgress) {
            progressBar.setProgress(newProgress);
            progressBar.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
        }

        @Override
        public boolean onShowFileChooser(WebView view,
                                         ValueCallback<Uri[]> callback,
                                         FileChooserParams params) {
            if (filePathCallback != null) {
                filePathCallback.onReceiveValue(null);
            }
            filePathCallback = callback;
            Intent intent = params.createIntent();
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try {
                startActivityForResult(intent, FILE_CHOOSER_REQUEST);
            } catch (Exception e) {
                filePathCallback = null;
                return false;
            }
            return true;
        }

        @Override
        public void onPermissionRequest(PermissionRequest request) {
            // Camera/mic/location are not requested by this wrapper.
            request.deny();
        }

        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog,
                                      boolean isUserGesture, android.os.Message resultMsg) {
            // Support window.open() (e.g. auth popups) in an overlay WebView
            // sharing the same cookie store.
            final WebView popup = new WebView(MainActivity.this);
            configureWebView(popup);
            popup.setWebViewClient(new WrapperWebViewClient());
            popup.setWebChromeClient(new WebChromeClient() {
                @Override
                public void onCloseWindow(WebView window) {
                    closePopup(popup);
                }
            });

            FrameLayout container = new FrameLayout(MainActivity.this);
            container.setBackgroundColor(Color.WHITE);
            container.addView(popup, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));

            Button close = new Button(MainActivity.this);
            close.setText("Tutup");
            FrameLayout.LayoutParams closeParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            closeParams.gravity = Gravity.TOP | Gravity.END;
            container.addView(close, closeParams);
            close.setOnClickListener(v -> closePopup(popup));

            container.setTag("popup");
            webContainer.addView(container, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));

            WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
            transport.setWebView(popup);
            resultMsg.sendToTarget();
            return true;
        }

        private void closePopup(WebView popup) {
            ViewGroup container = (ViewGroup) popup.getParent();
            if (container != null) {
                ViewGroup parent = (ViewGroup) container.getParent();
                if (parent != null) {
                    parent.removeView(container);
                }
            }
            popup.destroy();
            CookieManager.getInstance().flush();
        }
    }

    private class WrapperDownloadListener implements DownloadListener {
        @Override
        public void onDownloadStart(String url, String userAgent,
                                    String contentDisposition, String mimeType,
                                    long contentLength) {
            try {
                DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
                String cookies = CookieManager.getInstance().getCookie(url);
                if (cookies != null) {
                    request.addRequestHeader("Cookie", cookies);
                }
                if (userAgent != null) {
                    request.addRequestHeader("User-Agent", userAgent);
                }
                String fileName = URLUtil.guessFileName(url, contentDisposition, mimeType);
                request.setTitle(fileName);
                request.setNotificationVisibility(
                        DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                request.setDestinationInExternalPublicDir(
                        Environment.DIRECTORY_DOWNLOADS, fileName);
                DownloadManager manager =
                        (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                if (manager != null) {
                    manager.enqueue(request);
                    Toast.makeText(MainActivity.this,
                            "Mengunduh " + fileName + "…", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception e) {
                Toast.makeText(MainActivity.this,
                        "Unduhan gagal dimulai.", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
