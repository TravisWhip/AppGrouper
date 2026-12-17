package appgrouper.ui;

import appgrouper.model.DropZone;
import appgrouper.model.Rect;
import appgrouper.win32.WindowMover;

import java.awt.*;

import javax.swing.*;

/** Lies over a pane while a window is dragged across it, showing the places it can go and the one it would take. */
public final class DropOverlay extends JWindow {
    private static final Color SHADE = new Color(0, 0, 0, 70), CHIP = new Color(0x2B2D30);
    private static final int CHIP_W = 104, CHIP_H = 32;

    private Rect shown;
    private DropZone zone;
    private boolean canSplit;

    public DropOverlay() {
        setContentPane(new JComponent() {
            @Override protected void paintComponent(Graphics g) { paintZones((Graphics2D) g, getWidth(), getHeight()); }
        });
        setBackground(new Color(0, 0, 0, 0));
        setFocusableWindowState(false);
        setAlwaysOnTop(true);
    }

    /** @param canSplit false for an empty pane, which is simply filled */
    public void showAt(Rect body, DropZone zone, boolean canSplit) {
        boolean moved = !body.equals(shown);
        if (!moved && zone == this.zone && canSplit == this.canSplit) return;
        shown = body;
        this.zone = zone;
        this.canSplit = canSplit;
        if (!isVisible()) setVisible(true);
        if (moved) WindowMover.placeOwn(this, body);
        repaint();
    }

    public void hideOverlay() {
        if (shown == null) return;
        shown = null;
        setVisible(false);
    }

    private void paintZones(Graphics2D g, int w, int h) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(SHADE);
        g.fillRect(0, 0, w, h);
        Rect p = zone.preview(new Rect(0, 0, w, h));
        g.setColor(new Color(Theme.ACCENT.getRed(), Theme.ACCENT.getGreen(), Theme.ACCENT.getBlue(), 130));
        g.fillRect(p.x(), p.y(), p.w(), p.h());
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(2));
        g.drawRect(p.x() + 1, p.y() + 1, p.w() - 2, p.h() - 2);
        if (!canSplit) {
            chip(g, "Drop here", w / 2, h / 2, true);
            return;
        }
        boolean roomForAll = w > 3 * CHIP_W + 60 && h > 3 * CHIP_H + 60;
        int inX = Math.max(CHIP_W / 2 + 10, w / 8), inY = Math.max(CHIP_H / 2 + 10, h / 8);
        for (DropZone z : DropZone.values()) {
            boolean on = z == zone;
            if (!on && !roomForAll) continue;
            switch (z) {
                case TAB -> chip(g, "Add as tab", w / 2, h / 2, on);
                case LEFT -> chip(g, "Split left", inX, h / 2, on);
                case RIGHT -> chip(g, "Split right", w - inX, h / 2, on);
                case TOP -> chip(g, "Split top", w / 2, inY, on);
                case BOTTOM -> chip(g, "Split bottom", w / 2, h - inY, on);
            }
        }
    }

    private static void chip(Graphics2D g, String text, int cx, int cy, boolean on) {
        g.setColor(on ? Theme.ACCENT : CHIP);
        g.fillRoundRect(cx - CHIP_W / 2, cy - CHIP_H / 2, CHIP_W, CHIP_H, 10, 10);
        g.setColor(Color.WHITE);
        g.setFont(UIManager.getFont("Label.font").deriveFont(on ? Font.BOLD : Font.PLAIN));
        FontMetrics fm = g.getFontMetrics();
        g.drawString(text, cx - fm.stringWidth(text) / 2, cy - fm.getHeight() / 2 + fm.getAscent());
    }
}
