package appgrouper;

import static appgrouper.win32.Win32Api.*;

import appgrouper.core.*;
import appgrouper.core.StateStore.*;
import appgrouper.model.*;
import appgrouper.model.LayoutNode.Pane;
import appgrouper.ui.GroupFrame;
import appgrouper.ui.Theme;
import appgrouper.win32.*;

import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;

import javax.swing.*;

/**
 * Manual end-to-end check with real but disposable windows; takes over the mouse for about a minute.
 * Run "first SCRATCH", which ends by dying abruptly, then "second SCRATCH", which must find everything again.
 */
public class EndToEnd {
    static GroupManager gm;
    static Robot robot;
    static Path dir;
    static int failures;
    static final Set<Long> opened = new HashSet<>();

    static <T> T ui(Callable<T> c) throws Exception {
        Object[] out = {null};
        Exception[] err = {null};
        SwingUtilities.invokeAndWait(() -> { try { out[0] = c.call(); } catch (Exception e) { err[0] = e; } });
        if (err[0] != null) throw err[0];
        @SuppressWarnings("unchecked") T t = (T) out[0];
        return t;
    }
    static void run(Runnable r) throws Exception { SwingUtilities.invokeAndWait(r); }

    static void check(String what, Callable<Boolean> ok) throws Exception {
        boolean good = false;
        for (int i = 0; i < 30 && !good; i++) { good = ui(ok); if (!good) Thread.sleep(100); }
        System.out.println((good ? "PASS " : "FAIL ") + what);
        if (!good) failures++;
    }

