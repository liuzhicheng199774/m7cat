package cn.moye.reader;

import android.graphics.Typeface;
import android.text.InputFilter;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.IOException;
import java.util.*;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Directory, local bookmarks, and cancellable full-book text search. */
final class ReaderLibrary {
    private final ReaderActivity host;
    private final Book book;
    private final ReaderTheme ui;
    private Thread worker;

    ReaderLibrary(ReaderActivity host) {
        this.host = host;
        book = host.book;
        ui = host.ui;
    }

    private LinearLayout body() {
        LinearLayout box = host.column();
        box.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), 0);
        return box;
    }

    private void results(LinearLayout container, ListView items) {
        host.divider(container);
        items.setDivider(null);
        items.setClipToPadding(false);
        items.setPadding(0, ui.dp(4), 0, ui.dp(12));
        container.addView(items, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        host.libraryPanel(container);
    }

    void browse() {
        LinearLayout box = body();
        LinearLayout header = host.row();
        TextView toc = ui.button("目录", () -> {});
        TextView bookmarks = ui.button("书签", () -> {});
        TextView close = ui.button("关闭", host::close);
        host.flex(header, toc);
        host.flex(header, bookmarks);
        header.addView(close);
        box.addView(header);
        ListView list = new ListView(host);
        TextView note = ui.label("", 13, ui.muted());
        box.addView(note, MATCH_PARENT, ui.dp(40));
        Runnable chapters = () -> {
            toc.setTextColor(ui.primary());
            toc.setTypeface(Typeface.DEFAULT_BOLD);
            bookmarks.setTextColor(ui.muted());
            bookmarks.setTypeface(Typeface.DEFAULT);
            note.setText("共 " + book.chapters.size() + " 章");
            list.setAdapter(new Items(null, 0));
            list.setSelectionFromTop(host.page.chapter(), ui.dp(48));
        };
        Runnable marks = () -> {
            toc.setTextColor(ui.muted());
            toc.setTypeface(Typeface.DEFAULT);
            bookmarks.setTextColor(ui.primary());
            bookmarks.setTypeface(Typeface.DEFAULT_BOLD);
            note.setText(host.marks.isEmpty() ? "还没有书签，点菜单右上角即可添加" :
                "共 " + host.marks.size() + " 个书签");
            List<Hit> hits = new ArrayList<>();
            for (Integer offset : host.marks) hits.add(new Hit(book.chapterAt(offset), offset, null));
            list.setAdapter(new Items(hits, 0));
        };
        toc.setOnClickListener(v -> chapters.run());
        bookmarks.setOnClickListener(v -> marks.run());
        results(box, list);
        chapters.run();
    }

    private static String sample(String text, int position, int length) {
        int start = Math.max(position - (length == 0 ? 0 : 12), 0);
        int end = Math.min(position + length + 40, text.length());
        if (start > 0 && Character.isLowSurrogate(text.charAt(start))) start--;
        if (end < text.length() && Character.isLowSurrogate(text.charAt(end))) end++;
        return (start > 0 && length > 0 ? "…" : "") +
            text.substring(start, end).replace('\n', ' ').replace('　', ' ').trim();
    }

    private static final class Hit {
        final int chapter, offset;
        String sample;
        Hit(int chapter, int offset, String sample) {
            this.chapter = chapter;
            this.offset = offset;
            this.sample = sample;
        }
    }

    private final class Items extends BaseAdapter {
        private final List<Hit> hits;
        private final int matchLength;

        Items(List<Hit> hits, int matchLength) {
            this.hits = hits;
            this.matchLength = matchLength;
        }
        @Override public int getCount() { return hits == null ? book.chapters.size() : hits.size(); }
        @Override public Hit getItem(int index) {
            return hits == null ? new Hit(index, book.chapters.get(index).start, null) : hits.get(index);
        }
        @Override public long getItemId(int index) { return index; }

        @Override public View getView(int position, View reuse, ViewGroup parent) {
            Hit hit = getItem(position);
            Book.Chapter chapter = book.chapters.get(hit.chapter);
            boolean active = hits == null ? host.page.chapter() == hit.chapter :
                hit.offset >= host.page.start() && hit.offset < host.page.end();
            TextView row = ui.label("", 15, active ? ui.primary() : ui.ink());
            row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            int inset = ui.dp(14);
            row.setPadding(inset, ui.dp(10), inset, ui.dp(10));
            row.setMinHeight(ui.dp(52));
            if (active) row.setTypeface(Typeface.DEFAULT_BOLD);
            String label = (active ? "▏ " : "") + chapter.title;
            if (hits != null) {
                if (hit.sample == null) {
                    try {
                        hit.sample = sample(book.read(hit.chapter), hit.offset - chapter.start, 0);
                    } catch (IOException e) {
                        hit.sample = "无法读取摘录";
                    }
                }
                label += "\n" + hit.sample;
                row.setSingleLine(false);
                row.setMaxLines(3);
                row.setLineSpacing(ui.dp(4), 1);
            }
            row.setText(label);
            ui.touch(row, active ? ui.round(ui.tint(), 10) : null, () -> {
                host.close();
                if (matchLength == 0) host.page.jump(hit.offset);
                else host.page.showMatch(hit.offset, matchLength);
            });
            return row;
        }
    }

    void search() {
        LinearLayout box = body();
        LinearLayout header = host.row();
        EditText query = new EditText(host);
        query.setHint("输入正文关键词");
        query.setTextSize(16);
        query.setTextColor(ui.ink());
        query.setHintTextColor(ui.muted());
        query.setSingleLine();
        query.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        query.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        query.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        query.setMinHeight(ui.dp(48));
        query.setBackground(ui.round(ui.tint(), 12));
        host.flex(header, query);
        TextView note = ui.label("在本书中查找文字", 13, ui.muted());
        ListView list = new ListView(host);
        Runnable go = () -> {
            String keyword = query.getText().toString().trim();
            if (keyword.isEmpty()) {
                host.hint("请输入关键词");
                return;
            }
            host.hideKeyboard();
            cancel();
            note.setText("正在查找…");
            list.setAdapter(null);
            worker = new Thread(() -> find(keyword, note, list), "reader-search");
            worker.start();
        };
        query.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH) {
                go.run();
                return true;
            }
            return false;
        });
        header.addView(ui.button("搜索", go));
        header.addView(ui.button("关闭", host::close));
        box.addView(header);
        box.addView(note, MATCH_PARENT, ui.dp(40));
        results(box, list);
        query.requestFocus();
    }

    private void find(String keyword, TextView note, ListView list) {
        ArrayList<Hit> hits = new ArrayList<>();
        Thread current = Thread.currentThread();
        try {
            for (int i = 0; i < book.chapters.size() && hits.size() < 200; i++) {
                if (current.isInterrupted()) return;
                String text = book.read(i);
                int from = 0;
                while (hits.size() < 200) {
                    int p = text.indexOf(keyword, from);
                    if (p == -1) break;
                    hits.add(new Hit(i, book.chapters.get(i).start + p, sample(text, p, keyword.length())));
                    from = p + keyword.length();
                }
            }
            host.runOnUiThread(() -> {
                if (worker != current) return;
                note.setText(hits.size() >= 200 ? "显示前 200 处匹配" : hits.isEmpty() ?
                    "没有找到匹配的文字" : "找到 " + hits.size() + " 处匹配");
                list.setAdapter(new Items(hits, keyword.length()));
            });
        } catch (IOException e) {
            host.runOnUiThread(() -> {
                if (worker == current) note.setText("无法读取部分章节");
            });
        }
    }

    void cancel() {
        if (worker != null) worker.interrupt();
        worker = null;
    }
}
