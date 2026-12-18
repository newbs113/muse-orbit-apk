package com.musegalaxy.wrapper;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-variant configuration for the six separate agent APKs.
 *
 * One shared codebase builds every variant; only the applicationId, label,
 * icon color, and this config differ. The running APK identifies itself
 * from its package name (com.musegalaxy.&lt;suffix&gt;): its own entry is
 * the big central planet in the galaxy home.
 *
 * Design rule (Joe): Omega is the center of the galaxy — only the Omega
 * APK has the other five agents orbiting as tappable orbs that launch
 * each agent's own APK. Alpha/Beta/Teta/Kuanta/Penta are single-agent,
 * single-session APKs with a lone planet: no orbiting planets, no orbit
 * lines, no bottom menu bar, and no multi-session UI.
 *
 * Colors are linear-ish RGB triples matching the launcher icon colors:
 * Omega black, Alpha red, Beta blue, Gamma emerald green, Teta green,
 * Kuanta purple, Penta orange (exact spellings).
 */
final class AgentConfig {

    final String name;
    final String suffix;
    /** Orb sphere color when this agent orbits another agent's planet. */
    final float[] orbColor;
    /** Orbit ring color (light for Omega so its ring stays visible). */
    final float[] ringColor;
    /** Central planet body color: dark, tinted with the agent color. */
    final float[] planetColor;
    /** Central planet rim color: bright version of the agent color. */
    final float[] planetRimColor;
    /** Glow halo color behind the central planet. */
    final float[] glowColor;

    private AgentConfig(String name, String suffix,
                        float[] orbColor, float[] ringColor,
                        float[] planetColor, float[] planetRimColor,
                        float[] glowColor) {
        this.name = name;
        this.suffix = suffix;
        this.orbColor = orbColor;
        this.ringColor = ringColor;
        this.planetColor = planetColor;
        this.planetRimColor = planetRimColor;
        this.glowColor = glowColor;
    }

    String packageName() {
        return "com.musegalaxy." + suffix;
    }

    /** Omega is the center; only it gets orbiting agent orbs. */
    boolean isCenter() {
        return "omega".equals(suffix);
    }

    /** Online panels exist in Alpha (v3.0+), Beta (v5.2), Gamma
     *  (v5.3), and Omega (v3.0 center: Muse Talk room + Agent list
     *  + Quest/Data Bank/Ruang Hampa). Other variants keep
     *  Orbit/Memory/Token until Joe rolls the pattern out. */
    boolean hasOnlinePanels() {
        return isCenter() || "alpha".equals(suffix)
                || "beta".equals(suffix) || "gamma".equals(suffix);
    }

    /** Agents shown in Omega's Orbit/Agent UI (Joe, 2026-12-17):
     *  only Alpha, Beta, Gamma orbit Omega. */
    static List<AgentConfig> orbitAgents() {
        List<AgentConfig> result = new ArrayList<>();
        for (AgentConfig config : ALL) {
            if ("alpha".equals(config.suffix)
                    || "beta".equals(config.suffix)
                    || "gamma".equals(config.suffix)) {
                result.add(config);
            }
        }
        return result;
    }

    static AgentConfig bySuffix(String suffix) {
        for (AgentConfig config : ALL) {
            if (config.suffix.equals(suffix)) {
                return config;
            }
        }
        return null;
    }

    /** A2 voice clips + bundled avatar fallback ship in Alpha only. */
    boolean hasVoice() {
        return "alpha".equals(suffix);
    }

    /** Accent color as an Android color int. Omega's orb color is
     *  near-black (black identity), so its UI accent is the pale
     *  silver-blue rim color; other agents use their orb color. */
    int accentColor() {
        float[] c = isCenter() ? planetRimColor : orbColor;
        return android.graphics.Color.rgb(
                Math.round(c[0] * 255),
                Math.round(c[1] * 255),
                Math.round(c[2] * 255));
    }

    // Canonical order. Omega's orbiting orbs (v3.0) are only
    // Alpha, Beta, Gamma (see orbitAgents()).
    private static final AgentConfig[] ALL = {
            new AgentConfig("Omega", "omega",
                    new float[]{0.07f, 0.07f, 0.09f},
                    new float[]{0.75f, 0.82f, 1.00f},
                    new float[]{0.035f, 0.045f, 0.075f},
                    new float[]{0.75f, 0.85f, 1.00f},
                    new float[]{0.45f, 0.55f, 0.85f}),
            colored("Alpha", "alpha", 0.83f, 0.18f, 0.18f),
            colored("Beta", "beta", 0.08f, 0.40f, 0.75f),
            // Gamma (Joe, 2026-12-16): new agent after Beta, emerald
            // green (brighter/more saturated than Teta's green).
            colored("Gamma", "gamma", 0.00f, 0.66f, 0.42f),
            colored("Teta", "teta", 0.18f, 0.49f, 0.20f),
            colored("Kuanta", "kuanta", 0.48f, 0.12f, 0.64f),
            colored("Penta", "penta", 0.94f, 0.43f, 0.00f),
    };

    /** Colored agent: dark tinted planet, bright rim/glow of same hue. */
    private static AgentConfig colored(String name, String suffix,
                                       float r, float g, float b) {
        return new AgentConfig(name, suffix,
                new float[]{r, g, b},
                new float[]{r, g, b},
                new float[]{r * 0.16f + 0.02f, g * 0.16f + 0.02f,
                        b * 0.16f + 0.03f},
                new float[]{Math.min(1f, r + 0.40f), Math.min(1f, g + 0.40f),
                        Math.min(1f, b + 0.40f)},
                new float[]{r * 0.65f + 0.20f, g * 0.65f + 0.20f,
                        b * 0.65f + 0.25f});
    }

    /** Config for the running APK, from its package name; Omega fallback. */
    static AgentConfig forPackage(String packageName) {
        for (AgentConfig config : ALL) {
            if (config.packageName().equals(packageName)) {
                return config;
            }
        }
        return ALL[0];
    }

    /** The other five agents, in canonical order (Omega's orbiting orbs). */
    List<AgentConfig> others() {
        List<AgentConfig> result = new ArrayList<>();
        for (AgentConfig config : ALL) {
            if (config != this) {
                result.add(config);
            }
        }
        return result;
    }
}
