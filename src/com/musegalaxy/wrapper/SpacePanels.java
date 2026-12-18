package com.musegalaxy.wrapper;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Layout;
import android.util.Base64;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.Random;

/**
 * Alpha native online panels: Agent (private DM Alpha), Quest, and
 * Data Bank, talking to Joe's sync server through
 * {@link ServerApi} with the scoped Alpha token. Futuristic Space UI:
 * glassy gradient panels with layered borders/glow and elevation,
 * red accent gradients, animated section transitions, consistent
 * type scale (system fonts only).
 *
 * Alpha v3.1 removed the Chat (Muse Talk room) panel: the room
 * belongs in the Omega center APK later; agent APKs keep only the
 * private Agent chat (with attachments). Alpha v3.2 makes that
 * Agent thread auto-sync (2.5s incremental polling, no manual
 * refresh needed), guards against duplicate sends, and adds a
 * confirmed delete-history action for the [[MG-DM:alpha]] thread.
 * Alpha v3.3 shows Alpha's real muse.ai account avatar (live-synced
 * via {@link AvatarSync}) in the Agent header and beside Alpha's
 * message bubbles, with a red letter-"A" fallback until detected.
 * Alpha v3.4 makes agent-sent files first-class in the Agent thread:
 * every [[MG-FILE:...]] marker (Alpha's or Joe's) renders as a file
 * card (type icon, filename, kategori/size, image thumbnail when
 * feasible) with in-app preview for text/markdown and images, plus
 * download to Download/MuseGalaxyAlpha; a missing server file says
 * so honestly instead of failing silently. Long-pressing a bubble
 * (Alpha's or Joe's) copies its clean text to the clipboard.
 * Only wired into the Alpha
 * APK (MainActivity gates on the suffix);
 * history lives on the server, nothing is faked locally, and every
 * network failure surfaces an honest error state with retry.
 */
final class SpacePanels {

    static final int PICKER_REQUEST = 2001;
    private static final long MAX_FILE_BYTES = 20L * 1024L * 1024L;
    private static final long POLL_MS = 2500L;
    private final String AGENT_NAME;
    private final String DM_SLOT;
    /** Omega center (v3.0): agent section = Muse Talk room,
     *  Agent menu = Alpha/Beta/Gamma list, Quest slots limited. */
    private final boolean center;
    private SectionView agentsSection;
    private java.util.function.Consumer<String> onOpenAgent;
    private final int accent;
    private final int accentBright;
    private final int accentDark;

    private final Activity activity;
    private final AvatarSync avatarSync;
    private final Runnable onClose;
    private final int statusBarPx;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private FrameLayout container;
    private TextView headerTitle;
    private AvatarSync.AvatarBadge headerAvatar;
    private LinearLayout headerTeamStack;
    private String currentSection = "agent";
    private boolean visible;

    // Shared message cache (epoch-filtered) for Agent/Quest.
    private List<Protocols.Msg> messages = new ArrayList<>();
    private boolean messagesLoaded;
    private boolean fetchInFlight;
    private boolean fetchPending;
    private boolean fetchPendingFull;
    private long lastCreatedAt;
    // Ids deleted from this device: a fetch that started before the
    // delete must never resurrect them when it lands afterwards.
    private final Set<String> tombstoneIds = new HashSet<>();
    private int lastQuestHash;
    private boolean agentFirstRender = true;
    private String lastRenderedDay = "";
    private List<String> renderedAgentIds = new ArrayList<>();
    private boolean agentPlaceholderShown;
    private boolean forceScrollNextRender;

    // Per-section views.
    private SectionView agentSection;
    private SectionView questSection;
    private SectionView databankSection;
    private EditText agentComposer;
    private Button agentSendButton;
    private Button agentAttachButton;
    private Button agentDeleteHistoryButton;
    private Button newMessageButton;
    private TextView syncStatus;
    private boolean sendInFlight;
    private boolean uploadInFlight;
    private boolean historyDeleteInFlight;
    private Button databankDocTab;
    private Button databankMediaTab;
    private String databankKategori = "document";
    private boolean databankLoaded;

    // File-card state (v3.4). Metadata (ukuran/mime/pengirim) comes
    // from listing Data Bank; the DM marker itself only carries
    // id|kategori|nama. Thumbnails/previews fetch the file content
    // once and cache it; registered card views update in place when
    // metadata or a thumbnail lands.
    private static final long THUMB_MAX_BYTES = 4L * 1024L * 1024L;
    private static final int PREVIEW_MAX_CHARS = 200000;
    private final Map<String, JSONObject> fileMetaById = new HashMap<>();
    private final Map<String, Bitmap> thumbById = new HashMap<>();
    private final Map<String, String> previewTextById = new HashMap<>();
    private final Set<String> thumbLoadingIds = new HashSet<>();
    private final Set<String> thumbFailedIds = new HashSet<>();
    private final List<FileCard> fileCards = new ArrayList<>();
    private boolean fileMetaLoading;
    private long fileMetaFetchedAt;

    /** One rendered file card, for in-place meta/thumbnail updates. */
    private final class FileCard {
        Protocols.Attachment att;
        TextView metaView;
        TextView statusView;
        ImageView thumbView;
        Button previewButton;
    }

    // Pending file-picker action: "agent" or "databank".
    private String pendingPickerAction;

    private final Runnable poller = new Runnable() {
        @Override
        public void run() {
            if (!visible) {
                return;
            }
            // Auto-sync: incremental fetch every POLL_MS while the
            // panel is open. Ticks that land while a fetch is still
            // running are skipped (the next tick is 2.5s away); user
            // actions queue a follow-up fetch instead (fetchPending).
            if (!"databank".equals(currentSection)
                    && !historyDeleteInFlight) {
                fetchMessages(true, false, false);
            }
            ui.postDelayed(this, POLL_MS);
        }
    };

    // Shows "Menyinkronkan…" only when a fetch actually takes a
    // while, so the header does not flicker on every 2.5s poll.
    private final Runnable syncingIndicator = () -> {
        if (fetchInFlight) {
            setSyncStatus("◌ Menyinkronkan…",
                    Color.argb(200, 205, 220, 250));
        }
    };

    SpacePanels(Activity activity, AvatarSync avatarSync,
                AgentConfig config, Runnable onClose, int statusBarPx) {
        this.activity = activity;
        this.avatarSync = avatarSync;
        this.AGENT_NAME = config.name;
        this.DM_SLOT = config.suffix;
        this.center = config.isCenter();
        this.accent = config.accentColor();
        this.accentBright = Color.rgb(
                Math.min(255, Color.red(accent) + 28),
                Math.min(255, Color.green(accent) + 36),
                Math.min(255, Color.blue(accent) + 33));
        this.accentDark = Color.rgb(Color.red(accent) * 87 / 100,
                Color.green(accent) * 60 / 100,
                Color.blue(accent) * 60 / 100);
        this.onClose = onClose;
        this.statusBarPx = statusBarPx;
        build();
    }

    /** Omega Agent list tap -> MainActivity launches that APK. */
    void setOnOpenAgent(java.util.function.Consumer<String> listener) {
        this.onOpenAgent = listener;
    }

    View getView() {
        return container;
    }

    boolean isVisible() {
        return visible;
    }

    void show(String section) {
        currentSection = section;
        visible = true;
        container.setVisibility(View.VISIBLE);
        container.setAlpha(0f);
        container.setTranslationY(dp(28));
        container.animate().alpha(1f).translationY(0f).setDuration(260)
                .start();
        switchSection(section);
        ui.removeCallbacks(poller);
        ui.postDelayed(poller, POLL_MS);
    }

    /** Open the Quest panel straight into the create-brief dialog
     * (Ruang Hampa "Beri Brief", Alpha v3.5). */
    void showQuestCreate() {
        show("quest");
        ui.postDelayed(() -> showQuestDialog(null), 380);
    }

    void hide() {
        visible = false;
        ui.removeCallbacks(poller);
        container.animate().alpha(0f).translationY(dp(28)).setDuration(200)
                .withEndAction(() -> {
                    if (!visible) {
                        container.setVisibility(View.GONE);
                        container.setAlpha(1f);
                        container.setTranslationY(0f);
                    }
                }).start();
    }

    void onPause() {
        ui.removeCallbacks(poller);
    }

    void onResume() {
        if (visible) {
            // Instant fetch on foreground, then resume the 2.5s loop;
            // never make Joe wait a full interval (or tap refresh).
            refreshCurrent();
            ui.removeCallbacks(poller);
            ui.postDelayed(poller, POLL_MS);
        }
    }

    // ------------------------------------------------------------------
    // Layout construction
    // ------------------------------------------------------------------

    /** One section: toolbar + status row + scrollable list + composer. */
    private final class SectionView {
        LinearLayout root;
        LinearLayout toolbar;
        LinearLayout statusRow;
        TextView statusText;
        Button retryButton;
        ProgressBar progress;
        ScrollView scroll;
        LinearLayout list;
        LinearLayout composerRow;
    }

