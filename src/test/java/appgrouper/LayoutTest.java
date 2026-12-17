package appgrouper;

import static org.junit.jupiter.api.Assertions.*;

import appgrouper.model.*;
import appgrouper.model.LayoutEngine.Layout;
import appgrouper.model.LayoutNode.*;

import org.junit.jupiter.api.Test;

class LayoutTest {
    static final Rect AREA = new Rect(10, 20, 1006, 606);

    static Member m(String name) { return new Member(null, name, null); }

    @Test void splitsShareSpaceExactly() {
        Pane a = new Pane(m("a")), b = new Pane(m("b")), c = new Pane(m("c"));
        Layout l = LayoutEngine.compute(new Split(true, 0.4, a, new Split(false, 0.5, b, c)), AREA);
        assertEquals(new Rect(10, 20, 400, 606), l.panes().get(a));
        assertEquals(new Rect(416, 20, 600, 300), l.panes().get(b));
        assertEquals(new Rect(416, 326, 600, 300), l.panes().get(c));
        assertEquals(2, l.dividers().size());
    }

    @Test void respectsMinimumSizes() {
        Member wide = m("chrome");
        wide.minW = 502;
        Pane a = new Pane(wide), b = new Pane(m("b"));
        assertEquals(502, LayoutEngine.compute(new Split(true, 0.1, a, b), AREA).panes().get(a).w());
        assertEquals(502, LayoutEngine.compute(new Split(true, 0.9, b, a), AREA).panes().get(a).w());
    }

    @Test void neverNegativeWhenTooSmall() {
        Pane a = new Pane(m("a")), b = new Pane(m("b"));
        LayoutEngine.compute(new Split(true, 0.5, a, b), new Rect(0, 0, 50, 10)).panes().values()
                .forEach(r -> assertTrue(r.w() > 0 && r.h() > 0));
    }

    @Test void draggingDividerSetsRatioWithinLimits() {
        Split s = new Split(true, 0.5, new Pane(m("a")), new Pane(m("b")));
        var d = LayoutEngine.compute(s, AREA).dividers().getFirst();
        assertEquals(0.3, LayoutEngine.ratioAt(d, 10 + 300 + 3, 50), 0.001);
        assertEquals(0.16, LayoutEngine.ratioAt(d, 0, 50), 0.001);
        assertEquals(0.84, LayoutEngine.ratioAt(d, 5000, 50), 0.001);
    }

    @Test void addAndRemoveEditTheTree() {
        Member a = m("a"), b = m("b"), c = m("c");
        Group g = new Group("g", null, new Pane());
        g.add(g.panes().getFirst(), DropZone.LEFT, a); // empty pane is filled, not split
        assertEquals(1, g.panes().size());
        g.add(g.paneOf(a), DropZone.LEFT, b);
        assertEquals(java.util.List.of(b, a), g.members());
        g.add(g.paneOf(a), DropZone.BOTTOM, c);
        assertEquals(3, g.panes().size());
        g.remove(a);
        assertEquals(java.util.List.of(b, c), g.members());
        g.remove(b);
        g.remove(c);
        assertEquals(1, g.panes().size());
        assertNull(g.panes().getFirst().shown());
    }

    @Test void removingATabKeepsTheShownOne() {
        Member a = m("a"), b = m("b"), c = m("c");
        Pane p = new Pane(a, b, c);
        Group g = new Group("g", null, p);
        p.active = 1;
        g.remove(a);
        assertSame(b, p.shown());
        p.active = 1;
        g.remove(c);
        assertSame(b, p.shown());
    }

    @Test void dropZones() {
        Rect r = new Rect(0, 0, 100, 100);
        assertEquals(DropZone.TAB, DropZone.at(r, 50, 50));
        assertEquals(DropZone.LEFT, DropZone.at(r, 5, 50));
        assertEquals(DropZone.RIGHT, DropZone.at(r, 95, 50));
        assertEquals(DropZone.TOP, DropZone.at(r, 50, 5));
        assertEquals(DropZone.BOTTOM, DropZone.at(r, 50, 95));
    }
}
