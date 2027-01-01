package com.caughtstuttering;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;

/** Immutable map from class names to plugin display names. */
final class PluginIndex {
    static final class Entry {
        private final String className;
        private final String name;
        private final boolean enabled;

        Entry(String className, String name, boolean enabled) {
            this.className = className;
            this.name = name;
            this.enabled = enabled;
        }
    }

    private final Map<String, List<Entry>> packages = new HashMap<>();

    PluginIndex(Collection<Entry> entries) {
        for (Entry entry : entries) {
            int dot = entry.className.lastIndexOf('.');
            if (dot > 0) {
                packages.computeIfAbsent(entry.className.substring(0, dot), k -> new ArrayList<>())
                        .add(entry);
            }
        }
    }

    static PluginIndex of(PluginManager manager) {
        List<Entry> entries = new ArrayList<>();
        for (Plugin plugin : manager.getPlugins()) {
            entries.add(new Entry(plugin.getClass().getName(), plugin.getName(), manager.isPluginEnabled(plugin)));
        }
        return new PluginIndex(entries);
    }

    /** The owner of a class by longest package, null if no plugin, or Unknown if several could be. */
    String find(String className) {
        for (int dot = className.lastIndexOf('.'); dot > 0; dot = className.lastIndexOf('.', dot - 1)) {
            List<Entry> candidates = packages.get(className.substring(0, dot));
            if (candidates != null) {
                return pick(candidates, className);
            }
        }
        return null;
    }

    private static String pick(List<Entry> candidates, String className) {
        if (candidates.size() == 1) {
            return candidates.get(0).name;
        }
        String enabled = null;
        int enabledCount = 0;
        for (Entry entry : candidates) {
            // inner classes and lambdas belong to their plugin class
            if (className.equals(entry.className) || className.startsWith(entry.className + "$")) {
                return entry.name;
            }
            if (entry.enabled) {
                enabled = entry.name;
                enabledCount++;
            }
        }
        return enabledCount == 1 ? enabled : Attribution.UNKNOWN;
    }
}
