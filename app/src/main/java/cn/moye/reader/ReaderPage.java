package cn.moye.reader;

import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import android.text.*;
import android.text.style.*;
import android.view.*;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;

/** Reflow a single chapter, with page boundaries at complete lines. */
final class ReaderPage extends View {
    private final ReaderActivity host;
    private final Book book;
    private final ReaderTheme ui;
    private final SharedPreferences progress;
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private Page current, previous;
    private int anchor, direction, matchStart = -1, matchEnd;
    private long slideStart, timerStart;
    private final PageGesture gesture;
    private boolean verticalSlide;
    private final Runnable refresh = this::invalidate;
    private final java.text.DateFormat clock;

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
            int y = h - Math.min(ui.dp(16), h / 12);
            small.setColor(ui.muted());
            small.setTextAlign(Paint.Align.LEFT);
            String header = chapter.heading.toString();
            if (number == 0 && chapter.raw.startsWith(book.chapters.get(chapter.index).title)) {
                header = TextUtils.ellipsize(book.title, small, Math.max(1, w - 2 * left - ui.dp(24)),
                    TextUtils.TruncateAt.END).toString();
            }
            canvas.drawText(header, left, top * .55f, small);
            canvas.drawText(time, left, y, small);
            small.setTextAlign(Paint.Align.CENTER);
            canvas.drawText((number + 1) + " / " + count(), w * .5f, y, small);
            small.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(percent() + "%", w - left, y, small);
            if (host.markOnPage(start(), end()) >= 0) {
                small.setColor(ui.stamp());
                Path ribbon = new Path();
                int right = w - left;
                ribbon.moveTo(right - ui.dp(12), 0); ribbon.lineTo(right, 0);
                ribbon.lineTo(right, ui.dp(24)); ribbon.lineTo(right - ui.dp(6), ui.dp(19));
                ribbon.lineTo(right - ui.dp(12), ui.dp(24)); ribbon.close();
                canvas.drawPath(ribbon, small);
            }
            int dy = chapter.text.getLineTop(chapter.lines[number]);
            int bottom = chapter.text.getLineBottom(chapter.lines[number + 1] - 1);
            canvas.translate(left, top - dy);
            canvas.clipRect(0, dy, chapter.text.getWidth(), bottom);
            chapter.text.draw(canvas);
            canvas.restore();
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
        setFocusable(true);
        setClickable(true);
    }

    boolean ready() { return current != null; }
    int start() { return current.start(); }
    int end() { return current.end(); }
    int chapter() { return current.chapter.index; }
    boolean last() { return current.last(); }
    int percent() { return current.percent(); }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        if (w > 0 && h > 0) reflow();
    }

    void reflow() {
        open(anchor, true, 0);
    }

    void jump(int position) {
        matchStart = -1;
        open(position, true, 0);
    }

    void showMatch(int position, int length) {
        matchStart = position;
        matchEnd = position + length;
        open(position, true, 0);
    }

    boolean turn(int by) {
        return turn(by, ui.swipeMode == PageGesture.Mode.VERTICAL);
    }

    private boolean turn(int by, boolean vertical) {
        if (!ready()) return false;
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
        progress.edit().putInt("position", anchor).putBoolean("finished", last()).apply();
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
        String time = clock.format(new java.util.Date());
        if (previous != null && now - slideStart < 160) {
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
            postDelayed(refresh, 60000 - System.currentTimeMillis() % 60000);
        }
    }

    @Override protected void onDetachedFromWindow() {
        gesture.cancel();
        removeCallbacks(refresh);
        super.onDetachedFromWindow();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!ready()) return true;
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (host.interceptTap()) gesture.cancel();
                else gesture.begin(x, y);
                break;
            case MotionEvent.ACTION_MOVE:
                gesture.move(x, y);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                gesture.cancel();
                break;
            case MotionEvent.ACTION_UP:
                switch (gesture.finish(x, y, ui.swipeMode)) {
                    case UP:    turn(1, true); break;
                    case DOWN:  turn(-1, true); break;
                    case LEFT:  turn(1, false); break;
                    case RIGHT: turn(-1, false); break;
                    case TAP:
                        if (x < getWidth() * .3f) turn(-1);
                        else if (x > getWidth() * .7f) turn(1);
                        else performClick();
                        break;
                    case IGNORE: break;
                }
                break;
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        if (ready() && !host.interceptTap()) host.menu();
        return true;
    }
}
