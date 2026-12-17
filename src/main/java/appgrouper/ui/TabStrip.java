package appgrouper.ui;

import appgrouper.core.GroupManager;
import appgrouper.model.Group;
import appgrouper.model.LayoutNode.Pane;
import appgrouper.model.Member;
import appgrouper.win32.WindowMover;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import javax.swing.*;

/** The row of tabs above a pane. */
final class TabStrip extends JComponent {
    private static final int MAX_TAB = 220, CLOSE = 22, CLOSABLE_FROM = 70;

    private final GroupManager manager;
    private final Group group;
    private final Pane pane;
    private int hover = -1;

    TabStrip(GroupManager manager, Group group, Pane pane) {
        this.manager = manager;
        this.group = group;
        this.pane = pane;
        ToolTipManager.sharedInstance().registerComponent(this);
        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                int i = tabAt(e.getX());
                Member m = i < 0 ? null : pane.tabs.get(i);
                if (SwingUtilities.isRightMouseButton(e)) {
                    menu(m, e);
                } else if (m == null) {
                    return;
                } else if (SwingUtilities.isMiddleMouseButton(e) || overClose(i, e.getX())) {
                    close(m);
                } else if (m.open()) {
                    manager.activate(group, m);
                } else {
                    manager.open(group, m);
                }
            }
            @Override public void mouseMoved(MouseEvent e) { setHover(tabAt(e.getX())); }
            @Override public void mouseExited(MouseEvent e) { setHover(-1); }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    private void setHover(int i) {
        if (hover != i) {
            hover = i;
            repaint();
        }
    }

    private void close(Member m) {
        if (m.open()) WindowMover.close(m.hwnd);
        else manager.ungroup(group, m);
    }

    /** @param m the tab clicked, or null for the empty part of the strip */
    private void menu(Member m, MouseEvent e) {
        JPopupMenu menu = new JPopupMenu();
        menu.setLightWeightPopupEnabled(false); // must be able to lie over the member windows
        if (m != null) {
            if (!m.open()) menu.add("Open").addActionListener(x -> manager.open(group, m));
            menu.add("Remove from group").addActionListener(x -> manager.ungroup(group, m));
            if (m.open()) menu.add("Close window").addActionListener(x -> close(m));
            menu.addSeparator();
        }
        manager.window().addGroupItems(menu, group);
        menu.addSeparator();
        menu.add("Show App Grouper").addActionListener(x -> manager.window().reveal());
        menu.show(this, e.getX(), e.getY());
    }

    private int tabWidth() {
        return pane.tabs.isEmpty() ? 0 : Math.min(MAX_TAB, getWidth() / pane.tabs.size());
    }

    private int tabAt(int x) {
        int w = tabWidth();
        int i = w == 0 ? -1 : x / w;
        return i < pane.tabs.size() ? i : -1;
    }

    private boolean overClose(int i, int x) { return tabWidth() > CLOSABLE_FROM && x > (i + 1) * tabWidth() - CLOSE; }

    @Override public String getToolTipText(MouseEvent e) {
        int i = tabAt(e.getX());
        return i < 0 ? null : MainWindow.plainTip(pane.tabs.get(i).title);
    }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
        Color bg = UIManager.getColor("Panel.background"), fg = UIManager.getColor("Label.foreground"),
                dim = UIManager.getColor("Label.disabledForeground");
        g.setFont(UIManager.getFont("Label.font"));
        FontMetrics fm = g.getFontMetrics();
        int w = tabWidth(), h = getHeight(), base = (h - fm.getHeight()) / 2 + fm.getAscent();
        boolean closable = w > CLOSABLE_FROM;
        for (int i = 0; i < pane.tabs.size(); i++) {
            Member m = pane.tabs.get(i);
            int x = i * w;
            boolean shown = m == pane.shown();
            if (shown || hover == i) {
                g.setColor(Theme.mix(bg, fg, shown ? 0.16 : 0.08));
                g.fillRoundRect(x + 1, 3, w - 2, h + 6, 8, 8);
            }
            if (shown) {
                g.setColor(Theme.ACCENT);
                g.fillRect(x + 8, 1, w - 16, 2);
            }
            int tx = x + 9;
            Icon icon = Icons.of(m.exePath);
            if (icon != null && w > 40) {
                icon.paintIcon(this, g, tx, (h - icon.getIconHeight()) / 2);
                tx += 21;
            }
            g.setColor(m.open() ? fg : dim);
            String text = m.open() ? m.title : m.title + " (not open)";
            Rectangle room = new Rectangle(0, 0, Math.max(1, x + w - tx - (closable ? CLOSE : 4)), h);
            g.drawString(SwingUtilities.layoutCompoundLabel(fm, text, null, SwingConstants.CENTER, SwingConstants.LEFT,
                    SwingConstants.CENTER, SwingConstants.RIGHT, room, new Rectangle(), new Rectangle(), 0), tx, base);
            if (closable && (shown || hover == i)) {
                int cx = x + w - CLOSE / 2 - 2, cy = h / 2 + 1;
                g.setStroke(new BasicStroke(1.3f));
                g.drawLine(cx - 3, cy - 3, cx + 3, cy + 3);
                g.drawLine(cx - 3, cy + 3, cx + 3, cy - 3);
            }
        }
        g.dispose();
    }
}
