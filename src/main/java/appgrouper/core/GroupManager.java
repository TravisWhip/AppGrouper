package appgrouper.core;

import static appgrouper.win32.Win32Api.*;

import appgrouper.core.StateStore.*;
import appgrouper.model.*;
import appgrouper.model.LayoutNode.Pane;
import appgrouper.ui.Dialogs;
import appgrouper.ui.GroupFrame;
import appgrouper.ui.MainWindow;
import appgrouper.win32.*;

import java.awt.Frame;
import java.io.IOException;
import java.util.*;

import javax.swing.Timer;

/** Owns all groups and keeps real windows in step with them. Use on the Swing thread only. */
public final class GroupManager {
    private static final int SETTLE_MS = 200, SETTLE_TRIES = 3, TOLERANCE = 2;

    /** Live state of one group. */
    private static final class Live {
        final Group group;
        GroupFrame frame;
        Member lastFocus;
        Timer settle;
        int tries;
        long minimizeChangedAt;
        boolean closing;
        /** Windows that refuse their place: the target they were given and where they ended up. */
        final Map<Long, Rect[]> stuck = new HashMap<>();

        Live(Group group) { this.group = group; }

        boolean minimized() { return (frame.getExtendedState() & Frame.ICONIFIED) != 0; }
    }

    private final StateStore store;
    private final Map<Group, Live> live = new LinkedHashMap<>();
    private final WinEvents events = new WinEvents(this::onEvent);
    private final TemplateLauncher launcher = new TemplateLauncher(this, Dialogs::error);
    private final Timer save = new Timer(500, e -> saveNow());
    private final MainWindow window;
    private final DragTracker drag;
    private Group active;

    public GroupManager(StateStore store) {
        this.store = store;
        save.setRepeats(false);
        State state = store.loadState();
        window = new MainWindow(this, state.window());
        drag = new DragTracker(this, window);
        events.start();
        for (SavedGroup s : state.groups()) {
            Group g = new Group(s.name(), s.folder(), StateStore.fromNode(s.layout()));
            g.bounds = s.bounds();
            g.maximized = s.maximized();
            for (Member m : g.members()) reattach(m);
            show(g);
        }
        window.refresh();
        window.open();
    }

    // ---- queries -------------------------------------------------------------------------------------------------

    public Collection<Group> groups() { return Collections.unmodifiableSet(live.keySet()); }
    public Group active() { return active; }
    public StateStore store() { return store; }
    public MainWindow window() { return window; }
    public boolean opening(Member m) { return launcher.opening(m); }
    public GroupFrame frameOf(Group g) { return live.get(g).frame; }
    boolean contains(Group g, Member m) { return live.containsKey(g) && g.paneOf(m) != null; }

    Group groupOfFrame(long hwnd) {
        return live.values().stream().filter(l -> l.frame.hwnd() == hwnd).map(l -> l.group).findFirst().orElse(null);
    }

    public Group groupOfMember(long hwnd) {
        return live.keySet().stream().filter(g -> g.member(hwnd) != null).findFirst().orElse(null);
    }

    // ---- user actions --------------------------------------------------------------------------------------------

    /** Creates a group and opens the template's apps. A null template gives an empty group. */
    public Group create(String name, String folder, Template template) {
        Group g = new Group(name, folder, StateStore.fromNode(template == null ? null : template.layout()));
        show(g);
        activate(g, null);
        openMissing(g);
        return g;
    }

    /** "Group 1" or the next number not in use. */
    public String unusedName() {
        for (int i = 1; ; i++) {
            String name = "Group " + i;
            if (live.keySet().stream().noneMatch(g -> g.name.equalsIgnoreCase(name))) return name;
        }
    }

    /** Closing the main window leaves open groups working; the app ends when the last window is closed. */
    public void mainWindowClosing() {
        if (live.isEmpty()) {
            quit();
            return;
        }
        window.savedBounds();
        window.setVisible(false);
    }

    public void quit() {
        saveNow();
        System.exit(0);
    }

    public void openMissing(Group g) {
        for (Member m : g.members()) open(g, m);
    }

    public void open(Group g, Member m) {
        launcher.open(g, m);
        repaint(g);
    }

    public void rename(Group g, String name) {
        g.name = name;
        live.get(g).frame.setTitle(name);
        changed();
    }

