package com.musegalaxy.wrapper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.LinearLayout;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Omega v3.3 team avatars: bundled Alpha (A2) / Beta (2B) /
 * Gamma (9S) portraits (assets/team/*.jpg, shipped in the Omega
 * APK only) so the Muse Talk room shows the team's real avatars
 * instead of letter badges. Omega v3.4: Omega itself is pinned
 * to the bundled NieR: Automata final-boss portrait
 * (assets/team/omega.jpg, silver-gold ring) after the scanner
 * cached a wrong fluffy creature; Joe gets a gold letter-"J"
 * badge. Unknown senders keep the letter fallback.
 * In APKs without the team assets every lookup returns null and
 * callers fall back to letters, so agent APKs are unaffected.
 */
final class TeamAvatars {

    private static final Map<String, Bitmap> CACHE = new HashMap<>();
    private static final Map<String, Boolean> MISSING = new HashMap<>();

    private TeamAvatars() {
    }

    /** Bundled portrait for omega/alpha/beta/gamma, or null. */
    static Bitmap bitmap(Context context, String suffix) {
        if (suffix == null) {
            return null;
        }
        String key = suffix.toLowerCase();
        if (!"omega".equals(key) && !"alpha".equals(key)
                && !"beta".equals(key) && !"gamma".equals(key)) {
            return null;
        }
        Bitmap cached = CACHE.get(key);
        if (cached != null || Boolean.TRUE.equals(MISSING.get(key))) {
            return cached;
        }
        Bitmap bmp = null;
        try (InputStream in = context.getAssets()
                .open("team/" + key + ".jpg")) {
            bmp = BitmapFactory.decodeStream(in);
        } catch (Exception ignored) {
            bmp = null;
        }
        if (bmp == null) {
            MISSING.put(key, Boolean.TRUE);
        } else {
            CACHE.put(key, bmp);
        }
        return bmp;
    }

    /**
     * Circular badge for a Muse Talk sender: team portrait with
     * the agent's colored ring (Omega pinned boss, silver-gold
     * ring; Alpha red, Beta blue, Gamma emerald), gold "J" for
     * Joe/Mastermind, letter fallback otherwise.
     */
    static AvatarSync.AvatarBadge badgeForSender(Context context,
            int sizePx, String sender) {
        String name = sender == null ? "" : sender.trim();
        if ("Joe".equalsIgnoreCase(name)
                || "Mastermind".equalsIgnoreCase(name)) {
            return new AvatarSync.AvatarBadge(context, sizePx, "J",
                    Color.rgb(212, 160, 32));
        }
        AgentConfig config = AgentConfig.bySuffix(name.toLowerCase());
        String letter = name.isEmpty() ? "?"
                : name.substring(0, 1).toUpperCase();
        int ring = config != null && config.isCenter()
                ? Color.rgb(216, 196, 150) // Omega silver-gold
                : config != null ? config.accentColor()
                : Color.rgb(120, 130, 160);
        AvatarSync.AvatarBadge badge = new AvatarSync.AvatarBadge(
                context, sizePx, letter, ring);
        if (config != null) {
            Bitmap bmp = bitmap(context, config.suffix);
            if (bmp != null) {
                badge.applyAvatar(bmp);
            }
        }
        badge.setContentDescription(name.isEmpty() ? "Pengirim" : name);
        return badge;
    }

    /**
     * Overlapping team stack (Omega pinned boss first, then
     * Alpha, Beta, Gamma) for the Muse Talk header
     * Kendali. The avatarSync parameter is kept for call-site
     * compatibility; Omega's badge is bundled/pinned (v3.4) and
     * is never overwritten by the scanner.
     */
    static LinearLayout stack(Context context, int sizePx,
                              AvatarSync avatarSync) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        String[] names = {"Omega", "Alpha", "Beta", "Gamma"};
        for (int i = 0; i < names.length; i++) {
            AvatarSync.AvatarBadge badge = badgeForSender(
                    context, sizePx, names[i]);
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(sizePx, sizePx);
            if (i > 0) {
                params.leftMargin = -sizePx / 4;
            }
            row.addView(badge, params);
        }
        row.setContentDescription("Tim Omega, Alpha, Beta, Gamma");
        return row;
    }
}
