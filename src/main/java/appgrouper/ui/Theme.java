package appgrouper.ui;

import static appgrouper.win32.Win32Api.*;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.WinReg;
import com.sun.jna.ptr.IntByReference;

import java.awt.Color;

/** Follows the Windows light or dark app theme, as it is at startup. */
public final class Theme {
    static final Color ACCENT = new Color(0x2F6FDE);
    private static boolean dark;

    private Theme() {}

    public static void install() {
        // Native title bars keep normal Windows behaviour and make our client-area arithmetic exact.
        System.setProperty("flatlaf.useWindowDecorations", "false");
        String key = "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", value = "AppsUseLightTheme";
        dark = Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, key, value)
                && Advapi32Util.registryGetIntValue(WinReg.HKEY_CURRENT_USER, key, value) == 0;
        if (dark) FlatDarkLaf.setup();
        else FlatLightLaf.setup();
    }

    static void titleBar(long hwnd) {
        DWM.DwmSetWindowAttribute(hwnd, DWMWA_DARK_TITLE, new IntByReference(dark ? 1 : 0), 4);
    }

    static Color mix(Color a, Color b, double t) {
        return new Color((int) (a.getRed() * (1 - t) + b.getRed() * t), (int) (a.getGreen() * (1 - t) + b.getGreen() * t),
                (int) (a.getBlue() * (1 - t) + b.getBlue() * t));
    }
}
