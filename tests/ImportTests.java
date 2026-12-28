package cn.moye.reader;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Exercise the production storage and import code without Android or test libraries. */
public final class ImportTests {
    private final File root;
    private final Path fixtures;
    private int passed, failed;

    private ImportTests(Path fixtures, File root) {
        this.fixtures = fixtures;
        this.root = root;
    }

    public static void main(String[] args) throws Exception {
        ImportTests tests = new ImportTests(Paths.get(args[0]), Files.createTempDirectory(Paths.get(args[1]), "shelf").toFile());
        tests.run();
    }

    private interface Test { void run() throws Exception; }

    private void test(String label, Test action) {
        try {
            action.run();
            System.out.println("PASS " + label);
            passed++;
        } catch (Exception | AssertionError e) {
            System.err.println("FAIL " + label);
            e.printStackTrace();
            failed++;
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private Book add(String name) throws IOException {
        try (InputStream input = Files.newInputStream(fixtures.resolve(name))) {
            return Importer.importBook(root, name, input);
        }
    }

    private static String body(Book book) throws IOException {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < book.chapters.size(); i++) {
            Book.Chapter chapter = book.chapters.get(i);
            String part = book.read(i);
            check(chapter.start == text.length(), "Chapter offset must match its actual location");
            check(!part.isEmpty(), "Empty chapter");
            check(book.chapterAt(chapter.start) == i, "Wrong chapter at first character");
            text.append(part);
            check(book.chapterAt(text.length() - 1) == i, "Wrong chapter at final character");
        }
        check(text.length() == book.length, "Book length differs from sum of chapters");
        return text.toString();
    }

    private static String compact(String source) {
        // Ignore indentation and line endings added by the reader.
        return source.replaceAll("[\\s　]", "");
    }

    private Set<String> shelf() {
        return new HashSet<>(Arrays.asList(Objects.requireNonNull(root.list())));
    }

    private void rejects(Test action) throws Exception {
        Set<String> before = shelf();
        try {
            action.run();
            throw new AssertionError("Expected an IOException");
        } catch (IOException e) {
            check(e.getMessage() != null && !e.getMessage().isEmpty(), "Missing reason");
            check(before.equals(shelf()), "Failed import left files in the library");
        }
    }

    private void run() {
        test("I01 / T1 Chinese headings and all 300 paragraphs", () -> {
            Book first = add("长夜.txt");
            Book b = Book.load(root, first.id);
            check(b.title.equals("长夜") && b.format.equalsIgnoreCase("TXT"), "Unexpected metadata");
            String[] titles = {"第一章 开篇", "第二章 渡口", "第三章 归途"};
            check(b.chapters.size() == 3, "Expected 3 chapters");
            Pattern mark = Pattern.compile("【(\\d)-(\\d{3})】");
            for (int i = 0; i < 3; i++) {
                check(titles[i].equals(b.chapters.get(i).title), "Unexpected title at chapter " + i);
                Matcher m = mark.matcher(b.read(i));
                for (int k = 1; k <= 100; k++) {
                    check(m.find() && Integer.parseInt(m.group(1)) == i + 1 && Integer.parseInt(m.group(2)) == k,
                          "Paragraph missing or out of order");
                }
                check(!m.find(), "Duplicate paragraph");
            }
            check(body(b).trim().endsWith("全书完"), "Missing last line");
        });
        for (String encoding : new String[]{"UTF8", "GB18030", "UTF16LE", "UTF16BE"}) {
            test("I01 / T2 " + encoding, () -> {
                String text = body(add("茶馆-" + encoding + ".txt"));
                check(compact(text).equals("茶馆、渡口、简体中文。江面上的船回来了。"), "Incorrect decoding");
            });
        }
        test("T2 long paragraph with emoji and Latin text", () -> {
            Book b = add("长段.txt");
            String original = new String(Files.readAllBytes(fixtures.resolve("长段.txt")), StandardCharsets.UTF_8);
            check(b.chapters.size() > 1, "Missing long chapter splitting");
            check(compact(body(b)).equals(original), "Lost or duplicated text at chapter split");
        });
        test("Preamble before first chapter", () -> {
            String text = compact(body(add("序文.txt")));
            check(text.equals("写在前面的话第一章远行一叶小舟。"), "Preamble lost or changed");
        });
        test("Space between words at long-line buffer boundary", () -> {
            char[] prefix = new char[9599];
            Arrays.fill(prefix, 'a');
            String raw = new String(prefix) + " boat";
            Book b = Importer.importBook(root, "外文.TXT", new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8)));
            check(body(b).endsWith("a boat"), "Space between two words lost");
        });
        test("I02 / E1 EPUB order, visible body, entities and headings", () -> {
            Book b;
            try (InputStream input = Files.newInputStream(fixtures.resolve("渡船.epub"))) {
                b = Importer.importBook(root, "001.EPUB", input);
            }
            check(b.title.equals("渡船"), "EPUB metadata should take priority over the filename");
            check(b.format.equalsIgnoreCase("EPUB") && b.chapters.size() == 2, "Expected 2 EPUB chapters");
            check(b.chapters.get(0).title.contains("起航") && b.chapters.get(1).title.contains("靠岸"),
                  "Unexpected EPUB chapter order or heading");
            String text = body(b);
            check(text.contains("山 & 海"), "Bad XML entity decoding or lost spaces");
            check(compact(text).equals("第一章起航【Z首】山&海【Z尾】渡船驶离了码头。第二章靠岸【A首】岸上有一座茶馆。【A尾】全书完"),
                  "Missing or duplicated content, leaked markup or wrong order");
        });
        test("I03 / renamed duplicate", () -> {
            Book original = add("长夜.txt");
            Set<String> before = shelf();
            Book copy = add("改名副本.txt");
            check(copy.id.equals(original.id) && copy.title.equals(original.title), "Identity changed");
            check(shelf().equals(before), "Duplicate added");
        });
        for (String name : new String[]{"空.txt", "纯空白.txt", "截断.epub", "空书.epub"}) {
            test("I03 / X1 " + name, () -> rejects(() -> add(name)));
        }
        test("Long whitespace-only line", () -> rejects(() -> {
            byte[] spaces = new byte[25000];
            Arrays.fill(spaces, (byte) ' ');
            Importer.importBook(root, "空行.txt", new ByteArrayInputStream(spaces));
        }));
        test("Unsupported format", () -> rejects(() ->
            Importer.importBook(root, "照片.jpg", new ByteArrayInputStream(new byte[]{65}))));
        test("Non-text file with .txt extension", () -> rejects(() ->
            Importer.importBook(root, "二进制.txt", new ByteArrayInputStream(new byte[]{65, 0, 66}))));
        test("64 MiB file limit", () -> rejects(() -> {
            InputStream oversized = new InputStream() {
                int left = 64 * 1024 * 1024 + 1;
                public int read() { return left-- > 0 ? 65 : -1; }
                public int read(byte[] bytes, int offset, int length) {
                    if (left <= 0) return -1;
                    int n = Math.min(left, length);
                    Arrays.fill(bytes, offset, offset + n, (byte) 65);
                    left -= n;
                    return n;
                }
            };
            Importer.importBook(root, "大文件.txt", oversized);
        }));
        test("Interrupted input stream", () -> rejects(() -> {
            InputStream broken = new InputStream() {
                int remaining = 9000;
                public int read() throws IOException {
                    if (--remaining < 0) throw new IOException("Interrupted read");
                    return 65;
                }
            };
            Importer.importBook(root, "中断.txt", broken);
        }));
        test("I03 / reimport after errors, reopen without source", () -> {
            byte[] bytes = "同名新书。".getBytes(StandardCharsets.UTF_8);
            Book b = Importer.importBook(root, "长夜.txt", new ByteArrayInputStream(bytes));
            check(compact(body(Book.load(root, b.id))).equals("同名新书。"), "Reopening failed");
            check(!add("长夜.txt").id.equals(b.id), "Collision on same filename");
        });
        test("Clean only abandoned import work files after a restart", () -> {
            Book b = add("序文.txt");
            File raw = File.createTempFile("import-", ".part", root);
            File work = new File(root, raw.getName() + ".work");
            check(work.mkdir() && new File(work, "text").createNewFile(), "fixture");
            File other = new File(root, "import-not-an-id.part");
            check(other.createNewFile(), "unrelated file");
            for (File file : Objects.requireNonNull(root.listFiles())) Importer.cleanInterruptedImport(file);
            check(!raw.exists() && !work.exists() && other.exists(), "incorrect cleanup");
            check(body(Book.load(root, b.id)).equals(body(b)), "existing book must survive");
        });
        test("Missing body and recovery from original file", () -> {
            Book b = add("序文.txt");
            String original = body(b);
            Files.delete(root.toPath().resolve(b.id).resolve("text"));
            rejects(() -> Book.load(root, b.id));
            Book repaired = add("序文.txt");
            check(repaired.id.equals(b.id) && original.equals(body(repaired)), "Failed to restore damaged book");
        });
        System.out.println("RESULT " + passed + " passed, " + failed + " failed");
        if (failed != 0) throw new AssertionError("Failed checks: " + failed);
    }
}
