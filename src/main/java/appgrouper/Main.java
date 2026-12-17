package appgrouper;

import appgrouper.core.GroupManager;
import appgrouper.core.StateStore;
import appgrouper.ui.Dialogs;
import appgrouper.ui.Theme;

import com.sun.jna.Native;
import com.sun.jna.win32.StdCallLibrary;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.*;

import javax.swing.SwingUtilities;
import javax.swing.Timer;

public final class Main {
    public interface Kernel extends StdCallLibrary {
        boolean SetProcessShutdownParameters(int level, int flags);
    }

    /** A second copy creates this file to make the running one show its main window. */
    private static final String SHOW = "show";

    private static FileLock lock; // held until exit

    public static Path home() {
        String override = System.getProperty("appgrouper.home");
        return override != null ? Path.of(override) : Path.of(System.getenv("APPDATA"), "AppGrouper");
    }

    private static void askToShow() {
        try {
            Files.writeString(home().resolve(SHOW), "");
        } catch (IOException e) {
            Dialogs.errorNow("App Grouper is already running.");
        }
    }

    public static void main(String[] args) throws IOException {
        StateStore store = new StateStore(home());
        lock = FileChannel.open(home().resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE).tryLock();
        // Be told about sign-out before other apps, so their closing is not mistaken for the user closing them.
        Native.load("kernel32", Kernel.class).SetProcessShutdownParameters(0x3FF, 0);
        SwingUtilities.invokeLater(() -> {
            Theme.install();
            if (lock == null) {
                askToShow();
                System.exit(0);
            }
            GroupManager manager = new GroupManager(store);
            File show = home().resolve(SHOW).toFile();
            show.delete();
            new Timer(400, e -> { if (show.delete()) manager.window().reveal(); }).start();
        });
    }
}