    /** Brings a group to the front, focusing the given member or else the one used last. */
    public void activate(Group g, Member wanted) {
        Live l = live.get(g);
        if (l.minimized()) l.frame.setExtendedState(l.frame.getExtendedState() & ~Frame.ICONIFIED);
        Member m = wanted != null ? wanted : l.lastFocus;
        if (m == null || !m.open() || g.paneOf(m) == null)
            m = g.panes().stream().map(Pane::shown).filter(x -> x != null && x.open()).findFirst().orElse(null);
        if (m != null) {
            select(l, m);
            l.lastFocus = m;
        }
        WindowMover.focus(m != null ? m.hwnd : l.frame.hwnd());
        raise(l);
        active = g;
        changed();
    }

    /** Puts a window into a group, taking it out of its current one. */
    public void add(Group g, Pane pane, DropZone zone, long hwnd) {
        Live l = live.get(g);
        Group from = groupOfMember(hwnd);
        Member m;
        if (from != null) {
            m = from.member(hwnd);
            boolean alreadyThere = pane.tabs.contains(m) && (zone == DropZone.TAB || pane.tabs.size() == 1);
            if (alreadyThere) {
                relayout(g);
                return;
            }
            from.remove(m);
            if (from != g) relayout(from);
        } else {
            WindowInfo w = WindowCatalog.info(hwnd);
            if (!WindowMover.canControl(hwnd)) {
                refused(w);
                return;
            }
            m = new Member(w.exePath(), w.title(), Apps.specFor(w));
            attach(m, w);
        }
        g.add(pane, zone, m);
        l.lastFocus = m;
        l.stuck.clear();
        normalize(hwnd);
        relayout(g);
        activate(g, m);
    }

    /** Gives an opened window to the placeholder it was started for. */
    void claim(Group g, Member m, WindowInfo w) {
        if (!contains(g, m) || groupOfMember(w.hwnd()) != null) return;
        if (!WindowMover.canControl(w.hwnd())) {
            refused(w);
            return;
        }
        attach(m, w);
        Live l = live.get(g);
        if (l.minimized()) WindowMover.minimize(w.hwnd());
        else normalize(w.hwnd());
        relayout(g);
        raise(l);
        changed();
    }

    private static void refused(WindowInfo w) {
        Dialogs.error("Windows does not allow App Grouper to move “" + w.title() + "”.\n"
                + "It is probably running as administrator. Run App Grouper as administrator to group it.");
    }

    /** Takes a member out of its group, leaving its window open. */
    public void ungroup(Group g, Member m) {
        events.unwatchLocation(m.hwnd);
        g.remove(m);
        Live l = live.get(g);
        if (l.lastFocus == m) l.lastFocus = null;
        l.stuck.remove(m.hwnd);
        if (l.closing && g.members().stream().noneMatch(Member::open)) {
            dispose(g);
            return;
        }
        relayout(g);
        raise(l); // another tab may have come to the front of its pane
        changed();
    }

    public void askClose(Group g) {
        long open = g.members().stream().filter(Member::open).count();
        if (open == 0) {
            dispose(g);
            return;
        }
        switch (Dialogs.closeGroup(live.get(g).frame, g.name, open)) {
            case CLOSE_WINDOWS -> closeWindows(g);
            case UNGROUP -> dispose(g);
            case CANCEL -> { }
        }
    }

    /** Asks every window to close. The group goes once they have; a window with unsaved work may refuse. */
    public void closeWindows(Group g) {
        Live l = live.get(g);
        if (l == null) return;
        l.closing = true;
        for (Member m : g.members()) if (m.open()) WindowMover.close(m.hwnd);
        // If the user cancels a save prompt, closing that window much later should not close the group.
        later(60_000, () -> l.closing = false);
    }

    /** Forgets a group without closing its windows. */
    public void dispose(Group g) {
        Live l = live.remove(g);
        if (l == null) return;
        boolean wasMinimized = l.minimized();
        for (Member m : g.members()) {
            events.unwatchLocation(m.hwnd);
            if (wasMinimized && m.open()) WindowMover.restore(m.hwnd);
        }
        l.settle.stop();
        l.frame.dispose();
        if (active == g) active = null;
        changed();
        if (live.isEmpty() && !window.isVisible()) quit();
    }

    public void saveAsTemplate(Group g, String name) {
        try {
            store.saveTemplate(new Template(name, StateStore.toNode(g.root, true)));
        } catch (IOException e) {
            Dialogs.error("Could not save the template.\n" + e.getMessage());
        }
    }

