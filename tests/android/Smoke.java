package cn.moye.reader;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Instrument a production build on a dedicated emulator. No third-party test runtime. */
public class Smoke extends Instrumentation {
    final StringBuilder log = new StringBuilder();
    ReaderActivity a;
    Book book;
    Throwable failure;

    @Override public void onCreate(Bundle args) { start(); }

    void require(boolean pass, String what) {
        if (!pass) throw new AssertionError(what);
    }

    void main(Runnable r) {
        runOnMainSync(() -> { try { r.run(); } catch (Throwable t) { failure = t; } });
        if (failure != null) throw new AssertionError(failure);
    }

    void pass(String text) {
        log.append("\nPASS ").append(text);
        android.util.Log.i("MoyeTest", text);
    }

    View find(View v, String name) {
        if (name.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription()) ||
            v instanceof TextView && name.contentEquals(((TextView)v).getText())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup)v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View child = find(g.getChildAt(i), name);
                if (child != null) return child;
            }
        }
        return null;
    }

    void click(String text) {
        View v = find(a.getWindow().getDecorView(), text);
        require(v != null && v.isEnabled() && v.performClick(), "missing button " + text);
    }

    void gesture(float from, float to) {
        drag(from, .45f, to, .45f);
    }

    void drag(float x0, float y0, float x1, float y1) {
        long now = SystemClock.uptimeMillis() - 140;
        for (int step = 0; step <= 4; step++) {
            int action = step == 0 ? MotionEvent.ACTION_DOWN :
                step == 4 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            touch(now, now + step * 35, action, x0 + (x1-x0)*step/4, y0 + (y1-y0)*step/4);
        }
    }

    void touch(long down, long when, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, when, action,
            a.page.getWidth() * x, a.page.getHeight() * y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try { a.page.dispatchTouchEvent(event); }
        finally { event.recycle(); }
    }

    void swipeUp() { drag(.5f, .8f, .5f, .2f); }
    void swipeDown() { drag(.5f, .2f, .5f, .8f); }
    void center() { gesture(.5f, .5f); }

    void wheel(float steps) {
        MotionEvent.PointerProperties prop = new MotionEvent.PointerProperties();
        prop.id = 0;
        prop.toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
        coords.x = a.page.getWidth() / 2f;
        coords.y = a.page.getHeight() / 2f;
        coords.setAxisValue(MotionEvent.AXIS_VSCROLL, steps);
        long time = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(time, time, MotionEvent.ACTION_SCROLL, 1,
            new MotionEvent.PointerProperties[]{prop}, new MotionEvent.PointerCoords[]{coords},
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        try { require(a.page.dispatchGenericMotionEvent(event), "unhandled mouse wheel"); }
        finally { event.recycle(); }
    }

    void exitAuto() {
        center();
        require(a.autoEnabled(), "temporary panel disabled auto");
        click("退出自动翻页");
        require(!a.autoEnabled() && !a.page.getKeepScreenOn(), "explicit exit");
    }

    void volume(int code) {
        require(a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code)), "volume down event not handled");
        require(a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code)), "volume up event not handled");
    }

    // Use both side taps and volume keys without leaving automatic reading.
    void manualTurns() {
        require(a.ui.volume && a.autoEnabled(), "manual controls unavailable");
        int start = a.page.start();
        gesture(.82f,.82f);
        int next = a.page.start();
        require(next > start && a.autoEnabled(), "right tap during auto");
        gesture(.18f,.18f);
        int back = a.page.start();
        require(back < next && a.autoEnabled(), "left tap during auto");
        volume(KeyEvent.KEYCODE_VOLUME_DOWN);
        next = a.page.start();
        require(next > back && a.autoEnabled(), "volume down during auto");
        volume(KeyEvent.KEYCODE_VOLUME_UP);
        require(a.page.start() < next && a.autoEnabled(), "volume up during auto");
    }

    void verticalTurns() {
        require(a.ui.swipeMode == PageGesture.Mode.BOTH, "default accepts both axes");
        int anchor = a.page.start();
        int next = a.page.end();
        swipeUp();
        require(a.page.start() == next && a.page.chapter() == 1, "up across chapters");
        swipeDown();
        require(a.page.start() == anchor && a.page.end() == next, "down across chapters");
        a.menu();
        swipeUp();
        require(a.page.start() == anchor, "menu consumed touch");
        a.menu(); click("设置"); click("仅左右"); click("完成");
        swipeUp();
        require(a.page.start() == anchor, "horizontal-only mode ignored up");
        gesture(.8f,.2f);
        require(a.page.start() == next, "horizontal-only mode turned left");
        a.menu(); click("设置"); click("仅上下"); click("无动画"); click("完成");
        gesture(.2f,.8f);
        require(a.page.start() == next, "vertical-only mode ignored right");
        swipeDown();
        require(a.page.start() == anchor && !a.ui.slide, "vertical-only without animation");
        a.page.jump(0);
        swipeDown();
        require(a.page.start() == 0, "first page");
        a.page.jump(book.length - 1);
        int last = a.page.start();
        swipeUp();
        require(a.page.last() && a.page.start() == last, "last page");
        a.page.jump(anchor);
        a.menu(); click("设置"); click("滑动"); click("完成");
    }

    int position() {
        int[] p = {-1};
        main(() -> p[0] = a.page.start());
        return p[0];
    }

    void focus() {
        for (int i=0; i<100; i++) {
            boolean[] ok = {false};
            main(() -> ok[0] = a.hasWindowFocus() && a.page.ready());
            if (ok[0]) return;
            SystemClock.sleep(120);
        }
        throw new AssertionError("no window focus");
    }

    void launch() {
        a = (ReaderActivity)startActivitySync(new Intent(getTargetContext(), ReaderActivity.class)
            .putExtra("id", book.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        focus();
    }

    void continuousGestures() {
        main(() -> {
            center(); click("设置"); click("连续滚动"); click("完成");
            require(a.ui.continuous, "continuous mode unavailable");
            a.page.jump(0);
            int firstEnd = a.page.end();
            long t = SystemClock.uptimeMillis() - 250;
            touch(t, t, MotionEvent.ACTION_DOWN, .5f, .85f);
            touch(t, t + 40, MotionEvent.ACTION_MOVE, .5f, .76f);
            touch(t, t + 80, MotionEvent.ACTION_MOVE, .5f, .55f);
            int partial = a.page.start();
            require(partial > 0 && partial < firstEnd, "text must follow finger before UP");
            touch(t, t + 120, MotionEvent.ACTION_MOVE, .5f, .30f);
            require(a.page.start() > partial && a.page.start() < firstEnd, "MOVE must scroll incrementally");
            touch(t, t + 180, MotionEvent.ACTION_MOVE, .5f, .65f);
            require(a.page.start() < partial, "reversed finger direction during drag");
            touch(t, t + 250, MotionEvent.ACTION_CANCEL, .5f, .65f);

            int boundary = book.chapters.get(1).start;
            a.page.jump(boundary);
            t = SystemClock.uptimeMillis() - 220;
            touch(t, t, MotionEvent.ACTION_DOWN, .5f, .45f);
            touch(t, t + 40, MotionEvent.ACTION_MOVE, .5f, .55f);
            touch(t, t + 80, MotionEvent.ACTION_MOVE, .5f, .81f);
            require(a.page.start() < boundary && a.page.end() > boundary, "show both chapters together");
            touch(t, t + 130, MotionEvent.ACTION_MOVE, .5f, .43f);
            touch(t, t + 180, MotionEvent.ACTION_MOVE, .5f, .17f);
            require(a.page.start() >= boundary && a.page.chapter() == 1, "forward across chapter during MOVE");
            touch(t, t + 220, MotionEvent.ACTION_CANCEL, .5f, .17f);
        });
        pass("Continuous ACTION_MOVE tracking, reversal and two chapters on one screen");
        int[] released = {-1};
        main(() -> {
            long t = SystemClock.uptimeMillis() - 96;
            touch(t, t, MotionEvent.ACTION_DOWN, .5f, .80f);
            for (int i = 1; i <= 5; i++)
                touch(t, t + 16*i, MotionEvent.ACTION_MOVE, .5f, .80f - .10f*i);
            touch(t, t + 96, MotionEvent.ACTION_UP, .5f, .20f);
            released[0] = a.page.start();
        });
        SystemClock.sleep(550);
        require(position() > released[0], "no momentum after fast finger release");
        main(() -> {
            // Stop the fling with a fresh contact, then start away from either book edge.
            long t = SystemClock.uptimeMillis();
            touch(t, t, MotionEvent.ACTION_DOWN, .5f, .50f);
            touch(t, t, MotionEvent.ACTION_CANCEL, .5f, .50f);
            a.page.jump(book.chapters.get(1).start);
        });
        pass("Continuous fling coasts after ACTION_UP");
    }

    void continuousAuto() {
        main(() -> {
            center(); click("自动翻页");
            require(a.ui.seconds == 4 && a.autoEnabled(), "scroll auto speed preference");
            int start = a.page.start();
            wheel(-2);
            require(a.page.start() > start && a.autoEnabled(), "mouse wheel down during auto");
            wheel(2);
            require(a.page.start() == start && a.autoEnabled(), "mouse wheel up during auto");
            manualTurns();
            center(); click("快一点");
            require(a.ui.seconds == 3 && a.autoEnabled(), "scroll speed setting");
        });
        int paused = position();
        SystemClock.sleep(950);
        require(position() == paused, "scroll leaked behind speed controls");
        main(() -> click("继续"));
        SystemClock.sleep(900);
        int moving = position();
        SystemClock.sleep(900);
        require(moving > paused && position() > moving, "expected steady scroll before one full interval");

        long[] finger = {0};
        int[] held = {-1};
        main(() -> {
            int start = a.page.start();
            long t = finger[0] = SystemClock.uptimeMillis() - 120;
            touch(t, t, MotionEvent.ACTION_DOWN, .5f, .23f);
            touch(t, t + 50, MotionEvent.ACTION_MOVE, .5f, .36f);
            touch(t, t + 120, MotionEvent.ACTION_MOVE, .5f, .71f);
            held[0] = a.page.start();
            require(held[0] < start && a.autoEnabled(), "manual downward drag while auto scrolling");
        });
        SystemClock.sleep(1100);
        main(() -> {
            require(a.page.start() == held[0], "automatic scrolling fought held finger");
            long now = SystemClock.uptimeMillis();
            touch(finger[0], now - 20, MotionEvent.ACTION_MOVE, .5f, .71f);
            touch(finger[0], now, MotionEvent.ACTION_UP, .5f, .71f);
            require(a.autoEnabled(), "drag ended auto");
        });
        SystemClock.sleep(1200);
        require(position() > held[0], "no automatic movement after releasing finger");
        main(() -> {
            int start = a.page.start();
            swipeUp();
            require(a.page.start() > start && a.autoEnabled(), "manual upward flick during auto");
        });
        SystemClock.sleep(2700);
        int afterFling = position();
        SystemClock.sleep(1100);
        require(position() > afterFling, "no auto after fling settled");
        pass("Continuous auto scroll yields to finger, resumes after drag and fling, honors wheel, taps and keys");

        main(a::finish);
        waitForIdleSync();
        launch();
        main(() -> require(a.ui.continuous && a.autoEnabled() && a.ui.seconds == 3, "reopen with auto enabled"));
        int restored = position();
        SystemClock.sleep(1200);
        require(position() > restored, "no auto progress after reopening");
        main(() -> {
            exitAuto();
            a.page.jump(book.length - 1);
            require(a.page.last(), "continuous book end");
            gesture(.18f,.18f);
            require(!a.page.last(), "scroll back one screen from end");
            center(); click("自动翻页");
        });
        long deadline = SystemClock.uptimeMillis() + 7500;
        boolean[] ended = {false};
        while (!ended[0] && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(120);
            main(() -> ended[0] = a.page.last() && !a.page.getKeepScreenOn());
        }
        int[] backwards = {-1};
        main(() -> {
            require(ended[0] && a.autoEnabled(), "scroll end must idle without disabling auto");
            gesture(.18f,.18f);
            require(!a.page.last() && a.autoEnabled(), "manual retreat from scroll end");
            backwards[0] = a.page.start();
        });
        SystemClock.sleep(1200);
        require(position() > backwards[0], "auto did not restart after retreat from scroll end");
        pass("Continuous auto becomes idle at the book end and resumes on retreat");
        main(this::exitAuto);
        int stopped = position();
        SystemClock.sleep(3300);
        require(position() == stopped, "scroll movement leaked after exit");
        main(a::finish);
        waitForIdleSync();
        launch();
        main(() -> {
            require(a.ui.continuous && !a.autoEnabled(), "explicit exit must persist on reopen");
            a.finish();
        });
        pass("Same book retains automatic scrolling until explicit exit, including after reopening");
    }

    void test() throws Exception {
        StringBuilder text = new StringBuilder();
        for (int ch=1; ch<=3; ch++) {
            text.append("第").append(ch).append("章 测试\n");
            for (int i=1; i<=100; i++)
                text.append(i).append(" 春潮带雨，船从对岸驶来，停在渡口。一路平安，明天再见。\n");
        }
        Context c = getTargetContext();
        book = Importer.importBook(c.getFilesDir(), "自动化测试.txt",
            new ByteArrayInputStream(text.toString().getBytes(StandardCharsets.UTF_8)));
        c.getSharedPreferences("book_" + book.id, 0).edit().clear().commit();
        c.getSharedPreferences("reader", 0).edit().clear().putBoolean("swipeIntro", true).commit();
        launch();
        main(() -> {
            require(a.ui.continuous && !a.autoEnabled(), "default continuous, manual reading");
            center(); click("设置"); click("整页翻动"); click("翻页"); click("完成");
            require(!a.ui.continuous && a.ui.volume, "switch to paged mode with volume turns");
            require(a.page.start() == 0, "start");
            int p2 = a.page.end();
            gesture(.82f,.82f);
            require(a.page.start() == p2, "right tap");
            int p3 = a.page.end();
            gesture(.8f,.2f);
            require(a.page.start() == p3, "swipe");
            gesture(.18f,.18f);
            require(a.page.start() == p2, "left tap");
            gesture(.2f,.8f);
            require(a.page.start() == 0, "swipe back");
            for (int i = 0; i < 10; i++) {
                int expected = a.page.end();
                require(a.page.turn(1) && a.page.start() == expected, "page gap");
            }
            for (int i = 0; i < 10; i++) {
                int expected = a.page.start();
                require(a.page.turn(-1) && a.page.end() == expected, "page gap backwards");
            }
            require(a.page.start() == 0, "back to first");
            a.page.jump(book.chapters.get(1).start - 1);
            int before = a.page.start();
            require(a.page.turn(1) && a.page.chapter() == 1, "cross chapter");
            require(a.page.turn(-1) && a.page.start() == before, "return from next chapter");
        });
        pass("R01/R02 taps, swipes, forward/backward and chapter boundaries");
        main(this::verticalTurns);
        pass("V01/V02/V03 vertical turns, boundaries, menu, horizontal/vertical modes, no animation");
        int anchor = position();
        main(() -> {
            gesture(.5f,.5f);
            click("添加书签");
            require(a.marks.contains(anchor), "mark not saved");
            click("设置");
            click("增大字号");
            click("宽松");
            click("宽");
            click("完成");
            require(a.page.start() <= anchor && anchor < a.page.end(), "reflow");
            a.menu();
            click("夜间");
            require(a.ui.night, "night mode");
            a.finish();
        });
        waitForIdleSync();
        launch();
        main(() -> {
            require(a.ui.night && a.ui.font == 21 && a.ui.margin == 2 && a.ui.line == 2, "style persistence");
            require(!a.ui.continuous && a.ui.swipeMode == PageGesture.Mode.VERTICAL && a.ui.slide, "gesture persistence");
            require(a.marks.contains(anchor) && a.page.start() <= anchor && anchor < a.page.end(), "mark persistence");
            a.menu(); click("移除书签"); click("日间");
            require(a.marks.isEmpty() && !a.ui.night, "remove mark");
            a.close(); a.page.jump(0);
        });
        pass("R03/R04 bookmark, reflow, progress and preferences after reopening");
        main(() -> {
            center(); click("自动翻页");
            require(a.autoEnabled() && a.ui.seconds == 12, "default auto timing");
            int second = a.page.end();
            swipeUp();
            require(a.page.start() == second && a.autoEnabled(), "manual page forward during auto");
            swipeDown();
            require(a.page.start() == 0 && a.autoEnabled(), "manual page backward during auto");
            manualTurns();
            center();
            require(a.autoEnabled() && !a.page.getKeepScreenOn(), "temporary auto pause");
            for (int i=0; i<10; i++) click("快一点");
            require(a.ui.seconds == 3, "speed control");
            click("继续");
        });
        // Intervene halfway through a cycle. The first measured turn must be a full
        // three seconds from the swipe, not the original deadline 1.5 seconds away.
        SystemClock.sleep(1500);
        main(() -> {
            int next = a.page.end();
            swipeUp();
            require(a.page.start() == next && a.autoEnabled(), "manual timer reset");
        });
        measure(3);
        pass("Paged auto allows swipes, taps and volume turns and restarts the interval");
        main(() -> {
            center();
            for (int n=0; n<5; n++) { click("继续"); center(); }
            require(a.autoEnabled() && !a.page.getKeepScreenOn(), "rapid pause state");
        });
        int stopped = position();
        SystemClock.sleep(6300);
        require(stopped == position(), "pause leaked");
        main(() -> { click("慢一点"); click("继续"); });
        measure(4);
        main(this::exitAuto);
        stopped = position();
        SystemClock.sleep(8200);
        require(stopped == position(), "exit leaked");
        pass("A01/A02 speed, five rapid pause/resume cycles, pause and exit for two intervals");

        main(() -> {
            a.page.jump(book.chapters.get(1).start - 1);
            a.menu(); click("自动翻页");
        });
        SystemClock.sleep(4800);
        main(() -> {
            require(a.page.start() == book.chapters.get(1).start, "auto crossing");
            exitAuto();
            a.page.jump(book.length - 1);
            a.page.turn(-1);
            a.menu(); click("自动翻页");
        });
        SystemClock.sleep(8400);
        main(() -> {
            require(a.page.last() && a.autoEnabled() && !a.page.getKeepScreenOn(), "auto end");
            swipeDown();
            require(!a.page.last() && a.autoEnabled(), "retreat from final page");
        });
        SystemClock.sleep(4600);
        main(() -> {
            require(a.page.last() && a.autoEnabled() && !a.page.getKeepScreenOn(), "auto resumed after retreat");
            swipeDown();
            exitAuto();
            a.page.jump(0);
            a.menu(); click("自动翻页");
        });
        pass("A03 cross chapter, idle at book end and resume after retreat");
        Activity shelf = startActivitySync(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        stopped = position();
        SystemClock.sleep(8200);
        require(position() == stopped, "background timer");
        main(() -> require(a.autoEnabled() && !a.page.getKeepScreenOn(), "background auto state"));
        main(shelf::finish);
        focus();
        SystemClock.sleep(600);
        require(position() == stopped, "returned with catch-up turns");
        int[] nextPage = {-1};
        main(() -> nextPage[0] = a.page.end());
        SystemClock.sleep(4000);
        main(() -> {
            require(a.autoEnabled() && a.page.start() == nextPage[0], "foreground auto resume");
            exitAuto();
            a.page.jump(0);
            a.menu(); click("设置"); click("上下左右"); click("完成");
            int next = a.page.end();
            swipeUp();
            require(a.page.start() == next, "mixed mode up");
            gesture(.2f, .8f);
            require(a.page.start() == 0, "mixed mode right");
        });
        pass("Activity background/return without catch-up");
        continuousGestures();
        continuousAuto();
    }

    void measure(int seconds) {
        long prior = SystemClock.uptimeMillis();
        int start = position();
        for (int i=0; i<3; i++) {
            int[] boundary = {0};
            main(() -> boundary[0] = a.page.end());
            while (position() == start && SystemClock.uptimeMillis() - prior < seconds * 1000 + 1500)
                SystemClock.sleep(60);
            long now = SystemClock.uptimeMillis();
            long delta = now - prior;
            start = position();
            require(start == boundary[0] && Math.abs(delta - seconds * 1000) < 1000, "interval: " + delta);
            pass(seconds + " s turn in " + delta + " ms, start " + start);
            prior = now;
        }
    }

    @Override public void onStart() {
        Bundle status = new Bundle();
        int code = Activity.RESULT_CANCELED;
        try {
            test();
            log.append("\nALL CHECKS PASSED");
            code = Activity.RESULT_OK;
        } catch (Throwable t) {
            log.append("\n").append(android.util.Log.getStackTraceString(t));
        }
        status.putString("stream", log.toString() + "\n");
        finish(code, status);
    }
}
