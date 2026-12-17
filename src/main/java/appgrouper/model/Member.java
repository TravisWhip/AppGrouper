package appgrouper.model;

/** One tab of a group: an open window, or a placeholder ({@code hwnd == 0}) for an app that is not open now. */
public final class Member {
    public long hwnd;
    public int pid;
    public long processStart;
    public String exePath;
    public String title;
    public AppSpec app;
    /** Smallest size the app was seen to accept, in logical pixels; 0 if unknown. */
    public int minW, minH;

    public Member(String exePath, String title, AppSpec app) {
        this.exePath = exePath;
        this.title = title;
        this.app = app;
    }

    public boolean open() { return hwnd != 0; }
}
