package cn.moye.reader;

import java.io.*;
import java.nio.charset.*;
import java.security.*;
import java.util.*;
import java.util.regex.Pattern;

/** A completed book becomes visible in one rename. No external path is needed after import. */
public final class Importer {
    private static final int LIMIT = 64 * 1024 * 1024;
    private static final int SECTION = 20000;
    private static final Pattern HEADING = Pattern.compile(
        "^(?:第[\\s　]*[0-9０-９零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾廿卅]+[\\s　]*[章回卷节篇部集幕话].*"
        + "|(?:序章|序言|前言|引子|楔子|尾声|后记|番外|终章|大结局)(?:[\\s　：:（(·一二三四五六七八九十0-9].*)?"
        + "|chapter\\s+(?:\\d+|[ivxlcdm]+)\\b.*)$", Pattern.CASE_INSENSITIVE);

    public static Book importBook(File root, String filename, InputStream source) throws IOException {
        String lower = filename.toLowerCase(Locale.ROOT);
        boolean epub = lower.endsWith(".epub");
        if (!epub && !lower.endsWith(".txt")) throw new IOException("请选择 TXT 或 EPUB 文件");
        if (!root.isDirectory() && !root.mkdirs()) throw new IOException("无法创建书架，请检查存储空间");
        File raw = File.createTempFile("import-", ".part", root);
        File temp = new File(root, raw.getName() + ".work");
        try {
            String id = copy(source, raw);
            File dest = new File(root, id);
            if (dest.isDirectory()) {
                try { return Book.load(root, id); }
                catch (IOException damaged) {
                    if (!deleteBook(dest)) throw damaged;
                }
            }
            if (!temp.mkdir()) throw new IOException("无法保存图书，请检查存储空间");
            String title = clean(filename.substring(0, filename.lastIndexOf('.')));
            try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(new File(temp, "text")), "UTF-16BE")) {
                Importer importer = new Importer(writer);
                if (epub) {
                    String metadata = Epub.read(raw, importer);
                    if (!metadata.isEmpty()) title = metadata;
                } else {
                    importer.readText(raw);
                }
                importer.finish(temp, title, epub ? "EPUB" : "TXT");
            }
            if (!temp.renameTo(dest) && !dest.isDirectory()) throw new IOException("保存失败，请检查存储空间");
            return Book.load(root, id);
        } finally {
            raw.delete();
            if (temp.exists()) deleteBook(temp);
        }
    }

    static void cleanInterruptedImport(File file) {
        String name = file.getName();
        if (file.isFile() && name.matches("import--?[0-9]+[.]part")) file.delete();
        if (file.isDirectory() && name.matches("import--?[0-9]+[.]part[.]work")) deleteBook(file);
    }

    static boolean deleteBook(File dir) {
        new File(dir, "text").delete();
        new File(dir, "index").delete();
        return dir.delete();
    }

    private static String copy(InputStream source, File file) throws IOException {
        MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IOException(e); }
        try (OutputStream out = new FileOutputStream(file)) {
            byte[] buf = new byte[32768];
            int total = 0;
            for (int n; (n = source.read(buf)) != -1; ) {
                total += n;
                if (total > LIMIT) throw new IOException("单本文件不能超过 64 MB");
                digest.update(buf, 0, n);
                out.write(buf, 0, n);
            }
            if (total == 0) throw new IOException("这是一份空文件");
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(Integer.toHexString(256 + (b & 255)).substring(1));
        return hex.toString();
    }

    private final Writer writer;
    private final List<Book.Chapter> chapters = new ArrayList<>();
    private int length;
    private String section;
    private int part;

    private Importer(Writer writer) { this.writer = writer; }

    private void finish(File dir, String title, String format) throws IOException {
        if (length == 0) throw new IOException("没有找到可阅读的文字");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(new File(dir, "index"))))) {
            out.writeUTF(title.isEmpty() ? "未命名" : shortTitle(title));
            out.writeUTF(format);
            out.writeInt(length);
            out.writeInt(chapters.size());
            for (Book.Chapter chapter : chapters) {
                out.writeUTF(chapter.title);
                out.writeInt(chapter.start);
            }
        }
    }

    private static String shortTitle(String s) {
        if (s.length() <= 100) return s;
        int cut = Character.isHighSurrogate(s.charAt(98)) ? 98 : 99;
        return s.substring(0, cut) + "…";
    }

    static String clean(String s) {
        int i = 0, j = s.length();
        while (i < j && blank(s.charAt(i))) i++;
        while (j > i && blank(s.charAt(j - 1))) j--;
        return s.substring(i, j);
    }
    private static boolean blank(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\ufeff' || c == '\u200b';
    }

    private void chapter(String title) throws IOException {
        if (chapters.size() >= 50000) throw new IOException("章节太多，最多支持 5 万章");
        chapters.add(new Book.Chapter(shortTitle(title), length));
    }

    // A large chapter is split at a paragraph boundary where possible. A long
    // uninterrupted paragraph is split between code points without adding spaces.
    void paragraph(String line, String newSection, boolean isTitle, boolean continuation) throws IOException {
        if (line.isEmpty()) return;
        if (newSection != null || chapters.isEmpty()) {
            section = newSection == null ? "正文" : shortTitle(newSection);
            part = 1;
            chapter(section);
        }
        int used = length - chapters.get(chapters.size() - 1).start;
        String s = (isTitle || continuation ? "" : "　　") + line;
        if (used > 0 && used + s.length() + 1 > SECTION) {
            chapter(section + " · " + (++part));
            used = 0;
        }
        if (used > 0 && !continuation) s = "\n" + s;
        int from = 0;
        while (from < s.length()) {
            int to = Math.min(s.length(), from + SECTION);
            if (to < s.length() && Character.isHighSurrogate(s.charAt(to - 1))) to--;
            writer.write(s, from, to - from);
            length += to - from;
            if (length > LIMIT) throw new IOException("解压后的正文过长");
            from = to;
            if (from < s.length()) chapter(section + " · " + (++part));
        }
    }

    private void readText(File raw) throws IOException {
        Charset charset = encoding(raw);
        try (Reader in = new BufferedReader(reader(raw, charset), 32768)) {
            StringBuilder line = new StringBuilder();
            boolean continuation = false;
            for (int c; (c = in.read()) != -1; ) {
                if (c == 0 || (c < 0x20 && !Character.isWhitespace(c)))
                    throw new IOException("文件不像纯文本，请检查 TXT 编码");
                if (c == '\r' || c == '\n' || c == 0x2028 || c == 0x2029) {
                    textLine(line.toString(), continuation);
                    continuation = false;
                    line.setLength(0);
                } else {
                    line.append((char)c);
                    if (line.length() >= 9600 && !Character.isHighSurrogate((char)c)) {
                        int start = 0;
                        if (!continuation) while (start < line.length() && blank(line.charAt(start))) start++;
                        if (start < line.length()) {
                            paragraph(line.substring(start), null, false, continuation);
                            continuation = true;
                        }
                        line.setLength(0);
                    }
                }
            }
            textLine(line.toString(), continuation);
        } catch (CharacterCodingException e) {
            throw new IOException("无法识别文字编码，请另存为 UTF-8 再试", e);
        }
    }

    private void textLine(String raw, boolean continuation) throws IOException {
        String s = continuation ? raw : clean(raw);
        boolean title = !continuation && s.length() < 85 && HEADING.matcher(s).matches();
        paragraph(s, title ? s : null, title, continuation);
    }

    private static Reader reader(File file, Charset charset) throws IOException {
        return new InputStreamReader(new FileInputStream(file), charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT));
    }

    private static Charset encoding(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            int a = in.read(), b = in.read();
            if ((a == 255 && b == 254) || (a == 254 && b == 255)) return StandardCharsets.UTF_16;
            if (a == 239 && b == 187 && in.read() == 191) return StandardCharsets.UTF_8;
        }
        try (Reader in = reader(file, StandardCharsets.UTF_8)) {
            char[] block = new char[16384];
            while (in.read(block) != -1) { /* Validate before writing. */ }
            return StandardCharsets.UTF_8;
        } catch (CharacterCodingException e) {
            return Charset.forName("GB18030");
        }
    }
}
