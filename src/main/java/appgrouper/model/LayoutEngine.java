package appgrouper.model;

import appgrouper.model.LayoutNode.Pane;
import appgrouper.model.LayoutNode.Split;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Turns a layout tree into rectangles. Pure arithmetic, no UI. */
public final class LayoutEngine {
    public static final int GAP = 6, STRIP = 30;
    private static final int MIN_W = 160, MIN_H = 120;

    /** The draggable bar between two children; {@code area} is the whole split. */
    public record Divider(Split split, Rect bar, Rect area) {}

    public record Layout(Map<Pane, Rect> panes, List<Divider> dividers) {}

    private LayoutEngine() {}

    public static Layout compute(LayoutNode root, Rect area) {
        Layout out = new Layout(new LinkedHashMap<>(), new ArrayList<>());
        lay(root, area, out);
        return out;
    }

    /** The part of a pane under its tab strip. */
    public static Rect body(Rect pane) {
        return new Rect(pane.x(), pane.y() + STRIP, pane.w(), Math.max(1, pane.h() - STRIP));
    }

    private static void lay(LayoutNode n, Rect r, Layout out) {
        switch (n) {
            case Pane p -> out.panes().put(p, r);
            case Split s -> {
                int room = Math.max(2, (s.sideBySide ? r.w() : r.h()) - GAP);
                int a = firstSize(s, room), b = room - a;
                if (s.sideBySide) {
                    lay(s.first, new Rect(r.x(), r.y(), a, r.h()), out);
                    out.dividers().add(new Divider(s, new Rect(r.x() + a, r.y(), GAP, r.h()), r));
                    lay(s.second, new Rect(r.x() + a + GAP, r.y(), b, r.h()), out);
                } else {
                    lay(s.first, new Rect(r.x(), r.y(), r.w(), a), out);
                    out.dividers().add(new Divider(s, new Rect(r.x(), r.y() + a, r.w(), GAP), r));
                    lay(s.second, new Rect(r.x(), r.y() + a + GAP, r.w(), b), out);
                }
            }
        }
    }

    private static int firstSize(Split s, int room) {
        int minA = min(s.first, s.sideBySide), minB = min(s.second, s.sideBySide);
        int wanted = (int) Math.round(room * s.ratio);
        if (minA + minB > room) return Math.clamp((int) ((long) room * minA / (minA + minB)), 1, room - 1);
        return Math.clamp(wanted, minA, room - minB);
    }

    /** Smallest useful width or height of a node. */
    public static int min(LayoutNode n, boolean width) {
        return switch (n) {
            case Pane p -> {
                int known = p.tabs.stream().mapToInt(m -> width ? m.minW : m.minH).max().orElse(0);
                yield width ? Math.max(MIN_W, known) : Math.max(MIN_H, known) + STRIP;
            }
            case Split s -> {
                int a = min(s.first, width), b = min(s.second, width);
                yield s.sideBySide == width ? a + b + GAP : Math.max(a, b);
            }
        };
    }

    /** New ratio after dragging a divider so that its bar is centred on the given point. */
    public static double ratioAt(Divider d, int x, int y) {
        boolean side = d.split().sideBySide;
        int room = Math.max(2, (side ? d.area().w() : d.area().h()) - GAP);
        int pos = (side ? x - d.area().x() : y - d.area().y()) - GAP / 2;
        int lo = min(d.split().first, side), hi = room - min(d.split().second, side);
        if (lo > hi) return d.split().ratio;
        return Math.clamp(pos, lo, hi) / (double) room;
    }
}
