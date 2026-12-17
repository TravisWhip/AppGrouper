package appgrouper.win32;

import static appgrouper.win32.Win32Api.*;

import appgrouper.model.Rect;

import java.util.List;
import java.util.Map;

/** Moves and stacks other applications' windows. Never hides or reparents them. */
public final class WindowMover {
    private static final int QUIET = SWP_NOACTIVATE | SWP_NOOWNERZORDER | SWP_ASYNCWINDOWPOS;

    private WindowMover() {}

    /** Puts each window's visible edges on the given rectangle. */
    public static void place(Map<Long, Rect> targets) {
        if (targets.isEmpty()) return;
        long batch = U.BeginDeferWindowPos(targets.size());
        for (var e : targets.entrySet()) {
            if (batch == 0) break;
            Rect r = withBorders(e.getKey(), e.getValue());
            batch = U.DeferWindowPos(batch, e.getKey(), 0, r.x(), r.y(), r.w(), r.h(), QUIET | SWP_NOZORDER);
        }
        if (batch != 0 && U.EndDeferWindowPos(batch)) return;
        // One bad window (closed, elevated) fails the whole batch, so move them one by one.
        for (var e : targets.entrySet()) {
            Rect r = withBorders(e.getKey(), e.getValue());
            U.SetWindowPos(e.getKey(), 0, r.x(), r.y(), r.w(), r.h(), QUIET | SWP_NOZORDER);
        }
    }

    /**
     * Brings a whole group to the front without changing focus. From top to bottom: {@code shown} (the first one
     * topmost), our frame, then {@code behind} (inactive tabs, so the frame covers any that are too big).
     * If one of {@code shown} has the focus it must come first.
     */
    public static void raiseGroup(long frame, List<Long> shown, List<Long> behind) {
        RaiseGuard.allow = true;
        try {
            long above;
            if (shown.isEmpty()) {
                toFront(frame);
                above = frame;
            } else {
                long first = shown.getFirst();
                if (U.GetForegroundWindow() != first) toFront(first);
                above = first;
                for (long w : shown.subList(1, shown.size())) { stack(w, above); above = w; }
                stack(frame, above);
                above = frame;
            }
            for (long w : behind) { stack(w, above); above = w; }
        } finally {
            RaiseGuard.allow = false;
        }
    }

    /** A plain "move to top" cannot pass the active window of another process; a brief trip through topmost can. */
    private static void toFront(long hwnd) {
        stack(hwnd, HWND_TOPMOST);
        stack(hwnd, HWND_NOTOPMOST);
    }

    /** Synchronous, because order matters, except for hung windows which would block us. */
    private static void stack(long hwnd, long after) {
        int flags = SWP_NOACTIVATE | SWP_NOOWNERZORDER | SWP_NOMOVE | SWP_NOSIZE;
        if (U.IsHungAppWindow(hwnd)) flags |= SWP_ASYNCWINDOWPOS;
        U.SetWindowPos(hwnd, after, 0, 0, 0, 0, flags);
    }

    /** False if Windows forbids us to move the window, typically because it runs as administrator. */
    public static boolean canControl(long hwnd) {
        return U.SetWindowPos(hwnd, 0, 0, 0, 0, 0, SWP_NOACTIVATE | SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER);
    }

    /** Positions one of our own windows in physical pixels. */
    public static void placeOwn(java.awt.Window window, Rect r) {
        U.SetWindowPos(Win32Api.handleOf(window), 0, r.x(), r.y(), r.w(), r.h(), SWP_NOACTIVATE | SWP_NOZORDER);
    }

    public static void minimize(long hwnd) { U.ShowWindowAsync(hwnd, SW_SHOWMINNOACTIVE); }

    /** Restores from minimized or maximized without activating. */
    public static void restore(long hwnd) { U.ShowWindowAsync(hwnd, SW_SHOWNOACTIVATE); }

    public static void focus(long hwnd) { U.SetForegroundWindow(hwnd); }

    /** Puts one of our own windows in front and gives it the focus. */
    public static void bringForward(long hwnd) {
        toFront(hwnd);
        focus(hwnd);
    }

    public static void close(long hwnd) { U.PostMessage(hwnd, WM_CLOSE, 0, 0); }

    private static Rect withBorders(long hwnd, Rect visible) {
        Rect raw = WindowCatalog.rawBounds(hwnd), vis = WindowCatalog.visibleBounds(hwnd);
        return new Rect(visible.x() - (vis.x() - raw.x()), visible.y() - (vis.y() - raw.y()),
                visible.w() + raw.w() - vis.w(), visible.h() + raw.h() - vis.h());
    }
}
