package appgrouper.model;

/** Where in a pane a window is dropped. */
public enum DropZone {
    TAB, LEFT, RIGHT, TOP, BOTTOM;

    private static final double EDGE = 0.25;

    /** The outer quarter on each side splits the pane; the middle adds a tab. */
    public static DropZone at(Rect pane, int x, int y) {
        double fx = (x - pane.x()) / (double) pane.w(), fy = (y - pane.y()) / (double) pane.h();
        double left = fx, right = 1 - fx, top = fy, bottom = 1 - fy;
        double nearest = Math.min(Math.min(left, right), Math.min(top, bottom));
        if (nearest > EDGE) return TAB;
        if (nearest == left) return LEFT;
        if (nearest == right) return RIGHT;
        return nearest == top ? TOP : BOTTOM;
    }

    /** The part of the pane the dropped window would take. */
    public Rect preview(Rect p) {
        int hw = p.w() / 2, hh = p.h() / 2;
        return switch (this) {
            case TAB -> p;
            case LEFT -> new Rect(p.x(), p.y(), hw, p.h());
            case RIGHT -> new Rect(p.x() + hw, p.y(), p.w() - hw, p.h());
            case TOP -> new Rect(p.x(), p.y(), p.w(), hh);
            case BOTTOM -> new Rect(p.x(), p.y() + hh, p.w(), p.h() - hh);
        };
    }
}
