package appgrouper.win32;

import static appgrouper.win32.Win32Api.*;

import com.sun.jna.Pointer;

/**
 * Stops one of our own frames from raising itself. Windows raises a window on every click, which would cover the
 * member windows lying over it; instead {@link WindowMover#raiseGroup} decides the stacking.
 */
public final class RaiseGuard {
    private static final int WM_WINDOWPOSCHANGING = 0x46;
    private static final int WM_QUERYENDSESSION = 0x11, WM_ENDSESSION = 0x16;
    private static final int FLAGS_OFFSET = 32; // WINDOWPOS.flags on 64-bit
    /** Set by {@link WindowMover} while it restacks a frame on purpose. */
    static volatile boolean allow;
    private static volatile boolean sessionEnding;

    private final WndProc proc = this::handle; // strong reference: native code calls this
    private final long original;

    public RaiseGuard(long hwnd) { original = U.SetWindowLongPtr(hwnd, GWLP_WNDPROC, proc); }

    /** True while Windows is logging off: apps closing now must not be forgotten by their groups. */
    public static boolean sessionEnding() { return sessionEnding; }

    private long handle(long hwnd, int msg, long wParam, long lParam) {
        if (msg == WM_WINDOWPOSCHANGING && !allow) {
            Pointer pos = new Pointer(lParam);
            pos.setInt(FLAGS_OFFSET, pos.getInt(FLAGS_OFFSET) | SWP_NOZORDER);
        }
        if (msg == WM_QUERYENDSESSION) sessionEnding = true;
        if (msg == WM_ENDSESSION) sessionEnding = wParam != 0;
        return U.CallWindowProc(original, hwnd, msg, wParam, lParam);
    }
}