    /**
     * Drags only windows this check opened, and gives up as soon as the user moves the mouse. Takes no screenshots,
     * since they would include whatever else is on the screen.
     */
    static void drag(int x, int y, int tx, int ty, boolean ctrl) throws Exception {
        robot.mouseMove(x, y); Thread.sleep(120);
        stillOurs(x, y);
        if (!ui(() -> disposable(topAt(x, y)))) throw new IllegalStateException("another window is in the way; nothing was dragged");
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(120);
        if (ctrl) robot.keyPress(KeyEvent.VK_CONTROL);
        int px = x, py = y;
        for (int i = 1; i <= 25; i++) {
            stillOurs(px, py);
            robot.mouseMove(px = x + (tx - x) * i / 25, py = y + (ty - y) * i / 25);
            Thread.sleep(16);
        }
        Thread.sleep(200);
        stillOurs(px, py);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK); Thread.sleep(150);
        if (ctrl) robot.keyRelease(KeyEvent.VK_CONTROL);
        Thread.sleep(500);
    }

    static void stillOurs(int x, int y) {
        Point now = WindowCatalog.cursor();
        if (Math.abs(now.x - x) > 3 || Math.abs(now.y - y) > 3) throw new IllegalStateException("the mouse is in use; stopped");
    }

    static long topAt(int x, int y) {
        for (long h : zorder())
            if (U.IsWindowVisible(h) && !U.IsIconic(h) && (WindowCatalog.pid(h) == ProcessHandle.current().pid() || WindowCatalog.isAppWindow(h))
                    && WindowCatalog.visibleBounds(h).contains(x, y)) return h;
        return 0;
    }

    static boolean disposable(long h) {
        return h != 0 && (WindowCatalog.pid(h) == ProcessHandle.current().pid() || opened.contains(h) || gm.groupOfMember(h) != null);
    }

    /** A bare bit of title bar, just left of the window buttons. */
    static Point caption(long h) { Rect v = WindowCatalog.visibleBounds(h); return new Point(v.right() - 175, v.y() + 14); }

    static boolean inPlace(Group g) {
        for (var e : gm.frameOf(g).bodies().entrySet())
            for (Member m : e.getKey().tabs)
                if (!m.open() || !WindowCatalog.visibleBounds(m.hwnd).near(e.getValue(), 2)) return false;
        return true;
    }

    static List<Long> zorder() {
        List<Long> out = new ArrayList<>();
        for (long h = U.GetTopWindow(0); h != 0; h = U.GetWindow(h, GW_HWNDNEXT)) out.add(h);
        return out;
    }

    /** Shown members over the frame, inactive tabs under it, and the whole lot over the other group. */
    static boolean inFront(Group g, Group other) {
        List<Long> z = zorder();
        int frame = z.indexOf(gm.frameOf(g).hwnd()), lowest = frame;
        for (Pane p : g.panes()) for (Member m : p.tabs) {
            int at = z.indexOf(m.hwnd);
            if ((m == p.shown()) != (at < frame)) return false;
            lowest = Math.max(lowest, at);
        }
        for (Member m : other.members()) if (m.open() && z.indexOf(m.hwnd) < lowest) return false;
        return z.indexOf(gm.frameOf(other).hwnd()) > lowest;
    }

    static boolean opened(Group g) { return g.members().stream().allMatch(Member::open); }

    static long explorer(Path folder) throws Exception {
        Files.createDirectories(folder);
        Set<Long> before = new HashSet<>();
        WindowCatalog.list().forEach(w -> before.add(w.hwnd()));
        new ProcessBuilder("explorer.exe", folder.toString()).start();
        for (int i = 0; i < 80; i++) {
            Thread.sleep(150);
            for (WindowInfo w : WindowCatalog.list()) if (!before.contains(w.hwnd()) && w.className().equals("CabinetWClass")) { opened.add(w.hwnd()); return w.hwnd(); }
        }
        throw new IllegalStateException("no explorer window");
    }

    public static void main(String[] a) throws Exception {
        dir = Path.of(a[1]);
        robot = new Robot();
        Path home = dir.resolve("e2e-home");
        boolean first = a[0].equals("first");
        if (first) Files.deleteIfExists(home.resolve("state.json"));
        StateStore store = new StateStore(home);
        Files.writeString(home.resolve("templates.json"), """
            [{"name":"test","layout":{"split":"columns","ratio":0.4,
              "first":{"tabs":[{"app":{"exe":"WindowsTerminal.exe","command":["wt.exe","-w","new","-d","${folder}","cmd"]}}]},
              "second":{"tabs":[{"app":{"exe":"explorer.exe","command":["explorer.exe","${folder}"],"windowClass":"CabinetWClass"}},
                {"app":{"exe":"chrome.exe","command":["C:/Program Files/Google/Chrome/Application/chrome.exe","--user-data-dir=%s","--no-first-run","--no-default-browser-check","--new-window","about:blank"]}}]}}}]
            """.formatted(dir.resolve("chrome-profile").toString().replace('\\', '/')));
        run(() -> { Theme.install(); gm = new GroupManager(store); });
        Point mouse = MouseInfo.getPointerInfo().getLocation();
        try {
            if (first) first(store); else second();
        } catch (Throwable t) {
            t.printStackTrace(System.out); failures++;
        } finally {
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK); robot.keyRelease(KeyEvent.VK_CONTROL);
            robot.mouseMove(mouse.x, mouse.y);
        }
        System.out.println(failures + " failures");
        if (first) Runtime.getRuntime().halt(1); // like a crash: no shutdown hooks, nothing tidied
        System.exit(0);
    }

    static void first(StateStore store) throws Exception {
        Template t = store.loadTemplates().getFirst();
        Group a = ui(() -> gm.create("Task A", dir.toString(), t)), b = ui(() -> gm.create("Task B", dir.toString(), t));
        for (int i = 0; i < 300 && !ui(() -> opened(a) && opened(b)); i++) Thread.sleep(150);
        Thread.sleep(1500);
        check("both groups opened their apps", () -> opened(a) && opened(b));
        check("six different windows", () -> { Set<Long> s = new HashSet<>(); a.members().forEach(m -> s.add(m.hwnd)); b.members().forEach(m -> s.add(m.hwnd)); return s.size() == 6; });
        check("A in place", () -> inPlace(a)); check("B in place", () -> inPlace(b));

        run(() -> gm.activate(a, null)); check("activate A puts all of A in front", () -> inFront(a, b));
        run(() -> gm.activate(b, null)); check("activate B puts all of B in front", () -> inFront(b, a));
        Member at = a.members().getFirst();
        run(() -> WindowMover.focus(at.hwnd)); check("focusing one window of A brings the rest", () -> inFront(a, b));
        Member hidden = a.panes().getLast().tabs.getFirst();
        run(() -> WindowMover.focus(hidden.hwnd));
        check("focusing an inactive tab shows it", () -> a.panes().getLast().shown() == hidden && inFront(a, b));

        GroupFrame fa = gm.frameOf(a);
        Rect r = WindowCatalog.visibleBounds(fa.hwnd());
        drag(r.x() + 300, r.y() + 12, r.x() + 420, r.y() + 60, false);
        check("members follow a dragged frame", () -> inPlace(a) && inFront(a, b) && !WindowCatalog.visibleBounds(fa.hwnd()).equals(r));
        int[] split = ui(() -> { Rect body = fa.bodies().values().iterator().next(); return new int[] {body.right() + 3, body.y() + 100, body.w()}; });
        drag(split[0], split[1], split[0] + 100, split[1], false);
        check("dragging the splitter resizes panes", () -> inPlace(a) && Math.abs(fa.bodies().values().iterator().next().w() - split[2] - 100) < 8);

        run(() -> fa.setExtendedState(Frame.ICONIFIED));
        check("minimize frame minimizes members", () -> a.members().stream().allMatch(m -> U.IsIconic(m.hwnd)));
        Thread.sleep(1200);
        run(() -> gm.activate(a, null));
        check("restore brings all back in place", () -> a.members().stream().noneMatch(m -> U.IsIconic(m.hwnd)) && inPlace(a) && inFront(a, b));
        Thread.sleep(1200);
        U.ShowWindowAsync(at.hwnd, 6);
        check("minimizing a member minimizes the group", () -> (fa.getExtendedState() & Frame.ICONIFIED) != 0 && a.members().stream().allMatch(m -> U.IsIconic(m.hwnd)));
        Thread.sleep(1200);
        U.ShowWindowAsync(at.hwnd, SW_RESTORE);
        check("restoring a member restores the group", () -> a.members().stream().noneMatch(m -> U.IsIconic(m.hwnd)) && inPlace(a));
        Thread.sleep(800);
        U.ShowWindowAsync(at.hwnd, 3);
        Thread.sleep(400);
        check("maximized member snaps back", () -> inPlace(a) && !U.IsZoomed(at.hwnd));
        run(() -> fa.setExtendedState(Frame.MAXIMIZED_BOTH)); Thread.sleep(500);
        check("maximized frame", () -> inPlace(a));
        run(() -> fa.setExtendedState(Frame.NORMAL)); Thread.sleep(500);
        check("frame back to normal", () -> inPlace(a));
        Rect second = Screens.list().getLast().work();
        run(() -> WindowMover.placeOwn(fa, new Rect(second.x() + 30, second.y() + 30, 1500, 900)));
        check("on second monitor", () -> inPlace(a));
        Rect prim = Screens.list().getFirst().work();
        run(() -> {
            WindowMover.placeOwn(fa, new Rect(prim.x() + 60, prim.y() + 350, 1500, 900));
            WindowMover.placeOwn(gm.frameOf(b), new Rect(second.x() + 100, second.y() + 100, 1500, 900)); // clear of the drops outside A
        });
        check("back on first monitor", () -> inPlace(a));

        long extra = explorer(dir.resolve("extra"));
        Rect home = new Rect(prim.right() - 1000, prim.y() + 60, 800, 500);
        WindowMover.place(Map.of(extra, home)); Thread.sleep(500);
        run(() -> { gm.activate(a, null); WindowMover.focus(extra); }); Thread.sleep(400);
        Point c = caption(extra);
        Rect body = ui(() -> fa.bodies().values().iterator().next());
        drag(c.x, c.y, body.x() + body.w() / 2, body.y() + body.h() / 2, true);
        check("holding Ctrl drops without grouping", () -> gm.groupOfMember(extra) == null);
        WindowMover.place(Map.of(extra, home)); Thread.sleep(400);
        Pane p0 = a.panes().getFirst();
        c = caption(extra); drag(c.x, c.y, body.x() + body.w() / 2, body.y() + body.h() / 2, false);
        check("drop in the middle adds a tab", () -> p0.tabs.size() == 2 && p0.shown().hwnd == extra && inPlace(a) && inFront(a, b));
        c = caption(extra); drag(c.x, c.y, c.x + 30, c.y + 40, false);
        check("small drag inside the frame snaps back", () -> p0.tabs.size() == 2 && a.panes().size() == 2 && inPlace(a));
        c = caption(extra); drag(c.x, c.y, body.x() + body.w() / 2, body.bottom() - 30, false);
        check("dragging a tab to the bottom of its own pane splits it", () -> a.panes().size() == 3 && a.panes().get(1).shown().hwnd == extra && inPlace(a));
        Rect fr = WindowCatalog.visibleBounds(fa.hwnd());
        for (DropZone z : List.of(DropZone.LEFT, DropZone.RIGHT, DropZone.TOP, DropZone.BOTTOM)) {
            c = caption(extra); drag(c.x, c.y, fr.right() + 500, fr.y() + 200, false);
            check("dragging out removes it", () -> gm.groupOfMember(extra) == null && a.members().size() == 3 && inPlace(a));
            WindowMover.place(Map.of(extra, home)); Thread.sleep(400);
            Pane target = a.panes().getLast();
            Rect q = ui(() -> fa.bodies().get(target));
            int tx = z == DropZone.LEFT ? q.x() + 30 : z == DropZone.RIGHT ? q.right() - 30 : q.x() + q.w() / 2;
            int ty = z == DropZone.TOP ? q.y() + 30 : z == DropZone.BOTTOM ? q.bottom() - 30 : q.y() + q.h() / 2;
            c = caption(extra); drag(c.x, c.y, tx, ty, false);
            check("drop on an edge splits " + z, () -> {
                if (a.member(extra) == null) return false;
                Pane mine = a.paneOf(a.member(extra));
                Rect m = fa.bodies().get(mine), o = fa.bodies().get(target);
                boolean side = switch (z) {
                    case LEFT -> m.right() <= o.x();
                    case RIGHT -> m.x() >= o.right();
                    case TOP -> m.bottom() <= o.y();
                    default -> m.y() >= o.bottom();
                };
                return side && a.panes().size() == 3 && mine.tabs.size() == 1 && inPlace(a) && inFront(a, b);
            });
        }
        c = caption(extra); drag(c.x, c.y, fr.right() + 500, fr.y() + 200, false);
        WindowMover.place(Map.of(extra, home)); Thread.sleep(400);
        c = caption(extra); drag(c.x, c.y, fr.x() + 300, fr.y() + 12, false);
        check("drop on the group's title bar adds a tab", () -> p0.tabs.size() == 2 && inPlace(a));

        run(() -> { WindowMover.placeOwn(gm.window(), new Rect(second.x() + 20, second.y() + 20, 400, 600)); gm.window().reveal(); });
        Rect card = ui(() -> {
            for (int y = second.y() + 20; y < second.y() + 620; y += 5)
                if (gm.window().groupAt(new Point(second.x() + 200, y)) == b) return new Rect(second.x() + 200, y + 8, 1, 1);
            return null;
        });

        c = caption(extra); drag(c.x, c.y, card.x(), card.y(), false);
        check("drop on a group in the main window moves it there", () -> gm.groupOfMember(extra) == b && a.panes().size() == 2 && inPlace(a) && inPlace(b) && inFront(b, a));

        // A blank group is filled by its first drop, then, maximized, split at the very edge of the screen.
        Group blank = ui(() -> gm.create(gm.unusedName(), null, null));
        check("a new group is an empty, named, focused window", () -> blank.members().isEmpty()
                && U.GetForegroundWindow() == gm.frameOf(blank).hwnd() && WindowCatalog.title(gm.frameOf(blank).hwnd()).equals("Group 1"));

        long other = explorer(dir.resolve("other"));
        run(() -> { WindowMover.placeOwn(gm.frameOf(blank), new Rect(prim.x() + 100, prim.y() + 300, 1400, 800)); WindowMover.place(Map.of(other, home)); });
        Thread.sleep(500);
        run(() -> { gm.activate(blank, null); WindowMover.focus(other); }); Thread.sleep(400);
        Rect empty = ui(() -> gm.frameOf(blank).bodies().values().iterator().next());
        c = caption(other); drag(c.x, c.y, empty.x() + 40, empty.y() + 400, false);
        check("the first drop fills the blank window", () -> blank.panes().size() == 1 && blank.member(other) != null && inPlace(blank));
        run(() -> { gm.frameOf(blank).setExtendedState(Frame.MAXIMIZED_BOTH); gm.ungroup(b, b.member(extra)); });
        Thread.sleep(600);
        run(() -> { gm.activate(blank, null); WindowMover.place(Map.of(extra, home)); WindowMover.focus(extra); }); Thread.sleep(500);
        c = caption(extra); drag(c.x, c.y, prim.x(), prim.y() + 700, false);
        check("drop at the screen edge splits a maximized group", () -> blank.panes().size() == 2 && blank.panes().getFirst().shown().hwnd == extra && inPlace(blank));
        Thread.sleep(1500);
        check("Snap Assist is gone and the group has the focus", () -> blank.member(U.GetForegroundWindow()) != null && inPlace(blank)
                && zorder().stream().noneMatch(h -> U.IsWindowVisible(h) && !WindowCatalog.cloaked(h) && WindowCatalog.title(h).equals("Snap Assist")));

        run(() -> gm.mainWindowClosing());
        check("closing the main window keeps the groups", () -> !gm.window().isVisible() && gm.groups().size() == 3);
        run(() -> gm.window().reveal());
        check("the main window comes back", () -> gm.window().isVisible() && U.GetForegroundWindow() == Win32Api.handleOf(gm.window()));
        WindowMover.close(other);
        check("closing a member removes its pane", () -> blank.panes().size() == 1 && inPlace(blank));
        WindowMover.close(extra);
        check("closing a member removes its tab", () -> !U.IsWindow(extra) && gm.groupOfMember(extra) == null && blank.members().isEmpty());
        run(() -> gm.dispose(blank));
        Thread.sleep(1000); // let the state be written
    }

    static void second() throws Exception {
        Thread.sleep(800);
        List<Group> gs = ui(() -> new ArrayList<>(gm.groups()));
        check("both groups restored by name", () -> gs.stream().map(g -> g.name).toList().equals(List.of("Task A", "Task B")));
        check("all windows reattached", () -> gs.stream().allMatch(EndToEnd::opened));
        check("all in place", () -> gs.stream().allMatch(EndToEnd::inPlace));
        Group a = gs.getFirst(), b = gs.getLast();

        List<Long> kept = ui(() -> b.members().stream().map(m -> m.hwnd).toList());
        run(() -> gm.closeWindows(a));
        check("close windows ends group A", () -> !gm.groups().contains(a));
        run(() -> gm.dispose(b));
        Thread.sleep(400);
        check("ungrouping B leaves its windows open", () -> kept.stream().allMatch(U::IsWindow) && gm.groups().isEmpty());
        kept.forEach(WindowMover::close);
        Thread.sleep(700);
    }
}
