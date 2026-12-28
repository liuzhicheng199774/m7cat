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
        long now = SystemClock.uptimeMillis();
        for (int step = 0; step <= 4; step++) {
            int action = step == 0 ? MotionEvent.ACTION_DOWN :
                step == 4 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            MotionEvent event = MotionEvent.obtain(now, now + step * 35, action,
                a.page.getWidth() * (x0 + (x1-x0)*step/4), a.page.getHeight() * (y0 + (y1-y0)*step/4), 0);
            a.page.dispatchTouchEvent(event);
            event.recycle();
        }
    }

    void swipeUp() { drag(.5f, .8f, .5f, .2f); }
    void swipeDown() { drag(.5f, .2f, .5f, .8f); }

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
            require(a.ui.swipeMode == PageGesture.Mode.VERTICAL && a.ui.slide, "gesture persistence");
            require(a.marks.contains(anchor) && a.page.start() <= anchor && anchor < a.page.end(), "mark persistence");
            a.menu(); click("移除书签"); click("日间");
            require(a.marks.isEmpty() && !a.ui.night, "remove mark");
            a.close(); a.page.jump(0);
        });
        pass("R03/R04 bookmark, reflow, progress and preferences after reopening");
        main(() -> {
            a.menu(); click("自动翻页"); swipeUp();
            require(a.page.start() == 0, "swipe during automatic reading should pause without turning");
            require(!a.page.getKeepScreenOn() && a.ui.seconds == 12, "default pause");
            for (int i=0; i<10; i++) click("快一点");
            require(a.ui.seconds == 3, "speed control");
            click("继续");
        });
        measure(3);
        main(() -> {
            gesture(.5f,.5f);
            for (int n=0; n<5; n++) { click("继续"); gesture(.5f,.5f); }
        });
        int stopped = position();
        SystemClock.sleep(6300);
        require(stopped == position(), "pause leaked");
        main(() -> { click("慢一点"); click("继续"); });
        measure(4);
        main(() -> { gesture(.5f,.5f); click("退出自动翻页"); });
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
            gesture(.5f,.5f); click("退出自动翻页");
            a.page.jump(book.length - 1);
            a.page.turn(-1);
            a.menu(); click("自动翻页");
        });
        SystemClock.sleep(8400);
        main(() -> {
            require(a.page.last() && !a.page.getKeepScreenOn(), "auto end");
            a.page.jump(0);
            a.menu(); click("自动翻页");
        });
        pass("A03 cross chapter and stop on final page");
        Activity shelf = startActivitySync(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        stopped = position();
        SystemClock.sleep(8200);
        main(shelf::finish);
        focus();
        SystemClock.sleep(4200);
        require(position() == stopped, "background timer");
        main(() -> {
            require(!a.page.getKeepScreenOn(), "screen still awake");
            click("退出自动翻页");
            a.menu(); click("设置"); click("上下左右"); click("完成");
            int next = a.page.end();
            swipeUp();
            require(a.page.start() == next, "mixed mode up");
            gesture(.2f, .8f);
            require(a.page.start() == 0, "mixed mode right");
            a.finish();
        });
        pass("Activity background/return without catch-up");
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
