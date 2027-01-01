package com.caughtstuttering;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class CaughtStutteringTest {
    /** The default thresholds. */
    private static final CaughtStutteringConfig CONFIG = new CaughtStutteringConfig() {};

    private static final PluginIndex INDEX = new PluginIndex(Arrays.asList(
            new PluginIndex.Entry("com.hub.HubPlugin", "Hub Thing", true),
            new PluginIndex.Entry("net.runelite.client.plugins.xp.XpPlugin", "XP Tracker", true),
            new PluginIndex.Entry("com.example.OnePlugin", "One", true),
            new PluginIndex.Entry("com.example.TwoPlugin", "Two", true)));

    private static String classify(String... innermostFirst) {
        return Attribution.classify(
                Arrays.stream(innermostFirst)
                        .map(c -> new StackTraceElement(c, "m", null, -1))
                        .toArray(StackTraceElement[]::new),
                INDEX);
    }

    private static String cause(long ms, String... samples) {
        return Attribution.cause(Arrays.asList(samples), ms, false, CONFIG);
    }

    @Test
    public void burstBeatsAMoreFrequentSteadyPlugin() {
        assertEquals(
                "Burst",
                cause(
                        120, "Steady", "Burst", "Burst", "Burst", "Burst", "Burst", "Steady", "Game", "Steady",
                        "Steady", "Game", "Steady"));
    }

    @Test
    public void scatteredSamplesAreUnknown() {
        assertEquals("Unknown", cause(90, "A", "Game", "B", "Unknown", "A", "Unknown"));
    }

    @Test
    public void hubFrameBeatsCoreFrame() {
        assertEquals("Hub Thing", classify("net.runelite.client.plugins.xp.Calc", "com.hub.util.Helper$1", "client"));
    }

    @Test
    public void gameAndOtherLeaves() {
        assertEquals("XP Tracker", classify("java.util.HashMap", "net.runelite.client.plugins.xp.Calc"));
        assertEquals("Game", classify("ab", "client"));
        assertEquals("Unknown", classify("java.util.HashMap", "client"));
    }

    @Test
    public void sharedPackage() {
        assertEquals("Unknown", classify("com.example.Helper"));
        assertEquals("Two", classify("com.example.TwoPlugin$$Lambda$1"));
    }

    @Test
    public void sharedPackageHelperDoesNotHideItsCaller() {
        assertEquals("Two", classify("com.example.Helper", "com.example.TwoPlugin"));
        assertEquals("Unknown", classify("com.example.Helper", "net.runelite.client.plugins.xp.XpPlugin"));
    }

    @Test
    public void fpsLimiterSleepIsNotRecorded() {
        assertEquals("Idle", classify("java.lang.Thread", "net.runelite.client.plugins.fps.FpsDrawListener"));
        assertNull(cause(100, "Idle", "Idle", "Idle", "Idle", "Idle", "Game", "Game"));
    }

    @Test
    public void sparseSamplesAreUnknown() {
        assertEquals("Unknown", cause(500, "A", "A", "A"));
        assertEquals("Unknown", Attribution.cause(Collections.emptyList(), 60, true, CONFIG));
    }

    @Test
    public void mapLoadAndGame() {
        assertEquals(
                "Game (map load)",
                Attribution.cause(Arrays.asList("Game", "Game", "Game", "Game", "Game", "Game"), 60, true, CONFIG));
        assertEquals("Game", cause(60, "Game", "Game", "Game", "Game", "Game", "Game"));
    }

    @Test
    public void historyAddsUpPluginTimeAndClears() {
        HitchHistory history = new HitchHistory();
        for (int i = 0; i < 110; i++) {
            history.add(new HitchHistory.Hitch(LocalTime.NOON, 100, "B", java.util.Map.of("B", 10.0)));
        }
        assertEquals(1100, history.snapshot().plugins.get(0).ms);
        assertEquals(HitchHistory.RECENT, history.snapshot().recent.size());
        history.clear();
        assertTrue(history.snapshot().plugins.isEmpty());
        assertTrue(history.snapshot().recent.isEmpty());
    }

    @Test
    public void runsCollapseRepeats() {
        assertEquals(
                "Game x2, Agility x1, Game x1", Attribution.runs(java.util.List.of("Game", "Game", "Agility", "Game")));
        assertEquals("", Attribution.runs(java.util.List.of()));
    }

    @Test
    public void everyPluginGetsItsShareOfAHitch() {
        java.util.Map<String, Double> shares = Attribution.shares(java.util.List.of("A", "Game", "B", "A"), 100);
        assertEquals(50, shares.get("A"), 0.01);
        assertEquals(25, shares.get("B"), 0.01);
        assertEquals(2, shares.size());
    }

    @Test
    public void deletingAHitchTakesItsTimeOutOfTheTotals() {
        HitchHistory history = new HitchHistory();
        HitchHistory.Hitch first =
                new HitchHistory.Hitch(LocalTime.NOON, 100, "A", java.util.Map.of("A", 40.0, "B", 20.0));
        history.add(first);
        history.add(new HitchHistory.Hitch(LocalTime.NOON, 60, "A", java.util.Map.of("A", 30.0)));
        history.remove(first);
        history.remove(first);
        assertEquals(1, history.snapshot().recent.size());
        assertEquals(1, history.snapshot().plugins.size());
        assertEquals(30, history.snapshot().plugins.get(0).ms);
    }

    @Test
    public void pluginsUnderTheFloorAreLeftOut() {
        java.util.List<String> samples = new java.util.ArrayList<>(Collections.nCopies(8, "Game"));
        samples.add("A");
        samples.add("B");
        samples.add("B");
        // of 66 ms over 11 samples, A has 6 and B has 12
        assertEquals(java.util.Set.of("B"), Attribution.shares(samples, 66).keySet());
    }

    @Test
    public void sidebarIconLoads() {
        assertEquals(16, CaughtStutteringPlugin.icon().getWidth());
    }
}
