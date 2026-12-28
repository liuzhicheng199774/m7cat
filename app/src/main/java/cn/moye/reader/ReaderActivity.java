package cn.moye.reader;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.IOException;
import java.util.*;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** One activity owns the page, all transient panels and a single automatic-turn timer. */
public final class ReaderActivity extends Activity {
    private enum Layer { PAGE, MENU, SETTINGS, LIST, SEARCH, PAUSED }
    private Layer layer = Layer.PAGE;
    private final Handler main = new Handler(Looper.getMainLooper());
    final TreeSet<Integer> marks = new TreeSet<>();
    private final Runnable next = this::tick;
    private SharedPreferences progress;
    private FrameLayout root;
    private Toast toast;
    private boolean enabledAuto, running, resumed;
    private long lastFrame;
    private ReaderLibrary library;
    Book book;
    ReaderPage page;
    ReaderTheme ui;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            book = Book.load(getFilesDir(), getIntent().getStringExtra("id"));
        } catch (IOException e) {
            hint("未能打开这本书，请重新导入");
            finish();
            return;
        }

        progress = getSharedPreferences("book_" + book.id, MODE_PRIVATE);
        for (String s : progress.getStringSet("marks", Collections.emptySet())) {
            marks.add(Integer.valueOf(s));
        }
        enabledAuto = progress.getBoolean("automatic", false);
        ui = new ReaderTheme(this);
        root = new FrameLayout(this);
        page = new ReaderPage(this, ui, book, progress);
        root.addView(page, MATCH_PARENT, MATCH_PARENT);
        setContentView(root);
        library = new ReaderLibrary(this);
        brightness();
        immersive();
        SharedPreferences prefs = getSharedPreferences("reader", MODE_PRIVATE);
        if (!prefs.getBoolean("scrollIntro", false)) {
            hint("上下滑动连续阅读，轻点中间打开菜单");
            prefs.edit().putBoolean("scrollIntro", true).apply();
        }
    }

    private void immersive() {
        if (ui == null) return;
        getWindow().setNavigationBarColor(ui.bg());
        getWindow().setStatusBarColor(ui.bg());
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (page == null) return;
        if (focused) {
            immersive();
            syncAuto();
        } else suspendReading();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        syncAuto();
    }

    private void suspendReading() {
        if (page == null) return;
        holdAuto();
        page.stopMotion();
        page.saveProgress();
    }

    @Override protected void onPause() {
        resumed = false;
        suspendReading();
        super.onPause();
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (library != null) library.cancel();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (layer == Layer.PAUSED || layer == Layer.MENU) close();
        else if (layer != Layer.PAGE) menu();
        else super.onBackPressed();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (ui != null && ui.volume && layer == Layer.PAGE && page.ready() &&
                (key == KeyEvent.KEYCODE_VOLUME_DOWN || key == KeyEvent.KEYCODE_VOLUME_UP)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                holdAuto();
                page.turn(key == KeyEvent.KEYCODE_VOLUME_DOWN ? 1 : -1);
                syncAuto();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    void hint(String text) {
        if (toast != null) toast.cancel();
        toast = Toast.makeText(this, text, Toast.LENGTH_SHORT);
        toast.show();
    }

    void centerTap() {
        if (enabledAuto) autoControls();
        else menu();
    }

    boolean interceptTap() {
        if (layer != Layer.PAGE) {
            close();
            return true;
        }
        return false;
    }

    void hideKeyboard() {
        InputMethodManager keyboard = (InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
        keyboard.hideSoftInputFromWindow(root.getWindowToken(), 0);
        immersive();
    }

    private void switchTo(Layer target) {
        holdAuto();
        page.stopMotion();
        if (layer == Layer.SEARCH) {
            library.cancel();
            hideKeyboard();
        }
        layer = target;
        root.removeViews(1, root.getChildCount() - 1);
    }

    void close() {
        switchTo(Layer.PAGE);
        syncAuto();
    }

    int markOnPage(int start, int end) {
        Integer mark = marks.ceiling(start);
        return mark != null && mark < end ? mark : -1;
    }

    private void toggleMark() {
        int mark = markOnPage(page.start(), page.end());
        if (mark >= 0) {
            marks.remove(mark);
            hint("已移除书签");
        } else {
            marks.add(page.start());
            hint("已添加书签");
        }
        HashSet<String> saved = new HashSet<>();
        for (Integer pos : marks) saved.add(Integer.toString(pos));
        progress.edit().putStringSet("marks", saved).apply();
        page.invalidate();
        menu();
    }

    LinearLayout row() {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        return line;
    }

    LinearLayout column() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    void flex(LinearLayout line, View child) {
        line.addView(child, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
    }

    void divider(LinearLayout box) {
        View rule = new View(this);
        rule.setBackgroundColor(ui.border());
        box.addView(rule, MATCH_PARENT, Math.max(1, ui.dp(.7f)));
    }

    private void panel(View view, int gravity, int height) {
        view.setClickable(true);
        view.setElevation(ui.dp(6));
        GradientDrawable background = ui.round(ui.sheet(), 0);
        if (gravity == Gravity.BOTTOM) {
            float r = ui.dp(18);
            background.setCornerRadii(new float[]{r,r, r,r, 0,0, 0,0});
        }
        view.setBackground(background);
        root.addView(view, new FrameLayout.LayoutParams(MATCH_PARENT, height, gravity));
    }

    void libraryPanel(View view) {
        panel(view, Gravity.BOTTOM, Math.round(root.getHeight() * .82f));
    }

    private interface Adjustment { void change(int value); }

    private SeekBar slider(int value, int max, Adjustment adjust, Runnable release) {
        SeekBar s = new SeekBar(this);
        s.setMax(max);
        s.setProgress(value);
        s.setMinimumHeight(ui.dp(48));
        s.setThumbTintList(ColorStateList.valueOf(ui.primary()));
        s.setProgressTintList(ColorStateList.valueOf(ui.primary()));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(ui.border()));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            boolean dragging;
            @Override public void onStartTrackingTouch(SeekBar bar) { dragging = true; }
            @Override public void onProgressChanged(SeekBar bar, int v, boolean fromUser) {
                if (fromUser) {
                    adjust.change(v);
                    if (!dragging && release != null) release.run();
                }
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                if (release != null) release.run();
            }
        });
        return s;
    }

    void menu() {
        switchTo(Layer.MENU);
        LinearLayout header = row();
        header.setPadding(ui.dp(4), ui.dp(4), ui.dp(6), ui.dp(4));
        header.addView(ui.icon("返回书架", "back", ui.ink(), this::finish));
        TextView title = ui.label(book.title, 16, ui.ink());
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        flex(header, title);
        header.addView(ui.icon("搜索正文", "search", ui.ink(), () -> {
            switchTo(Layer.SEARCH);
            library.search();
        }));
        boolean marked = markOnPage(page.start(), page.end()) >= 0;
        header.addView(ui.icon(marked ? "移除书签" : "添加书签", marked ? "marked" : "mark",
            marked ? ui.stamp() : ui.ink(), this::toggleMark));
        panel(header, Gravity.TOP, WRAP_CONTENT);

        LinearLayout box = column();
        box.setPadding(ui.dp(14), ui.dp(7), ui.dp(14), ui.dp(10));
        LinearLayout jumps = row();
        int chapter = page.chapter();
        TextView prev = ui.button("上一章", () -> jumpChapter(chapter - 1));
        TextView next = ui.button("下一章", () -> jumpChapter(chapter + 1));
        enabled(prev, chapter > 0);
        enabled(next, chapter < book.chapters.size() - 1);
        TextView percent = ui.label(page.percent() + "%", 13, ui.primary());
        int[] dest = {page.start()};
        SeekBar seek = slider(page.percent() * 10, 1000, value -> {
            dest[0] = (int)((book.length - 1L) * value / 1000L);
            percent.setText(value / 10 + "%");
        }, () -> {
            page.jump(dest[0]);
            menu();
        });
        seek.setContentDescription("全书进度");
        jumps.addView(prev);
        flex(jumps, seek);
        jumps.addView(percent, ui.dp(46), WRAP_CONTENT);
        jumps.addView(next);
        box.addView(jumps);
        divider(box);

        LinearLayout tools = row();
        flex(tools, ui.tool("目录", "list", () -> {
            switchTo(Layer.LIST);
            library.browse();
        }));
        flex(tools, ui.tool(ui.night ? "日间" : "夜间", ui.night ? "sun" : "moon", () -> {
            ui.night = !ui.night;
            updatePage();
            menu();
        }));
        flex(tools, ui.tool(enabledAuto ? "自动调速" : "自动翻页", "play",
            enabledAuto ? this::autoControls : this::startAuto));
        flex(tools, ui.tool("设置", "settings", () -> settings(0)));
        box.addView(tools);
        panel(box, Gravity.BOTTOM, WRAP_CONTENT);
    }

    private void jumpChapter(int index) {
        page.jump(book.chapters.get(index).start);
        menu();
    }

    private static void enabled(View view, boolean active) {
        view.setEnabled(active);
        view.setAlpha(active ? 1f : .38f);
    }

    private void updatePage() {
        ui.save();
        page.reflow();
        immersive();
    }

    private void brightness() {
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.screenBrightness = ui.light < 0 ? -1 : .05f + .95f * ui.light / 100f;
        getWindow().setAttributes(p);
    }

    private TextView choice(String name, boolean selected, Runnable action) {
        TextView v = ui.button(name, action);
        v.setTextColor(selected ? ui.contrast() : ui.muted());
        if (selected) ui.touch(v, ui.round(ui.primary(), 12), action);
        v.setSelected(selected);
        return v;
    }

    private LinearLayout labeled(LinearLayout parent, String label) {
        LinearLayout row = row();
        row.setPadding(0, ui.dp(3), 0, ui.dp(3));
        TextView t = ui.label(label, 14, ui.ink());
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        row.addView(t, ui.dp(58), ui.dp(48));
        parent.addView(row);
        return row;
    }

    private void choices(LinearLayout box, String title, String[] options, int active,
                         Adjustment action, Runnable refresh) {
        LinearLayout group = labeled(box, title);
        for (int n = 0; n < options.length; n++) {
            int mode = n;
            flex(group, choice(options[n], active == n, () -> {
                action.change(mode);
                refresh.run();
            }));
        }
    }

    private void settings(int scrollTo) {
        switchTo(Layer.SETTINGS);
        LinearLayout body = column();
        body.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(12));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        Runnable refresh = () -> {
            updatePage();
            settings(scroll.getScrollY());
        };
        LinearLayout header = row();
        TextView caption = ui.label("阅读设置", 17, ui.ink());
        caption.setTypeface(Typeface.DEFAULT_BOLD);
        caption.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        flex(header, caption);
        TextView done = ui.button("完成", this::close);
        done.setTextColor(ui.primary());
        header.addView(done);
        body.addView(header);
        divider(body);

        choices(body, "阅读", new String[]{"连续滚动", "整页翻动"}, ui.continuous ? 0 : 1,
            v -> ui.continuous = v == 0, refresh);
        LinearLayout font = labeled(body, "字号");
        TextView minus = ui.button("A −", () -> { ui.font--; refresh.run(); });
        TextView plus = ui.button("A ＋", () -> { ui.font++; refresh.run(); });
        enabled(minus, ui.font > 14);
        enabled(plus, ui.font < 32);
        minus.setContentDescription("减小字号");
        plus.setContentDescription("增大字号");
        flex(font, minus);
        flex(font, ui.label(String.valueOf(ui.font), 16, ui.primary()));
        flex(font, plus);
        choices(body, "行距", new String[]{"紧凑", "标准", "宽松"}, ui.line, v -> ui.line = v, refresh);
        choices(body, "边距", new String[]{"窄", "标准", "宽"}, ui.margin, v -> ui.margin = v, refresh);

        LinearLayout paper = labeled(body, "纸色");
        String[] names = {"白纸", "米纸", "浅绿", "夜间"};
        for (int i = 0; i < names.length; i++) {
            int index = i;
            boolean selected = ui.palette() == i;
            TextView option = ui.label(selected ? "✓" : names[i], selected ? 20 : 12,
                i == 3 ? 0xFFFAFAFA : 0xFF253A30);
            option.setSelected(selected);
            option.setContentDescription(names[i]);
            GradientDrawable style = ui.round(ReaderTheme.PAPERS[i], 11);
            style.setStroke(ui.dp(selected ? 2 : 1), selected ? ui.primary() : ui.border());
            ui.touch(option, new InsetDrawable(style, ui.dp(2)), () -> {
                ui.night = index == 3;
                if (!ui.night) ui.paper = index;
                refresh.run();
            });
            option.setMinHeight(ui.dp(48));
            flex(paper, option);
        }
        divider(body);
        LinearLayout light = labeled(body, "亮度");
        TextView follow = choice("随系统", ui.light < 0, () -> {
            ui.light = -1;
            brightness();
            refresh.run();
        });
        SeekBar brightness = slider(ui.light < 0 ? 50 : ui.light, 100, value -> {
            ui.light = value;
            brightness();
            ui.save();
            follow.setTextColor(ui.muted());
            follow.setBackground(null);
            follow.setSelected(false);
        }, null);
        brightness.setContentDescription("阅读亮度");
        flex(light, brightness);
        light.addView(follow, ui.dp(65), WRAP_CONTENT);
        if (!ui.continuous) {
            choices(body, "手势", new String[]{"上下左右", "仅左右", "仅上下"}, ui.swipeMode.ordinal(),
                v -> ui.swipeMode = PageGesture.Mode.values()[v], refresh);
            choices(body, "动效", new String[]{"无动画", "滑动"}, ui.slide ? 1 : 0, v -> ui.slide = v == 1, refresh);
        }
        choices(body, "音量键", new String[]{"系统音量", "翻页"}, ui.volume ? 1 : 0, v -> ui.volume = v == 1, refresh);
        panel(scroll, Gravity.BOTTOM, Math.min(ui.dp(511), root.getHeight() * 65 / 100));
        scroll.post(() -> scroll.scrollTo(0, scrollTo));
    }

    // The user's choice survives all temporary holds, including the book's end.
    boolean autoEnabled() { return enabledAuto; }

    void holdAuto() {
        if (!running) return;
        running = false;
        main.removeCallbacks(next);
        page.removeCallbacks(next);
        page.setKeepScreenOn(false);
        page.setTimer(0);
    }

    private boolean canAdvance() {
        return enabledAuto && resumed && hasWindowFocus() && !isFinishing()
            && layer == Layer.PAGE && page != null && page.ready() && !page.moving() && !page.last();
    }

    void syncAuto() {
        if (!canAdvance()) {
            holdAuto();
            return;
        }
        if (running) return;
        running = true;
        page.setKeepScreenOn(true);
        lastFrame = SystemClock.uptimeMillis();
        if (ui.continuous) {
            page.postOnAnimation(next);
        } else {
            page.setTimer(lastFrame);
            main.postAtTime(next, lastFrame + ui.seconds * 1000L);
        }
    }

    private void setAutomatic(boolean enabled) {
        enabledAuto = enabled;
        progress.edit().putBoolean("automatic", enabled).apply();
        close();
        page.invalidate();
    }

    private void startAuto() {
        setAutomatic(true);
        hint(page.last() ? "已到书末，往回翻后将自动继续" : speedLabel() + "，点中间调速或退出");
    }

    private void tick() {
        if (!running) return;
        if (!canAdvance()) {
            holdAuto();
            return;
        }
        if (ui.continuous) {
            long now = SystemClock.uptimeMillis();
            // Cap catch-up after a slow frame. Never jump forward after a suspension.
            page.autoScroll(Math.min(100L, now - lastFrame));
            lastFrame = now;
            if (!page.last()) {
                page.postOnAnimation(next);
                return;
            }
        } else {
            page.turn(1);
        }
        holdAuto();
        if (page.last()) hint("已到书末，往回翻后将自动继续");
        else syncAuto();
    }

    private String speedLabel() {
        return (ui.continuous ? "每屏 " : "每页 ") + ui.seconds + " 秒";
    }

    private void autoControls() {
        switchTo(Layer.PAUSED);
        LinearLayout box = column();
        box.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(16));
        LinearLayout top = row();
        TextView caption = ui.label(ui.continuous ? "自动滚动 · 暂停中" : "自动翻页 · 暂停中", 16, ui.ink());
        caption.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        caption.setTypeface(Typeface.DEFAULT_BOLD);
        flex(top, caption);
        TextView interval = ui.label(speedLabel(), 14, ui.primary());
        top.addView(interval, WRAP_CONTENT, ui.dp(44));
        box.addView(top);
        LinearLayout speed = row();
        Adjustment change = value -> {
            ui.seconds = value + 3;
            ui.save();
            interval.setText(speedLabel());
        };
        SeekBar seek = slider(60 - ui.seconds, 57, v -> change.change(57 - v), null);
        seek.setContentDescription("自动翻页速度");
        speed.addView(ui.button("慢一点", () -> {
            change.change(Math.min(57, ui.seconds - 2));
            seek.setProgress(60 - ui.seconds);
        }));
        flex(speed, seek);
        speed.addView(ui.button("快一点", () -> {
            change.change(Math.max(0, ui.seconds - 4));
            seek.setProgress(60 - ui.seconds);
        }));
        box.addView(speed);
        LinearLayout actions = row();
        actions.addView(ui.button("退出自动翻页", () -> setAutomatic(false)), ui.dp(108), WRAP_CONTENT);
        flex(actions, ui.button("阅读菜单", this::menu));
        flex(actions, choice("继续", true, this::close));
        box.addView(actions);
        panel(box, Gravity.BOTTOM, WRAP_CONTENT);
    }
}