    private void changed() {
        window.refresh();
        saveSoon();
    }

    public void saveSoon() { save.restart(); }

    public void saveNow() {
        if (RaiseGuard.sessionEnding()) return;
        List<SavedGroup> out = new ArrayList<>();
        for (Live l : live.values()) {
            l.frame.rememberBounds();
            Group g = l.group;
            out.add(new SavedGroup(g.name, g.folder, g.bounds, g.maximized, StateStore.toNode(g.root, false)));
        }
        try {
            store.saveState(new State(out, window.savedBounds()));
        } catch (IOException e) {
            System.err.println("Could not save state: " + e.getMessage());
        }
    }

    void repaint(Group g) {
        Live l = live.get(g);
        if (l != null) l.frame.repaint();
    }

    // ---- attaching ----------------------------------------------------------------------------------------------

    private void show(Group g) {
        Live l = new Live(g);
        l.frame = new GroupFrame(this, g);
        l.settle = new Timer(SETTLE_MS, e -> settle(l));
        l.settle.setRepeats(false);
        l.frame.open();
        live.put(g, l);
        for (Member m : g.members()) if (m.open()) normalize(m.hwnd);
        relayout(g);
        raise(l);
    }

    private void attach(Member m, WindowInfo w) {
        m.hwnd = w.hwnd();
        m.pid = w.pid();
        m.processStart = WindowCatalog.processStart(w.pid());
        m.exePath = w.exePath();
        m.title = w.title();
        events.watchLocation(m.hwnd);
    }

    /** Checks that a saved handle still means the same window; Windows reuses handles. */
    private void reattach(Member m) {
        if (!m.open()) return;
        boolean same = U.IsWindow(m.hwnd) && WindowCatalog.pid(m.hwnd) == m.pid
                && WindowCatalog.processStart(m.pid) == m.processStart && WindowCatalog.isAppWindow(m.hwnd);
        if (same) attach(m, WindowCatalog.info(m.hwnd));
        else m.hwnd = 0;
    }

    private static void normalize(long hwnd) {
        if (U.IsIconic(hwnd) || U.IsZoomed(hwnd)) WindowMover.restore(hwnd);
    }

    // ---- keeping windows in place -------------------------------------------------------------------------------

    /** Recomputes the layout and moves every window to its pane. */
    public void relayout(Group g) {
        Live l = live.get(g);
        if (l == null) return;
        l.frame.refresh();
        follow(g);
    }

    /** Moves the windows to where the panes are now; called continuously while the frame moves. */
    public void follow(Group g) {
        Live l = live.get(g);
        if (l == null || l.minimized()) return;
        WindowMover.place(movable(targets(l)));
        l.tries = 0;
        l.settle.restart();
    }

    private static Map<Long, Rect> targets(Live l) {
        Map<Long, Rect> out = new LinkedHashMap<>();
        l.frame.bodies().forEach((pane, rect) -> {
            for (Member m : pane.tabs) if (m.open()) out.put(m.hwnd, rect);
        });
        return out;
    }

    private Map<Long, Rect> movable(Map<Long, Rect> targets) {
        targets.keySet().removeIf(h -> h == drag.dragging() || U.IsIconic(h) || Screens.isFullScreen(h));
        return targets;
    }

    /**
     * Once things are quiet, checks that windows really are in place: some resize themselves when they change monitor,
     * and some have a minimum size, which the layout then learns.
     */
    private void settle(Live l) {
        if (!live.containsKey(l.group) || l.minimized()) return;
        Map<Long, Rect> wrong = movable(targets(l));
        wrong.entrySet().removeIf(e -> {
            Rect now = WindowCatalog.visibleBounds(e.getKey());
            Rect[] known = l.stuck.get(e.getKey());
            boolean inPlace = now.near(e.getValue(), TOLERANCE) && !U.IsZoomed(e.getKey());
            return inPlace || known != null && known[0].equals(e.getValue()) && known[1].equals(now);
        });
        if (wrong.isEmpty()) {
            l.tries = 0;
            return;
        }
        if (l.tries++ < SETTLE_TRIES) {
            wrong.keySet().forEach(h -> { if (U.IsZoomed(h)) WindowMover.restore(h); });
            WindowMover.place(wrong);
            l.settle.restart();
            return;
        }
        double scale = Screens.scale(l.frame.hwnd());
        wrong.forEach((h, target) -> {
            Rect now = WindowCatalog.visibleBounds(h);
            Member m = l.group.member(h);
            l.stuck.put(h, new Rect[] {target, now});
            if (now.w() > target.w() + TOLERANCE) m.minW = (int) Math.ceil(now.w() / scale);
            if (now.h() > target.h() + TOLERANCE) m.minH = (int) Math.ceil(now.h() / scale);
        });
        relayout(l.group);
    }

