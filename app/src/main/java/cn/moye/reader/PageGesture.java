package cn.moye.reader;

/** Decide once, on release. A drag that returns to the starting point isn't a tap. */
final class PageGesture {
    enum Mode { BOTH, HORIZONTAL, VERTICAL }
    enum Action { IGNORE, TAP, LEFT, RIGHT, UP, DOWN }

    private final int tapLimit, swipeLimit;
    private float startX, startY;
    private boolean tracking, moved;

    PageGesture(int tapLimit, int swipeLimit) {
        this.tapLimit = tapLimit;
        this.swipeLimit = swipeLimit;
    }

    void begin(float x, float y) {
        startX = x;
        startY = y;
        tracking = true;
        moved = false;
    }

    void move(float x, float y) {
        if (Math.abs(x - startX) >= tapLimit || Math.abs(y - startY) >= tapLimit) moved = true;
    }

    void cancel() { tracking = false; }

    Action finish(float x, float y, Mode mode) {
        if (!tracking) return Action.IGNORE;
        tracking = false;
        move(x, y);
        if (!moved) return Action.TAP;

        float dx = x - startX, dy = y - startY;
        float width = Math.abs(dx), height = Math.abs(dy);
        // Require a clear main axis even when the other axis is disabled.
        if (mode != Mode.HORIZONTAL && height >= swipeLimit && height >= 1.2f * width)
            return dy < 0 ? Action.UP : Action.DOWN;
        if (mode != Mode.VERTICAL && width >= swipeLimit && width >= 1.2f * height)
            return dx < 0 ? Action.LEFT : Action.RIGHT;
        return Action.IGNORE;
    }
}
