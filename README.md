# Caught Stuttering

Shows what was busy each time your game stuttered.

Open the side panel to see:

- **Busiest plugins in stutters**: who was running during stalls, added up.
- **Recent stutters**: the last 100, with time, length, cause and plugins.

**×** deletes one stutter. **Clear** empties the lists.

## Causes

- **A plugin name**: it ran long enough to be blamed.
- **Game**: mostly the game itself.
- **Game (map load)**: loading a new area, no single plugin to blame.
- **Unknown**: not enough to tell. Common for very short stutters.

One stutter is a hint. The same name again and again is a lead: turn that plugin off and see.

## Settings

- **Stutter length** (50 ms): shorter stalls are ignored.
- **Blame after** (20 ms): how long a plugin must run non-stop to be blamed.

1000 ms = 1 second.

## Good to know

It only records while the plugin is on and the client is focused. The panel resets when you close the client. A log stays on your computer at `.runelite/plugin-data/caught-stuttering/hitches.log`, under about 2 MB.

## The side panel

<img src="docs/panel.png" width="240" alt="The side panel: busiest plugins, then each recent stutter with its length and plugins">
