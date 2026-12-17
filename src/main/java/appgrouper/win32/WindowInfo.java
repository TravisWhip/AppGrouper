package appgrouper.win32;

/** Snapshot of another application's top-level window. */
public record WindowInfo(long hwnd, int pid, String exePath, String className, String title) {
    /** Lower-case executable file name, e.g. {@code chrome.exe}; empty if Windows denied access. */
    public String exeName() {
        int cut = Math.max(exePath.lastIndexOf('\\'), exePath.lastIndexOf('/'));
        return exePath.substring(cut + 1).toLowerCase(java.util.Locale.ROOT);
    }
}
