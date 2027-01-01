package com.caughtstuttering;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSeparator;
import javax.swing.JSpinner;
import javax.swing.JViewport;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;

class CaughtStutteringPanel extends PluginPanel {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Font BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    private static final Font SMALL = BODY.deriveFont(11f);
    private static final Font BOLD = BODY.deriveFont(Font.BOLD);
    private static final Font BIG = BODY.deriveFont(Font.BOLD, 16f);
    private static final Color TRACK = new Color(0x33, 0x33, 0x33);
    private static final Color FILL = new Color(0xA8, 0x5A, 0x00);
    private static final Color SEVERE = new Color(0xFF, 0x6B, 0x5A);
    /** A hitch this long is shown in red. */
    private static final int SEVERE_MS = 150;

    private static final CaughtStutteringConfig DEFAULTS = new CaughtStutteringConfig() {};
    /** A circular arrow, drawn because not every font has the character. */
    private static final Icon RESET_ICON = new Icon() {
        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(ColorScheme.LIGHT_GRAY_COLOR);
            g.setStroke(new BasicStroke(1.6f));
            g.drawArc(x + 2, y + 2, 10, 10, 90, 290);
            g.fillPolygon(new int[] {x + 6, x + 10, x + 6}, new int[] {y - 1, y + 2, y + 5}, 3);
            g.dispose();
        }

        @Override
        public int getIconWidth() {
            return 14;
        }

