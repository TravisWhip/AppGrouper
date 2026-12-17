package appgrouper.model;

import appgrouper.model.LayoutNode.Pane;
import appgrouper.model.LayoutNode.Split;

import java.util.ArrayList;
import java.util.List;

/** A named set of windows and how they are laid out. */
public final class Group {
    public String name;
    /** Folder substituted into launch commands; may be null. */
    public String folder;
    public LayoutNode root;
    /** Frame position in physical pixels; null until first shown. */
    public Rect bounds;
    public boolean maximized;

    public Group(String name, String folder, LayoutNode root) {
        this.name = name;
        this.folder = folder;
        this.root = root;
    }

    public List<Pane> panes() {
        List<Pane> out = new ArrayList<>();
        collect(root, out);
        return out;
    }

    private static void collect(LayoutNode n, List<Pane> out) {
        switch (n) {
            case Pane p -> out.add(p);
            case Split s -> { collect(s.first, out); collect(s.second, out); }
        }
    }

    public List<Member> members() { return panes().stream().flatMap(p -> p.tabs.stream()).toList(); }

    public Member member(long hwnd) {
        return hwnd == 0 ? null : members().stream().filter(m -> m.hwnd == hwnd).findFirst().orElse(null);
    }

    public Pane paneOf(Member m) {
        return panes().stream().filter(p -> p.tabs.contains(m)).findFirst().orElse(null);
    }

    /** Adds a member to a pane, or splits the pane to make room beside it. An empty pane is simply filled. */
    public void add(Pane pane, DropZone zone, Member m) {
        if (zone == DropZone.TAB || pane.tabs.isEmpty()) {
            pane.tabs.add(m);
            pane.active = pane.tabs.size() - 1;
            return;
        }
        Pane added = new Pane(m);
        boolean sideBySide = zone == DropZone.LEFT || zone == DropZone.RIGHT;
        boolean before = zone == DropZone.LEFT || zone == DropZone.TOP;
        replace(pane, new Split(sideBySide, 0.5, before ? added : pane, before ? pane : added));
    }

    /** Removes a member. A pane left empty disappears, unless it is the only one. */
    public void remove(Member m) {
        Pane pane = paneOf(m);
        if (pane == null) return;
        int at = pane.tabs.indexOf(m);
        pane.tabs.remove(at);
        if (at < pane.active || pane.active >= pane.tabs.size()) pane.active = Math.max(0, pane.active - 1);
        if (!pane.tabs.isEmpty()) return;
        Split parent = parentOf(root, pane);
        if (parent != null) replace(parent, parent.first == pane ? parent.second : parent.first);
    }

    private void replace(LayoutNode old, LayoutNode now) {
        Split parent = parentOf(root, old);
        if (parent == null) root = now;
        else if (parent.first == old) parent.first = now;
        else parent.second = now;
    }

    private static Split parentOf(LayoutNode from, LayoutNode child) {
        if (!(from instanceof Split s)) return null;
        if (s.first == child || s.second == child) return s;
        Split found = parentOf(s.first, child);
        return found != null ? found : parentOf(s.second, child);
    }
}
