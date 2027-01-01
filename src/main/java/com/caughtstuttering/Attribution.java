package com.caughtstuttering;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Turns stack samples of one slow frame into a cause. */
final class Attribution {
    static final String GAME = "Game";
    static final String MAP_LOAD = "Game (map load)";
    static final String UNKNOWN = "Unknown";
    static final String IDLE = "Idle";

    /** Frames younger than this are not sampled. */
    static final int SAMPLE_AFTER_MS = 10;
    /** Time between samples. */
    static final int TICK_MS = 5;

    /** A plugin with less of a hitch than this is left off its row and out of the totals. */
    static final int FLOOR_MS = 8;

    private static final String FPS_LIMITER = "net.runelite.client.plugins.fps.FpsDrawListener";

    private Attribution() {}

    /** One sample: a plugin name, GAME, UNKNOWN or IDLE. The trace is innermost first. */
    static String classify(StackTraceElement[] trace, PluginIndex index) {
        String core = null;
        String hub = null;
        boolean shared = false;
        for (StackTraceElement frame : trace) {
            String className = frame.getClassName();
            if (className.startsWith(FPS_LIMITER)) {
                return IDLE;
            }
            if (hub != null) {
                continue;
            }
            String owner = index.find(className);
            if (owner == null) {
                continue;
            }
            if (owner.equals(UNKNOWN)) {
                // a shared helper: a frame further out may say whose work it is
                shared = true;
                continue;
            }
            if (!className.startsWith("net.runelite.")) {
                hub = owner;
            } else if (core == null) {
                core = owner;
            }
        }
        if (hub != null) {
            return hub;
        }
        if (shared) {
            return UNKNOWN;
        }
        if (core != null) {
            return core;
        }
        if (trace.length == 0) {
            return UNKNOWN;
        }
        String leaf = trace[0].getClassName();
        return leaf.indexOf('.') < 0 || leaf.startsWith("com.jagex.") ? GAME : UNKNOWN;
    }

    /** Each plugin's part of one hitch in ms: its share of the samples times the frame length. */
    static Map<String, Double> shares(List<String> samples, long frameMs) {
        Map<String, Double> shares = new HashMap<>();
        for (String sample : samples) {
            if (!sample.equals(GAME) && !sample.equals(UNKNOWN) && !sample.equals(IDLE)) {
                shares.merge(sample, (double) frameMs / samples.size(), Double::sum);
            }
        }
        shares.values().removeIf(ms -> Math.round(ms) < FLOOR_MS);
        return shares;
    }

    /** The samples in order, repeats collapsed, such as "Game x3, Agility x1". */
    static String runs(List<String> samples) {
        StringBuilder text = new StringBuilder();
        for (int i = 0, n = 1; i < samples.size(); i++, n++) {
            if (i + 1 == samples.size() || !samples.get(i + 1).equals(samples.get(i))) {
                text.append(text.length() == 0 ? "" : ", ")
                        .append(samples.get(i))
                        .append(" x")
                        .append(n);
                n = 0;
            }
        }
        return text.toString();
    }

    /** The cause of a hitch, or null if the time was mostly the FPS limiter sleeping. */
    static String cause(List<String> samples, long frameMs, boolean mapLoad, CaughtStutteringConfig config) {
        int idle = 0;
        int game = 0;
        int run = 0;
        int longest = 0;
        String previous = null;
        String plugin = null;
        for (String sample : samples) {
            run = sample.equals(previous) ? run + 1 : 1;
            previous = sample;
            if (sample.equals(IDLE)) {
                idle++;
            } else if (sample.equals(GAME)) {
                game++;
            } else if (!sample.equals(UNKNOWN) && run > longest) {
                longest = run;
                plugin = sample;
            }
        }
        if (idle * 2 > samples.size()) {
            return null;
        }
        if (samples.size() * TICK_MS * 2 < frameMs - SAMPLE_AFTER_MS) {
            return UNKNOWN;
        }
        int busy = samples.size() - idle;
        if (longest * TICK_MS >= config.blameMs() && longest * 3 >= busy) {
            return plugin;
        }
        if (mapLoad) {
            return MAP_LOAD;
        }
        return game * 2 > busy ? GAME : UNKNOWN;
    }
}
