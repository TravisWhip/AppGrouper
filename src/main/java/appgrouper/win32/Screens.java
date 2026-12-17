package appgrouper.win32;

import static appgrouper.win32.Win32Api.*;

import appgrouper.model.Rect;

import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinUser;

import java.awt.Component;
import java.awt.Point;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;

/** Monitors, and conversion between Swing's scaled coordinates and physical pixels. */
public final class Screens {
    public record Screen(Rect bounds, Rect work, boolean primary) {}

    private static final int SNAP = 16;

    private Screens() {}

    /** All monitors: primary first, then left to right. */
    public static List<Screen> list() {
        List<Screen> out = new ArrayList<>();
        User32.INSTANCE.EnumDisplayMonitors(null, null, (monitor, dc, rect, data) -> {
            WinUser.MONITORINFO mi = new WinUser.MONITORINFO();
            User32.INSTANCE.GetMonitorInfo(monitor, mi);
            out.add(new Screen(
                    new Rect(mi.rcMonitor.left, mi.rcMonitor.top, mi.rcMonitor.right - mi.rcMonitor.left, mi.rcMonitor.bottom - mi.rcMonitor.top),
                    new Rect(mi.rcWork.left, mi.rcWork.top, mi.rcWork.right - mi.rcWork.left, mi.rcWork.bottom - mi.rcWork.top),
                    (mi.dwFlags & WinUser.MONITORINFOF_PRIMARY) != 0));
            return 1;
        }, null);
        out.sort(Comparator.comparing((Screen s) -> !s.primary()).thenComparing(s -> s.bounds().x()));
        return out;
    }

    /** Whether a window with these bounds has its title bar on some monitor. */
    public static boolean reachable(Rect r) {
        return r != null && list().stream().anyMatch(s -> s.work().contains(r.x() + r.w() / 2, r.y() + 20));
    }

    /** True at the very edge of a monitor, where dropping a window makes Windows snap it. */
    public static boolean atEdge(Point p) {
        return list().stream().map(Screen::bounds).filter(b -> b.contains(p.x, p.y)).anyMatch(b ->
                p.x - b.x() < SNAP || b.right() - p.x <= SNAP || p.y - b.y() < SNAP || b.bottom() - p.y <= SNAP);
    }

    /** True when the window exactly covers a monitor, as full-screen video and F11 do. */
    public static boolean isFullScreen(long hwnd) {
        Rect r = WindowCatalog.visibleBounds(hwnd);
        return list().stream().anyMatch(s -> s.bounds().equals(r));
    }

    public static double scale(long hwnd) { return U.GetDpiForWindow(hwnd) / 96.0; }

    /** Converts a rectangle inside a component of one of our windows to physical screen pixels. */
    public static Rect physical(Component c, Rect r) {
        java.awt.Window w = SwingUtilities.getWindowAncestor(c);
        long hwnd = Win32Api.handleOf(w);
        Rect client = WindowCatalog.clientBounds(hwnd);
        double s = scale(hwnd);
        Point p = SwingUtilities.convertPoint(c, r.x(), r.y(), ((RootPaneContainer) w).getRootPane());
        int x = (int) Math.round(p.x * s), y = (int) Math.round(p.y * s);
        return new Rect(client.x() + x, client.y() + y,
                (int) Math.round((p.x + r.w()) * s) - x, (int) Math.round((p.y + r.h()) * s) - y);
    }

    public static Rect physical(Component c) { return physical(c, new Rect(0, 0, c.getWidth(), c.getHeight())); }
}
