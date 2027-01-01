package com.caughtstuttering;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(CaughtStutteringConfig.GROUP)
public interface CaughtStutteringConfig extends Config {
    String GROUP = "caughtstuttering";

    // shown both in the plugin's settings and in the side panel
    String HITCH_HELP = "A frame that takes at least this long counts as a stutter. Lower it to catch smaller ones";
    String BLAME_HELP =
            "A plugin is named as the cause once it runs this long without a break. Lower names more, but guesses more";

    /** A config screen has no buttons, so this is a tickbox that unticks itself. */
    @ConfigItem(
            keyName = "openSidebar",
            name = "Open sidebar",
            description = "Tick to go to the side panel",
            position = -1)
    default boolean openSidebar() {
        return false;
    }

    @ConfigItem(keyName = "hitchMs", name = "Stutter length", description = HITCH_HELP, position = 0)
    @Range(min = 20, max = 1000)
    @Units(Units.MILLISECONDS)
    default int hitchMs() {
        return 50;
    }

    @ConfigItem(keyName = "blameMs", name = "Blame after", description = BLAME_HELP, position = 1)
    @Range(min = 5, max = 500)
    @Units(Units.MILLISECONDS)
    default int blameMs() {
        return 20;
    }
}
