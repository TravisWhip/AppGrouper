package appgrouper.ui;

import appgrouper.core.GroupManager;
import appgrouper.model.*;
import appgrouper.model.LayoutEngine.Divider;
import appgrouper.model.LayoutEngine.Layout;
import appgrouper.model.LayoutNode.Pane;
import appgrouper.win32.*;

import java.awt.*;
import java.awt.event.*;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.*;

/** The named window of a group. It draws the tabs and splitters; the members' own windows lie over its panes. */
public final class GroupFrame extends JFrame {
    private final GroupManager manager;
    private final Group group;
    private final Canvas canvas = new Canvas();
    private final Map<Pane, TabStrip> strips = new HashMap<>();
    private Layout layout; // null until the group is fully set up
    private long hwnd;
    @SuppressWarnings("unused") private RaiseGuard guard; // keeps the native callback alive

    public GroupFrame(GroupManager manager, Group group) {
        super(group.name);
        this.manager = manager;
        this.group = group;
        setIconImages(Icons.app());
        setContentPane(canvas);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { manager.askClose(group); }
        });
        addWindowStateListener(e -> {
            if (((e.getOldState() ^ e.getNewState()) & ICONIFIED) != 0) manager.frameStateChanged(group);
        });
        addComponentListener(new ComponentAdapter() {
            @Override public void componentMoved(ComponentEvent e) {
                if (layout == null) return;
                manager.follow(group);
                manager.saveSoon();
            }
        });
        canvas.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) {
                if (layout == null) return;
                manager.relayout(group);
                manager.saveSoon();
            }
        });
    }

    public long hwnd() { return hwnd; }

    /** Shows the frame where it was last, or near the middle of the monitor with the mouse. */
    public void open() {
        Rect saved = group.bounds;
        List<Screens.Screen> screens = Screens.list();
        if (!Screens.reachable(saved)) {
            Point c = WindowCatalog.cursor();
            Rect w = screens.stream().filter(s -> s.bounds().contains(c.x, c.y)).findFirst().orElse(screens.getFirst()).work();
            int step = 36 * (manager.groups().size() % 5), width = Math.min(1400, w.w() * 3 / 4), height = Math.min(900, w.h() * 3 / 4);
            group.bounds = new Rect(w.x() + (w.w() - width) / 2 + step, w.y() + 20 + step, width, height);
        }
        setSize(900, 600);
        setVisible(true);
        hwnd = Win32Api.handleOf(this);
        guard = new RaiseGuard(hwnd);
        Theme.titleBar(hwnd);
        WindowMover.placeOwn(this, group.bounds);
        if (group.maximized) setExtendedState(MAXIMIZED_BOTH);
    }

    /** Copies the current position into the model. */
    public void rememberBounds() {
        int state = getExtendedState();
        if ((state & ICONIFIED) != 0) return;
        group.maximized = (state & MAXIMIZED_BOTH) == MAXIMIZED_BOTH;
        if (!group.maximized) group.bounds = WindowCatalog.rawBounds(hwnd);
    }

    /** Lays out tab strips and splitters again after the tree or the size changed. */
    public void refresh() {
        layout = LayoutEngine.compute(group.root,
                new Rect(0, 0, Math.max(50, canvas.getWidth()), Math.max(50, canvas.getHeight())));
        strips.entrySet().removeIf(e -> {
            if (layout.panes().containsKey(e.getKey())) return false;
            canvas.remove(e.getValue());
            return true;
        });
        layout.panes().forEach((pane, r) -> {
            TabStrip strip = strips.computeIfAbsent(pane, p -> {
                TabStrip s = new TabStrip(manager, group, p);
                canvas.add(s);
                return s;
            });
            strip.setBounds(r.x(), r.y(), r.w(), LayoutEngine.STRIP);
        });
        canvas.repaint();
    }

    /** Pane areas under the tab strips, in physical screen pixels. */
    public Map<Pane, Rect> bodies() {
        Map<Pane, Rect> out = new LinkedHashMap<>();
        layout.panes().forEach((p, r) -> out.put(p, Screens.physical(canvas, LayoutEngine.body(r))));
        return out;
    }

    /** Tab strips in physical screen pixels. */
    public Map<Pane, Rect> strips() {
        Map<Pane, Rect> out = new LinkedHashMap<>();
        strips.forEach((p, s) -> out.put(p, Screens.physical(s)));
        return out;
    }

    /**
     * The splitter beside the edge of a member that the user is resizing. Other apps' invisible resize borders cover
     * our splitters, so taking hold of a splitter usually means resizing a member instead.
     */
    public Divider dividerBeside(Rect before, Rect now) {
        int midX = before.x() + before.w() / 2, midY = before.y() + before.h() / 2;
        Point edge = now.x() != before.x() ? new Point(before.x(), midY)
                : now.right() != before.right() ? new Point(before.right(), midY)
                : now.y() != before.y() ? new Point(midX, before.y()) : new Point(midX, before.bottom());
        boolean sideways = edge.y == midY;
        int reach = 2 * LayoutEngine.GAP;
        return layout.dividers().stream().filter(d -> d.split().sideBySide == sideways).filter(d -> {
            Rect b = Screens.physical(canvas, d.bar());
            return new Rect(b.x() - reach, b.y() - reach, b.w() + 2 * reach, b.h() + 2 * reach).contains(edge.x, edge.y);
        }).findFirst().orElse(null);
    }

    /** Moves a splitter to a physical screen position. */
    public void dragDivider(Divider d, Point screen) {
        Rect origin = Screens.physical(canvas);
        double s = Screens.scale(hwnd);
        d.split().ratio = LayoutEngine.ratioAt(d, (int) Math.round((screen.x - origin.x()) / s), (int) Math.round((screen.y - origin.y()) / s));
    }

    private final class Canvas extends JPanel {
        private Divider held;

        Canvas() {
            super(null);
            MouseAdapter mouse = new MouseAdapter() {
                @Override public void mouseMoved(MouseEvent e) {
                    Divider d = dividerAt(e.getPoint());
                    int shape = placeholderAt(e.getPoint()) != null ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR;
                    if (d != null) shape = d.split().sideBySide ? Cursor.E_RESIZE_CURSOR : Cursor.N_RESIZE_CURSOR;
                    setCursor(Cursor.getPredefinedCursor(shape));
                }
                @Override public void mousePressed(MouseEvent e) {
                    held = dividerAt(e.getPoint());
                    Member m = held == null ? placeholderAt(e.getPoint()) : null;
                    if (m != null) manager.open(group, m);
                }
                @Override public void mouseDragged(MouseEvent e) {
                    if (held == null) return;
                    held.split().ratio = LayoutEngine.ratioAt(held, e.getX(), e.getY());
                    manager.relayout(group);
                }
                @Override public void mouseReleased(MouseEvent e) {
                    if (held != null) manager.saveSoon();
                    held = null;
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        private Divider dividerAt(Point p) {
            if (layout == null) return null;
            return layout.dividers().stream().filter(d -> d.bar().contains(p.x, p.y)).findFirst().orElse(null);
        }

        private Member placeholderAt(Point p) {
            if (layout == null) return null;
            for (var e : layout.panes().entrySet()) {
                Member m = e.getKey().shown();
                if (m != null && !m.open() && LayoutEngine.body(e.getValue()).contains(p.x, p.y)) return m;
            }
            return null;
        }

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (layout == null) return;
            ((Graphics2D) g).setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
            FontMetrics fm = g.getFontMetrics();
            layout.panes().forEach((pane, r) -> {
                Rect b = LayoutEngine.body(r);
                g.setColor(UIManager.getColor("TextField.background"));
                g.fillRect(b.x(), b.y(), b.w(), b.h());
                Member m = pane.shown();
                if (m != null && m.open()) return;
                String text = m == null ? "Drag any window here by its title bar"
                        : manager.opening(m) ? "Opening " + m.title + "…" : "Click to open " + m.title;
                g.setColor(UIManager.getColor("Label.disabledForeground"));
                g.drawString(text, b.x() + (b.w() - fm.stringWidth(text)) / 2, b.y() + b.h() / 2);
            });
        }
    }
}
