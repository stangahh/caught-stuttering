package com.caughtstuttering;

import java.time.LocalTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The last 100 hitches, and each plugin's time across every hitch this session. */
final class HitchHistory {
    static final int RECENT = 100;

    static final class Hitch {
        final LocalTime time;
        final int ms;
        final String cause;

        /** Ms per plugin seen during this hitch, whether or not it was named as the cause. */
        final Map<String, Double> plugins;

        Hitch(LocalTime time, int ms, String cause, Map<String, Double> plugins) {
            this.plugins = plugins;
            this.time = time;
            this.ms = ms;
            this.cause = cause;
        }
    }

    static final class Share {
        final String name;
        final int ms;

        Share(String name, int ms) {
            this.name = name;
            this.ms = ms;
        }
    }

    static final class Snapshot {
        /** Every plugin seen during hitches, most time first. */
        final List<Share> plugins;

        /** Newest first. */
        final List<Hitch> recent;

        Snapshot(List<Share> plugins, List<Hitch> recent) {
            this.plugins = plugins;
            this.recent = recent;
        }
    }

    private final Deque<Hitch> recent = new ArrayDeque<>();
    private final Map<String, Double> pluginMs = new HashMap<>();

    synchronized void add(Hitch hitch) {
        hitch.plugins.forEach((name, ms) -> pluginMs.merge(name, ms, Double::sum));
        recent.addFirst(hitch);
        if (recent.size() > RECENT) {
            recent.removeLast();
        }
    }

    /** Takes one listed hitch out, along with its share of the plugin totals. */
    synchronized void remove(Hitch hitch) {
        if (!recent.remove(hitch)) {
            return;
        }
        hitch.plugins.forEach((name, ms) -> {
            double left = pluginMs.getOrDefault(name, 0.0) - ms;
            if (left < 0.5) {
                pluginMs.remove(name);
            } else {
                pluginMs.put(name, left);
            }
        });
    }

    synchronized void clear() {
        recent.clear();
        pluginMs.clear();
    }

    synchronized Snapshot snapshot() {
        List<Share> plugins = new ArrayList<>();
        pluginMs.forEach((name, ms) -> plugins.add(new Share(name, (int) Math.round(ms))));
        plugins.sort(Comparator.<Share>comparingInt(s -> s.ms).reversed().thenComparing(s -> s.name));
        return new Snapshot(plugins, new ArrayList<>(recent));
    }
}