        @Override
        public int getIconHeight() {
            return 14;
        }
    };

    private final JPanel lists = new JPanel();
    private JComponent latest;

    /** Re-reads each setting into its box, for changes made in the plugin's settings. */
    private final List<Runnable> refreshers = new ArrayList<>();

    private final Consumer<HitchHistory.Hitch> onDelete;

    CaughtStutteringPanel(
            Runnable onClear,
            Consumer<HitchHistory.Hitch> onDelete,
            CaughtStutteringConfig config,
            BiConsumer<String, Integer> save) {
        this.onDelete = onDelete;
        setLayout(new BorderLayout(0, 8));
        lists.setLayout(new BoxLayout(lists, BoxLayout.Y_AXIS));
        JButton clear = new JButton("Clear");
        clear.setFont(BOLD);
        clear.setPreferredSize(new Dimension(0, 32));
        clear.addActionListener(e -> onClear.run());
        JPanel settings = new JPanel();
        settings.setLayout(new BoxLayout(settings, BoxLayout.Y_AXIS));
        settings.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        settings.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        setting(
                settings,
                "Stutter length",
                CaughtStutteringConfig.HITCH_HELP,
                "hitchMs",
                config::hitchMs,
                DEFAULTS.hitchMs(),
                20,
                1000,
                save,
                30,
                "Expect lots of tiny stutters, each with too little detail to say much.");
        setting(
                settings,
                "Blame after",
                CaughtStutteringConfig.BLAME_HELP,
                "blameMs",
                config::blameMs,
                DEFAULTS.blameMs(),
                5,
                500,
                save,
                9,
                "At this setting, even healthy plugins get named just for doing their normal job.");
        JSeparator separator = new JSeparator();
        separator.setAlignmentX(Component.LEFT_ALIGNMENT);
        separator.setMaximumSize(new Dimension(Integer.MAX_VALUE, 2));
        settings.add(separator);
        settings.add(Box.createVerticalStrut(6));
        settings.add(note("1000 ms (milliseconds) = 1 second."));
        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.add(settings, BorderLayout.CENTER);
        top.add(clear, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);
        add(lists, BorderLayout.CENTER);
    }

    private void setting(
            JPanel settings,
            String name,
            String help,
            String key,
            IntSupplier value,
            int standard,
            int min,
            int max,
            BiConsumer<String, Integer> save,
            int warnUpTo,
            String warningText) {
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(value.getAsInt(), min, max, 1));
        // narrow enough to leave room for the longest label
        spinner.setPreferredSize(new Dimension(58, spinner.getPreferredSize().height));
        JLabel warning = note(warningText);
        warning.setForeground(ColorScheme.BRAND_ORANGE);
        warning.setVisible(value.getAsInt() <= warnUpTo);
        spinner.addChangeListener(e -> {
            warning.setVisible((Integer) spinner.getValue() <= warnUpTo);
            save.accept(key, (Integer) spinner.getValue());
        });
        refreshers.add(() -> spinner.setValue(value.getAsInt()));
        JLabel label = new JLabel(name + " (ms)");
        label.setFont(BODY);
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.setOpaque(false);
        row.add(label, BorderLayout.CENTER);
        JButton reset = new JButton(RESET_ICON);
        reset.setToolTipText("Reset to " + standard);
        reset.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 0));
        reset.setContentAreaFilled(false);
        reset.setFocusPainted(false);
        reset.addActionListener(e -> spinner.setValue(standard));
        JPanel field = new JPanel(new BorderLayout());
        field.setOpaque(false);
        field.add(spinner, BorderLayout.CENTER);
        field.add(reset, BorderLayout.EAST);
        row.add(field, BorderLayout.EAST);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        settings.add(row);
        settings.add(note(help));
        settings.add(warning);
    }

    /** Shown on hovering over a hitch's cause. */
    private static String meaning(String cause) {
        switch (cause) {
            case Attribution.GAME:
                return "The game itself was doing most of the work.";
            case Attribution.MAP_LOAD:
                return "Happened while loading a new area. No single plugin ran long enough to blame.";
            case Attribution.UNKNOWN:
                return "Too little was seen to say what caused it.";
            default:
                return cause + " ran long enough without a break to be blamed.";
        }
    }

    /** Small grey explanation that wraps. */
    private static JLabel note(String text) {
        // html with a width is how a JLabel wraps
        JLabel note = new JLabel("<html><body style='width:135px'>" + text + "</body></html>");
        note.setFont(SMALL);
        note.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
        note.setBorder(BorderFactory.createEmptyBorder(2, 0, 9, 0));
        note.setAlignmentX(Component.LEFT_ALIGNMENT);
        return note;
    }

    /** Call on the Swing thread. */
    void refreshSettings() {
        refreshers.forEach(Runnable::run);
    }

    /** Call on the Swing thread. */
    void show(HitchHistory.Snapshot snapshot) {
        lists.removeAll();
        latest = null;
        if (snapshot.recent.isEmpty()) {
            lists.add(line("No stutters yet", BODY, ColorScheme.LIGHT_GRAY_COLOR, "", BODY, Color.WHITE));
        }
        if (!snapshot.plugins.isEmpty()) {
            JPanel card = card("Busiest plugins in stutters");
            card.add(note(
                    "Roughly how long each was running during your stutters, since the last Clear. Plugins that draw every frame,"
                            + " like GPU, show up without causing anything."));
            int top = Math.max(1, snapshot.plugins.get(0).ms);
            for (HitchHistory.Share share : snapshot.plugins) {
                addBar(card, share.name, share.ms, (double) share.ms / top);
            }
        }
        if (!snapshot.plugins.isEmpty()) {
            JPanel card = card("What to do");
            card.add(note("1. Pick a plugin that comes up in many stutters, not just one."));
            card.add(note("2. Turn it off, press Clear, and play the same way for a few minutes."));
            card.add(note("3. Fewer stutters? Leave it off, or tell its author. Right-click it in the plugin list and"
                    + " pick Support."));
            card.add(note("Change one plugin at a time."));
        }
        if (!snapshot.recent.isEmpty()) {
            if (!snapshot.plugins.isEmpty()) {
                JSeparator divider = new JSeparator();
                divider.setAlignmentX(Component.LEFT_ALIGNMENT);
                divider.setMaximumSize(new Dimension(Integer.MAX_VALUE, 2));
                lists.add(Box.createVerticalStrut(6));
                lists.add(divider);
                lists.add(Box.createVerticalStrut(12));
            }
            lists.add(line("Recent stutters", BOLD, ColorScheme.BRAND_ORANGE, "", BODY, Color.WHITE));
            lists.add(Box.createVerticalStrut(6));
        }
        for (HitchHistory.Hitch hitch : snapshot.recent) {
            JPanel card = card(null);
            if (latest == null) {
                latest = card;
            }
            card.add(header(hitch));
            JComponent cause = line(hitch.cause, BOLD, Color.WHITE, "", BODY, Color.WHITE);
            cause.setToolTipText(meaning(hitch.cause));
            card.add(cause);
            // every plugin caught in this hitch, most time first; the bar is its share of the hitch
            hitch.plugins.entrySet().stream()
                    .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                    .forEach(e -> addBar(card, e.getKey(), Math.round(e.getValue()), e.getValue() / hitch.ms));
        }
        revalidate();
        repaint();
    }

    /** Puts the newest hitch at the top of the view, unless the mouse is on the panel. Swing thread. */
    void scrollToLatest() {
        JViewport view = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, this);
        if (view == null || latest == null || view.getMousePosition(true) != null) {
            return;
        }
        // the new cards have no position until laid out
        view.validate();
        int y = SwingUtilities.convertPoint(latest, 0, 0, view.getView()).y;
        int lowest = Math.max(0, view.getView().getHeight() - view.getHeight());
        view.setViewPosition(new Point(0, Math.min(y, lowest)));
    }

    /** The time of day, the length, and a button that deletes this hitch. */
    private JComponent header(HitchHistory.Hitch hitch) {
        JButton delete = new JButton("×");
        delete.setToolTipText("Delete this stutter");
        delete.setFont(BIG);
        delete.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
        delete.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 0));
        delete.setContentAreaFilled(false);
        delete.setFocusPainted(false);
        delete.addActionListener(e -> onDelete.accept(hitch));
        JPanel header = new JPanel(new BorderLayout()) {
            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        header.setOpaque(false);
        header.setAlignmentX(Component.LEFT_ALIGNMENT);
        header.add(
                line(
                        TIME.format(hitch.time),
                        BODY,
                        ColorScheme.LIGHT_GRAY_COLOR,
                        hitch.ms + " ms",
                        BIG,
                        hitch.ms >= SEVERE_MS ? SEVERE : Color.WHITE),
                BorderLayout.CENTER);
        header.add(delete, BorderLayout.EAST);
        return header;
    }

    /** A darker block with a gap under it, added to the list. Its rows are added to it afterwards. */
    private JPanel card(String title) {
        JPanel card = new JPanel() {
            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        card.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (title != null) {
            card.add(line(title, BOLD, ColorScheme.BRAND_ORANGE, "", BODY, Color.WHITE));
        }
        lists.add(card);
        lists.add(Box.createVerticalStrut(10));
        return card;
    }

    private static JComponent line(
            String left, Font leftFont, Color leftColor, String right, Font rightFont, Color rightColor) {
        return painted(rightFont.getSize() + 8, (g, width, height) -> {
            g.setFont(rightFont);
            g.setColor(rightColor);
            int rightWidth = g.getFontMetrics().stringWidth(right);
            g.drawString(right, width - rightWidth, baseline(g, height));
            g.setFont(leftFont);
            g.setColor(leftColor);
            g.drawString(clip(left, g.getFontMetrics(), width - rightWidth - 4), 0, baseline(g, height));
        });
    }

    /** A tall bar with the plugin's name inside and its time at the end. */
    private static void addBar(JPanel card, String name, long ms, double share) {
        JComponent bar = painted(22, (g, width, height) -> {
            g.setColor(TRACK);
            g.fillRoundRect(0, 0, width, height, 6, 6);
            g.setColor(FILL);
            g.fillRoundRect(0, 0, (int) Math.max(6, width * Math.min(1, share)), height, 6, 6);
            g.setColor(Color.WHITE);
            g.setFont(BOLD);
            String time = ms + " ms";
            int timeWidth = g.getFontMetrics().stringWidth(time);
            g.drawString(time, width - timeWidth - 6, baseline(g, height));
            g.setFont(BODY);
            g.drawString(clip(name, g.getFontMetrics(), width - timeWidth - 18), 6, baseline(g, height));
        });
        bar.setToolTipText(name + ": " + ms + " ms");
        card.add(Box.createVerticalStrut(3));
        card.add(bar);
    }

    private interface Painter {
        void paint(Graphics2D g, int width, int height);
    }

    private static JComponent painted(int height, Painter painter) {
        JComponent component = new JComponent() {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                painter.paint(g, getWidth(), getHeight());
                g.dispose();
            }
        };
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        component.setPreferredSize(new Dimension(0, height));
        component.setMinimumSize(new Dimension(0, height));
        component.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        return component;
    }

    private static int baseline(Graphics2D g, int height) {
        FontMetrics metrics = g.getFontMetrics();
        return (height - metrics.getHeight()) / 2 + metrics.getAscent();
    }

    private static String clip(String text, FontMetrics metrics, int width) {
        if (metrics.stringWidth(text) <= width) {
            return text;
        }
        int length = text.length();
        while (length > 0 && metrics.stringWidth(text.substring(0, length) + "…") > width) {
            length--;
        }
        return text.substring(0, length) + "…";
    }
}
