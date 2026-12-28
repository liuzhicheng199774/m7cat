package cn.moye.reader;

import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.widget.OverScroller;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;

/** Shared chapter typography for continuous text and discrete pages. */
final class ReaderPage extends View {
    private final ReaderActivity host;
    private final Book book;
    private final ReaderTheme ui;
    private final SharedPreferences progress;
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private Page current, previous;
    private Flow flow;
    private final OverScroller scroller;
    private VelocityTracker velocity;
    private final int slop, minSpeed, maxSpeed;
    private float downX, downY, lastY, resumeFraction;
    private int scrollY;
    private boolean held, dragging, horizontal, interrupted, multiTouch;
    private long lastSave;
    private int anchor, direction, matchStart = -1, matchEnd;
    private long slideStart, timerStart;
    private final PageGesture gesture;
    private boolean verticalSlide;
    private final Runnable refresh = this::invalidate;
    private final java.text.DateFormat clock;
    private long displayedMinute = -1;
    private String time;

    private final class ChapterLayout {
        final int index, base;
        final String raw;
        final StaticLayout text;
        final int[] lines, offsets;
        final int left, top;
        final CharSequence heading;

        ChapterLayout(int index, String source) {
            this.index = index;
            this.base = book.chapters.get(index).start;
            this.raw = source;
            this.left = Math.min(ui.inset(), getWidth() / 5);
            this.top = Math.min(ui.dp(60), getHeight() / 5);
            int height = getHeight() - top - Math.min(ui.dp(43), getHeight() / 5);
            int width = Math.max(1, getWidth() - 2 * left);
            String title = book.chapters.get(index).title;
            small.setTextSize(Math.min(ui.sp(12), ui.dp(16)));
            heading = TextUtils.ellipsize(title, small, Math.max(1, width - ui.dp(24)), TextUtils.TruncateAt.END);

            TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
            ink.density = getResources().getDisplayMetrics().density;
            ink.setColor(ui.ink());
            ink.setTextSize(Math.min(ui.sp(ui.font), Math.max(1, Math.min(height / 2.5f, width / 3.5f))));
            int end = raw.length();
            while (end > 1 && Character.isWhitespace(raw.charAt(end - 1))) end--;
            SpannableString body = new SpannableString(raw.substring(0, end));
            int firstBreak = raw.indexOf('\n');
            if (firstBreak > 0 && firstBreak < end && firstBreak < 160
                    && title.equals(raw.substring(0, firstBreak).trim())) {
                body.setSpan(new StyleSpan(Typeface.BOLD), 0, firstBreak, 0);
                body.setSpan(new RelativeSizeSpan(1.18f), 0, firstBreak, 0);
            }
            int extra = Math.round(ink.getTextSize() * (0.19f + ui.line * 0.18f));
            int paragraph = Math.round(ink.getTextSize() * 0.36f);
            body.setSpan((LineHeightSpan) (s, from, to, v0, v1, fm) -> {
                if (to > from && s.charAt(to - 1) == '\n') {
                    fm.descent += paragraph;
                    fm.bottom += paragraph;
                }
            }, 0, body.length(), Spanned.SPAN_INCLUSIVE_EXCLUSIVE);
            if (matchStart >= base && matchStart < base + end) {
                body.setSpan(new BackgroundColorSpan(ui.night ? 0xFF665432 : 0xFFFFD58C),
                    matchStart - base, Math.min(matchEnd - base, end), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            text = StaticLayout.Builder.obtain(body, 0, body.length(), ink, width)
                .setIncludePad(false).setLineSpacing(extra, 1)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build();

            // Scrolling only needs line metrics, never the page break index.
            if (ui.continuous) {
                lines = offsets = new int[0];
                return;
            }
            ArrayList<Integer> starts = new ArrayList<>();
            int count = text.getLineCount();
            for (int first = 0; first < count; ) {
                starts.add(first);
                int limit = text.getLineTop(first) + height;
                int next = first + 1;
                while (next < count && text.getLineBottom(next) <= limit) next++;
                first = next;
            }
            lines = new int[starts.size() + 1];
            offsets = new int[lines.length];
            for (int i = 0; i < starts.size(); i++) {
                lines[i] = starts.get(i);
                offsets[i] = base + text.getLineStart(lines[i]);
            }
            lines[starts.size()] = count;
            offsets[starts.size()] = base + raw.length();
        }

        Page at(int position) {
            int i = Arrays.binarySearch(offsets, position);
            return new Page(this, i < 0 ? -i - 2 : i);
        }
    }

    private final class Page {
        final ChapterLayout chapter;
        final int number;
        Page(ChapterLayout chapter, int number) { this.chapter = chapter; this.number = number; }
        int start() { return chapter.offsets[number]; }
        int end() { return chapter.offsets[number + 1]; }
        int count() { return chapter.lines.length - 1; }
        boolean last() { return end() == book.length; }
        int percent() { return last() ? 100 : (int)(100L * start() / book.length); }

        void draw(Canvas canvas, float offset, String time) {
            int w = getWidth(), h = getHeight();
            canvas.save();
            if (verticalSlide) canvas.translate(0, offset);
            else canvas.translate(offset, 0);
            canvas.clipRect(0, 0, w, h);
            canvas.drawColor(ui.bg());
            int left = chapter.left, top = chapter.top;
            String header = chapter.heading.toString();
            if (number == 0 && chapter.raw.startsWith(book.chapters.get(chapter.index).title)) {
                header = TextUtils.ellipsize(book.title, small, Math.max(1, w - 2 * left - ui.dp(24)),
                    TextUtils.TruncateAt.END).toString();
            }
            drawChrome(canvas, chapter, header, time, (number + 1) + " / " + count(), start(), end(), percent());
            int dy = chapter.text.getLineTop(chapter.lines[number]);
            int bottom = chapter.text.getLineBottom(chapter.lines[number + 1] - 1);
            canvas.translate(left, top - dy);
            canvas.clipRect(0, dy, chapter.text.getWidth(), bottom);
            chapter.text.draw(canvas);
            canvas.restore();
        }
    }

    /** At most the visible layouts and their immediate neighbours are retained. */
    private final class Flow {
        final java.util.TreeMap<Integer, ChapterLayout> layouts = new java.util.TreeMap<>();
        final ScrollPosition pos;
        final int top, gap = ui.dp(26);
        int firstChar, afterLast;
        float fraction;

        Flow(int position, float subLine) {
            ChapterLayout first = get(book.chapterAt(position));
            top = first.top;
            int height = Math.max(1, getHeight() - top - Math.min(ui.dp(43), getHeight() / 5));
            pos = new ScrollPosition(book.chapters.size(), height, this::height);
            int line = first.text.getLineForOffset(Math.min(position - first.base, first.text.getText().length()));
            int y = first.text.getLineTop(line);
            pos.reset(first.index, y + subLine * (lineBottom(first, line) - y));
            update();
        }

        ChapterLayout get(int index) {
            ChapterLayout found = layouts.get(index);
            if (found != null) return found;
            String source;
            try {
                source = book.read(index);
            } catch (IOException e) {
                host.hint("读取章节失败，请重新导入本书");
                host.finish();
                source = " ";
            }
            ChapterLayout next = new ChapterLayout(index, source);
            layouts.put(index, next);
            return next;
        }

        int height(int index) {
            return get(index).text.getHeight() + (index + 1 < book.chapters.size() ? gap : 0);
        }

        int lineBottom(ChapterLayout c, int line) {
            return line + 1 == c.text.getLineCount() ? height(c.index) : c.text.getLineTop(line + 1);
        }

        void update() {
            while (layouts.firstKey() < pos.first - 1) layouts.pollFirstEntry();
            while (layouts.lastKey() > pos.bottomChapter + 1) layouts.pollLastEntry();
            ChapterLayout first = get(pos.first);
            int line = first.text.getLineForVertical((int)pos.offset);
            int y = first.text.getLineTop(line);
            firstChar = first.base + first.text.getLineStart(line);
            fraction = (float)((pos.offset - y) / Math.max(1, lineBottom(first, line) - y));
            ChapterLayout bottom = get(pos.bottomChapter);
            int lastLine = bottom.text.getLineForVertical(Math.max(0, (int)Math.ceil(pos.bottomOffset) - 1));
            afterLast = bottom.base + (lastLine + 1 == bottom.text.getLineCount()
                ? bottom.raw.length() : bottom.text.getLineEnd(lastLine));
            anchor = firstChar;
            invalidate();
        }

        boolean move(double pixels) {
            if (!pos.move(pixels)) return false;
            update();
            if (last() || SystemClock.uptimeMillis() - lastSave >= 1500) saveProgress();
            return true;
        }

        void draw(Canvas canvas, String time) {
            canvas.drawColor(ui.bg());
            ChapterLayout first = get(pos.first);
            String header = firstChar == first.base && first.raw.startsWith(book.chapters.get(first.index).title)
                ? TextUtils.ellipsize(book.title, small, Math.max(1, getWidth() - 2 * first.left - ui.dp(24)),
                    TextUtils.TruncateAt.END).toString() : first.heading.toString();
            drawChrome(canvas, first, header, time,
                host.autoEnabled() ? "自动 · " + ui.seconds + " 秒/屏" : "第 " + (pos.first + 1) + " 章",
                firstChar, afterLast, percent());
            canvas.save();
            canvas.clipRect(0, top, getWidth(), top + pos.viewport);
            canvas.translate(first.left, top - (float)pos.offset);
            for (int i = pos.first; i <= pos.bottomChapter; i++) {
                get(i).text.draw(canvas);
                canvas.translate(0, height(i));
            }
            canvas.restore();
        }

        String description() {
            StringBuilder text = new StringBuilder(get(pos.first).heading).append("，").append(percent()).append("%\n");
            for (int index = pos.first; index <= pos.bottomChapter; index++) {
                ChapterLayout c = get(index);
                text.append(c.raw, Math.max(0, firstChar - c.base), Math.min(afterLast - c.base, c.raw.length()));
            }
            return text.toString();
        }
    }

    private void drawChrome(Canvas canvas, ChapterLayout chapter, String header, String time,
                            String center, int from, int to, int percent) {
        int w = getWidth(), h = getHeight();
        int left = chapter.left, y = h - Math.min(ui.dp(16), h / 12);
        small.setColor(ui.muted());
        small.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(header, left, chapter.top * .55f, small);
        canvas.drawText(time, left, y, small);
        small.setTextAlign(Paint.Align.RIGHT);
        String progressLabel = percent + "%";
        canvas.drawText(progressLabel, w - left, y, small);
        float room = w - 2 * (left + ui.dp(8) + Math.max(small.measureText(time), small.measureText(progressLabel)));
        if (room > 0) {
            small.setTextAlign(Paint.Align.CENTER);
            if (host.autoEnabled()) small.setColor(ui.primary());
            canvas.drawText(TextUtils.ellipsize(center, small, room, TextUtils.TruncateAt.END).toString(), w * .5f, y, small);
        }
        if (host.markOnPage(from, to) >= 0) {
            small.setColor(ui.stamp());
            Path ribbon = new Path();
            int right = w - left;
            ribbon.moveTo(right - ui.dp(12), 0); ribbon.lineTo(right, 0);
            ribbon.lineTo(right, ui.dp(24)); ribbon.lineTo(right - ui.dp(6), ui.dp(19));
            ribbon.lineTo(right - ui.dp(12), ui.dp(24)); ribbon.close();
            canvas.drawPath(ribbon, small);
        }
    }

    ReaderPage(ReaderActivity host, ReaderTheme ui, Book book, SharedPreferences progress) {
        super(host);
        this.host = host;
        this.ui = ui;
        this.book = book;
        this.progress = progress;
        gesture = new PageGesture(ui.dp(14), ui.dp(36));
        this.clock = android.text.format.DateFormat.getTimeFormat(host);
        anchor = progress.getInt("position", 0);
        resumeFraction = progress.getFloat("subLine", 0f);
        scroller = new OverScroller(host);
        ViewConfiguration config = ViewConfiguration.get(host);
        slop = config.getScaledTouchSlop();
        minSpeed = config.getScaledMinimumFlingVelocity();
        maxSpeed = config.getScaledMaximumFlingVelocity();
        setFocusable(true);
        setClickable(true);
    }

    boolean ready() { return flow != null || current != null; }
    int start() { return flow != null ? flow.firstChar : current.start(); }
    int end() { return flow != null ? flow.afterLast : current.end(); }
    int chapter() { return flow != null ? flow.pos.first : current.chapter.index; }
    boolean last() { return flow != null ? flow.pos.atEnd : current.last(); }
    int percent() { return last() ? 100 : (int)(100L * start() / book.length); }
    boolean moving() { return held || !scroller.isFinished(); }

    void saveProgress() {
        if (!ready()) return;
        lastSave = SystemClock.uptimeMillis();
        resumeFraction = flow == null ? 0f : flow.fraction;
        progress.edit().putInt("position", anchor).putFloat("subLine", resumeFraction)
            .putBoolean("finished", last()).apply();
        if (flow != null) setContentDescription(flow.description());
    }

    void autoScroll(long elapsed) {
        if (flow != null && !moving() && elapsed > 0)
            flow.move(elapsed * (double)flow.pos.viewport / (1000L * ui.seconds));
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        if (w > 0 && h > 0) reflow();
    }

    void reflow() {
        navigate(anchor, flow != null ? flow.fraction : resumeFraction);
    }

    private void navigate(int target, float subLine) {
        stopMotion();
        int offset = Math.max(0, Math.min(target, book.length - 1));
        previous = null;
        if (ui.continuous) {
            current = null;
            flow = new Flow(offset, subLine);
            saveProgress();
        } else {
            flow = null;
            open(offset, true, 0);
        }
        host.syncAuto();
    }

    void jump(int position) {
        matchStart = -1;
        navigate(position, 0);
    }

    void showMatch(int position, int length) {
        matchStart = position;
        matchEnd = position + length;
        navigate(position, 0);
    }

    boolean turn(int by) {
        return turn(by, ui.swipeMode == PageGesture.Mode.VERTICAL);
    }

    private boolean turn(int by, boolean vertical) {
        if (!ready()) return false;
        if (flow != null) {
            scroller.forceFinished(true);
            // Leave a little context visible on either side of a manual screen jump.
            boolean changed = flow.move(by * Math.max(1, flow.pos.viewport - ui.dp(ui.font * 1.6f)));
            saveProgress();
            return changed;
        }
        int offset = by > 0 ? end() : start() - 1;
        if (offset < 0 || offset >= book.length) {
            host.hint(offset < 0 ? "已是第一页" : "已读完");
            return false;
        }
        boolean clear = matchStart >= 0;
        matchStart = -1;
        verticalSlide = vertical;
        return open(offset, clear, by);
    }

    private boolean open(int offset, boolean reflow, int by) {
        int position = Math.min(Math.max(0, offset), book.length - 1);
        int index = book.chapterAt(position);
        ChapterLayout layout;
        if (ready() && index == chapter()) {
            layout = reflow ? new ChapterLayout(index, current.chapter.raw) : current.chapter;
        } else {
            try {
                layout = new ChapterLayout(index, book.read(index));
            } catch (IOException e) {
                host.hint("读取章节失败，请重新导入本书");
                host.finish();
                return false;
            }
        }
        direction = by;
        previous = ui.slide && by != 0 ? current : null;
        slideStart = SystemClock.uptimeMillis();
        current = layout.at(position);
        // Keep the exact anchor when reflowing. A backwards turn anchors the new first line.
        anchor = by == 0 ? position : start();
        saveProgress();
        String excerpt = layout.raw.substring(start() - layout.base, end() - layout.base);
        setContentDescription(layout.heading + "，第 " + (current.number + 1) + " 页，共 "
            + current.count() + " 页，" + percent() + "%\n" + excerpt);
        invalidate();
        return true;
    }

    void setTimer(long start) {
        timerStart = start;
        removeCallbacks(refresh);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (!ready()) return;
        long now = SystemClock.uptimeMillis();
        long wallTime = System.currentTimeMillis();
        if (displayedMinute != wallTime / 60000) {
            displayedMinute = wallTime / 60000;
            time = clock.format(new java.util.Date(wallTime));
        }
        if (flow != null) {
            flow.draw(canvas, time);
        } else if (previous != null && now - slideStart < 160) {
            float remaining = 1f - (now - slideStart) / 160f;
            int travel = (verticalSlide ? getHeight() : getWidth()) * direction;
            float offset = travel * remaining * remaining;
            previous.draw(canvas, offset - travel, time);
            current.draw(canvas, offset, time);
            postInvalidateOnAnimation();
        } else {
            previous = null;
            current.draw(canvas, 0, time);
        }
        removeCallbacks(refresh);
        if (timerStart > 0) {
            float fraction = Math.min(1, (now - timerStart) / (ui.seconds * 1000f));
            small.setColor(ui.primary());
            canvas.drawRect(0, getHeight() - ui.dp(3), getWidth() * fraction, getHeight(), small);
            postDelayed(refresh, 100);
        } else {
            postDelayed(refresh, 60000 - wallTime % 60000);
        }
    }

    void stopMotion() {
        scroller.forceFinished(true);
        held = dragging = horizontal = interrupted = multiTouch = false;
        gesture.cancel();
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    @Override protected void onDetachedFromWindow() {
        stopMotion();
        removeCallbacks(refresh);
        super.onDetachedFromWindow();
    }

    @Override public void computeScroll() {
        if (flow == null || scroller.isFinished()) return;
        if (scroller.computeScrollOffset()) {
            int y = scroller.getCurrY(), delta = y - scrollY;
            scrollY = y;
            if (delta != 0 && !flow.move(delta)) scroller.forceFinished(true);
        }
        if (scroller.isFinished()) {
            saveProgress();
            host.syncAuto();
        } else postInvalidateOnAnimation();
    }

    private void dragTo(float x, float y) {
        float dx = Math.abs(x - downX), dy = Math.abs(y - downY);
        if (!horizontal && !dragging && Math.max(dx, dy) > slop) {
            if (dy > dx) dragging = true;
            else if (dx > dy) horizontal = true;
        }
        if (dragging) {
            gesture.cancel();
            flow.move(lastY - y);
            lastY = y;
        }
    }

    @Override public boolean onGenericMotionEvent(MotionEvent event) {
        if (flow != null && event.getActionMasked() == MotionEvent.ACTION_SCROLL && !held) {
            float steps = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
            if (steps != 0 && !host.interceptTap()) {
                stopMotion();
                host.holdAuto();
                flow.move(-steps * ui.dp(64));
                saveProgress();
                host.syncAuto();
                return true;
            }
        }
        return super.onGenericMotionEvent(event);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!ready()) return true;
        float x = e.getX(), y = e.getY();
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            boolean braking = !scroller.isFinished();
            stopMotion();
            if (host.interceptTap()) return true;
            held = true;
            interrupted = braking;
            host.holdAuto();
            downX = x;
            downY = lastY = y;
            gesture.begin(x, y);
            if (flow != null) {
                velocity = VelocityTracker.obtain();
                velocity.addMovement(e);
            }
            return true;
        }
        if (!held) return true;
        if (action == MotionEvent.ACTION_POINTER_DOWN) multiTouch = true;
        if (multiTouch && action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) return true;
        if (multiTouch || action == MotionEvent.ACTION_CANCEL) {
            stopMotion();
            saveProgress();
            host.syncAuto();
            return true;
        }
        if (velocity != null) velocity.addMovement(e);
        if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            gesture.move(x, y);
            if (flow != null) dragTo(x, y);
        }
        if (action != MotionEvent.ACTION_UP) return true;
        held = false;
        if (dragging) {
            velocity.computeCurrentVelocity(1000, maxSpeed);
            int speed = Math.round(-velocity.getYVelocity());
            if (Math.abs(speed) >= minSpeed) {
                scrollY = 0;
                scroller.fling(0, 0, 0, speed, 0, 0, Integer.MIN_VALUE, Integer.MAX_VALUE);
                postInvalidateOnAnimation();
            }
            saveProgress();
        } else {
            switch (gesture.finish(x, y, flow == null ? ui.swipeMode : PageGesture.Mode.HORIZONTAL)) {
                case UP:    turn(1, true); break;
                case DOWN:  turn(-1, true); break;
                case LEFT:  turn(1, false); break;
                case RIGHT: turn(-1, false); break;
                case TAP:
                    if (interrupted) break;
                    if (x < getWidth() * .3f) turn(-1);
                    else if (x > getWidth() * .7f) turn(1);
                    else performClick();
                    break;
                case IGNORE: break;
            }
        }
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
        host.syncAuto();
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        if (ready() && !host.interceptTap()) host.centerTap();
        return true;
    }
}
