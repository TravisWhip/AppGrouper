package appgrouper.core;

import static appgrouper.win32.Win32Api.*;

import appgrouper.model.*;
import appgrouper.model.LayoutEngine.Divider;
import appgrouper.model.LayoutNode.Pane;
import appgrouper.ui.DropOverlay;
import appgrouper.ui.GroupFrame;
import appgrouper.ui.MainWindow;
import appgrouper.win32.*;

import java.awt.Point;
import java.util.Comparator;

import javax.swing.Timer;

/** Watches the user dragging any window, and adds it to or removes it from a group when it is dropped. */
final class DragTracker {
    private enum Kind { UNKNOWN, MOVE, RESIZE }

    /** Physical pixels a member must travel before it can split its own pane, so that a nudge does nothing. */
    private static final int NUDGE = 80;

    /** A null body means the drop is on the group's entry in the main window, which is highlighted instead. */
    private record Drop(Group group, Pane pane, DropZone zone, Rect body) {}

    private final GroupManager manager;
    private final MainWindow window;
    private final DropOverlay overlay = new DropOverlay();
    private final Timer poll = new Timer(30, e -> track());
    private long dragging;
    private Rect startBounds;
    private Point startCursor;
    private boolean startMaximized;
    private Kind kind;
    /** When a member is being resized: the splitter at the edge the user took hold of, if any. */
    private Divider divider;

    DragTracker(GroupManager manager, MainWindow window) {
        this.manager = manager;
        this.window = window;
    }

    /** The window being dragged, or 0. */
    long dragging() { return dragging; }

    void start(long hwnd) {
        if (!WindowCatalog.isAppWindow(hwnd)) return;
        dragging = hwnd;
        startBounds = WindowCatalog.visibleBounds(hwnd);
        startCursor = WindowCatalog.cursor();
        startMaximized = U.IsZoomed(hwnd);
        kind = Kind.UNKNOWN;
        divider = null;
        poll.start();
    }

    void end(long hwnd) {
        if (hwnd != dragging || hwnd == 0) return;
        classify();
        // Back where it started means it was cancelled with Escape.
        boolean moved = kind == Kind.MOVE && !WindowCatalog.visibleBounds(hwnd).equals(startBounds);
        Drop drop = moved ? findDrop() : null;
        dragging = 0;
        poll.stop();
        overlay.hideOverlay();
        window.highlight(null);
        if (!U.IsWindow(hwnd)) return;
        if (drop != null) {
            manager.add(drop.group, drop.pane, drop.zone, hwnd);
            if (Screens.atEdge(WindowCatalog.cursor())) dismissSnapAssist(drop.group);
            return;
        }
        Group home = manager.groupOfMember(hwnd);
        if (home == null) return;
        Point c = WindowCatalog.cursor();
        if (moved && !WindowCatalog.visibleBounds(manager.frameOf(home).hwnd()).contains(c.x, c.y))
            manager.ungroup(home, home.member(hwnd));
        else
            manager.relayout(home); // dropped inside its own frame, or resized: fit it to its pane
    }

    /**
     * Decides from the first change whether this is a move or a resize. It must not be decided at the end, because
     * Windows Snap resizes a window that is merely being moved.
     */
    private void classify() {
        if (kind != Kind.UNKNOWN) return;
        Rect now = WindowCatalog.visibleBounds(dragging);
        if (now.equals(startBounds)) return;
        boolean sameSize = Math.abs(now.w() - startBounds.w()) <= 2 && Math.abs(now.h() - startBounds.h()) <= 2;
        kind = sameSize || startMaximized ? Kind.MOVE : Kind.RESIZE; // moving a maximized window restores its size
        Group home = manager.groupOfMember(dragging);
        if (kind == Kind.RESIZE && home != null) divider = manager.frameOf(home).dividerBeside(startBounds, now);
    }

