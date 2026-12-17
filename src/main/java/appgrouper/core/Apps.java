package appgrouper.core;

import appgrouper.model.AppSpec;
import appgrouper.win32.WindowInfo;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Knows how to open another window of common apps. */
public final class Apps {
    static final String CHROME = "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe";
    static final String SUBLIME = "C:\\Program Files\\Sublime Text\\sublime_text.exe";

    /** Without a profile, Chrome shows its profile picker instead of a browser window if there are several. */
    static final String CHROME_PROFILE = "--profile-directory=${chromeProfile}";

    private Apps() {}

    /** The command line to run, with all placeholders filled in. */
    static List<String> command(AppSpec app, String folder) {
        return app.commandFor(folder).stream()
                .map(c -> c.contains("${chromeProfile}") ? c.replace("${chromeProfile}", lastChromeProfile()) : c).toList();
    }

    /** The profile directory Chrome used last, e.g. "Profile 2". */
    private static String lastChromeProfile() {
        try {
            Path state = Path.of(System.getenv("LOCALAPPDATA"), "Google", "Chrome", "User Data", "Local State");
            return new ObjectMapper().readTree(state.toFile()).path("profile").path("last_used").asText("Default");
        } catch (IOException e) {
            return "Default";
        }
    }

    /** Best guess at how to open a window like this one; plain apps are just started again. */
    public static AppSpec specFor(WindowInfo w) {
        List<String> command = switch (w.exeName()) {
            case "windowsterminal.exe" -> List.of("wt.exe", "-w", "new", "-d", "${folder}");
            case "explorer.exe" -> List.of("explorer.exe", "${folder}");
            case "chrome.exe" -> List.of(w.exePath(), CHROME_PROFILE, "--new-window");
            case "msedge.exe", "brave.exe", "code.exe" -> List.of(w.exePath(), "--new-window");
            case "firefox.exe" -> List.of(w.exePath(), "-new-window");
            case "sublime_text.exe" -> List.of(w.exePath(), "--new-window", "${folder}");
            default -> List.of(w.exePath());
        };
        return new AppSpec(w.exeName(), command, w.exeName().equals("explorer.exe") ? "CabinetWClass" : null);
    }
}