    private void raise(Live l) {
        if (l.minimized()) return;
        List<Long> shown = new ArrayList<>(), behind = new ArrayList<>();
        for (Pane p : l.group.panes()) for (Member m : p.tabs) {
            if (!m.open() || U.IsIconic(m.hwnd)) continue;
            if (m != p.shown()) behind.add(m.hwnd);
            else if (m == l.lastFocus) shown.addFirst(m.hwnd);
            else shown.add(m.hwnd);
        }
        WindowMover.raiseGroup(l.frame.hwnd(), shown, behind);
    }

    /** Makes a member the visible tab of its pane. */
    private static void select(Live l, Member m) {
        Pane p = l.group.paneOf(m);
        if (p.shown() == m) return;
        p.active = p.tabs.indexOf(m);
        l.frame.refresh();
    }

    /** Called by the frame when it is minimized or restored. */
    public void frameStateChanged(Group g) {
        Live l = live.get(g);
        if (l == null) return;
        l.minimizeChangedAt = System.currentTimeMillis();
        boolean min = l.minimized();
        for (Member m : g.members()) {
            if (!m.open()) continue;
            if (min) WindowMover.minimize(m.hwnd);
            else if (U.IsIconic(m.hwnd)) WindowMover.restore(m.hwnd);
        }
        if (min) return;
        relayout(g);
        // The restores are asynchronous, so do it again when they are done.
        later(SETTLE_MS, () -> {
            if (!live.containsKey(g)) return;
            relayout(g);
            if (active == g) raise(l);
        });
    }

    // ---- events from Windows ------------------------------------------------------------------------------------

    private void onEvent(int event, long hwnd) {
        switch (event) {
            case EVENT_MOVESIZE_START -> { drag.start(hwnd); return; }
            case EVENT_MOVESIZE_END -> { drag.end(hwnd); return; }
            case EVENT_FOREGROUND -> { foreground(hwnd); return; }
            default -> { }
        }
        Group g = groupOfMember(hwnd);
        if (g == null) return;
        Live l = live.get(g);
        Member m = g.member(hwnd);
        switch (event) {
            case EVENT_DESTROY -> {
                if (!RaiseGuard.sessionEnding()) ungroup(g, m);
            }
            case EVENT_HIDE -> later(500, () -> {
                // Some apps hide instead of closing, e.g. to the notification area.
                if (groupOfMember(hwnd) == g && !U.IsWindowVisible(hwnd) && !RaiseGuard.sessionEnding()) ungroup(g, m);
            });
            case EVENT_MINIMIZE_START -> {
                boolean ours = System.currentTimeMillis() - l.minimizeChangedAt < 1000;
                if (!ours && !l.minimized() && U.IsIconic(hwnd))
                    l.frame.setExtendedState(l.frame.getExtendedState() | Frame.ICONIFIED);
            }
            case EVENT_MINIMIZE_END -> {
                if (l.minimized() && !U.IsIconic(hwnd)) {
                    l.lastFocus = m;
                    l.frame.setExtendedState(l.frame.getExtendedState() & ~Frame.ICONIFIED);
                }
            }
            case EVENT_LOCATION -> {
                if (!l.minimized() && hwnd != drag.dragging()) l.settle.restart();
            }
            case EVENT_NAME -> {
                String title = WindowCatalog.title(hwnd);
                if (!title.isEmpty() && !title.equals(m.title)) {
                    m.title = title;
                    l.frame.repaint();
                    window.titleChanged(m);
                }
            }
            default -> { }
        }
    }

    private void foreground(long hwnd) {
        Group g = groupOfFrame(hwnd);
        if (g == null) {
            g = groupOfMember(hwnd);
            if (g == null) return;
            Member m = g.member(hwnd);
            live.get(g).lastFocus = m;
            select(live.get(g), m);
        }
        raise(live.get(g));
        if (active != g) {
            active = g;
            window.refresh();
        }
    }

    private static void later(int ms, Runnable r) {
        Timer t = new Timer(ms, e -> r.run());
        t.setRepeats(false);
        t.start();
    }
}
