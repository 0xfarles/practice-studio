package com.studio.app;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;

import com.mrt3.control.ui.ThemeSupport;
import com.studio.app.chords.ChordVoicingsTabPanel;

/**
 * Lower-left tabbed practice deck mounted below {@link HarmonicHeroPanel} inside
 * {@link PerformanceCockpitPanel}.
 *
 * <p>Starts with:
 * <ol>
 *   <li><b>Chords</b> ({@link ChordVoicingsTabPanel}) — live progression-following right-to-left
 *       conveyor of pinned triad/shell/sus voicings + collapsible current-chord options strip</li>
 *   <li><b>Fretboard</b> — reserved Phase 2 slot for Minimalist Dynamic Fretboard &amp; Fishman
 *       TriplePlay floating viewport</li>
 * </ol>
 */
public final class LowerStageDeckPanel extends JPanel implements AutoCloseable {

    public enum DeckMode {
        CHORDS_COMP,
        FRETBOARD_SOLO,
        OTHER
    }

    private final JTabbedPane tabs = new JTabbedPane(JTabbedPane.TOP);
    private final ChordVoicingsTabPanel chordsTab;
    private final JPanel fretboardSlot = new JPanel(new BorderLayout());
    private Component mountedFretboard;

    public LowerStageDeckPanel(ChordVoicingsTabPanel chordsTab) {
        super(new BorderLayout());
        this.chordsTab = chordsTab;

        setBackground(ThemeSupport.BG_CARD);
        setBorder(BorderFactory.createLineBorder(ThemeSupport.BORDER_SUBTLE, 1, true));
        setPreferredSize(new Dimension(540, 320));
        setMinimumSize(new Dimension(440, 220));

        buildFretboardPlaceholder();

        tabs.setFocusable(false);
        tabs.addTab("Chords", chordsTab);
        tabs.addTab("Fretboard", fretboardSlot);

        add(tabs, BorderLayout.CENTER);
    }

    public ChordVoicingsTabPanel chordsTab() {
        return chordsTab;
    }

    public JTabbedPane tabs() {
        return tabs;
    }

    public int tabCount() {
        return tabs.getTabCount();
    }

    /** Switches the lower practice deck to Tab 0 (Chords / Comp mode), EDT-safe. */
    public void showChordsDeck() {
        Runnable switchTask = () -> {
            if (tabs.getTabCount() > 0) {
                tabs.setSelectedIndex(0);
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            switchTask.run();
        } else {
            SwingUtilities.invokeLater(switchTask);
        }
    }

    /** Switches the lower practice deck to Tab 1 (Fretboard / Solo mode), EDT-safe. */
    public void showFretboardDeck() {
        Runnable switchTask = () -> {
            if (tabs.getTabCount() > 1) {
                tabs.setSelectedIndex(1);
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            switchTask.run();
        } else {
            SwingUtilities.invokeLater(switchTask);
        }
    }

    /** Semantic active lower-deck mode ({@code CHORDS_COMP}, {@code FRETBOARD_SOLO}, or {@code OTHER}). */
    public DeckMode activeDeckMode() {
        return switch (tabs.getSelectedIndex()) {
            case 0 -> DeckMode.CHORDS_COMP;
            case 1 -> DeckMode.FRETBOARD_SOLO;
            default -> DeckMode.OTHER;
        };
    }

    /** Mounts Tab B ({@code FretboardScaleTabPanel} or {@code DynamicFretboardCanvas}). */
    public void mountFretboardComponent(Component comp) {
        if (mountedFretboard instanceof AutoCloseable oldCloseable && oldCloseable != comp) {
            try {
                oldCloseable.close();
            } catch (Exception ignored) {
            }
        }
        this.mountedFretboard = comp;
        fretboardSlot.removeAll();
        if (comp != null) {
            fretboardSlot.add(comp, BorderLayout.CENTER);
        }
        fretboardSlot.revalidate();
        fretboardSlot.repaint();
    }

    public Component fretboardComponent() {
        return mountedFretboard;
    }

    /** Extensibility seam for future lower-left practice tabs. */
    public void addPracticeTab(String title, Component component) {
        tabs.addTab(title, component);
    }

    private void buildFretboardPlaceholder() {
        fretboardSlot.setBackground(ThemeSupport.BG_CARD);
        fretboardSlot.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        JLabel note = new JLabel(
                "Phase 2 Slot — Minimalist Dynamic Fretboard & Fishman Floating Viewport",
                JLabel.CENTER);
        note.setForeground(ThemeSupport.TEXT_MUTED);
        note.setFont(note.getFont().deriveFont(Font.ITALIC, 13f));
        fretboardSlot.add(note, BorderLayout.CENTER);
    }

    @Override
    public void close() {
        chordsTab.close();
        if (mountedFretboard instanceof AutoCloseable c) {
            try {
                c.close();
            } catch (Exception ignored) {
            }
        }
    }
}
