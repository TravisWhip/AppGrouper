package appgrouper.core;

import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.WinReg;

/** The optional "start when I sign in" entry. Only offered for the packaged .exe. */
public final class Startup {
    private static final String KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Run", NAME = "AppGrouper";
    private static final String EXE = System.getProperty("jpackage.app-path");

    private Startup() {}

    public static boolean available() { return EXE != null; }

    public static boolean enabled() { return Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, KEY, NAME); }

    public static void set(boolean on) {
        if (on) Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, KEY, NAME, '"' + EXE + '"');
        else if (enabled()) Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, KEY, NAME);
    }
}
