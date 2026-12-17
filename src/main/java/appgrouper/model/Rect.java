package appgrouper.model;

/** A rectangle; physical screen pixels unless stated otherwise. */
public record Rect(int x, int y, int w, int h) {
    public int right() { return x + w; }
    public int bottom() { return y + h; }
    public boolean contains(int px, int py) { return px >= x && py >= y && px < right() && py < bottom(); }

    /** True when every edge is within {@code tolerance} pixels of the other rectangle's. */
    public boolean near(Rect o, int tolerance) {
        return Math.abs(x - o.x) <= tolerance && Math.abs(y - o.y) <= tolerance
                && Math.abs(right() - o.right()) <= tolerance && Math.abs(bottom() - o.bottom()) <= tolerance;
    }
}
