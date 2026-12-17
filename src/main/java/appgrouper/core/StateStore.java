package appgrouper.core;

import appgrouper.model.*;
import appgrouper.model.LayoutNode.Pane;
import appgrouper.model.LayoutNode.Split;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;

/** Reads and writes {@code state.json} and {@code templates.json}. */
public final class StateStore {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    /** A saved tab. Templates only use {@code app}. */
    public record Tab(AppSpec app, String exePath, String title, Long hwnd, Integer pid, Long processStart) {}

    /** Either a split ({@code split} is "columns" or "rows") or a pane ({@code tabs}). */
    public record Node(String split, Double ratio, Node first, Node second, List<Tab> tabs, Integer active) {}

    public record SavedGroup(String name, String folder, Rect bounds, boolean maximized, Node layout) {}

    public record Template(String name, Node layout) {
        @Override public String toString() { return name; }
    }

    /** @param window position of the main window, or null */
    public record State(List<SavedGroup> groups, Rect window) {}

    private final Path dir;

    public StateStore(Path dir) throws IOException {
        this.dir = Files.createDirectories(dir);
    }

    public Path templatesFile() { return dir.resolve("templates.json"); }

    public State loadState() {
        State s = read(dir.resolve("state.json"), State.class);
        return s != null && s.groups() != null ? s : new State(List.of(), null);
    }

    public void saveState(State s) throws IOException { write(dir.resolve("state.json"), s); }

    public List<Template> loadTemplates() throws IOException {
        if (!Files.exists(templatesFile())) write(templatesFile(), List.of(starter()));
        Template[] t = read(templatesFile(), Template[].class);
        return t == null ? List.of() : List.of(t);
    }

    /** Adds a template, replacing any with the same name. */
    public void saveTemplate(Template t) throws IOException {
        List<Template> all = new ArrayList<>(loadTemplates());
        all.removeIf(x -> x.name().equalsIgnoreCase(t.name()));
        all.add(t);
        write(templatesFile(), all);
    }

    static Template starter() {
        return new Template("Terminal, Explorer, Chrome, Sublime", split("columns", 0.45,
                split("rows", 0.6,
                        pane(new AppSpec("WindowsTerminal.exe", List.of("wt.exe", "-w", "new", "-d", "${folder}"), null)),
                        pane(new AppSpec("explorer.exe", List.of("explorer.exe", "${folder}"), "CabinetWClass"))),
                new Node(null, null, null, null, List.of(
                        tab(new AppSpec("chrome.exe", List.of(Apps.CHROME, Apps.CHROME_PROFILE, "--new-window"), null)),
                        tab(new AppSpec("sublime_text.exe", List.of(Apps.SUBLIME, "--new-window", "${folder}"), null))), 0)));
    }

    private static Node split(String kind, double ratio, Node a, Node b) { return new Node(kind, ratio, a, b, null, null); }
    private static Node pane(AppSpec a) { return new Node(null, null, null, null, List.of(tab(a)), 0); }
    private static Tab tab(AppSpec a) { return new Tab(a, null, null, null, null, null); }

    /** @param asTemplate leave out everything that identifies particular open windows */
    public static Node toNode(LayoutNode n, boolean asTemplate) {
        return switch (n) {
            case Split s -> split(s.sideBySide ? "columns" : "rows", s.ratio, toNode(s.first, asTemplate), toNode(s.second, asTemplate));
            case Pane p -> new Node(null, null, null, null, p.tabs.stream().map(m -> asTemplate ? tab(m.app)
                    : new Tab(m.app, m.exePath, m.title, m.hwnd, m.pid, m.processStart)).toList(), p.active);
        };
    }

    public static LayoutNode fromNode(Node n) {
        if (n == null) return new Pane();
        if (n.split() != null)
            return new Split(n.split().equals("columns"), n.ratio() == null ? 0.5 : Math.clamp(n.ratio(), 0.05, 0.95),
                    fromNode(n.first()), fromNode(n.second()));
        Pane p = new Pane();
        if (n.tabs() != null) for (Tab t : n.tabs()) {
            String label = t.title() != null ? t.title() : t.app().exe().replaceFirst("(?i)\\.exe$", "");
            Member m = new Member(t.exePath(), label, t.app());
            if (t.hwnd() != null) m.hwnd = t.hwnd();
            if (t.pid() != null) m.pid = t.pid();
            if (t.processStart() != null) m.processStart = t.processStart();
            p.tabs.add(m);
        }
        p.active = n.active() == null ? 0 : n.active();
        return p;
    }

    /** Returns null if missing; an unreadable file is set aside rather than overwritten. */
    private <T> T read(Path file, Class<T> type) {
        if (!Files.exists(file)) return null;
        try {
            return JSON.readValue(file.toFile(), type);
        } catch (IOException e) {
            System.err.println("Cannot read " + file + ": " + e.getMessage());
            try {
                Files.move(file, file.resolveSibling(file.getFileName() + ".bad"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) { /* keep going with defaults */ }
            return null;
        }
    }

    private void write(Path file, Object value) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        JSON.writeValue(tmp.toFile(), value);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