    private void track() {
        classify();
        if (kind == Kind.RESIZE) {
            Group home = manager.groupOfMember(dragging);
            if (divider != null && home != null) {
                manager.frameOf(home).dragDivider(divider, WindowCatalog.cursor());
                manager.relayout(home);
            }
            return;
        }
        Drop d = kind == Kind.MOVE ? findDrop() : null;
        window.highlight(d != null && d.body == null ? d.group : null);
        if (d != null && d.body != null) overlay.showAt(d.body, d.zone, !d.pane.tabs.isEmpty());
        else overlay.hideOverlay();
    }

    /**
     * Dropping a window at the edge of the screen, as when splitting a maximized group, also makes Windows snap it
     * and open Snap Assist over half the screen. Closes that again, retrying because it ignores keys while it is still opening. (Snap
     * cannot be turned off during a drag: Windows looks at the setting when the drag starts.)
     */
    private void dismissSnapAssist(Group dropped) {
        long until = System.currentTimeMillis() + 2500;
        boolean[] seen = {false};
        Timer watch = new Timer(120, null);
        watch.addActionListener(e -> {
            // Only ever send the key while Snap Assist itself has the focus.
            boolean open = WindowCatalog.className(U.GetForegroundWindow()).equals("XamlExplorerHostIslandWindow");
            if (open) {
                seen[0] = true;
                U.keybd_event((byte) VK_ESCAPE, (byte) 0, 0, 0);
                U.keybd_event((byte) VK_ESCAPE, (byte) 0, KEYEVENTF_KEYUP, 0);
            }
            boolean closed = seen[0] && !open;
            if (closed && manager.groups().contains(dropped)) manager.activate(dropped, null);
            if (closed || System.currentTimeMillis() > until) watch.stop();
        });
        watch.start();
    }

    /** Where the dragged window would go now, or null if it would not be grouped. Holding Ctrl prevents grouping. */
    private Drop findDrop() {
        if (WindowCatalog.keyDown(VK_CONTROL)) return null;
        Point c = WindowCatalog.cursor();
        long under = ourWindowAt(c);
        if (under == 0) return null;
        if (under == Win32Api.handleOf(window)) {
            Group row = window.groupAt(c);
            if (row == null) return null;
            Member current = row.member(dragging);
            return new Drop(row, current != null ? row.paneOf(current) : row.panes().getFirst(), DropZone.TAB, null);
        }
        Group frameOf = manager.groupOfFrame(under);
        Group g = frameOf != null ? frameOf : manager.groupOfMember(under);
        // The title bar, tabs and gaps count as the middle of the nearest pane.
        var nearest = manager.frameOf(g).bodies().entrySet().stream()
                .min(Comparator.comparingLong(e -> distance(e.getValue(), c))).orElseThrow();
        Pane pane = nearest.getKey();
        Rect body = nearest.getValue();
        boolean inside = body.contains(c.x, c.y) && !pane.tabs.isEmpty();
        DropZone zone = inside ? DropZone.at(body, c.x, c.y) : DropZone.TAB;
        Member own = g.member(dragging);
        if (own != null && pane.tabs.contains(own)
                && (zone == DropZone.TAB || pane.tabs.size() == 1 || startCursor.distance(c) < NUDGE)) return null;
        return new Drop(g, pane, zone, body);
    }

    private static long distance(Rect r, Point p) {
        long dx = Math.max(0, Math.max(r.x() - p.x, p.x - r.right())), dy = Math.max(0, Math.max(r.y() - p.y, p.y - r.bottom()));
        return dx * dx + dy * dy;
    }

    /** The main window, group frame or member at a point; 0 if there is none or something unrelated covers it. */
    private long ourWindowAt(Point c) {
        long main = Win32Api.handleOf(window);
        for (long h = U.GetTopWindow(0); h != 0; h = U.GetWindow(h, GW_HWNDNEXT)) {
            if (h == dragging || !U.IsWindowVisible(h) || U.IsIconic(h)) continue;
            boolean ours = h == main || manager.groupOfFrame(h) != null || manager.groupOfMember(h) != null;
            if (!ours && !WindowCatalog.isAppWindow(h)) continue; // overlays, tooltips, our own overlay
            if (WindowCatalog.visibleBounds(h).contains(c.x, c.y)) return ours ? h : 0;
        }
        return 0;
    }
}
