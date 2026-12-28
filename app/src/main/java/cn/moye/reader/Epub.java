package cn.moye.reader;

import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.*;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

/** ZIP paths are resolved inside the archive, never extracted to disk. */
final class Epub {
    private final ZipFile archive;
    private int budget = 64 * 1024 * 1024;
    private Epub(ZipFile archive) { this.archive = archive; }

    static String read(File file, Importer out) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            Epub epub = new Epub(zip);
            if (zip.size() > 50000) throw new IOException("EPUB 内文件过多");
            if (zip.getEntry("META-INF/encryption.xml") != null)
                throw new IOException("本版只支持不含加密资源的 EPUB");
            Manifest manifest = new Manifest();
            epub.parse("META-INF/container.xml", manifest);
            if (manifest.opf == null) throw new IOException("EPUB 缺少书籍信息");
            String path = resolve("", manifest.opf);
            epub.parse(path, manifest);
            if (manifest.spine.isEmpty()) throw new IOException("EPUB 缺少阅读顺序");
            int number = 1;
            for (String item : manifest.spine) {
                String href = manifest.files.get(item);
                if (href == null) throw new IOException("EPUB 章节索引不完整");
                String type = manifest.types.get(item);
                if (type != null && !type.contains("html") && !type.contains("xml")) continue;
                Page page = new Page(out, number);
                epub.parse(resolve(path, href), page);
                if (!page.first) number++;
            }
            return Importer.clean(manifest.title.toString());
        } catch (ZipException | IllegalArgumentException e) {
            throw new IOException("EPUB 文件损坏或格式无效", e);
        }
    }

    private static String resolve(String base, String href) throws IOException {
        URI uri = URI.create("/" + base.replace(" ", "%20")).resolve(href.replace(" ", "%20")).normalize();
        String path = uri.getPath();
        if (uri.isAbsolute() || uri.getAuthority() != null || path == null || !path.startsWith("/") || path.contains("/../"))
            throw new IOException("EPUB 含无效的章节路径");
        return path.substring(1);
    }

    private void parse(String path, DefaultHandler handler) throws IOException {
        ZipEntry entry = archive.getEntry(path);
        if (entry == null) throw new IOException("EPUB 缺少必要文件");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = archive.getInputStream(entry)) {
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) != -1;) {
                budget -= n;
                if (budget < 0 || bytes.size() + n > 4 * 1024 * 1024) throw new IOException("EPUB 解压后过大，请拆分章节");
                bytes.write(buf, 0, n);
            }
        }
        byte[] raw = bytes.toByteArray();
        boolean utf16 = raw.length >= 2 && ((raw[0] == -1 && raw[1] == -2) || (raw[0] == -2 && raw[1] == -1));
        String xml = new String(raw, utf16 ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8);
        if (xml.startsWith("\ufeff")) xml = xml.substring(1);
        if (xml.contains("<!ENTITY")) throw new IOException("EPUB 含不支持的实体声明");
        xml = xml.replaceFirst("<!DOCTYPE[^>\\[]*>", "");
        if (xml.contains("<!DOCTYPE")) throw new IOException("EPUB 含不支持的文档声明");
        xml = xml.replace("&nbsp;", " ").replace("&emsp;", "　").replace("&ensp;", " ")
            .replace("&mdash;", "—").replace("&hellip;", "…").replace("&ldquo;", "“").replace("&rdquo;", "”")
            .replace("&lsquo;", "‘").replace("&rsquo;", "’").replace("&middot;", "·");
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            XMLReader reader = factory.newSAXParser().getXMLReader();
            reader.setEntityResolver((p, s) -> { throw new SAXException("external reference"); });
            reader.setContentHandler(handler);
            reader.setErrorHandler(handler);
            reader.parse(new InputSource(new StringReader(xml)));
        } catch (SAXException | ParserConfigurationException e) {
            if (e.getCause() instanceof IOException) throw (IOException)e.getCause();
            throw new IOException("无法解析 EPUB，请选择标准的文字版 EPUB", e);
        }
    }

    private static class Manifest extends DefaultHandler {
        String opf;
        final Map<String, String> files = new HashMap<>(), types = new HashMap<>();
        final List<String> spine = new ArrayList<>();
        final StringBuilder title = new StringBuilder();
        boolean inTitle;

        @Override public void startElement(String uri, String tag, String q, Attributes a) throws SAXException {
            if ("rootfile".equals(tag) && opf == null) opf = a.getValue("full-path");
            if ("title".equals(tag) && title.length() == 0) inTitle = true;
            if ("item".equals(tag)) {
                files.put(a.getValue("id"), a.getValue("href"));
                types.put(a.getValue("id"), a.getValue("media-type"));
            }
            if ("itemref".equals(tag)) spine.add(a.getValue("idref"));
            if (files.size() > 50000 || spine.size() > 50000) throw new SAXException("too many entries");
        }
        @Override public void characters(char[] ch, int start, int count) {
            if (inTitle) title.append(ch, start, count);
        }
        @Override public void endElement(String uri, String tag, String q) {
            if ("title".equals(tag)) inTitle = false;
        }
    }

    private static class Page extends DefaultHandler {
        final StringBuilder line = new StringBuilder();
        final Importer out;
        final int number;
        boolean body, heading, first = true;
        int skip;

        Page(Importer out, int number) { this.out = out; this.number = number; }

        @Override public void startElement(String uri, String tag, String q, Attributes a) throws SAXException {
            if (tag.equals("body")) body = true;
            if (!body) return;
            if (skip > 0 || tag.equals("script") || tag.equals("style") || tag.equals("svg") || tag.equals("rt")) {
                skip++;
                return;
            }
            if (isHeading(tag)) { flush(); heading = true; }
            else if (block(tag)) flush();
        }
        @Override public void endElement(String uri, String tag, String q) throws SAXException {
            if (!body) return;
            if (skip > 0) { skip--; return; }
            if (isHeading(tag)) { flush(); heading = false; }
            else if (block(tag)) flush();
            if (tag.equals("body")) { flush(); body = false; }
        }
        private boolean isHeading(String tag) {
            return tag.length() == 2 && tag.charAt(0) == 'h' && tag.charAt(1) >= '1' && tag.charAt(1) <= '6';
        }
        private boolean block(String tag) {
            return tag.equals("p") || tag.equals("div") || tag.equals("li") || tag.equals("br") ||
                tag.equals("section") || tag.equals("tr") || tag.equals("blockquote") || tag.equals("pre");
        }
        @Override public void characters(char[] ch, int start, int count) {
            if (body && skip == 0) line.append(ch, start, count);
        }
        private void flush() throws SAXException {
            String text = Importer.clean(line.toString());
            line.setLength(0);
            if (text.isEmpty()) return;
            text = text.replaceAll("[\\t\\r\\n ]+", " ");
            String label = heading ? text : (first ? "第 " + number + " 节" : null);
            try { out.paragraph(text, label, heading, false); }
            catch (IOException e) { throw new SAXException(e); }
            first = false;
        }
    }
}
