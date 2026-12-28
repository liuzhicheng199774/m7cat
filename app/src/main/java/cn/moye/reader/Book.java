package cn.moye.reader;

import java.io.*;
import java.util.ArrayList;
import java.util.List;

/** Offsets count UTF-16 code units, exactly like String and StaticLayout. */
public final class Book {
    public static final class Chapter {
        public final String title;
        public final int start;
        Chapter(String title, int start) { this.title = title; this.start = start; }
    }

    public final String id, title, format;
    public final List<Chapter> chapters = new ArrayList<>();
    public final int length;
    private final File body;

    public static Book load(File root, String id) throws IOException {
        if (id == null || !id.matches("[0-9a-f]{64}")) throw new IOException("无效的图书编号");
        return new Book(new File(root, id));
    }

    private Book(File dir) throws IOException {
        id = dir.getName();
        body = new File(dir, "text");
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(new File(dir, "index"))))) {
            title = in.readUTF();
            format = in.readUTF();
            length = in.readInt();
            int count = in.readInt();
            if (length <= 0 || (long)length * 2 != body.length() || count <= 0 || count > 50000)
                throw new IOException("书籍数据不完整");
            int last = -1;
            for (int i = 0; i < count; i++) {
                Chapter c = new Chapter(in.readUTF(), in.readInt());
                if (c.start <= last || c.start >= length || (i == 0 && c.start != 0)) throw new IOException("目录损坏");
                chapters.add(c);
                last = c.start;
            }
        }
    }

    public int chapterAt(int offset) {
        int low = 0, high = chapters.size();
        while (high - low > 1) {
            int mid = (high + low) >>> 1;
            if (chapters.get(mid).start <= offset) low = mid;
            else high = mid;
        }
        return low;
    }

    public String read(int index) throws IOException {
        int start = chapters.get(index).start;
        int end = index + 1 == chapters.size() ? length : chapters.get(index + 1).start;
        byte[] bytes = new byte[(end - start) * 2];
        try (RandomAccessFile in = new RandomAccessFile(body, "r")) {
            in.seek(2L * start);
            in.readFully(bytes);
        }
        return new String(bytes, "UTF-16BE");
    }
}
