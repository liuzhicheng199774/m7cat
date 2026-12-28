"""Create deterministic local files for docs/TEST-PLAN.md and the parser tests."""

import codecs
import io
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED, ZIP_STORED


BUILD = Path(__file__).resolve().parents[1] / "build"
FIXTURES = BUILD / "fixtures"


def epub(empty=False):
    container = """<?xml version="1.0" encoding="UTF-8"?>
    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
      <rootfiles>
        <rootfile full-path="OPS/story.opf" media-type="application/oebps-package+xml"/>
      </rootfiles>
    </container>"""
    package = """<?xml version="1.0" encoding="UTF-8"?>
    <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
        <dc:title>渡船</dc:title><dc:language>zh-CN</dc:language>
        <dc:identifier id="id">urn:uuid:e57df452-2373-497c-85be-11c4f787ea5b</dc:identifier>
        <meta property="dcterms:modified">2026-01-01T00:00:00Z</meta>
      </metadata>
      <manifest>
        <item id="a" href="text/a.xhtml" media-type="application/xhtml+xml"/>
        <item id="z" href="text/z.xhtml" media-type="application/xhtml+xml"/>
        <item id="toc" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
      </manifest>
      <spine><itemref idref="z"/><itemref idref="a"/></spine>
    </package>"""
    nav = """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
    <head><title>目录</title></head>
    <body><nav epub:type="toc"><h1>书外目录</h1><ol>
      <li><a href="text/z.xhtml">第一章 起航</a></li>
      <li><a href="text/a.xhtml">第二章 靠岸</a></li>
    </ol></nav></body></html>"""

    def section(body):
        return f"""<html xmlns="http://www.w3.org/1999/xhtml">
          <head><title>页头测试</title><style>h1 {{ color: navy }}</style></head>
          <body>{" " if empty else body}</body></html>"""

    pages = {
        "mimetype": "application/epub+zip",
        "META-INF/container.xml": container,
        "OPS/story.opf": package,
        "OPS/nav.xhtml": nav,
        "OPS/text/a.xhtml": section(
            "<h1>第二章 靠岸</h1><p>【A首】岸上有一座茶馆。</p><p>【A尾】全书完</p>"),
        "OPS/text/z.xhtml": section(
            "<h1>第一章 起航</h1><p>【Z首】山 &amp; 海</p><p>【Z尾】渡船驶离了码头。</p>"),
    }
    stream = io.BytesIO()
    with ZipFile(stream, "w") as archive:
        for path, source in pages.items():
            archive.writestr(ZipInfo(path), source.encode("utf-8"),
                             compress_type=ZIP_STORED if path == "mimetype" else ZIP_DEFLATED)
    return stream.getvalue()


def generate():
    FIXTURES.mkdir(parents=True, exist_ok=True)
    t1 = []
    for index, title in enumerate(["第一章 开篇", "第二章 渡口", "第三章 归途"], 1):
        t1.append(title)
        t1.extend(f"【{index}-{paragraph:03d}】长街尽头的店铺还留着一盏灯。"
                  "他沿石阶走到渡口，把那封旧信夹进书里。雾慢慢散了，远处传来第一声汽笛。"
                  for paragraph in range(1, 101))
    t1.append("全书完")
    for filename in ["长夜.txt", "改名副本.txt"]:
        (FIXTURES / filename).write_bytes("\r\n".join(t1).encode("utf-8"))
    t2 = "茶馆、渡口、简体中文。\r\n　　江面上的船回来了。"
    for name, codec, prefix in [
        ("UTF8", "utf-8", codecs.BOM_UTF8),
        ("GB18030", "gb18030", b""),
        ("UTF16LE", "utf-16-le", codecs.BOM_UTF16_LE),
        ("UTF16BE", "utf-16-be", codecs.BOM_UTF16_BE),
    ]:
        (FIXTURES / f"茶馆-{name}.txt").write_bytes(prefix + t2.encode(codec))
    long_text = "岸" * 17 + "🚢" * 25_000 + "novel" * 4_000 + "【长段完】"
    (FIXTURES / "长段.txt").write_bytes(long_text.encode("utf-8"))
    (FIXTURES / "序文.txt").write_bytes("写在前面的话\n第一章 远行\n一叶小舟。".encode("utf-8"))
    (FIXTURES / "空.txt").write_bytes(b"")
    (FIXTURES / "纯空白.txt").write_bytes("   \t\r\n　\n".encode("utf-8"))
    e1 = epub()
    (FIXTURES / "渡船.epub").write_bytes(e1)
    (FIXTURES / "截断.epub").write_bytes(e1[:len(e1) // 3])
    (FIXTURES / "空书.epub").write_bytes(epub(empty=True))


if __name__ == "__main__":
    generate()
    print(FIXTURES)
