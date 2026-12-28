package cn.moye.reader;

import static cn.moye.reader.PageGesture.Mode.*;
import static cn.moye.reader.PageGesture.Action.*;

public final class GestureTests {
    private static int count;

    private static void expect(PageGesture.Action expected, PageGesture.Action actual) {
        if (expected != actual) throw new AssertionError("Expected " + expected + ", got " + actual);
        count++;
    }

    private static void swipe(int dp, float dx, float dy, PageGesture.Mode mode, PageGesture.Action result) {
        PageGesture g = new PageGesture(14 * dp, 36 * dp);
        g.begin(80, 80);
        g.move(80 + dp * dx / 2, 80 + dp * dy / 2);
        expect(result, g.finish(80 + dp * dx, 80 + dp * dy, mode));
    }

    public static void main(String[] args) {
        for (int dp : new int[]{1, 2, 3}) {
            swipe(dp, 1, -36, BOTH, UP);
            swipe(dp, 0, 36, BOTH, DOWN);
            swipe(dp, -36, 4, BOTH, LEFT);
            swipe(dp, 36, -9, BOTH, RIGHT);
            swipe(dp, -30, -87, BOTH, UP);
            swipe(dp, 53, 56, BOTH, IGNORE);
            swipe(dp, 50, -50, BOTH, IGNORE);
            swipe(dp, 80, 0, VERTICAL, IGNORE);
            swipe(dp, -40, -85, HORIZONTAL, IGNORE);
            swipe(dp, 400, 4, HORIZONTAL, RIGHT);
            swipe(dp, 10, 500, VERTICAL, DOWN);
            swipe(dp, 0, -35, BOTH, IGNORE);
            swipe(dp, 0, 14, VERTICAL, IGNORE);
            swipe(dp, -4, 8, VERTICAL, TAP);
            swipe(dp, 0, 0, HORIZONTAL, TAP);
        }
        PageGesture g = new PageGesture(14, 36);
        g.begin(0, 0);
        g.move(0, 99);
        expect(IGNORE, g.finish(0, 1, BOTH));
        expect(IGNORE, g.finish(50, 0, BOTH));
        g.begin(0, 0);
        g.cancel();
        expect(IGNORE, g.finish(0, 90, BOTH));
        g.begin(0, 0);
        expect(UP, g.finish(0, -88, BOTH));
        expect(IGNORE, g.finish(0, -88, BOTH));
        System.out.println("PASS " + count + " gesture checks");
    }
}
