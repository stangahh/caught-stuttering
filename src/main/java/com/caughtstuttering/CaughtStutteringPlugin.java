package com.caughtstuttering;

import com.google.inject.Provides;
import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.Writer;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.GameStateChanged;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.ExternalPluginsChanged;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.ClientUI;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.Filepath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@PluginDescriptor(
        name = "Caught Stuttering",
        internalName = "caught-stuttering",
        description = "Shows which plugin was busy when the game stuttered",
        tags = {
            "lag",
            "lagging",
            "lagspike",
            "lag spikes",
            "stutter",
            "stuttering",
            "microstutter",
            "hitch",
            "hitching",
            "freeze",
            "freezing",
            "frame drops",
            "frametime",
            "fps",
            "choppy",
            "jitter",
            "slow",
            "performance",
            "profiler",
            "plugin"
        })
public class CaughtStutteringPlugin extends Plugin {
    private static final Logger log = LoggerFactory.getLogger(CaughtStutteringPlugin.class);

    private static final long MAX_LOG_BYTES = 1024 * 1024;

    /** The frame being drawn. A new object per frame, so a late sample can be told apart. */
    private static final class Frame {
        private final Thread thread = Thread.currentThread();
        private final long start = System.nanoTime();
        private final boolean loading;
        /** Guarded by the frame. */
        private final List<String> samples = new ArrayList<>();

        private Frame(boolean loading) {
            this.loading = loading;
        }
    }

    @Inject
    private Client client;

    @Inject
    private ConfigManager configManager;

    @Inject
    private CaughtStutteringConfig config;

    @Inject
    private ClientToolbar clientToolbar;

    @Inject
    private PluginManager pluginManager;

    @Inject
    private EventBus eventBus;

    @Inject
    private ClientUI clientUi;

    private final HitchHistory history = new HitchHistory();
    private volatile PluginIndex index;
    private volatile Frame frame;
    private boolean mapLoad;
    private ScheduledExecutorService sampler;
    private CaughtStutteringPanel panel;
    private NavigationButton button;

    @Override
    protected void startUp() {
        history.clear();
        rebuildIndex();
        mapLoad = false;
        frame = null;

        panel = new CaughtStutteringPanel(
                () -> {
                    history.clear();
                    panel.show(history.snapshot());
                },
                hitch -> {
                    history.remove(hitch);
                    panel.show(history.snapshot());
                },
                config,
                (key, value) -> configManager.setConfiguration(CaughtStutteringConfig.GROUP, key, value));
        panel.show(history.snapshot());
        button = NavigationButton.builder()
                .tooltip("Caught Stuttering")
                .icon(icon())
                .priority(8)
                .panel(panel)
                .build();
        clientToolbar.addNavigation(button);

        sampler = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "caught-stuttering-sampler");
            thread.setDaemon(true);
            return thread;
        });
        // fixed delay: a fixed rate replays missed samples after a GC pause, all with the same stack
        sampler.scheduleWithFixedDelay(this::sample, Attribution.TICK_MS, Attribution.TICK_MS, TimeUnit.MILLISECONDS);
    }

    @Provides
    CaughtStutteringConfig provideConfig(ConfigManager configManager) {
        return configManager.getConfig(CaughtStutteringConfig.class);
    }

    @Subscribe
    public void onConfigChanged(ConfigChanged event) {
        if (event.getGroup().equals(CaughtStutteringConfig.GROUP)) {
            SwingUtilities.invokeLater(panel::refreshSettings);
            if (event.getKey().equals("openSidebar") && config.openSidebar()) {
                configManager.setConfiguration(CaughtStutteringConfig.GROUP, "openSidebar", false);
                // the settings screen only redraws its boxes on this event, so without it the tick stays
                eventBus.post(new ExternalPluginsChanged());
                NavigationButton own = button;
                SwingUtilities.invokeLater(() -> clientToolbar.openPanel(own));
            }
        }
    }

    @Override
    protected void shutDown() {
        sampler.shutdown();
        clientToolbar.removeNavigation(button);
        frame = null;
    }

    @Subscribe
    public void onBeforeRender(BeforeRender event) {
        // the first frame after starting or refocusing has no start time, so is not measured
        Frame last = frame;
        boolean loadingNow = client.getGameState() == GameState.LOADING;
        // window focus, not FocusChanged: that follows the game canvas, so using the side panel would stop measuring
        frame = clientUi.isFocused() ? new Frame(loadingNow) : null;
        // a load can finish inside the frame, so also look at the state the frame began in
        boolean loading = mapLoad || loadingNow || (last != null && last.loading);
        mapLoad = false;
        if (last == null) {
            return;
        }
        long ms = (System.nanoTime() - last.start) / 1_000_000;
        if (ms < config.hitchMs()) {
            return;
        }
        String cause;
        String seen;
        Map<String, Double> shares;
        synchronized (last) {
            cause = Attribution.cause(last.samples, ms, loading, config);
            seen = Attribution.runs(last.samples);
            shares = Attribution.shares(last.samples, ms);
        }
        String line = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS) + " HITCH " + ms + "ms cause=" + cause
                + " mapLoad=" + loading + " samples=[" + seen + "]";
        sampler.execute(() -> write(line));
        if (cause != null) {
            history.add(new HitchHistory.Hitch(LocalTime.now(), (int) ms, cause, shares));
            CaughtStutteringPanel shown = panel;
            SwingUtilities.invokeLater(() -> {
                shown.show(history.snapshot());
                shown.scrollToLatest();
            });
        }
    }

    /** Adds to hitches.log, keeping one older file once it is full. Runs off the client thread. */
    private void write(String line) {
        try {
            Filepath folder = getPluginDirectory();
            folder.createDirectories();
            Filepath file = folder.joinSegment("hitches.log");
            if (file.exists() && file.size() >= MAX_LOG_BYTES) {
                file.moveTo(folder.joinSegment("hitches.old.log"), StandardCopyOption.REPLACE_EXISTING);
            }
            try (Writer writer = file.openBufferedWriter(StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                writer.write(line + "\n");
            }
        } catch (Exception e) {
            log.warn("Could not write the hitch log", e);
        }
    }

    private void sample() {
        try {
            Frame current = frame;
            if (current == null
                    || System.nanoTime() - current.start < TimeUnit.MILLISECONDS.toNanos(Attribution.SAMPLE_AFTER_MS)) {
                return;
            }
            StackTraceElement[] trace = current.thread.getStackTrace();
            if (frame != current) {
                return;
            }
            String sample = Attribution.classify(trace, index);
            synchronized (current) {
                current.samples.add(sample);
            }
        } catch (RuntimeException e) {
            // an escaping exception would silently end the schedule
            log.warn("Sample failed", e);
        }
    }

    @Subscribe
    public void onGameStateChanged(GameStateChanged event) {
        if (event.getGameState() == GameState.LOADING) {
            mapLoad = true;
        }
    }

    @Subscribe
    public void onPluginChanged(PluginChanged event) {
        rebuildIndex();
    }

    @Subscribe
    public void onExternalPluginsChanged(ExternalPluginsChanged event) {
        rebuildIndex();
    }

    private void rebuildIndex() {
        index = PluginIndex.of(pluginManager);
    }

    /** A frame-time line that runs flat and then spikes. */
    static BufferedImage icon() {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(ColorScheme.BRAND_ORANGE);
        g.drawPolyline(new int[] {1, 4, 6, 9, 11, 12, 15}, new int[] {10, 10, 2, 14, 7, 10, 10}, 7);
        g.dispose();
        return image;
    }
}