    private void build() {
        container = new FrameLayout(activity);
        container.setBackground(gradient(
                new int[]{Color.rgb(5, 6, 14), Color.rgb(16, 7, 16),
                        Color.rgb(4, 5, 11)},
                GradientDrawable.Orientation.TL_BR, 0, Color.TRANSPARENT));
        container.setVisibility(View.GONE);

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        container.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        column.addView(buildHeader());

        FrameLayout sections = new FrameLayout(activity);
        column.addView(sections, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        agentSection = buildAgentSection();
        agentsSection = buildAgentsSection();
        questSection = buildQuestSection();
        databankSection = buildDatabankSection();
        sections.addView(agentSection.root, matchParent());
        sections.addView(agentsSection.root, matchParent());
        sections.addView(questSection.root, matchParent());
        sections.addView(databankSection.root, matchParent());
    }

    private FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), statusBarPx + dp(10), dp(12), dp(10));
        header.setBackground(glassPanel(dp(0), 150));

        Button back = pillButton("‹  Orbit", false);
        back.setOnClickListener(v -> {
            haptic(v);
            onClose.run();
        });
        header.addView(back);

        // Agent's live-synced account avatar next to the AGENT title
        // (Agent section only; letter fallback until detected).
        headerAvatar = new AvatarSync.AvatarBadge(activity, dp(38),
                AGENT_NAME.substring(0, 1), accent);
        if (avatarSync != null) {
            avatarSync.register(headerAvatar);
        }
        LinearLayout.LayoutParams avatarParams =
                new LinearLayout.LayoutParams(dp(38), dp(38));
        avatarParams.leftMargin = dp(10);
        header.addView(headerAvatar, avatarParams);

        // Muse Talk header shows the whole team (Omega pinned
        // boss + Alpha/Beta/Gamma portraits).
        if (center) {
            headerTeamStack = TeamAvatars.stack(activity, dp(34),
                    avatarSync);
            headerTeamStack.setVisibility(View.GONE);
            LinearLayout.LayoutParams stackParams =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            dp(38));
            stackParams.leftMargin = dp(10);
            header.addView(headerTeamStack, stackParams);
        }

        headerTitle = new TextView(activity);
        headerTitle.setTextSize(20);
        headerTitle.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        headerTitle.setTextColor(Color.WHITE);
        headerTitle.setLetterSpacing(0.2f);
        headerTitle.setGravity(Gravity.CENTER);
        header.addView(headerTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        syncStatus = new TextView(activity);
        syncStatus.setTextSize(11.5f);
        syncStatus.setTextColor(Color.argb(200, 170, 230, 190));
        syncStatus.setPadding(dp(4), 0, dp(8), 0);
        header.addView(syncStatus);

        Button refresh = pillButton("↻", false);
        refresh.setContentDescription("Muat ulang");
        refresh.setOnClickListener(v -> {
            haptic(v);
            // Manual fallback = full refetch (also picks up deletions
            // made elsewhere); auto-sync never needs this button.
            if ("databank".equals(currentSection)) {
                fetchDatabank();
            } else {
                fetchMessages(false, true, true);
            }
        });
        header.addView(refresh);
        return header;
    }

    private SectionView newSection(boolean withComposer) {
        SectionView section = new SectionView();
        section.root = new LinearLayout(activity);
        section.root.setOrientation(LinearLayout.VERTICAL);
        section.root.setVisibility(View.GONE);

        section.toolbar = new LinearLayout(activity);
        section.toolbar.setOrientation(LinearLayout.HORIZONTAL);
        section.toolbar.setGravity(Gravity.CENTER_VERTICAL);
        section.toolbar.setPadding(dp(16), dp(10), dp(16), dp(2));
        section.root.addView(section.toolbar);

        section.statusRow = new LinearLayout(activity);
        section.statusRow.setOrientation(LinearLayout.HORIZONTAL);
        section.statusRow.setGravity(Gravity.CENTER_VERTICAL);
        section.statusRow.setPadding(dp(16), dp(6), dp(16), dp(6));
        section.statusRow.setVisibility(View.GONE);
        section.progress = new ProgressBar(activity);
        section.statusRow.addView(section.progress,
                new LinearLayout.LayoutParams(dp(22), dp(22)));
        section.statusText = new TextView(activity);
        section.statusText.setTextSize(13.5f);
        section.statusText.setTextColor(Color.argb(230, 255, 205, 205));
        section.statusText.setPadding(dp(10), 0, dp(10), 0);
        section.statusRow.addView(section.statusText,
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        section.retryButton = pillButton("Coba lagi", true);
        section.retryButton.setVisibility(View.GONE);
        section.statusRow.addView(section.retryButton);
        section.root.addView(section.statusRow);

        section.scroll = new ScrollView(activity);
        section.scroll.setFillViewport(true);
        section.list = new LinearLayout(activity);
        section.list.setOrientation(LinearLayout.VERTICAL);
        section.list.setPadding(dp(16), dp(10), dp(16), dp(16));
        section.scroll.addView(section.list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        section.root.addView(section.scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        if (withComposer) {
            section.composerRow = new LinearLayout(activity);
            section.composerRow.setOrientation(LinearLayout.HORIZONTAL);
            section.composerRow.setGravity(Gravity.BOTTOM);
            section.composerRow.setPadding(dp(12), dp(8), dp(12), dp(12));
            section.composerRow.setBackground(glassPanel(dp(0), 150));
            section.root.addView(section.composerRow);
        }
        return section;
    }

    private SectionView buildAgentSection() {
        SectionView section = newSection(true);
        TextView note = noteText(center
                ? "Ruang Muse Talk • pesan masuk otomatis tersinkron."
                : "DM pribadi ke " + AGENT_NAME + " • pesan masuk "
                        + "otomatis tersinkron.");
        section.toolbar.addView(note, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button deleteHistory = pillButton("🗑 Hapus history", false);
        deleteHistory.setTextSize(12.5f);
        deleteHistory.setTextColor(Color.rgb(255, 138, 138));
        deleteHistory.setContentDescription(center
                ? "Hapus semua history Muse Talk"
                : "Hapus semua history chat dengan " + AGENT_NAME);
        deleteHistory.setOnClickListener(v -> {
            haptic(v);
            confirmDeleteHistory();
        });
        section.toolbar.addView(deleteHistory);
        agentDeleteHistoryButton = deleteHistory;

        Button attach = pillButton("📎", false);
        agentAttachButton = attach;
        attach.setContentDescription("Lampirkan file");
        attach.setOnClickListener(v -> {
            haptic(v);
            openPicker("agent");
        });
        section.composerRow.addView(attach);

        EditText composer = new EditText(activity);
        composer.setHint(center ? "Pesan ke Muse Talk…"
                : "Pesan ke " + AGENT_NAME + "…");
        composer.setHintTextColor(Color.argb(140, 200, 210, 235));
        composer.setTextColor(Color.WHITE);
        composer.setTextSize(15.5f);
        composer.setMaxLines(4);
        composer.setPadding(dp(14), dp(10), dp(14), dp(10));
        composer.setBackground(glassPanel(dp(20), 110));
        LinearLayout.LayoutParams composerParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        composerParams.leftMargin = dp(8);
        composerParams.rightMargin = dp(8);
        section.composerRow.addView(composer, composerParams);

        Button send = pillButton("Kirim", true);
        send.setOnClickListener(v -> {
            haptic(v);
            sendComposer();
        });
        section.composerRow.addView(send);
        agentSendButton = send;

        // "Pesan baru" pill above the composer: shown instead of
        // yanking the scroll when Joe is reading older history.
        Button newMessage = pillButton("↓ Pesan baru", true);
        newMessage.setVisibility(View.GONE);
        newMessage.setOnClickListener(v -> {
            haptic(v);
            newMessage.setVisibility(View.GONE);
            scrollToBottom(agentSection.scroll);
        });
        LinearLayout.LayoutParams newMessageParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        newMessageParams.gravity = Gravity.CENTER_HORIZONTAL;
        newMessageParams.topMargin = dp(6);
        newMessageParams.bottomMargin = dp(2);
        // Root children: toolbar, statusRow, scroll, composerRow.
        section.root.addView(newMessage, 3, newMessageParams);
        newMessageButton = newMessage;
        section.scroll.setOnScrollChangeListener(
                (v, scrollX, scrollY, oldX, oldY) -> {
                    if (isNearBottom(section.scroll)) {
                        newMessageButton.setVisibility(View.GONE);
                    }
                });

        agentComposer = composer;
        return section;
    }

    /** Omega Agent menu: Alpha/Beta/Gamma cards (installed state +
     *  last DM activity), tap opens that agent's APK. */
    private SectionView buildAgentsSection() {
        SectionView section = newSection(false);
        TextView note = noteText("Agent yang mengorbit Omega • ketuk "
                + "kartu untuk membuka aplikasinya.");
        section.toolbar.addView(note, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return section;
    }

    private void renderAgents() {
        if (!center || agentsSection == null) {
            return;
        }
        agentsSection.list.removeAllViews();
        for (AgentConfig agent : AgentConfig.orbitAgents()) {
            agentsSection.list.addView(agentCard(agent));
        }
    }

    private View agentCard(final AgentConfig agent) {
        LinearLayout card = glassCard();
        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        AvatarSync.AvatarBadge portrait = TeamAvatars.badgeForSender(
                activity, dp(44), agent.name);
        LinearLayout.LayoutParams portraitParams =
                new LinearLayout.LayoutParams(dp(44), dp(44));
        portraitParams.rightMargin = dp(10);
        head.addView(portrait, portraitParams);
        TextView name = new TextView(activity);
        name.setText(agent.name);
        name.setTextSize(18);
        name.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        name.setTextColor(Color.WHITE);
        head.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        boolean installed = activity.getPackageManager()
                .getLaunchIntentForPackage(agent.packageName()) != null;
        head.addView(chip(installed ? "● Terinstall" : "○ Belum terinstall",
                installed ? Color.rgb(46, 125, 50)
                        : Color.rgb(90, 90, 110)));
        card.addView(head);

        Protocols.Msg last = null;
        for (Protocols.Msg msg : messages) {
            if (agent.suffix.equalsIgnoreCase(
                    Protocols.dmSlotId(msg.text))) {
                last = msg;
            }
        }
        TextView activityText = new TextView(activity);
        if (last == null) {
            activityText.setText("Belum ada aktivitas DM.");
        } else {
            String snippet = Protocols.displayText(last.text, null)
                    .replace("\n", " ").trim();
            if (snippet.length() > 90) {
                snippet = snippet.substring(0, 90) + "…";
            }
            String time = Protocols.formatTime(last.createdAt);
            activityText.setText("Terakhir: " + last.sender
                    + (time.isEmpty() ? "" : " • " + time)
                    + (snippet.isEmpty() ? "" : "\n" + snippet));
        }
        activityText.setTextSize(13.5f);
        activityText.setTextColor(Color.argb(220, 205, 220, 245));
        LinearLayout.LayoutParams actParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        actParams.topMargin = dp(8);
        card.addView(activityText, actParams);
        card.setOnClickListener(v -> {
            haptic(v);
            if (onOpenAgent != null) {
                onOpenAgent.accept(agent.suffix);
            }
        });
        return card;
    }

    private SectionView buildQuestSection() {
        SectionView section = newSection(false);
        TextView label = noteText(center
                ? "Quest untuk Omega, Alpha, Beta, dan Gamma."
                : "Quest tersinkron dari Muse Galaxy "
                        + "(semua quest ditampilkan; pemetaan slotId ke "
                        + AGENT_NAME + " belum diketahui).");
        section.toolbar.addView(label, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button create = pillButton("+ Quest baru", true);
        create.setOnClickListener(v -> {
            haptic(v);
            showQuestDialog(null);
        });
        section.toolbar.addView(create);
        return section;
    }

    private SectionView buildDatabankSection() {
        SectionView section = newSection(false);
        databankDocTab = pillButton("Document", true);
        databankMediaTab = pillButton("Media", false);
        databankDocTab.setOnClickListener(v -> {
            haptic(v);
            setDatabankKategori("document");
        });
        databankMediaTab.setOnClickListener(v -> {
            haptic(v);
            setDatabankKategori("media");
        });
        LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(
                0, dp(48), 1f);
        tabParams.rightMargin = dp(6);
        section.toolbar.addView(databankDocTab, tabParams);
        LinearLayout.LayoutParams tabParams2 = new LinearLayout.LayoutParams(
                0, dp(48), 1f);
        tabParams2.rightMargin = dp(10);
        section.toolbar.addView(databankMediaTab, tabParams2);
        Button upload = pillButton("⬆ Unggah", true);
        upload.setOnClickListener(v -> {
            haptic(v);
            openPicker("databank");
        });
        section.toolbar.addView(upload);
        return section;
    }

    private void switchSection(String section) {
        // Omega: "agent" = Alpha/Beta/Gamma list, "musetalk" = room
        // (reuses the chat section). Agent APKs: "agent" = DM.
        if (center && "agent".equals(section)) {
            section = "agents";
        }
        currentSection = section;
        agentSection.root.setVisibility(
                ("agent".equals(section) || "musetalk".equals(section))
                        ? View.VISIBLE : View.GONE);
        agentsSection.root.setVisibility(
                "agents".equals(section) ? View.VISIBLE : View.GONE);
        questSection.root.setVisibility(
                "quest".equals(section) ? View.VISIBLE : View.GONE);
        databankSection.root.setVisibility(
                "databank".equals(section) ? View.VISIBLE : View.GONE);
        if ("musetalk".equals(section)) {
            headerTitle.setText("MUSE TALK");
        } else if ("agent".equals(section)
                || "agents".equals(section)) {
            headerTitle.setText("AGENT");
        } else if ("quest".equals(section)) {
            headerTitle.setText("QUEST");
        } else {
            headerTitle.setText("DATA BANK");
        }
        if (syncStatus != null) {
            syncStatus.setVisibility("databank".equals(section)
                    ? View.GONE : View.VISIBLE);
        }
        if (headerAvatar != null) {
            // Muse Talk (center) uses the team stack instead of
            // the single Omega avatar.
            headerAvatar.setVisibility("agent".equals(section)
                    ? View.VISIBLE : View.GONE);
        }
        if (headerTeamStack != null) {
            headerTeamStack.setVisibility(
                    "musetalk".equals(section)
                            ? View.VISIBLE : View.GONE);
        }
        View active = sectionView(section).root;
        active.setAlpha(0f);
        active.animate().alpha(1f).setDuration(220).start();
        refreshCurrent();
    }

    private SectionView sectionView(String section) {
        if ("agents".equals(section)) {
            return agentsSection;
        }
        if ("agent".equals(section) || "musetalk".equals(section)) {
            return agentSection;
        }
        if ("quest".equals(section)) {
            return questSection;
        }
        if ("databank".equals(section)) {
            return databankSection;
        }
        return agentSection;
    }

    private void refreshCurrent() {
        if ("databank".equals(currentSection)) {
            fetchDatabank();
        } else {
            fetchMessages(false, false, true);
        }
    }

    private void setSyncStatus(String text, int color) {
        if (syncStatus != null) {
            syncStatus.setText(text);
            syncStatus.setTextColor(color);
        }
    }

    // ------------------------------------------------------------------
    // Status / error rows
    // ------------------------------------------------------------------

    private void showLoading(SectionView section, String text) {
        section.statusRow.setVisibility(View.VISIBLE);
        section.progress.setVisibility(View.VISIBLE);
        section.retryButton.setVisibility(View.GONE);
        section.statusText.setTextColor(Color.argb(220, 205, 220, 250));
        section.statusText.setText(text);
    }

    private void showError(final SectionView section, String text,
                           final Runnable retry) {
        section.statusRow.setVisibility(View.VISIBLE);
        section.progress.setVisibility(View.GONE);
        section.statusText.setTextColor(Color.argb(235, 255, 190, 190));
        section.statusText.setText(text);
        section.retryButton.setVisibility(View.VISIBLE);
        section.retryButton.setOnClickListener(v -> {
            haptic(v);
            retry.run();
        });
    }

    private void hideStatus(SectionView section) {
        section.statusRow.setVisibility(View.GONE);
    }

    // ------------------------------------------------------------------
    // Messages: fetch + render Agent / Quest
    // ------------------------------------------------------------------

    /**
     * Fetch messages. Once loaded, polls are incremental
     * (?since=lastCreatedAt-1, merged + deduped by id); a full fetch
     * happens on first load and when explicitly requested (manual
     * refresh after failures/deletes). Requests made while a fetch
     * is running are queued when queueIfBusy, never silently dropped
     * (that drop is part of why v3.1 felt like it needed refresh).
     */
    private void fetchMessages(final boolean silent, final boolean full,
                               final boolean queueIfBusy) {
        if (fetchInFlight) {
            if (queueIfBusy) {
                fetchPending = true;
                fetchPendingFull = fetchPendingFull || full;
            }
            return;
        }
        fetchInFlight = true;
        final SectionView active = sectionView(currentSection);
        if (!silent && !messagesLoaded) {
            showLoading(active, "Memuat dari server…");
        }
        ui.removeCallbacks(syncingIndicator);
        ui.postDelayed(syncingIndicator, 700);
        final boolean incremental = messagesLoaded && !full;
        long since = incremental ? Math.max(0L, lastCreatedAt - 1) : 0L;
        ServerApi.getMessagesSince(since, new ServerApi.Callback() {
            @Override
            public void onSuccess(JSONObject json) {
                fetchInFlight = false;
                ui.removeCallbacks(syncingIndicator);
                setSyncStatus("● Tersinkron",
                        Color.argb(200, 170, 230, 190));
                List<Protocols.Msg> batch =
                        Protocols.parseMessages(json);
                if (incremental) {
                    mergeMessages(batch);
                } else {
                    messages = new ArrayList<>();
                    lastCreatedAt = 0L;
                    mergeMessages(batch);
                }
                messagesLoaded = true;
                hideStatus(agentSection);
                hideStatus(agentsSection);
                hideStatus(questSection);
                renderAgent();
                renderAgents();
                renderQuests();
                drainFetchPending();
            }

            @Override
            public void onError(String message) {
                fetchInFlight = false;
                ui.removeCallbacks(syncingIndicator);
                setSyncStatus("● Belum tersinkron",
                        Color.argb(220, 255, 170, 170));
                if (!silent || !messagesLoaded) {
                    showError(active, message,
                            () -> fetchMessages(false, true, true));
                    if (!messagesLoaded) {
                        renderEmpty(active, "Belum ada data — server "
                                + "belum bisa dihubungi.");
                    }
                }
                drainFetchPending();
            }
        });
    }

    private void drainFetchPending() {
        if (fetchPending && visible) {
            boolean full = fetchPendingFull;
            fetchPending = false;
            fetchPendingFull = false;
            fetchMessages(true, full, true);
        } else {
            fetchPending = false;
            fetchPendingFull = false;
        }
    }

    /**
     * Merge a batch into the cache: dedupe/replace by id, skip
     * tombstoned (locally deleted) ids, advance the since-watermark,
     * keep chronological order, re-apply the clean epoch.
     */
    private void mergeMessages(List<Protocols.Msg> batch) {
        Map<String, Integer> indexById = new HashMap<>();
        for (int i = 0; i < messages.size(); i++) {
            String id = messages.get(i).id;
            if (id != null && !id.isEmpty()) {
                indexById.put(id, i);
            }
        }
        for (Protocols.Msg msg : batch) {
            long created = parseCreatedAt(msg.createdAt);
            if (created > lastCreatedAt) {
                lastCreatedAt = created;
            }
            if (msg.id != null && tombstoneIds.contains(msg.id)) {
                continue;
            }
            Integer index = msg.id == null || msg.id.isEmpty()
                    ? null : indexById.get(msg.id);
            if (index != null) {
                messages.set(index, msg);
            } else {
                if (msg.id != null && !msg.id.isEmpty()) {
                    indexById.put(msg.id, messages.size());
                }
                messages.add(msg);
            }
        }
        messages.sort((a, b) -> {
            int byTime = Protocols.compareTimestamp(
                    a.createdAt, b.createdAt);
            return byTime != 0 ? byTime
                    : String.valueOf(a.id).compareTo(String.valueOf(b.id));
        });
        messages = Protocols.applyCleanEpoch(messages);
    }

    private long parseCreatedAt(String value) {
        if (value == null) {
            return 0L;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /** Merge one just-posted message so it shows instantly, once. */
    private void mergePostedMessage(JSONObject json) {
        JSONObject item = json.optJSONObject("message");
        if (item == null) {
            return;
        }
        List<Protocols.Msg> batch = new ArrayList<>();
        batch.add(Protocols.parseMessage(item));
        mergeMessages(batch);
        messagesLoaded = true;
        renderAgent();
    }

    /** Chat thread shown in the chat section: Omega = Muse Talk
     *  room (non-DM, non-brief; clean epoch already applied in
     *  mergeMessages), agent APKs = their private DM thread. */
    private List<Protocols.Msg> dmMessages() {
        List<Protocols.Msg> result = new ArrayList<>();
        for (Protocols.Msg msg : messages) {
            if (center) {
                if (Protocols.dmSlotId(msg.text) == null
                        && !Protocols.isQuest(msg)
                        && !"brief".equalsIgnoreCase(msg.kind)) {
                    result.add(msg);
                }
                continue;
            }
            String slotId = Protocols.dmSlotId(msg.text);
            if (slotId == null) {
                continue;
            }
            if (DM_SLOT.equalsIgnoreCase(slotId)
                    || AGENT_NAME.equalsIgnoreCase(msg.sender)) {
                result.add(msg);
            }
        }
        return result;
    }

    private void renderAgent() {
        List<Protocols.Msg> list = dmMessages();
        List<String> ids = new ArrayList<>();
        for (Protocols.Msg msg : list) {
            ids.add(msg.id == null ? "" : msg.id);
        }
        if (ids.equals(renderedAgentIds)
                && agentPlaceholderShown == list.isEmpty()) {
            forceScrollNextRender = false;
            return;
        }
        boolean nearBottom = isNearBottom(agentSection.scroll);
        boolean prefix = !agentPlaceholderShown
                && renderedAgentIds.size() <= ids.size()
                && ids.subList(0, renderedAgentIds.size())
                        .equals(renderedAgentIds);
        int newCount = 0;
        if (prefix) {
            // Append only the new bubbles; existing ones (and Joe's
            // scroll position) are left untouched.
            for (int i = renderedAgentIds.size(); i < list.size(); i++) {
                addMessageWithDate(list.get(i));
                newCount++;
            }
        } else {
            agentSection.list.removeAllViews();
            fileCards.clear();
            if (list.isEmpty()) {
                agentSection.list.addView(emptyText(center
                        ? "Belum ada pesan di Muse Talk."
                        : "Belum ada DM dengan " + AGENT_NAME + "."));
            }
            lastRenderedDay = "";
            for (Protocols.Msg msg : list) {
                addMessageWithDate(msg);
            }
            newCount = list.size();
        }
        renderedAgentIds = ids;
        agentPlaceholderShown = list.isEmpty();
        if (agentFirstRender || forceScrollNextRender || nearBottom) {
            scrollToBottom(agentSection.scroll);
            if (newMessageButton != null) {
                newMessageButton.setVisibility(View.GONE);
            }
        } else if (newCount > 0 && newMessageButton != null) {
            newMessageButton.setVisibility(View.VISIBLE);
        }
        forceScrollNextRender = false;
        agentFirstRender = false;
    }

    /** Omega v3.4 typography: sender accent colors (Joe gold,
     *  Omega silver-gold, Alpha red, Beta blue, Gamma emerald). */
    private int senderColor(String sender) {
        String name = sender == null ? "" : sender.trim();
        if ("Joe".equalsIgnoreCase(name)
                || "Mastermind".equalsIgnoreCase(name)) {
            return Color.rgb(250, 204, 21);
        }
        if ("Omega".equalsIgnoreCase(name)) {
            return Color.rgb(232, 213, 168);
        }
        if ("Alpha".equalsIgnoreCase(name)) {
            return Color.rgb(255, 107, 107);
        }
        if ("Beta".equalsIgnoreCase(name)) {
            return Color.rgb(96, 165, 250);
        }
        if ("Gamma".equalsIgnoreCase(name)) {
            return Color.rgb(52, 211, 153);
        }
        return accentBright;
    }

    private static int mix(int color, int base, float colorFrac) {
        return Color.rgb(
                Math.round(Color.red(color) * colorFrac
                        + Color.red(base) * (1f - colorFrac)),
                Math.round(Color.green(color) * colorFrac
                        + Color.green(base) * (1f - colorFrac)),
                Math.round(Color.blue(color) * colorFrac
                        + Color.blue(base) * (1f - colorFrac)));
    }

    /** Zero-width breaks inside very long tokens (ids/URLs) so
     *  they wrap cleanly instead of stretching the bubble.
     *  Display only; long-press copy keeps the original text. */
    private static String wrapLongTokens(String text) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        for (String token : text.split("(?<=\\s)|(?=\\s)")) {
            if (token.length() > 24
                    && !token.trim().isEmpty()) {
                for (int i = 0; i < token.length(); i++) {
                    if (i > 0 && i % 14 == 0) {
                        out.append('\u200b');
                    }
                    out.append(token.charAt(i));
                }
            } else {
                out.append(token);
            }
        }
        return out.toString();
    }

    /** Date separator chip when the day changes (v3.4). */
    private void addMessageWithDate(Protocols.Msg msg) {
        long ms = parseCreatedAt(msg.createdAt);
        if (ms > 0) {
            if (ms < 100000000000L) {
                ms *= 1000L;
            }
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.setTimeInMillis(ms);
            String day = cal.get(java.util.Calendar.YEAR) + "-"
                    + cal.get(java.util.Calendar.DAY_OF_YEAR);
            if (!day.equals(lastRenderedDay)) {
                lastRenderedDay = day;
                java.util.Calendar today =
                        java.util.Calendar.getInstance();
                java.util.Calendar yesterday =
                        java.util.Calendar.getInstance();
                yesterday.add(java.util.Calendar.DAY_OF_YEAR, -1);
                String label;
                if (cal.get(java.util.Calendar.YEAR)
                        == today.get(java.util.Calendar.YEAR)
                        && cal.get(java.util.Calendar.DAY_OF_YEAR)
                        == today.get(java.util.Calendar.DAY_OF_YEAR)) {
                    label = "Hari ini";
                } else if (cal.get(java.util.Calendar.YEAR)
                        == yesterday.get(java.util.Calendar.YEAR)
                        && cal.get(java.util.Calendar.DAY_OF_YEAR)
                        == yesterday.get(
                                java.util.Calendar.DAY_OF_YEAR)) {
                    label = "Kemarin";
                } else {
                    label = new java.text.SimpleDateFormat(
                            "EEEE, d MMM yyyy", new Locale("id", "ID"))
                            .format(new java.util.Date(ms));
                }
                TextView chip = new TextView(activity);
                chip.setText(label);
                chip.setTextSize(11);
                chip.setTypeface(Typeface.create("sans-serif-medium",
                        Typeface.NORMAL));
                chip.setLetterSpacing(0.06f);
                chip.setTextColor(Color.argb(210, 195, 208, 238));
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(dp(14), dp(5), dp(14), dp(5));
                chip.setBackground(gradient(new int[]{
                                Color.argb(120, 40, 48, 82),
                                Color.argb(120, 22, 26, 48)},
                        GradientDrawable.Orientation.LEFT_RIGHT, dp(14),
                        Color.argb(70, 160, 180, 230)));
                LinearLayout chipRow = new LinearLayout(activity);
                chipRow.setGravity(Gravity.CENTER);
                chipRow.addView(chip);
                LinearLayout.LayoutParams chipParams =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT);
                chipParams.topMargin = dp(14);
                chipParams.bottomMargin = dp(8);
                chipRow.setLayoutParams(chipParams);
                agentSection.list.addView(chipRow);
            }
        }
        agentSection.list.addView(bubble(msg));
    }

    private View bubble(Protocols.Msg msg) {
        boolean own = "Joe".equalsIgnoreCase(msg.sender);
        String[] target = new String[1];
        String body = Protocols.displayText(msg.text, target);
        List<Protocols.Attachment> attachments =
                Protocols.attachmentsOf(msg.text);
        int sender = senderColor(msg.sender);
        int screenW = activity.getResources().getDisplayMetrics()
                .widthPixels;
        int maxBubbleW = Math.round(screenW * 0.82f)
                - (center ? dp(42) : dp(38));
        int maxBodyW = Math.max(dp(180), maxBubbleW - dp(34));

        // Bubble shell: sender-tinted dark gradient, accent stroke,
        // asymmetric corners (small corner toward the avatar).
        LinearLayout bubble = new LinearLayout(activity);
        bubble.setOrientation(LinearLayout.HORIZONTAL);
        bubble.setElevation(dp(4));
        GradientDrawable shell = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{
                        mix(sender, Color.rgb(17, 19, 36), 0.16f),
                        mix(sender, Color.rgb(10, 12, 26), 0.07f)});
        shell.setShape(GradientDrawable.RECTANGLE);
        float r = dp(20);
        float small = dp(6);
        shell.setCornerRadii(own
                ? new float[]{r, r, r, r, small, small, r, r}
                : new float[]{small, small, r, r, r, r, r, r});
        shell.setStroke(Math.max(1, dp(1)),
                Color.argb(115, Color.red(sender), Color.green(sender),
                        Color.blue(sender)));
        bubble.setBackground(shell);

        // Accent bar on the avatar side (left incoming, right own).
        View bar = new View(activity);
        GradientDrawable barBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{
                        sender,
                        Color.argb(40, Color.red(sender),
                                Color.green(sender), Color.blue(sender))});
        barBg.setCornerRadius(dp(3));
        bar.setBackground(barBg);
        LinearLayout.LayoutParams barParams =
                new LinearLayout.LayoutParams(dp(3),
                        ViewGroup.LayoutParams.MATCH_PARENT);
        barParams.topMargin = dp(10);
        barParams.bottomMargin = dp(10);
        if (own) {
            barParams.rightMargin = dp(11);
        } else {
            barParams.leftMargin = dp(11);
        }

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(own ? dp(14) : dp(11), dp(10),
                own ? dp(11) : dp(14), dp(11));

        // Meta row: bold colored sender name + muted timestamp.
        LinearLayout metaRow = new LinearLayout(activity);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView nameView = new TextView(activity);
        String who = msg.sender == null || msg.sender.isEmpty()
                ? "?" : msg.sender;
        if (target[0] != null && !target[0].isEmpty()) {
            who = who + " \u2192 " + target[0];
        }
        nameView.setText(who);
        nameView.setTextSize(13.5f);
        nameView.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.BOLD));
        nameView.setLetterSpacing(0.02f);
        nameView.setTextColor(sender);
        metaRow.addView(nameView);
        String time = Protocols.formatTime(msg.createdAt);
        if (!time.isEmpty()) {
            TextView timeView = new TextView(activity);
            timeView.setText(time);
            timeView.setTextSize(11);
            timeView.setTextColor(Color.argb(165, 175, 190, 220));
            LinearLayout.LayoutParams timeParams =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            timeParams.leftMargin = dp(8);
            metaRow.addView(timeView, timeParams);
        }
        content.addView(metaRow);

        // Long-press copies the clean message text (caption included,
        // DM/file markers and name/date header excluded). File-only
        // messages copy the filename(s). Normal tap on a file card
        // still previews/downloads; long-press is a separate gesture
        // handled on the bubble, its text, and the card surface.
        final String copyText = copyTextOf(body, attachments);
        View.OnLongClickListener copyListener = v -> {
            copyMessageText(v, copyText);
            return true;
        };
        bubble.setOnLongClickListener(copyListener);
        metaRow.setOnLongClickListener(copyListener);

        if (!body.isEmpty()) {
            TextView bodyView = new TextView(activity);
            bodyView.setOnLongClickListener(copyListener);
            bodyView.setText(wrapLongTokens(
                    body.replaceAll("\\n{3,}", "\n\n")));
            bodyView.setTextSize(15);
            bodyView.setTextColor(Color.rgb(240, 244, 255));
            bodyView.setLineSpacing(0f, 1.35f);
            bodyView.setBreakStrategy(
                    Layout.BREAK_STRATEGY_SIMPLE);
            bodyView.setMaxWidth(maxBodyW);
            LinearLayout.LayoutParams bodyParams =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            bodyParams.topMargin = dp(4);
            content.addView(bodyView, bodyParams);
        }

        // File cards: one per [[MG-FILE:...]] marker, caption text
        // above them. Works the same for agent-sent and Joe-sent
        // files; the raw marker is never shown.
        for (Protocols.Attachment att : attachments) {
            View card = fileCard(att, own, copyListener);
            LinearLayout.LayoutParams cardParams =
                    new LinearLayout.LayoutParams(
                            Math.min(dp(252), maxBodyW),
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            cardParams.topMargin = dp(8);
            content.addView(card, cardParams);
        }

        if (own) {
            bubble.addView(content);
            bubble.addView(bar, barParams);
        } else {
            bubble.addView(bar, barParams);
            bubble.addView(content);
        }

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(own ? Gravity.RIGHT : Gravity.LEFT);
        if (!own) {
            // Avatar beside the bubble. Muse Talk room: team
            // portraits with colored rings (Omega pinned boss,
            // v3.4), unknown senders a letter. Agent DM: live
            // avatar (Alpha/Beta/Gamma sync untouched).
            AvatarSync.AvatarBadge badge;
            if (center) {
                badge = TeamAvatars.badgeForSender(activity, dp(34),
                        msg.sender);
            } else {
                badge = new AvatarSync.AvatarBadge(activity, dp(30),
                        AGENT_NAME.substring(0, 1), accent);
                if (avatarSync != null) {
                    avatarSync.register(badge);
                }
            }
            int badgeSize = center ? dp(34) : dp(30);
            LinearLayout.LayoutParams badgeParams =
                    new LinearLayout.LayoutParams(badgeSize, badgeSize);
            badgeParams.rightMargin = dp(8);
            badgeParams.topMargin = dp(2);
            row.addView(badge, badgeParams);
        }
        row.addView(bubble);
        if (own && center) {
            // Joe's own Muse Talk bubbles: gold letter-"J" badge.
            AvatarSync.AvatarBadge badge = TeamAvatars.badgeForSender(
                    activity, dp(34), msg.sender);
            LinearLayout.LayoutParams badgeParams =
                    new LinearLayout.LayoutParams(dp(34), dp(34));
            badgeParams.leftMargin = dp(8);
            badgeParams.topMargin = dp(2);
            row.addView(badge, badgeParams);
        }
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = dp(4);
        rowParams.bottomMargin = dp(4);
        row.setLayoutParams(rowParams);
        return row;
    }

    /** Clean copyable text: caption/body, else attachment names. */
    private String copyTextOf(String body,
                              List<Protocols.Attachment> attachments) {
        if (body != null && !body.trim().isEmpty()) {
            return body.trim();
        }
        StringBuilder names = new StringBuilder();
        for (Protocols.Attachment att : attachments) {
            if (names.length() > 0) {
                names.append('\n');
            }
            names.append(att.nama);
        }
        return names.toString();
    }

    /** Long-press copy: clipboard + haptic + "Teks disalin" toast. */
    private void copyMessageText(View view, String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        ClipboardManager clipboard = (ClipboardManager)
                activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            toast("Clipboard tidak tersedia di perangkat ini.");
            return;
        }
        clipboard.setPrimaryClip(
                ClipData.newPlainText("Pesan " + AGENT_NAME, text));
        view.performHapticFeedback(
                HapticFeedbackConstants.LONG_PRESS);
        toast("Teks disalin");
    }

    // ------------------------------------------------------------------
    // File cards in the Agent thread (v3.4)
    // ------------------------------------------------------------------

    /**
     * Proper file card for one [[MG-FILE:...]] attachment: thumbnail
     * (images, when feasible), type icon, filename, kategori/size/
     * sender meta, preview + download actions, and an honest status
     * line. Tap on the card previews text/images, downloads the rest.
     */
    private View fileCard(final Protocols.Attachment att, boolean own,
                          View.OnLongClickListener copyListener) {
        final FileCard card = new FileCard();
        card.att = att;

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(10), dp(12), dp(10));
        root.setBackground(own
                ? glassPanel(dp(16), 120)
                : gradient(new int[]{Color.argb(165, 44, 20, 34),
                        Color.argb(165, 16, 14, 36)},
                        GradientDrawable.Orientation.TL_BR, dp(16),
                        Color.argb(110, 255, 140, 140)));
        root.setElevation(dp(3));

        ImageView thumb = new ImageView(activity);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(glassPanel(dp(12), 90));
        thumb.setClipToOutline(true);
        thumb.setVisibility(View.GONE);
        thumb.setContentDescription("Pratinjau gambar " + att.nama);
        LinearLayout.LayoutParams thumbParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(150));
        thumbParams.bottomMargin = dp(10);
        root.addView(thumb, thumbParams);
        card.thumbView = thumb;

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = new TextView(activity);
        icon.setText(fileIcon(att));
        icon.setTextSize(26);
        head.addView(icon);
        LinearLayout names = new LinearLayout(activity);
        names.setOrientation(LinearLayout.VERTICAL);
        TextView nameView = new TextView(activity);
        nameView.setText(att.nama);
        nameView.setTextSize(14.5f);
        nameView.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        nameView.setTextColor(Color.WHITE);
        nameView.setLineSpacing(dp(1), 1f);
        names.addView(nameView);
        TextView metaView = new TextView(activity);
        metaView.setTextSize(11.5f);
        metaView.setTextColor(Color.argb(205, 205, 218, 245));
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = dp(2);
        names.addView(metaView, metaParams);
        card.metaView = metaView;
        LinearLayout.LayoutParams namesParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        namesParams.leftMargin = dp(10);
        head.addView(names, namesParams);
        root.addView(head);

        TextView statusView = new TextView(activity);
        statusView.setTextSize(11.5f);
        statusView.setTextColor(Color.argb(220, 255, 190, 190));
        statusView.setVisibility(View.GONE);
        LinearLayout.LayoutParams statusParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(6);
        root.addView(statusView, statusParams);
        card.statusView = statusView;

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button preview = pillButton("👁 Pratinjau", false);
        preview.setTextSize(12.5f);
        preview.setVisibility(isPreviewable(att, null)
                ? View.VISIBLE : View.GONE);
        preview.setOnClickListener(v -> {
            haptic(v);
            previewFile(card);
        });
        card.previewButton = preview;
        Button download = pillButton("⬇ Unduh", true);
        download.setTextSize(12.5f);
        download.setOnClickListener(v -> {
            haptic(v);
            setCardStatus(card, "Mengunduh…", false);
            downloadFile(att.id, att.nama, metaMime(att.id),
                    card);
        });
        actions.addView(preview, weightedParams(0));
        actions.addView(download, weightedParams(dp(8)));
        LinearLayout.LayoutParams actionsParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsParams.topMargin = dp(10);
        root.addView(actions, actionsParams);

        // Long-press on the card copies the message text (same as
        // long-pressing the bubble); tap still previews/downloads.
        root.setOnLongClickListener(copyListener);
        root.setOnClickListener(v -> {
            haptic(v);
            if (isPreviewable(att, metaMime(att.id))) {
                previewFile(card);
            } else {
                setCardStatus(card, "Mengunduh…", false);
                downloadFile(att.id, att.nama, metaMime(att.id), card);
            }
        });

        fileCards.add(card);
        updateCardMeta(card);
        Bitmap cached = thumbById.get(att.id);
        if (cached != null) {
            thumb.setImageBitmap(cached);
            thumb.setVisibility(View.VISIBLE);
        } else {
            maybeLoadThumbnail(card);
        }
        ensureFileMeta(att.id);
        return root;
    }

    private String fileIcon(Protocols.Attachment att) {
        String ext = fileExt(att.nama);
        if (isImageExt(ext)) {
            return "🖼️";
        }
        if ("mp4".equals(ext) || "mov".equals(ext) || "mkv".equals(ext)
                || "webm".equals(ext)) {
            return "🎬";
        }
        if ("mp3".equals(ext) || "wav".equals(ext) || "ogg".equals(ext)
                || "m4a".equals(ext)) {
            return "🎵";
        }
        if ("pdf".equals(ext)) {
            return "📕";
        }
        if ("zip".equals(ext) || "rar".equals(ext) || "7z".equals(ext)) {
            return "🗜️";
        }
        if ("md".equals(ext) || "markdown".equals(ext)) {
            return "📝";
        }
        return "media".equals(att.kategori) ? "🎞️" : "📄";
    }

    private String fileExt(String nama) {
        if (nama == null) {
            return "";
        }
        int dot = nama.lastIndexOf('.');
        return dot >= 0 && dot < nama.length() - 1
                ? nama.substring(dot + 1).toLowerCase(Locale.US) : "";
    }

    private boolean isImageExt(String ext) {
        return "png".equals(ext) || "jpg".equals(ext)
                || "jpeg".equals(ext) || "gif".equals(ext)
                || "webp".equals(ext) || "bmp".equals(ext);
    }

    private boolean isTextExt(String ext) {
        return "md".equals(ext) || "markdown".equals(ext)
                || "txt".equals(ext) || "text".equals(ext)
                || "json".equals(ext) || "csv".equals(ext)
                || "log".equals(ext) || "xml".equals(ext)
                || "yaml".equals(ext) || "yml".equals(ext)
                || "toml".equals(ext) || "ini".equals(ext)
                || "html".equals(ext) || "htm".equals(ext)
                || "css".equals(ext) || "js".equals(ext)
                || "ts".equals(ext) || "py".equals(ext)
                || "java".equals(ext) || "sh".equals(ext)
                || "kt".equals(ext) || "swift".equals(ext)
                || "c".equals(ext) || "cpp".equals(ext)
                || "h".equals(ext) || "rs".equals(ext)
                || "go".equals(ext) || "sql".equals(ext);
    }

    /** Text/markdown and images get an in-app preview. */
    private boolean isPreviewable(Protocols.Attachment att, String mime) {
        String ext = fileExt(att.nama);
        if (isTextExt(ext) || isImageExt(ext)) {
            return true;
        }
        return mime != null && (mime.startsWith("text/")
                || mime.startsWith("image/")
                || "application/json".equals(mime));
    }

    private boolean isImageFile(Protocols.Attachment att, String mime) {
        return isImageExt(fileExt(att.nama))
                || (mime != null && mime.startsWith("image/"));
    }

    private String metaMime(String id) {
        JSONObject meta = fileMetaById.get(id);
        return meta == null ? null : meta.optString("mime", null);
    }

    private void setCardStatus(FileCard card, String text, boolean error) {
        if (card == null || card.statusView == null) {
            return;
        }
        if (text == null || text.isEmpty()) {
            card.statusView.setVisibility(View.GONE);
            return;
        }
        card.statusView.setText(text);
        card.statusView.setTextColor(error
                ? Color.argb(230, 255, 170, 170)
                : Color.argb(210, 205, 220, 250));
        card.statusView.setVisibility(View.VISIBLE);
    }

    /** Kategori • ukuran • pengirim, filled in as metadata lands. */
    private void updateCardMeta(FileCard card) {
        JSONObject meta = fileMetaById.get(card.att.id);
        StringBuilder text = new StringBuilder();
        text.append("media".equals(card.att.kategori)
                ? "Media" : "Document");
        String ext = fileExt(card.att.nama);
        if (!ext.isEmpty()) {
            text.append(" • .").append(ext);
        }
        if (meta != null) {
            long ukuran = meta.optLong("ukuran", -1);
            if (ukuran >= 0) {
                text.append(" • ").append(formatSize(ukuran));
            }
            String pengirim = meta.optString("pengirim", "");
            if (!pengirim.isEmpty()) {
                text.append(" • dari ").append(pengirim);
            }
        }
        card.metaView.setText(text.toString());
        if (card.previewButton != null
                && isPreviewable(card.att, metaMime(card.att.id))) {
            card.previewButton.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Refresh Data Bank metadata (both kategori) when a card's file
     * is unknown, throttled so a burst of cards costs one listing.
     * Alpha uploading a file then sending the DM marker is exactly
     * the unknown-id case, so this also keeps sizes/senders fresh.
     */
    private void ensureFileMeta(String wantedId) {
        if (fileMetaById.containsKey(wantedId) || fileMetaLoading) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - fileMetaFetchedAt < 10000L && fileMetaFetchedAt > 0) {
            return;
        }
        fileMetaLoading = true;
        fileMetaFetchedAt = now;
        final int[] remaining = {2};
        for (final String kategori
                : new String[]{"document", "media"}) {
            ServerApi.listDatabank(AGENT_NAME, kategori,
                    new ServerApi.Callback() {
                        @Override
                        public void onSuccess(JSONObject json) {
                            JSONArray files = json.optJSONArray("files");
                            if (files != null) {
                                for (int i = 0; i < files.length(); i++) {
                                    JSONObject file =
                                            files.optJSONObject(i);
                                    if (file != null) {
                                        fileMetaById.put(String.valueOf(
                                                file.opt("id")), file);
                                    }
                                }
                            }
                            finishMetaLoad(remaining);
                        }

                        @Override
                        public void onError(String message) {
                            finishMetaLoad(remaining);
                        }
                    });
        }
    }

    private void finishMetaLoad(int[] remaining) {
        remaining[0]--;
        if (remaining[0] > 0) {
            return;
        }
        fileMetaLoading = false;
        for (FileCard card : new ArrayList<>(fileCards)) {
            updateCardMeta(card);
            maybeLoadThumbnail(card);
        }
    }

    /**
     * Image thumbnail from the file content itself (Data Bank has no
     * thumbnail endpoint), sampled down and cached. Skipped for very
     * large files so opening the thread never pulls 20 MB just to
     * decorate a card; tap-to-preview still fetches on demand.
     */
    private void maybeLoadThumbnail(final FileCard card) {
        final Protocols.Attachment att = card.att;
        if (!isImageFile(att, metaMime(att.id))
                || thumbById.containsKey(att.id)
                || thumbLoadingIds.contains(att.id)
                || thumbFailedIds.contains(att.id)) {
            return;
        }
        JSONObject meta = fileMetaById.get(att.id);
        if (meta == null) {
            return; // Wait for metadata (size guard) first.
        }
        if (meta.optLong("ukuran", 0) > THUMB_MAX_BYTES) {
            thumbFailedIds.add(att.id);
            return;
        }
        thumbLoadingIds.add(att.id);
        ServerApi.downloadDatabank(att.id, new ServerApi.Callback() {
            @Override
            public void onSuccess(JSONObject json) {
                thumbLoadingIds.remove(att.id);
                String base64 = json.optString("data_base64", "");
                if (base64.isEmpty()) {
                    thumbFailedIds.add(att.id);
                    return;
                }
                new Thread(() -> {
                    Bitmap bitmap = decodeSampled(base64, 512);
                    ui.post(() -> {
                        if (bitmap == null) {
                            thumbFailedIds.add(att.id);
                            return;
                        }
                        thumbById.put(att.id, bitmap);
                        for (FileCard other
                                : new ArrayList<>(fileCards)) {
                            if (att.id.equals(other.att.id)
                                    && other.thumbView != null) {
                                other.thumbView.setImageBitmap(bitmap);
                                other.thumbView.setVisibility(
                                        View.VISIBLE);
                            }
                        }
                    });
                }).start();
            }

            @Override
            public void onError(String message) {
                thumbLoadingIds.remove(att.id);
                thumbFailedIds.add(att.id);
                if (isNotFound(message)) {
                    setCardStatus(card,
                            "File tidak ditemukan di server.", true);
                }
            }
        });
    }

    /** Decode base64 image bytes sampled to about maxDim pixels. */
    private Bitmap decodeSampled(String base64, int maxDim) {
        try {
            byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= maxDim
                    || bounds.outHeight / (sample * 2) >= maxDim) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(
                    bytes, 0, bytes.length, options);
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isNotFound(String message) {
        return message != null && message.contains("HTTP 404");
    }

    /** Friendly file error: 404 means the server file is gone. */
    private String fileErrorText(String message) {
        return isNotFound(message)
                ? "File tidak ditemukan di server."
                : message;
    }

    /**
     * In-app preview: text/markdown in a scrollable selectable
     * dialog, images full-width. Content is cached per file id so
     * reopening is instant; Unduh stays one tap away in the dialog.
     */
    private void previewFile(final FileCard card) {
        final Protocols.Attachment att = card.att;
        if (isImageFile(att, metaMime(att.id))) {
            Bitmap cached = thumbById.get(att.id);
            setCardStatus(card, "Memuat pratinjau…", false);
            ServerApi.downloadDatabank(att.id, new ServerApi.Callback() {
                @Override
                public void onSuccess(JSONObject json) {
                    setCardStatus(card, null, false);
                    String base64 = json.optString("data_base64", "");
                    if (base64.isEmpty()) {
                        setCardStatus(card,
                                "Server tidak mengirim isi file.", true);
                        return;
                    }
                    new Thread(() -> {
                        Bitmap bitmap = decodeSampled(base64, 1600);
                        ui.post(() -> {
                            if (bitmap == null) {
                                setCardStatus(card, "Gambar tidak bisa "
                                        + "ditampilkan.", true);
                            } else {
                                showImagePreview(att, bitmap);
                            }
                        });
                    }).start();
                }

                @Override
                public void onError(String message) {
                    setCardStatus(card, fileErrorText(message), true);
                    toast(fileErrorText(message));
                    if (cached != null) {
                        showImagePreview(att, cached);
                    }
                }
            });
            return;
        }
        String cachedText = previewTextById.get(att.id);
        if (cachedText != null) {
            showTextPreview(att, cachedText);
            return;
        }
        setCardStatus(card, "Memuat pratinjau…", false);
        ServerApi.downloadDatabank(att.id, new ServerApi.Callback() {
            @Override
            public void onSuccess(JSONObject json) {
                setCardStatus(card, null, false);
                String base64 = json.optString("data_base64", "");
                if (base64.isEmpty()) {
                    setCardStatus(card,
                            "Server tidak mengirim isi file.", true);
                    return;
                }
                new Thread(() -> {
                    String text;
                    try {
                        byte[] bytes = Base64.decode(
                                base64, Base64.DEFAULT);
                        text = new String(bytes, StandardCharsets.UTF_8);
                    } catch (Exception e) {
                        text = null;
                    }
                    final String result = text;
                    ui.post(() -> {
                        if (result == null) {
                            setCardStatus(card, "File tidak bisa dibaca "
                                    + "sebagai teks.", true);
                            return;
                        }
                        String shown = result;
                        if (shown.length() > PREVIEW_MAX_CHARS) {
                            shown = shown.substring(0, PREVIEW_MAX_CHARS)
                                    + "\n\n… (pratinjau dipotong, unduh "
                                    + "file untuk isi lengkapnya)";
                        }
                        previewTextById.put(att.id, shown);
                        showTextPreview(att, shown);
                    });
                }).start();
            }

            @Override
            public void onError(String message) {
                setCardStatus(card, fileErrorText(message), true);
                toast(fileErrorText(message));
            }
        });
    }

    private void showTextPreview(final Protocols.Attachment att,
                                 String text) {
        ScrollView scroll = new ScrollView(activity);
        TextView body = new TextView(activity);
        body.setText(text);
        body.setTextSize(13.5f);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextIsSelectable(true);
        body.setPadding(dp(20), dp(14), dp(20), dp(14));
        scroll.addView(body);
        new AlertDialog.Builder(activity)
                .setTitle(att.nama)
                .setView(scroll)
                .setNegativeButton("Tutup", null)
                .setPositiveButton("⬇ Unduh", (dialog, which) ->
                        downloadFile(att.id, att.nama,
                                metaMime(att.id), null))
                .show();
    }

    private void showImagePreview(final Protocols.Attachment att,
                                  Bitmap bitmap) {
        ScrollView scroll = new ScrollView(activity);
        ImageView image = new ImageView(activity);
        image.setImageBitmap(bitmap);
        image.setAdjustViewBounds(true);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription(att.nama);
        scroll.addView(image);
        new AlertDialog.Builder(activity)
                .setTitle(att.nama)
                .setView(scroll)
                .setNegativeButton("Tutup", null)
                .setPositiveButton("⬇ Unduh", (dialog, which) ->
                        downloadFile(att.id, att.nama,
                                metaMime(att.id), null))
                .show();
    }

    private void sendComposer() {
        // Duplicate-send guard: while a send is in flight the Kirim
        // button is disabled and repeat taps are ignored. (v3.1 only
        // disabled the composer text field, so tapping Kirim again
        // re-posted the same text — Joe's triple message.)
        if (sendInFlight || uploadInFlight || historyDeleteInFlight) {
            return;
        }
        String isi = agentComposer.getText().toString().trim();
        if (isi.isEmpty()) {
            toast("Tulis pesan dulu.");
            return;
        }
        String text = center ? "[SAYA] " + isi
                : "[[MG-DM:" + DM_SLOT + "]] " + isi;
        sendInFlight = true;
        updateComposerEnabled();
        ServerApi.postMessage("Joe", "Mastermind", "chat", text,
                new ServerApi.Callback() {
                    @Override
                    public void onSuccess(JSONObject json) {
                        sendInFlight = false;
                        agentComposer.setText("");
                        updateComposerEnabled();
                        forceScrollNextRender = true;
                        mergePostedMessage(json);
                        fetchMessages(true, false, true);
                    }

                    @Override
                    public void onError(String message) {
                        sendInFlight = false;
                        updateComposerEnabled();
                        toast("Pesan gagal terkirim. " + message);
                    }
                });
    }

    /** Composer controls follow the in-flight guards. */
    private void updateComposerEnabled() {
        boolean busy = sendInFlight || uploadInFlight
                || historyDeleteInFlight;
        if (agentComposer != null) {
            agentComposer.setEnabled(!busy);
        }
        if (agentSendButton != null) {
            agentSendButton.setEnabled(!busy);
            agentSendButton.setText(sendInFlight ? "Mengirim…"
                    : "Kirim");
            agentSendButton.setAlpha(busy ? 0.55f : 1f);
        }
        if (agentAttachButton != null) {
            agentAttachButton.setEnabled(!busy);
            agentAttachButton.setAlpha(busy ? 0.55f : 1f);
        }
        if (agentDeleteHistoryButton != null) {
            agentDeleteHistoryButton.setEnabled(!historyDeleteInFlight);
            agentDeleteHistoryButton.setAlpha(
                    historyDeleteInFlight ? 0.55f : 1f);
        }
    }

    // ------------------------------------------------------------------
    // Delete Agent history (only the [[MG-DM:alpha]] thread)
    // ------------------------------------------------------------------

    /**
     * Strict thread membership for deletion: only messages carrying
     * the [[MG-DM:alpha]] marker. Room messages, quests, and other
     * agents' DMs are never touched. The scoped Alpha token may
     * DELETE /api/messages/<id> (server _alpha_rute_boleh), but the
     * mass-delete DELETE /api/messages is deliberately NOT used.
     */
    private List<Protocols.Msg> agentThreadMessages() {
        // Omega: room messages only (DMs/quests never touched).
        // Agent APKs: only their [[MG-DM:<slot>]] thread.
        return center ? dmMessages() : dmThreadOnly();
    }

    private List<Protocols.Msg> dmThreadOnly() {
        List<Protocols.Msg> result = new ArrayList<>();
        for (Protocols.Msg msg : messages) {
            if (DM_SLOT.equalsIgnoreCase(
                    Protocols.dmSlotId(msg.text))) {
                result.add(msg);
            }
        }
        return result;
    }

    private void confirmDeleteHistory() {
        if (historyDeleteInFlight) {
            return;
        }
        final List<Protocols.Msg> thread = agentThreadMessages();
        if (thread.isEmpty()) {
            toast(center ? "Belum ada history Muse Talk."
                    : "Belum ada history chat dengan " + AGENT_NAME + ".");
            return;
        }
        new AlertDialog.Builder(activity)
                .setTitle(center ? "Hapus history Muse Talk?"
                        : "Hapus history chat?")
                .setMessage((center
                        ? "Hapus semua history ruang Muse Talk? "
                        : "Hapus semua history chat dengan " + AGENT_NAME
                                + "? ")
                        + "Tindakan ini tidak bisa dibatalkan.\n\n"
                        + thread.size() + " pesan di "
                        + (center ? "ruang ini" : "thread ini")
                        + " akan dihapus dari server.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus", (dialog, which) -> {
                    historyDeleteInFlight = true;
                    updateComposerEnabled();
                    deleteHistoryMessages(thread, 0, 0);
                })
                .show();
    }

    /** Delete thread messages one by one, with honest progress. */
    private void deleteHistoryMessages(final List<Protocols.Msg> thread,
                                       final int index,
                                       final int failures) {
        if (index >= thread.size()) {
            historyDeleteInFlight = false;
            updateComposerEnabled();
            hideStatus(agentSection);
            forceScrollNextRender = true;
            renderAgent();
            if (failures > 0) {
                toast("History terhapus sebagian: " + failures
                        + " dari " + thread.size()
                        + " pesan gagal dihapus.");
                // Full refetch so the view shows the server truth.
                fetchMessages(false, true, true);
            } else {
                toast(center ? "Semua history Muse Talk dihapus."
                        : "Semua history chat dengan " + AGENT_NAME
                                + " dihapus.");
                fetchMessages(true, false, true);
            }
            return;
        }
        showLoading(agentSection, "Menghapus history… ("
                + (index + 1) + "/" + thread.size() + ")");
        final Protocols.Msg msg = thread.get(index);
        if (msg.id == null || msg.id.isEmpty()) {
            deleteHistoryMessages(thread, index + 1, failures + 1);
            return;
        }
        ServerApi.deleteMessage(msg.id, new ServerApi.Callback() {
            @Override
            public void onSuccess(JSONObject json) {
                // Tombstone + local removal + watermark stays put:
                // auto-sync can never resurrect the deleted message.
                tombstoneIds.add(msg.id);
                messages.remove(msg);
                deleteHistoryMessages(thread, index + 1, failures);
            }

            @Override
            public void onError(String message) {
                deleteHistoryMessages(thread, index + 1, failures + 1);
            }
        });
    }

    // ------------------------------------------------------------------
    // Quest
    // ------------------------------------------------------------------

    private void renderQuests() {
        List<Protocols.Quest> quests = Protocols.decodeQuests(messages);
        if (center) {
            // Omega UI only knows Omega/Alpha/Beta/Gamma quests.
            List<Protocols.Quest> filtered = new ArrayList<>();
            for (Protocols.Quest quest : quests) {
                if ("omega".equalsIgnoreCase(quest.slotId)
                        || "alpha".equalsIgnoreCase(quest.slotId)
                        || "beta".equalsIgnoreCase(quest.slotId)
                        || "gamma".equalsIgnoreCase(quest.slotId)) {
                    filtered.add(quest);
                }
            }
            quests = filtered;
        }
        StringBuilder hashBuilder = new StringBuilder();
        for (Protocols.Quest quest : quests) {
            hashBuilder.append(quest.id).append(':')
                    .append(quest.diubah).append(';');
        }
        int hash = hashBuilder.toString().hashCode();
        if (hash == lastQuestHash && messagesLoaded) {
            return;
        }
        lastQuestHash = hash;
        questSection.list.removeAllViews();
        if (quests.isEmpty()) {
            questSection.list.addView(emptyText(
                    "Belum ada quest tersinkron."));
        }
        for (Protocols.Quest quest : quests) {
            questSection.list.addView(questCard(quest));
        }
    }

    private View questCard(final Protocols.Quest quest) {
        LinearLayout card = glassCard();
        TextView title = new TextView(activity);
        title.setText(quest.judul.isEmpty() ? "(tanpa judul)" : quest.judul);
        title.setTextSize(16.5f);
        title.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        title.setTextColor(Color.WHITE);
        card.addView(title);

        LinearLayout chips = new LinearLayout(activity);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.addView(chip(quest.status, statusColor(quest.status)));
        if (center && !quest.slotId.isEmpty()) {
            String slotName = quest.slotId.substring(0, 1).toUpperCase()
                    + quest.slotId.substring(1).toLowerCase();
            chips.addView(chip("untuk " + slotName,
                    Color.argb(110, 70, 90, 140)));
        }
        chips.addView(chip("Prioritas " + quest.prioritas,
                priorityColor(quest.prioritas)));
        if (!quest.pemberi.isEmpty()) {
            chips.addView(chip("dari " + quest.pemberi,
                    Color.argb(110, 70, 90, 140)));
        }
        LinearLayout.LayoutParams chipsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        chipsParams.topMargin = dp(8);
        card.addView(chips, chipsParams);

        if (!quest.deskripsi.isEmpty()) {
            TextView desc = new TextView(activity);
            desc.setText(quest.deskripsi);
            desc.setTextSize(14);
            desc.setTextColor(Color.argb(225, 215, 228, 250));
            desc.setLineSpacing(dp(2), 1f);
            LinearLayout.LayoutParams descParams =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            descParams.topMargin = dp(8);
            card.addView(desc, descParams);
        }

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button edit = pillButton("✎ Edit", true);
        edit.setOnClickListener(v -> {
            haptic(v);
            showQuestDialog(quest);
        });
        Button delete = pillButton("Hapus", false);
        delete.setTextColor(Color.rgb(255, 138, 138));
        delete.setOnClickListener(v -> {
            haptic(v);
            confirmDeleteQuest(quest);
        });
        actions.addView(edit, weightedParams(0));
        actions.addView(delete, weightedParams(dp(8)));
        LinearLayout.LayoutParams actionsParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsParams.topMargin = dp(12);
        card.addView(actions, actionsParams);
        return card;
    }

    private int statusColor(String status) {
        if ("Selesai".equals(status)) {
            return Color.rgb(46, 125, 50);
        }
        if ("Review".equals(status)) {
            return Color.rgb(106, 27, 154);
        }
        if ("Dikerjakan".equals(status)) {
            return Color.rgb(21, 101, 192);
        }
        return Color.rgb(120, 80, 20);
    }

    private int priorityColor(String prioritas) {
        if ("Tinggi".equals(prioritas)) {
            return accentDark;
        }
        if ("Rendah".equals(prioritas)) {
            return Color.rgb(69, 90, 100);
        }
        return Color.rgb(230, 126, 0);
    }

    /** Create (existing == null) or edit a quest; posts encodeQuest. */
    private void showQuestDialog(final Protocols.Quest existing) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), dp(4));

        EditText judul = dialogField("Judul quest");
        EditText deskripsi = dialogField("Deskripsi (maks 1500 karakter)");
        deskripsi.setMinLines(3);
        deskripsi.setGravity(Gravity.TOP | Gravity.LEFT);
        Spinner prioritas = dialogSpinner(Protocols.PRIORITAS);
        Spinner status = dialogSpinner(Protocols.STATUS);
        final String[] slotLabels = {"Omega", "Alpha", "Beta", "Gamma"};
        final String[] slotIds = {"omega", "alpha", "beta", "gamma"};
        Spinner slot = center ? dialogSpinner(slotLabels) : null;
        if (slot != null) {
            slot.setSelection(existing == null ? 0
                    : indexOf(slotIds, existing.slotId, 0));
        }
        if (existing != null) {
            judul.setText(existing.judul);
            deskripsi.setText(existing.deskripsi);
            prioritas.setSelection(indexOf(Protocols.PRIORITAS,
                    existing.prioritas, 1));
            status.setSelection(indexOf(Protocols.STATUS,
                    existing.status, 0));
        } else {
            prioritas.setSelection(1);
        }
        if (slot != null) {
            form.addView(dialogLabel("Untuk agent"));
            form.addView(slot);
        }
        form.addView(dialogLabel("Judul"));
        form.addView(judul);
        form.addView(dialogLabel("Deskripsi"));
        form.addView(deskripsi);
        form.addView(dialogLabel("Prioritas"));
        form.addView(prioritas);
        form.addView(dialogLabel("Status"));
        form.addView(status);

        new AlertDialog.Builder(activity)
                .setTitle(existing == null
                        ? (center ? "Quest baru"
                                : "Quest baru untuk " + AGENT_NAME)
                        : "Edit quest")
                .setView(form)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan", (dialog, which) -> {
                    String judulText = judul.getText().toString().trim();
                    if (judulText.isEmpty()) {
                        toast("Judul quest tidak boleh kosong.");
                        return;
                    }
                    Protocols.Quest quest = new Protocols.Quest();
                    long now = System.currentTimeMillis();
                    if (existing != null) {
                        quest.id = existing.id;
                        quest.slotId = slot != null
                                ? slotIds[slot.getSelectedItemPosition()]
                                : existing.slotId;
                        quest.pemberi = existing.pemberi;
                        quest.dibuat = existing.dibuat;
                    } else {
                        quest.id = "q" + now + "-"
                                + (1000 + new Random().nextInt(9000));
                        quest.slotId = slot != null
                                ? slotIds[slot.getSelectedItemPosition()]
                                : DM_SLOT;
                        quest.pemberi = "Joe";
                        quest.dibuat = String.valueOf(now);
                    }
                    quest.judul = judulText;
                    quest.deskripsi = deskripsi.getText().toString().trim();
                    quest.prioritas = Protocols.PRIORITAS[
                            prioritas.getSelectedItemPosition()];
                    quest.status = Protocols.STATUS[
                            status.getSelectedItemPosition()];
                    quest.diubah = String.valueOf(now);
                    saveQuest(quest, existing == null);
                })
                .show();
    }

    private void saveQuest(Protocols.Quest quest, boolean isNew) {
        showLoading(questSection, "Menyimpan quest…");
        ServerApi.postMessage("Quest", "Mastermind", "brief",
                Protocols.encodeQuest(quest), new ServerApi.Callback() {
                    @Override
                    public void onSuccess(JSONObject json) {
                        toast(isNew ? "Quest dibuat." : "Quest disimpan.");
                        lastQuestHash = 0;
                        mergePostedMessage(json);
                        renderQuests();
                        fetchMessages(true, false, true);
                    }

                    @Override
                    public void onError(String message) {
                        showError(questSection, message,
                                () -> fetchMessages(false, true, true));
                    }
                });
    }

    private void confirmDeleteQuest(final Protocols.Quest quest) {
        new AlertDialog.Builder(activity)
                .setTitle("Hapus quest?")
                .setMessage("Quest \"" + quest.judul + "\" akan dihapus "
                        + "dari server untuk semua yang tersinkron "
                        + "(" + quest.messageIds.size()
                        + " pesan quest). Lanjutkan?")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus", (dialog, which) ->
                        deleteQuestMessages(quest, 0, 0))
                .show();
    }

    /** Delete every server message carrying this quest, one by one. */
    private void deleteQuestMessages(final Protocols.Quest quest,
                                     final int index,
                                     final int failures) {
        if (index >= quest.messageIds.size()) {
            if (failures > 0) {
                toast("Quest terhapus sebagian: " + failures
                        + " pesan gagal dihapus.");
            } else {
                toast("Quest dihapus.");
            }
            lastQuestHash = 0;
            fetchMessages(false, true, true);
            return;
        }
        showLoading(questSection, "Menghapus quest… ("
                + (index + 1) + "/" + quest.messageIds.size() + ")");
        ServerApi.deleteMessage(quest.messageIds.get(index),
                new ServerApi.Callback() {
                    @Override
                    public void onSuccess(JSONObject json) {
                        tombstoneIds.add(
                                quest.messageIds.get(index));
                        deleteQuestMessages(quest, index + 1, failures);
                    }

                    @Override
                    public void onError(String message) {
                        deleteQuestMessages(quest, index + 1, failures + 1);
                    }
                });
    }

    // ------------------------------------------------------------------
    // Data Bank
    // ------------------------------------------------------------------

    private void setDatabankKategori(String kategori) {
        databankKategori = kategori;
        styleTab(databankDocTab, "document".equals(kategori));
        styleTab(databankMediaTab, "media".equals(kategori));
        fetchDatabank();
    }

    private void styleTab(Button button, boolean active) {
        button.setBackground(active
                ? gradient(new int[]{accentDark,
                        accent},
                        GradientDrawable.Orientation.LEFT_RIGHT, dp(18),
                        Color.argb(110, 255, 160, 160))
                : glassPanel(dp(18), 100));
        button.setTextColor(Color.WHITE);
    }

    private void fetchDatabank() {
        if (!databankLoaded) {
            showLoading(databankSection, "Memuat Data Bank…");
        }
        final String kategori = databankKategori;
        ServerApi.listDatabank(AGENT_NAME, kategori,
                new ServerApi.Callback() {
                    @Override
                    public void onSuccess(JSONObject json) {
                        if (!kategori.equals(databankKategori)) {
                            return; // Stale tab response.
                        }
                        databankLoaded = true;
                        hideStatus(databankSection);
                        renderDatabank(json.optJSONArray("files"));
                    }

                    @Override
                    public void onError(String message) {
                        showError(databankSection, message,
                                SpacePanels.this::fetchDatabank);
                        if (!databankLoaded) {
                            renderEmpty(databankSection, "Belum ada data "
                                    + "— server belum bisa dihubungi.");
                        }
                    }
                });
    }

    private void renderDatabank(JSONArray files) {
        databankSection.list.removeAllViews();
        if (files == null || files.length() == 0) {
            databankSection.list.addView(emptyText("document".equals(
                    databankKategori)
                    ? "Belum ada document di Data Bank " + AGENT_NAME + "."
                    : "Belum ada media di Data Bank " + AGENT_NAME + "."));
            return;
        }
        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i);
            if (file != null) {
                databankSection.list.addView(databankRow(file));
            }
        }
    }

    private View databankRow(final JSONObject file) {
        final String id = String.valueOf(file.opt("id"));
        final String nama = file.optString("nama", "file");
        String mime = file.optString("mime", "");
        LinearLayout card = glassCard();
        card.setOnClickListener(v -> {
            haptic(v);
            downloadFile(id, nama, mime);
        });

        TextView title = new TextView(activity);
        Protocols.Attachment rowAtt = new Protocols.Attachment();
        rowAtt.id = id;
        rowAtt.kategori = databankKategori;
        rowAtt.nama = nama;
        title.setText(fileIcon(rowAtt) + "  " + nama);
        title.setTextSize(16);
        title.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        title.setTextColor(Color.WHITE);
        card.addView(title);

        TextView meta = new TextView(activity);
        StringBuilder metaText = new StringBuilder();
        metaText.append(formatSize(file.optLong("ukuran", -1)));
        String dibuat = Protocols.formatTime(
                String.valueOf(file.opt("dibuat")));
        if (!dibuat.isEmpty() && !"null".equals(dibuat)) {
            metaText.append("  •  ").append(dibuat);
        }
        String pengirim = file.optString("pengirim", "");
        if (!pengirim.isEmpty()) {
            metaText.append("  •  dari ").append(pengirim);
        }
        meta.setText(metaText.toString());
        meta.setTextSize(12.5f);
        meta.setLetterSpacing(0.02f);
        meta.setTextColor(Color.argb(205, 175, 195, 232));
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = dp(4);
        card.addView(meta, metaParams);

        // Row actions (v5.0): weighted so labels fit on one line at
        // phone width — primary widest, Hapus compact. Icon + text
        // stay on the same line (pillButton is single-line).
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button download = pillButton("⬇ Unduh/buka", true);
        download.setOnClickListener(v -> {
            haptic(v);
            downloadFile(id, nama, mime);
        });
        actions.addView(download, weightedParams(0, 1.45f));
        if (isPreviewable(rowAtt, mime)) {
            Button preview = pillButton("👁 Pratinjau", false);
            preview.setOnClickListener(v -> {
                haptic(v);
                FileCard previewCard = new FileCard();
                previewCard.att = rowAtt;
                previewFile(previewCard);
            });
            actions.addView(preview, weightedParams(dp(8), 1.1f));
        }
        Button delete = pillButton("Hapus", false);
        delete.setTextColor(Color.rgb(255, 138, 138));
        delete.setOnClickListener(v -> {
            haptic(v);
            confirmDeleteFile(id, nama);
        });
        actions.addView(delete, weightedParams(dp(8), 0.8f));
        LinearLayout.LayoutParams actionsParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsParams.topMargin = dp(12);
                card.addView(actions, actionsParams);
        return card;
    }

    private void confirmDeleteFile(final String id, String nama) {
        new AlertDialog.Builder(activity)
                .setTitle("Hapus file?")
                .setMessage("\"" + nama + "\" akan dihapus permanen dari "
                        + "Data Bank " + AGENT_NAME + " di server. Lanjutkan?")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus", (dialog, which) -> {
                    showLoading(databankSection, "Menghapus file…");
                    ServerApi.deleteDatabank(id, new ServerApi.Callback() {
                        @Override
                        public void onSuccess(JSONObject json) {
                            toast("File dihapus.");
                            fetchDatabank();
                        }

                        @Override
                        public void onError(String message) {
                            showError(databankSection, message,
                                    SpacePanels.this::fetchDatabank);
                        }
                    });
                })
                .show();
    }

    // ------------------------------------------------------------------
    // Attachment picker, upload, download
    // ------------------------------------------------------------------

    private void openPicker(String action) {
        if (uploadInFlight || sendInFlight || historyDeleteInFlight) {
            return;
        }
        pendingPickerAction = action;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "image/*", "video/*", "audio/*", "application/pdf",
                "text/*", "application/*"});
        try {
            activity.startActivityForResult(intent, PICKER_REQUEST);
        } catch (ActivityNotFoundException e) {
            toast("Tidak ada aplikasi pemilih file di perangkat ini.");
        }
    }

    /** Returns true when the result belonged to our picker. */
    boolean handleActivityResult(int requestCode, int resultCode,
                                 Intent data) {
        if (requestCode != PICKER_REQUEST) {
            return false;
        }
        String action = pendingPickerAction;
        pendingPickerAction = null;
        if (resultCode != Activity.RESULT_OK || data == null
                || data.getData() == null || action == null) {
            return true;
        }
        uploadPickedFile(data.getData(), action);
        return true;
    }

    private void uploadPickedFile(final Uri uri, final String action) {
        if (uploadInFlight) {
            return;
        }
        uploadInFlight = true;
        updateComposerEnabled();
        SectionView section = sectionView(
                "databank".equals(action) ? "databank" : action);
        showLoading(section, "Membaca file…");
        new Thread(() -> {
            try {
                ContentResolver resolver = activity.getContentResolver();
                String nama = queryDisplayName(resolver, uri);
                String mime = resolver.getType(uri);
                if (mime == null || mime.isEmpty()) {
                    mime = "application/octet-stream";
                }
                byte[] bytes = readCapped(resolver, uri);
                if (bytes == null) {
                    ui.post(() -> {
                        finishUpload();
                        showError(section,
                                "File melebihi batas 20 MB, tidak "
                                        + "diunggah.",
                                () -> hideStatus(section));
                    });
                    return;
                }
                String kategori = mime.startsWith("image/")
                        || mime.startsWith("video/")
                        || mime.startsWith("audio/")
                        ? "media" : "document";
                String base64 = Base64.encodeToString(bytes, Base64.NO_WRAP);
                final String namaFinal = nama;
                final String mimeFinal = mime;
                final String kategoriFinal = kategori;
                ui.post(() -> {
                    showLoading(section, "Mengunggah " + namaFinal + "…");
                    ServerApi.uploadDatabank(AGENT_NAME, kategoriFinal, namaFinal,
                            mimeFinal, "Joe", base64, new ServerApi.Callback() {
                                @Override
                                public void onSuccess(JSONObject json) {
                                    JSONObject file =
                                            json.optJSONObject("file");
                                    String id = file == null ? ""
                                            : String.valueOf(file.opt("id"));
                                    if ("databank".equals(action)) {
                                        finishUpload();
                                        toast("Terunggah ke Data Bank: "
                                                + namaFinal);
                                        databankKategori = kategoriFinal;
                                        styleTab(databankDocTab,
                                                "document".equals(kategoriFinal));
                                        styleTab(databankMediaTab,
                                                "media".equals(kategoriFinal));
                                        fetchDatabank();
                                    } else {
                                        sendAttachmentMessage(action, id,
                                                kategoriFinal, namaFinal);
                                    }
                                }

                                @Override
                                public void onError(String message) {
                                    finishUpload();
                                    showError(section, "Unggahan gagal. "
                                            + message,
                                            () -> hideStatus(section));
                                }
                            });
                });
            } catch (Exception e) {
                String detail = e.getMessage();
                ui.post(() -> {
                    finishUpload();
                    showError(section, "File tidak bisa dibaca"
                            + (detail == null ? "." : " (" + detail
                                    + ")."),
                            () -> hideStatus(section));
                });
            }
        }).start();
    }

    private void finishUpload() {
        uploadInFlight = false;
        updateComposerEnabled();
    }

    private void sendAttachmentMessage(String action, String fileId,
                                       String kategori, String nama) {
        // Attachments live in the private Agent thread (v3.1): upload
        // to Data Bank first, then post the [[MG-FILE:...]] marker as
        // a DM to Alpha with the composer text as caption.
        String caption = agentComposer.getText().toString().trim();
        String marker = Protocols.fileMarker(fileId, kategori, nama);
        String text = center
                ? "[SAYA] " + caption + "\n" + marker
                : "[[MG-DM:" + DM_SLOT + "]] " + caption + "\n" + marker;
        ServerApi.postMessage("Joe", "Mastermind", "chat", text,
                new ServerApi.Callback() {
                    @Override
                    public void onSuccess(JSONObject json) {
                        finishUpload();
                        agentComposer.setText("");
                        hideStatus(agentSection);
                        toast("Lampiran terkirim: " + nama);
                        forceScrollNextRender = true;
                        mergePostedMessage(json);
                        fetchMessages(true, false, true);
                    }

                    @Override
                    public void onError(String message) {
                        finishUpload();
                        showError(agentSection,
                                "File terunggah ke Data Bank, tetapi pesan "
                                        + "lampiran gagal terkirim. "
                                        + message,
                                () -> fetchMessages(false, false, true));
                    }
                });
    }

    /**
     * Download a Data Bank file and save it without extra permissions:
     * public Downloads/MuseGalaxyAlpha via MediaStore on API 29+
     * (then offered to a viewer app), app-specific Downloads folder on
     * older Android (path toasted; no FileProvider/AndroidX needed).
     */
    private void downloadFile(String id, String namaHint, String mimeHint) {
        downloadFile(id, namaHint, mimeHint, null);
    }

    private void downloadFile(String id, String namaHint, String mimeHint,
                              final FileCard card) {
        toast("Mengunduh " + namaHint + "…");
        ServerApi.downloadDatabank(id, new ServerApi.Callback() {
            @Override
            public void onSuccess(JSONObject json) {
                JSONObject file = json.optJSONObject("file");
                String nama = file != null
                        ? file.optString("nama", namaHint) : namaHint;
                String mime = file != null
                        ? file.optString("mime", mimeHint) : mimeHint;
                if (mime == null || mime.isEmpty()) {
                    mime = "application/octet-stream";
                }
                String base64 = json.optString("data_base64", "");
                if (base64.isEmpty()) {
                    setCardStatus(card,
                            "Server tidak mengirim isi file.", true);
                    toast("Server tidak mengirim isi file.");
                    return;
                }
                final String finalNama = nama;
                final String finalMime = mime;
                new Thread(() -> {
                    try {
                        byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                        SavedFile saved = saveToDownloads(bytes, finalNama,
                                finalMime);
                        ui.post(() -> {
                            setCardStatus(card, null, false);
                            toast("Tersimpan: " + saved.displayPath);
                            if (saved.uri != null) {
                                openSavedFile(saved.uri, finalMime);
                            }
                        });
                    } catch (Exception e) {
                        String detail = e.getMessage();
                        ui.post(() -> {
                            setCardStatus(card, "Unduhan gagal disimpan"
                                    + (detail == null ? "."
                                            : ": " + detail), true);
                            toast("Unduhan gagal disimpan"
                                    + (detail == null ? "."
                                            : ": " + detail));
                        });
                    }
                }).start();
            }

            @Override
            public void onError(String message) {
                // 404 = file deleted/missing on the server; say so
                // plainly on the card and in the toast.
                setCardStatus(card, fileErrorText(message), true);
                toast(isNotFound(message)
                        ? "File tidak ditemukan di server."
                        : "Unduhan gagal. " + message);
            }
        });
    }

    private static final class SavedFile {
        Uri uri;
        String displayPath;
    }

    private SavedFile saveToDownloads(byte[] bytes, String nama, String mime)
            throws Exception {
        String safeNama = sanitizeFileName(nama);
        SavedFile saved = new SavedFile();
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, safeNama);
            values.put(MediaStore.Downloads.MIME_TYPE, mime);
            values.put(MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/MuseGalaxy" + AGENT_NAME);
            values.put(MediaStore.Downloads.IS_PENDING, 1);
            ContentResolver resolver = activity.getContentResolver();
            Uri uri = resolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                throw new IllegalStateException(
                        "MediaStore menolak file baru");
            }
            OutputStream out = resolver.openOutputStream(uri);
            if (out == null) {
                throw new IllegalStateException(
                        "tidak bisa membuka stream unduhan");
            }
            out.write(bytes);
            out.close();
            values.clear();
            values.put(MediaStore.Downloads.IS_PENDING, 0);
            resolver.update(uri, values, null, null);
            saved.uri = uri;
            saved.displayPath = "Download/MuseGalaxy" + AGENT_NAME + "/" + safeNama;
            return saved;
        }
        File dir = activity.getExternalFilesDir(
                Environment.DIRECTORY_DOWNLOADS);
        if (dir == null) {
            dir = activity.getCacheDir();
        }
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File file = uniqueFile(dir, safeNama);
        FileOutputStream out = new FileOutputStream(file);
        out.write(bytes);
        out.close();
        saved.uri = null;
        saved.displayPath = file.getAbsolutePath();
        return saved;
    }

    private void openSavedFile(Uri uri, String mime) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, mime);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            toast("Tersimpan di Download/MuseGalaxy" + AGENT_NAME + "; tidak ada "
                    + "aplikasi untuk membukanya langsung.");
        }
    }

    private File uniqueFile(File dir, String nama) {
        File file = new File(dir, nama);
        if (!file.exists()) {
            return file;
        }
        int dot = nama.lastIndexOf('.');
        String base = dot > 0 ? nama.substring(0, dot) : nama;
        String ext = dot > 0 ? nama.substring(dot) : "";
        for (int i = 1; ; i++) {
            file = new File(dir, base + " (" + i + ")" + ext);
            if (!file.exists()) {
                return file;
            }
        }
    }

    private String sanitizeFileName(String nama) {
        String safe = nama == null ? "file"
                : nama.replaceAll("[/\\\\:*?\"<>|]", "_").trim();
        return safe.isEmpty() ? "file" : safe;
    }

    private String queryDisplayName(ContentResolver resolver, Uri uri) {
        Cursor cursor = null;
        try {
            cursor = resolver.query(uri, null, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(
                        OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    String name = cursor.getString(index);
                    if (name != null && !name.trim().isEmpty()) {
                        return name.trim();
                    }
                }
            }
        } catch (Exception ignored) {
            // Fall through to the generic name.
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return "file";
    }

    /** Read the picked file; null when it exceeds the 20 MB limit. */
    private byte[] readCapped(ContentResolver resolver, Uri uri)
            throws Exception {
        InputStream in = resolver.openInputStream(uri);
        if (in == null) {
            throw new IllegalStateException("stream file kosong");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[65536];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > MAX_FILE_BYTES) {
                in.close();
                return null;
            }
            out.write(buffer, 0, read);
        }
        in.close();
        return out.toByteArray();
    }

    // ------------------------------------------------------------------
    // Small UI helpers (Futuristic Space glass + red accent)
    // ------------------------------------------------------------------

    private GradientDrawable gradient(int[] colors,
                                      GradientDrawable.Orientation orientation,
                                      int radiusPx, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable(orientation, colors);
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(radiusPx);
        if (strokeColor != Color.TRANSPARENT) {
            drawable.setStroke(Math.max(1, dp(1)), strokeColor);
        }
        return drawable;
    }

    /** Glassy translucent panel with a soft layered border glow. */
    private GradientDrawable glassPanel(int radiusPx, int alpha) {
        return gradient(new int[]{
                        Color.argb(alpha, 34, 22, 44),
                        Color.argb(alpha, 13, 16, 34)},
                GradientDrawable.Orientation.TL_BR, radiusPx,
                Color.argb(90, 255, 140, 140));
    }

    private LinearLayout glassCard() {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(glassPanel(dp(22), 165));
        card.setElevation(dp(6));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(12);
        card.setLayoutParams(params);
        return card;
    }

    private Button pillButton(String text, boolean primary) {
        Button button = new Button(activity);
        button.setText(text);
        button.setTextSize(13.5f);
        button.setAllCaps(false);
        button.setSingleLine(true);
        button.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        button.setTextColor(Color.WHITE);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(10), dp(6), dp(10), dp(6));
        button.setElevation(dp(3));
        button.setBackground(primary
                ? gradient(new int[]{accentDark,
                        accent, accentBright},
                        GradientDrawable.Orientation.LEFT_RIGHT, dp(18),
                        Color.argb(110, 255, 170, 170))
                : glassPanel(dp(18), 110));
        return button;
    }

    private TextView chip(String text, int color) {
        TextView chip = new TextView(activity);
        chip.setText(text);
        chip.setTextSize(11.5f);
        chip.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        chip.setTextColor(Color.WHITE);
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        chip.setBackground(gradient(new int[]{color, color},
                GradientDrawable.Orientation.LEFT_RIGHT, dp(12),
                Color.argb(80, 255, 255, 255)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.rightMargin = dp(6);
        chip.setLayoutParams(params);
        return chip;
    }

    private TextView noteText(String text) {
        TextView note = new TextView(activity);
        note.setText(text);
        note.setTextSize(12.5f);
        note.setTextColor(Color.argb(190, 200, 214, 240));
        note.setLineSpacing(dp(2), 1f);
        note.setPadding(0, 0, dp(10), 0);
        return note;
    }

    private TextView emptyText(String text) {
        TextView empty = new TextView(activity);
        empty.setText(text);
        empty.setTextSize(14.5f);
        empty.setTextColor(Color.argb(180, 200, 214, 240));
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(24), dp(40), dp(24), dp(40));
        return empty;
    }

    private void renderEmpty(SectionView section, String text) {
        if (section.list.getChildCount() == 0) {
            section.list.addView(emptyText(text));
        }
    }

    private EditText dialogField(String hint) {
        EditText field = new EditText(activity);
        field.setHint(hint);
        field.setTextSize(15);
        return field;
    }

    private TextView dialogLabel(String text) {
        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextSize(13);
        label.setTypeface(Typeface.create("sans-serif-medium",
                Typeface.NORMAL));
        label.setPadding(0, dp(12), 0, dp(2));
        return label;
    }

    private Spinner dialogSpinner(String[] values) {
        Spinner spinner = new Spinner(activity);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity,
                android.R.layout.simple_spinner_item, values);
        adapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        return spinner;
    }

    private LinearLayout.LayoutParams weightedParams(int leftMargin) {
        return weightedParams(leftMargin, 1f);
    }

    private LinearLayout.LayoutParams weightedParams(int leftMargin,
                                                     float weight) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, dp(48), weight);
        params.leftMargin = leftMargin;
        return params;
    }

    private int indexOf(String[] values, String wanted, int fallback) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(wanted)) {
                return i;
            }
        }
        return fallback;
    }

    private boolean isNearBottom(ScrollView scroll) {
        View child = scroll.getChildAt(0);
        if (child == null) {
            return true;
        }
        int bottom = child.getHeight() - scroll.getHeight();
        return bottom <= 0 || scroll.getScrollY() >= bottom - dp(160);
    }

    private void scrollToBottom(final ScrollView scroll) {
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private String formatSize(long bytes) {
        if (bytes < 0) {
            return "ukuran tidak diketahui";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.US, "%.0f KB", kb);
        }
        return String.format(Locale.US, "%.1f MB", kb / 1024.0);
    }

    private void haptic(View view) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    private void toast(String text) {
        Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
    }

    private int dp(int value) {
        return Math.round(value
                * activity.getResources().getDisplayMetrics().density);
    }
}
