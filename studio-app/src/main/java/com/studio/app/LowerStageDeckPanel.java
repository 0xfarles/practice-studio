package com.studio.app;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;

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
