package appgrouper.win32;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;

/** The Win32 calls we need. Window handles are passed as {@code long}, which is correct on 64-bit Windows only. */
public interface Win32Api extends StdCallLibrary {
    Win32Api U = Native.load("user32", Win32Api.class, W32APIOptions.DEFAULT_OPTIONS);
    Dwm DWM = Native.load("dwmapi", Dwm.class, W32APIOptions.DEFAULT_OPTIONS);

    interface Dwm extends StdCallLibrary {
        int DwmGetWindowAttribute(long hwnd, int attr, WinDef.RECT out, int size);
        int DwmGetWindowAttribute(long hwnd, int attr, IntByReference out, int size);
        int DwmSetWindowAttribute(long hwnd, int attr, IntByReference value, int size);
    }

    interface WinEventProc extends StdCallCallback {
        void callback(long hook, int event, long hwnd, int idObject, int idChild, int thread, int time);
    }

    interface EnumProc extends StdCallCallback {
        boolean callback(long hwnd, long lParam);
    }

    interface WndProc extends StdCallCallback {
        long callback(long hwnd, int msg, long wParam, long lParam);
    }

    int EVENT_FOREGROUND = 0x0003, EVENT_MOVESIZE_START = 0x000A, EVENT_MOVESIZE_END = 0x000B,
            EVENT_MINIMIZE_START = 0x0016, EVENT_MINIMIZE_END = 0x0017,
            EVENT_DESTROY = 0x8001, EVENT_SHOW = 0x8002, EVENT_HIDE = 0x8003, EVENT_LOCATION = 0x800B, EVENT_NAME = 0x800C;
    int WINEVENT_SKIPOWNPROCESS = 2;

    int SWP_NOSIZE = 1, SWP_NOMOVE = 2, SWP_NOZORDER = 4, SWP_NOACTIVATE = 0x10, SWP_NOOWNERZORDER = 0x200,
            SWP_ASYNCWINDOWPOS = 0x4000;
    long HWND_TOPMOST = -1, HWND_NOTOPMOST = -2;
    int GWLP_WNDPROC = -4;
    int SW_SHOWNOACTIVATE = 4, SW_SHOWMINNOACTIVE = 7, SW_RESTORE = 9;
    int GWL_STYLE = -16, GWL_EXSTYLE = -20;
    int WS_EX_TOOLWINDOW = 0x80, WS_EX_APPWINDOW = 0x40000, WS_EX_NOACTIVATE = 0x08000000;
    int GA_ROOT = 2, GW_OWNER = 4, GW_HWNDNEXT = 2;
    int WM_CLOSE = 0x10;
    int DWMWA_EXTENDED_FRAME_BOUNDS = 9, DWMWA_CLOAKED = 14, DWMWA_DARK_TITLE = 20;
    int VK_CONTROL = 0x11, VK_ESCAPE = 0x1B, KEYEVENTF_KEYUP = 2;

    long SetWinEventHook(int min, int max, long module, WinEventProc proc, int pid, int tid, int flags);
    boolean UnhookWinEvent(long hook);

    long SetWindowLongPtr(long hwnd, int index, WndProc proc);
    long CallWindowProc(long previous, long hwnd, int msg, long wParam, long lParam);

    boolean EnumWindows(EnumProc proc, long lParam);
    boolean IsWindow(long hwnd);
    boolean IsWindowVisible(long hwnd);
    boolean IsHungAppWindow(long hwnd);
    boolean IsIconic(long hwnd);
    boolean IsZoomed(long hwnd);
    int GetWindowText(long hwnd, char[] buf, int max);
    int GetClassName(long hwnd, char[] buf, int max);
    boolean GetWindowRect(long hwnd, WinDef.RECT rect);
    boolean GetClientRect(long hwnd, WinDef.RECT rect);
    boolean ClientToScreen(long hwnd, WinDef.POINT point);
    int GetWindowLong(long hwnd, int index);
    long GetWindow(long hwnd, int cmd);
    long GetAncestor(long hwnd, int flags);
    long GetTopWindow(long parent);
    int GetWindowThreadProcessId(long hwnd, IntByReference pid);
    int GetDpiForWindow(long hwnd);

    long BeginDeferWindowPos(int count);
    long DeferWindowPos(long hdwp, long hwnd, long after, int x, int y, int w, int h, int flags);
    boolean EndDeferWindowPos(long hdwp);
    boolean SetWindowPos(long hwnd, long after, int x, int y, int w, int h, int flags);
    boolean ShowWindowAsync(long hwnd, int cmd);
    boolean SetForegroundWindow(long hwnd);
    long GetForegroundWindow();
    boolean PostMessage(long hwnd, int msg, long wParam, long lParam);
    void keybd_event(byte key, byte scan, int flags, long extra);
    boolean GetCursorPos(WinDef.POINT point);
    short GetAsyncKeyState(int key);

    static long handleOf(java.awt.Window window) {
        return Pointer.nativeValue(Native.getWindowPointer(window));
    }
}
