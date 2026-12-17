package appgrouper.win32;

import static appgrouper.win32.Win32Api.*;

import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinUser;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.swing.SwingUtilities;

/** Subscribes to system-wide window events and delivers them on the Swing thread. */
public final class WinEvents {
    public interface Listener {
        void onEvent(int event, long hwnd);
    }

    private final Listener listener;
    private final Set<Long> pendingLocation = ConcurrentHashMap.newKeySet();
    /** Windows whose location changes matter; everything else is dropped early as these events are very frequent. */
    private final Set<Long> watched = ConcurrentHashMap.newKeySet();
    private final WinEventProc proc = this::handle; // strong reference: native code calls this

    public WinEvents(Listener listener) { this.listener = listener; }

    public void watchLocation(long hwnd) { watched.add(hwnd); }
    public void unwatchLocation(long hwnd) { watched.remove(hwnd); }

    public void start() {
        Thread t = new Thread(() -> {
            hook(EVENT_FOREGROUND, EVENT_FOREGROUND);
            hook(EVENT_MOVESIZE_START, EVENT_MOVESIZE_END);
            hook(EVENT_MINIMIZE_START, EVENT_MINIMIZE_END);
            hook(EVENT_DESTROY, EVENT_HIDE);
            hook(EVENT_LOCATION, EVENT_NAME);
            WinUser.MSG msg = new WinUser.MSG();
            while (User32.INSTANCE.GetMessage(msg, null, 0, 0) > 0) User32.INSTANCE.DispatchMessage(msg);
        }, "win-events");
        t.setDaemon(true);
        t.start();
    }

    private void hook(int min, int max) {
        if (U.SetWinEventHook(min, max, 0, proc, 0, 0, 0) == 0)
            System.err.println("Could not subscribe to window events " + Integer.toHexString(min));
    }

    private void handle(long hook, int event, long hwnd, int idObject, int idChild, int thread, int time) {
        if (hwnd == 0 || idObject != 0 || idChild != 0) return; // only whole windows
        if (event == EVENT_LOCATION) {
            if (!watched.contains(hwnd) || !pendingLocation.add(hwnd)) return;
            SwingUtilities.invokeLater(() -> {
                pendingLocation.remove(hwnd);
                listener.onEvent(event, hwnd);
            });
            return;
        }
        if (event != EVENT_DESTROY && U.GetAncestor(hwnd, GA_ROOT) != hwnd) return; // child control
        SwingUtilities.invokeLater(() -> listener.onEvent(event, hwnd));
    }
}
