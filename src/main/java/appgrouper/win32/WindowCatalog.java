package appgrouper.win32;

import static appgrouper.win32.Win32Api.*;

import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.ptr.IntByReference;

import appgrouper.model.Rect;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Read-only queries about windows. */
public final class WindowCatalog {
    private static final int OWN_PID = (int) ProcessHandle.current().pid();
    private static final Set<String> SHELL_CLASSES = Set.of("Progman", "WorkerW", "Shell_TrayWnd",
            "Shell_SecondaryTrayWnd", "XamlExplorerHostIslandWindow", "ForegroundStaging", "Windows.UI.Core.CoreWindow");

    private WindowCatalog() {}

    /** All groupable windows, topmost first. */
    public static List<WindowInfo> list() {
        List<WindowInfo> found = new ArrayList<>();
        EnumProc proc = (hwnd, l) -> {
            if (isAppWindow(hwnd)) found.add(info(hwnd));
            return true;
        };
        U.EnumWindows(proc, 0);
        return found;
    }

    /** True for a real, visible application window belonging to another process. */
    public static boolean isAppWindow(long hwnd) {
        if (!U.IsWindowVisible(hwnd) || pid(hwnd) == OWN_PID || cloaked(hwnd)) return false;
        int ex = U.GetWindowLong(hwnd, GWL_EXSTYLE);
        if ((ex & WS_EX_TOOLWINDOW) != 0 || (ex & WS_EX_NOACTIVATE) != 0) return false;
        if (U.GetWindow(hwnd, GW_OWNER) != 0 && (ex & WS_EX_APPWINDOW) == 0) return false;
        return !title(hwnd).isEmpty() && !SHELL_CLASSES.contains(className(hwnd));
    }

    public static WindowInfo info(long hwnd) {
        int pid = pid(hwnd);
        String exe = ProcessHandle.of(pid).flatMap(p -> p.info().command()).orElse("");
        return new WindowInfo(hwnd, pid, exe, className(hwnd), title(hwnd));
    }

    public static int pid(long hwnd) {
        IntByReference pid = new IntByReference();
        U.GetWindowThreadProcessId(hwnd, pid);
        return pid.getValue();
    }

    /** Start time of the window's process in epoch millis, or 0 if unknown. */
    public static long processStart(int pid) {
        return ProcessHandle.of(pid).flatMap(p -> p.info().startInstant()).map(java.time.Instant::toEpochMilli).orElse(0L);
    }

    public static String title(long hwnd) {
        char[] buf = new char[512];
        return new String(buf, 0, U.GetWindowText(hwnd, buf, buf.length));
    }

    public static String className(long hwnd) {
        char[] buf = new char[256];
        return new String(buf, 0, U.GetClassName(hwnd, buf, buf.length));
    }

    public static boolean cloaked(long hwnd) {
        IntByReference v = new IntByReference();
        return DWM.DwmGetWindowAttribute(hwnd, DWMWA_CLOAKED, v, 4) == 0 && v.getValue() != 0;
    }

    /** Bounds including the invisible resize borders; this is what SetWindowPos works with. */
    public static Rect rawBounds(long hwnd) {
        WinDef.RECT r = new WinDef.RECT();
        U.GetWindowRect(hwnd, r);
        return toRect(r);
    }

    /** Bounds as the user sees them. */
    public static Rect visibleBounds(long hwnd) {
        WinDef.RECT r = new WinDef.RECT();
        if (DWM.DwmGetWindowAttribute(hwnd, DWMWA_EXTENDED_FRAME_BOUNDS, r, 16) != 0) return rawBounds(hwnd);
        return toRect(r);
    }

    public static Rect clientBounds(long hwnd) {
        WinDef.RECT r = new WinDef.RECT();
        U.GetClientRect(hwnd, r);
        WinDef.POINT p = new WinDef.POINT();
        U.ClientToScreen(hwnd, p);
        return new Rect(p.x, p.y, r.right, r.bottom);
    }

    public static java.awt.Point cursor() {
        WinDef.POINT p = new WinDef.POINT();
        U.GetCursorPos(p);
        return new java.awt.Point(p.x, p.y);
    }

    public static boolean keyDown(int vk) {
        return (U.GetAsyncKeyState(vk) & 0x8000) != 0;
    }

    private static Rect toRect(WinDef.RECT r) {
        return new Rect(r.left, r.top, r.right - r.left, r.bottom - r.top);
    }
}
