package cn.moye.reader;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** The only file access outside the sandbox is via a user-selected content URI. */
public final class MainActivity extends Activity {
    private static final int GREEN = 0xff17624e, INK = 0xff222b28, MUTED = 0xff5b6c63, BG = 0xfff8f6f0;
    private static final int PICK = 40;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private final ArrayList<Entry> books = new ArrayList<>();
    private final ArrayList<Entry> visible = new ArrayList<>();
    private LinearLayout bar, column;
    private FrameLayout content;
    private EditText search;
    private ListView list;
    private Entry latest;
    private TextView count;
    private AlertDialog busy;
    private String pendingId;
    private boolean resumed;
    private int scroll;

    private static final class Entry {
        String id, title, format, chapter;
        int percent;
        long added, opened;
        boolean damaged;
        long sortTime() { return Math.max(added, opened); }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 26) {
            getWindow().setNavigationBarColor(BG);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        column = box(false);
        column.setBackgroundColor(BG);
        bar = box(true);
        content = new FrameLayout(this);
        column.addView(bar, MATCH_PARENT, dp(76));
        column.addView(content, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        setContentView(column);
        header(false);
        if (state == null) incoming(getIntent());
    }

    @Override public void onResume() {
        super.onResume();
        resumed = true;
        if (pendingId != null) { open(pendingId); return; }
        refresh();
    }
    @Override public void onPause() {
        resumed = false;
        if (list != null) scroll = list.getFirstVisiblePosition();
        super.onPause();
    }
    @Override public void onBackPressed() {
        if (search != null) header(false);
        else super.onBackPressed();
    }
    private SharedPreferences progress(String id) { return getSharedPreferences("book_" + id, MODE_PRIVATE); }

    private void refresh() {
        WORK.execute(() -> {
            ArrayList<Entry> items = new ArrayList<>();
            File[] files = getFilesDir().listFiles();
            if (files != null) for (File f : files) {
                // Imports and this refresh share a single worker. No import can be active here.
                Importer.cleanInterruptedImport(f);
                if (!f.getName().matches("[0-9a-f]{64}")) continue;
                Entry entry = new Entry();
                entry.id = f.getName();
                entry.added = f.lastModified();
                SharedPreferences pref = progress(entry.id);
                entry.opened = pref.getLong("opened", 0);
                try {
                    Book b = Book.load(getFilesDir(), entry.id);
                    entry.title = b.title;
                    entry.format = b.format;
                    int pos = pref.getInt("position", 0);
                    entry.percent = pref.getBoolean("finished", false) ? 100 : (int)(100L * pos / b.length);
                    entry.chapter = b.chapters.get(b.chapterAt(pos)).title;
                } catch (IOException bad) {
                    entry.title = "图书数据不完整";
                    entry.damaged = true;
                }
                items.add(entry);
            }
            Collections.sort(items, (a, b) -> Long.compare(b.sortTime(), a.sortTime()));
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                books.clear(); books.addAll(items);
                latest = null;
                for (Entry b : items) if (!b.damaged && b.opened > 0 && (latest == null || b.opened > latest.opened)) latest = b;
                render();
            });
        });
    }

    private void open(String id) {
        if (isDestroyed() || isFinishing()) return;
        pendingId = id;
        if (!resumed) return;
        pendingId = null;
        progress(id).edit().putLong("opened", System.currentTimeMillis()).apply();
        startActivity(new Intent(this, ReaderActivity.class).putExtra("id", id));
    }

    private void header(boolean editing) {
        bar.removeAllViews();
        bar.setPadding(dp(editing ? 5 : 22), dp(4), dp(18), 0);
        if (editing) {
            ShelfArt back = new ShelfArt(this, ShelfArt.BACK);
            back.setContentDescription("关闭搜索");
            back.setOnClickListener(v -> header(false));
            bar.addView(back, dp(48), dp(48));
            search = new EditText(this);
            search.setHint("搜索书名");
            search.setSingleLine();
            search.setTextSize(16);
            search.setPadding(dp(12), 0, dp(12), 0);
            search.setBackground(shape(0xffe8ece4, 13));
            search.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
                public void onTextChanged(CharSequence s,int start,int before,int count) {}
                public void afterTextChanged(Editable s) { scroll = 0; render(); }
            });
            bar.addView(search, new LinearLayout.LayoutParams(0, dp(46), 1));
            search.requestFocus();
            search.post(() -> {
                if (search != null) keyboard().showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
            });
        } else {
            if (search != null) {
                keyboard().hideSoftInputFromWindow(column.getWindowToken(), 0);
                search = null;
                scroll = 0;
            }
            TextView name = label("本地书架", 24, INK, true);
            name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                Math.min(name.getTextSize(), dp(25)));
            name.setMinHeight(dp(48));
            name.setContentDescription("本地书架，查看隐私与开源许可");
            name.setOnClickListener(v -> about());
            name.setLetterSpacing(.05f);
            bar.addView(name);
            place(bar, new ShelfArt(this, ShelfArt.MARK), 20, 20, 5, 1);
            bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            ShelfArt find = new ShelfArt(this, ShelfArt.SEARCH);
            find.setContentDescription("搜索书架");
            find.setOnClickListener(v -> header(true));
            bar.addView(find, dp(48), dp(48));
            TextView plus = action("＋ 导入", 15, false);
            plus.setOnClickListener(v -> menu());
            place(bar, plus, 88, 44, 6, 0);
        }
        if (content.getChildCount() > 0) render();
    }

    private void render() {
        content.removeAllViews();
        list = null;
        String key = search == null ? "" : search.getText().toString().trim().toLowerCase(Locale.ROOT);
        visible.clear();
        for (Entry b : books) if (b.title.toLowerCase(Locale.ROOT).contains(key)) visible.add(b);
        if (visible.isEmpty()) {
            if (search == null) empty();
            else content.addView(label(books.isEmpty() ? "书架里还没有书" : "没有找到这本书", 16, MUTED, false),
                new FrameLayout.LayoutParams(WRAP_CONTENT, dp(132), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            return;
        }
        list = new ListView(this);
        list.setDivider(null); list.setVerticalScrollBarEnabled(false);
        list.setPadding(dp(20), 0, dp(20), dp(24));
        list.setClipToPadding(false);
        LinearLayout head = box(false);
        if (latest != null && search == null) head.addView(banner(latest), MATCH_PARENT, WRAP_CONTENT);
        LinearLayout line = box(true);
        line.addView(label(search == null ? "全部图书" : "搜索结果", 20, INK, true));
        count = label(String.valueOf(visible.size()), 14, MUTED, true);
        place(line, count, -2, -2, 8, 2);
        line.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        line.addView(label("最近阅读", 13, MUTED, false));
        place(head, line, -1, 48, 0, search == null && latest != null ? 16 : 0);
        list.addHeaderView(head, null, false);
        list.setAdapter(new BaseAdapter() {
            public int getCount() { return visible.size(); }
            public Entry getItem(int i) { return visible.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) { return row(getItem(i)); }
        });
        content.addView(list, MATCH_PARENT, MATCH_PARENT);
        if (scroll > 0) list.setSelection(Math.min(scroll, visible.size()));
    }

    private void empty() {
        ScrollView viewport = new ScrollView(this);
        viewport.setFillViewport(true);
        LinearLayout body = box(false);
        body.setGravity(Gravity.CENTER);
        body.setPadding(dp(12), dp(14), dp(12), dp(76));
        body.addView(new ShelfArt(this, ShelfArt.EMPTY), dp(230), dp(155));
        place(body, label("从手机里选一本书", 22, INK, true), -2, -2, 0, 20);
        place(body, label("支持 TXT、EPUB，离线也能读", 14, MUTED, false), -2, -2, 0, 9);
        TextView importBook = action("导入本地书", 17, true);
        importBook.setOnClickListener(v -> pick());
        place(body, importBook, 222, 54, 0, 32);
        TextView sample = label("试读《翻页练习》 ›", 15, GREEN, false);
        sample.setGravity(Gravity.CENTER);
        sample.setOnClickListener(v -> sample());
        place(body, sample, 222, 52, 0, 7);
        viewport.addView(body, MATCH_PARENT, WRAP_CONTENT);
        content.addView(viewport, MATCH_PARENT, MATCH_PARENT);
    }

    private View banner(Entry b) {
        FrameLayout card = new FrameLayout(this);
        card.addView(new ShelfArt(this, ShelfArt.LANDSCAPE), MATCH_PARENT, MATCH_PARENT);
        LinearLayout row = box(true);
        row.setPadding(dp(18), dp(18), dp(18), dp(18));
        row.addView(new ShelfArt(this, ShelfArt.COVER, b.title), dp(75), dp(106));
        LinearLayout right = box(false);
        right.addView(label("继续阅读   ›", 13, 0xffcae8d8, true));
        place(right, label(b.title, 21, Color.WHITE, true), -1, -2, 0, 5);
        place(right, label(b.chapter, 13, 0xffdeece4, false), -1, -2, 0, 4);
        LinearLayout meter = box(true);
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setProgressTintList(ColorStateList.valueOf(0xffffd89a));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0x44ffffff));
        bar.setProgress(b.percent);
        meter.addView(bar, new LinearLayout.LayoutParams(0, dp(8), 1));
        place(meter, label(b.percent + "%", 12, Color.WHITE, false), -2, -2, 9, 0);
        place(right, meter, -1, -2, 0, 11);
        LinearLayout.LayoutParams info = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        info.leftMargin = dp(18);
        row.addView(right, info);
        card.addView(row, MATCH_PARENT, WRAP_CONTENT);
        card.setOnClickListener(v -> open(b.id));
        return card;
    }

    private View row(Entry b) {
        LinearLayout row = box(true);
        row.setPadding(0, dp(10), 0, dp(12));
        row.addView(new ShelfArt(this, ShelfArt.COVER, b.title), dp(56), dp(78));
        LinearLayout text = box(false);
        TextView title = label(b.title, 17, INK, true);
        title.setSingleLine(false); title.setMaxLines(2);
        text.addView(title);
        String status = b.opened == 0 ? "未读" : b.percent == 100 ? "已读完" : b.percent + "%  ·  " + b.chapter;
        place(text, label(b.damaged ? "请移除后重新导入" : b.format + "  ·  " + status, 13, MUTED, false), -1, -2, 0, 8);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        lp.leftMargin = dp(16);
        row.addView(text, lp);
        ShelfArt more = new ShelfArt(this, ShelfArt.MORE);
        more.setContentDescription("管理《" + b.title + "》");
        more.setOnClickListener(v -> remove(b));
        row.addView(more, dp(48), dp(48));
        row.setOnClickListener(v -> { if (b.damaged) remove(b); else open(b.id); });
        row.setOnLongClickListener(v -> { remove(b); return true; });
        return row;
    }

    private void remove(Entry b) {
        new AlertDialog.Builder(this).setTitle("从书架移除《" + b.title + "》？")
            .setMessage("本书的进度和书签会一起清除，手机里的原文件会保留。")
            .setNegativeButton("取消", null).setPositiveButton("移除", (d,w) -> {
                if (Importer.deleteBook(new File(getFilesDir(), b.id))) {
                    progress(b.id).edit().clear().apply();
                    scroll = 0;
                } else toast("移除失败，请重试");
                refresh();
            }).show().getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(0xffaf503a);
    }

    private void menu() {
        new AlertDialog.Builder(this).setTitle("添加到书架")
            .setItems(new String[]{"选择本地文件  ·  TXT / EPUB", "粘贴文本", "试读《翻页练习》", "在卓易通里找不到书？", "隐私与开源许可"},
            (dialog, which) -> {
                switch (which) {
                    case 0: pick(); break;
                    case 1: paste(""); break;
                    case 2: sample(); break;
                    case 4: about(); break;
                    default: info("在卓易通里导入", "先将小说存入手机的 Download 文件夹。选择本地文件时，在左侧菜单找到「我的设备（鸿蒙）」或 MyHarmonyDevice，进入 Download 选书。\n\n也可以用卓易通的文件互传，或选择「粘贴文本」。");
                }
            }).show();
    }

    private void paste(String initial) {
        LinearLayout form = box(false);
        form.setPadding(dp(20), dp(12), dp(20), 0);
        EditText title = new EditText(this);
        title.setSingleLine(); title.setHint("书名（可选）");
        title.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        EditText body = new EditText(this);
        body.setGravity(Gravity.TOP | Gravity.START);
        body.setHint("长按粘贴小说正文"); body.setMinLines(4); body.setMaxLines(9);
        body.setText(initial);
        form.addView(title); form.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("粘贴文本").setView(form)
            .setNegativeButton("取消", null).setPositiveButton("加入书架", null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = body.getText().toString();
            if (Importer.clean(text).isEmpty()) { body.setError("请填写正文"); return; }
            String name = Importer.clean(title.getText().toString());
            dialog.dismiss();
            load((name.isEmpty() ? "我的摘录" : name) + ".txt", null, text);
        });
    }

    private void pick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_LOCAL_ONLY, true);
        try { startActivityForResult(i, PICK); }
        catch (ActivityNotFoundException e) {
            try { startActivityForResult(i.setAction(Intent.ACTION_GET_CONTENT), PICK); }
            catch (ActivityNotFoundException ignored) {
                info("找不到文件选择器", "请用文件管理器将小说分享给本地翻页阅读器，或点右上角「导入」粘贴文本。");
            }
        }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == PICK && result == RESULT_OK && data != null && data.getData() != null)
            load(null, data.getData(), null);
    }

    private void incoming(Intent i) {
        boolean send = Intent.ACTION_SEND.equals(i.getAction());
        if (!send && !Intent.ACTION_VIEW.equals(i.getAction())) return;
        Object item = send ? i.getParcelableExtra(Intent.EXTRA_STREAM) : i.getData();
        if (item instanceof Uri && "content".equals(((Uri)item).getScheme())) {
            new AlertDialog.Builder(this).setTitle("将文件加入本地书架？")
                .setMessage("仅在本机保存阅读副本。").setNegativeButton("取消", null)
                .setPositiveButton("导入", (d,w) -> load(null, (Uri)item, null)).show();
        } else if (send && i.hasExtra(Intent.EXTRA_TEXT)) {
            CharSequence value = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (value != null) paste(value.toString());
        } else toast("请从书架选择本地文件");
    }

    private String displayName(Uri uri) {
        ContentResolver resolver = getContentResolver();
        String name = uri.getLastPathSegment();
        try (Cursor c = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) name = c.getString(0);
        } catch (RuntimeException ignored) { }
        if (name == null) name = "未命名";
        name = name.substring(name.lastIndexOf('/') + 1);
        if (!name.contains(".")) {
            String type = resolver.getType(uri);
            if ("application/epub+zip".equals(type)) name += ".epub";
            else if ("text/plain".equals(type)) name += ".txt";
        }
        return name;
    }

    private void sample() { load("翻页练习.txt", null, null); }

    private void about() {
        String[] titles = {"隐私说明", "开源许可 · Apache 2.0", "署名与内容来源"};
        String[] assets = {"PRIVACY.txt", "LICENSE.txt", "NOTICE.txt"};
        new AlertDialog.Builder(this).setTitle("本地翻页阅读器")
            .setItems(titles, (dialog, which) -> {
                try (BufferedReader in = new BufferedReader(new InputStreamReader(
                        getAssets().open(assets[which]), StandardCharsets.UTF_8))) {
                    StringBuilder text = new StringBuilder();
                    for (String line; (line = in.readLine()) != null;) text.append(line).append('\n');
                    info(titles[which], text.toString());
                } catch (IOException e) {
                    toast("无法打开随包说明");
                }
            }).setNegativeButton("关闭", null).show();
    }

    private void load(String filename, Uri uri, String pasted) {
        if (busy != null) return;
        busy = new AlertDialog.Builder(this).setMessage("正在导入…").setCancelable(false).show();
        WORK.execute(() -> {
            try {
                if (uri != null && !"content".equals(uri.getScheme())) throw new IOException("请选择本机文件");
                String name = uri == null ? filename : displayName(uri);
                try (InputStream input = uri != null ? getContentResolver().openInputStream(uri)
                        : pasted != null ? new ByteArrayInputStream(pasted.getBytes(StandardCharsets.UTF_8))
                        : getAssets().open("sample.txt")) {
                    if (input == null) throw new IOException("无法打开文件");
                    Book book = Importer.importBook(getFilesDir(), name, input);
                    runOnUiThread(() -> {
                        if (isDestroyed() || isFinishing()) return;
                        dismissBusy();
                        if (search != null) header(false);
                        scroll = 0;
                        for (Entry b : books) if (b.id.equals(book.id)) { toast("已在书架，继续上次阅读"); break; }
                        open(book.id);
                    });
                }
            } catch (IOException | RuntimeException e) {
                String reason = e.getMessage();
                String msg = e instanceof IOException && reason != null && reason.matches("(?s).*[\u4e00-\u9fff].*")
                    ? reason : "请检查文件权限、编码或存储空间。仅支持 TXT 与无加密的文字 EPUB。";
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    dismissBusy();
                    info("导入失败", msg);
                });
            }
        });
    }

    private void dismissBusy() {
        if (busy != null) busy.dismiss();
        busy = null;
    }
    @Override protected void onDestroy() {
        dismissBusy();
        super.onDestroy();
    }
    private void info(String title, String msg) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("知道了", null).show();
    }
    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }
    private InputMethodManager keyboard() { return (InputMethodManager)getSystemService(INPUT_METHOD_SERVICE); }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private void place(LinearLayout parent, View child, int w, int h, int l, int t) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w > 0 ? dp(w) : w, h > 0 ? dp(h) : h);
        lp.leftMargin = dp(l); lp.topMargin = dp(t);
        parent.addView(child, lp);
    }
    private LinearLayout box(boolean horizontal) {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        view.setGravity(horizontal ? Gravity.CENTER_VERTICAL : Gravity.START);
        return view;
    }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius));
        return d;
    }
    private TextView label(String text, int sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(text); v.setTextColor(color); v.setTextSize(sp);
        v.setSingleLine(); v.setEllipsize(TextUtils.TruncateAt.END); v.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }
    private TextView action(String text, int size, boolean primary) {
        TextView v = label(text, size, primary ? Color.WHITE : GREEN, true);
        v.setGravity(Gravity.CENTER);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x3378b99d),
            shape(primary ? GREEN : 0xffe1ece3, 30), null));
        return v;
    }
}
