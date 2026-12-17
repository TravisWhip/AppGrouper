package appgrouper.model;

import java.util.ArrayList;
import java.util.List;

/** A group's layout: a binary tree of splits whose leaves are panes of tabs. */
public sealed interface LayoutNode {

    final class Pane implements LayoutNode {
        public final List<Member> tabs = new ArrayList<>();
        public int active;

        public Pane(Member... members) { tabs.addAll(List.of(members)); }

        /** The visible tab, or null when the pane is empty. */
        public Member shown() {
            return tabs.isEmpty() ? null : tabs.get(Math.clamp(active, 0, tabs.size() - 1));
        }
    }

    final class Split implements LayoutNode {
        /** True when the children are side by side, false when stacked. */
        public final boolean sideBySide;
        /** Share of the space given to {@link #first}. */
        public double ratio;
        public LayoutNode first, second;

        public Split(boolean sideBySide, double ratio, LayoutNode first, LayoutNode second) {
            this.sideBySide = sideBySide;
            this.ratio = ratio;
            this.first = first;
            this.second = second;
        }
    }
}
