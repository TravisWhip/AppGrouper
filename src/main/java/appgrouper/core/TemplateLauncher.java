package appgrouper.core;

import appgrouper.model.*;
import appgrouper.win32.WindowCatalog;
import appgrouper.win32.WindowInfo;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import javax.swing.Timer;

/**
 * Opens the apps of a group. Many apps hand the request to an already running process, so a window cannot be matched
 * by process id. Instead one app is started at a time and the next new window that fits is claimed.
 */
public final class TemplateLauncher {
    private static final int POLL_MS = 150, TIMEOUT_MS = 25_000;

    private record Job(Group group, Member member) {}

    private final GroupManager manager;
    private final Consumer<String> onError;
    private final Deque<Job> queue = new ArrayDeque<>();
    private final Timer poll = new Timer(POLL_MS, e -> poll());
    private Job current;
    private Set<Long> before;
    private long deadline;

    TemplateLauncher(GroupManager manager, Consumer<String> onError) {
        this.manager = manager;
        this.onError = onError;
    }

    void open(Group g, Member m) {
        if (m.open() || opening(m)) return;
        queue.add(new Job(g, m));
        if (current == null) next();
    }

    boolean opening(Member m) {
        return current != null && current.member == m || queue.stream().anyMatch(j -> j.member == m);
    }

    private void next() {
        poll.stop();
        current = null;
        while (current == null) {
            Job job = queue.poll();
            if (job == null) return;
            if (!manager.contains(job.group, job.member)) continue;
            before = WindowCatalog.list().stream().map(WindowInfo::hwnd).collect(Collectors.toSet());
            List<String> command = Apps.command(job.member.app, job.group.folder);
            try {
                new ProcessBuilder(command).redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                current = job;
            } catch (IOException e) {
                onError.accept("Could not start " + command.getFirst() + ".\n" + e.getMessage());
            }
        }
        deadline = System.currentTimeMillis() + TIMEOUT_MS;
        poll.start();
    }

    private void poll() {
        Job job = current;
        Optional<WindowInfo> found = pickNew(job.member.app, before, WindowCatalog.list());
        if (found.isPresent()) {
            manager.claim(job.group, job.member, found.get());
        } else if (System.currentTimeMillis() > deadline) {
            onError.accept("No new window appeared for " + job.member.app.exe()
                    + ".\nIf it opened anyway, drag it onto the group.");
        } else {
            return;
        }
        next();
        manager.repaint(job.group);
    }

    public static Optional<WindowInfo> pickNew(AppSpec app, Set<Long> before, List<WindowInfo> now) {
        return now.stream().filter(w -> !before.contains(w.hwnd()) && app.matches(w.exeName(), w.className())).findFirst();
    }
}
