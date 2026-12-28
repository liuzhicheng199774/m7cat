package cn.moye.reader;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Small vector illustrations, drawn at the display's native resolution. */
final class ShelfArt extends View {
    static final int EMPTY = 0, COVER = 1, SEARCH = 2, LANDSCAPE = 3, MORE = 4, MARK = 5, BACK = 6;
    private final int kind;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String title;
    private static final int INK = 0xff22473c, PAPER = 0xfffdf6e3, RUST = 0xffbf5439;
    ShelfArt(Context c, int kind) { this(c, kind, ""); }
    ShelfArt(Context c, int kind, String title) {
        super(c);
        this.kind = kind;
        this.title = title;
    }
    private Paint fill(int color) {
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        return p;
    }
    private Paint stroke(int color, float w) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(color);
        return p;
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (kind == EMPTY) { scale(c, 240, 162); openBook(c); }
        else if (kind == COVER) { scale(c, 76, 106); cover(c); }
        else if (kind == LANDSCAPE) {
            scale(c, 330, 144);
            Path clip = new Path();
            clip.addRoundRect(0, 0, 330, 144, 16, 16, Path.Direction.CW);
            c.clipPath(clip);
            p.setShader(new LinearGradient(0, 0, 330, 144, 0xff124c41, 0xff28705b, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, 330, 144, fill(0xffffffff));
            p.setShader(null);
            c.drawCircle(292, 38, 16, fill(0x37ffdca2));
            c.translate(150, 35);
            hills(c, 0x2232c695, 0x38add9b3, 0x5c134239);
        } else {
            scale(c, 48, 48);
            if (kind == SEARCH) {
                c.drawCircle(22, 22, 8, stroke(INK, 2));
                c.drawLine(28, 28, 34, 34, p);
            } else if (kind == MORE) {
                for (int i = 0; i < 3; i++) c.drawCircle(18 + i * 6, 24, 1.7f, fill(0xff698177));
            } else if (kind == BACK) {
                c.drawLine(28, 15, 19, 24, stroke(INK, 2));
                c.drawLine(19, 24, 28, 33, p);
            } else {
                c.drawRoundRect(4, 5, 44, 44, 7, 7, fill(RUST));
                p.setTextSize(28); p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Typeface.DEFAULT_BOLD);
                c.drawText("阅", 24, 35, fill(0xfffff5dd));
            }
        }
    }
    private void scale(Canvas c, int w, int h) { c.scale(getWidth() / (float)w, getHeight() / (float)h); }

    private void hills(Canvas c, int far, int mid, int front) {
        Path a = new Path();
        a.moveTo(0, 120); a.cubicTo(34, 91, 42, 57, 65, 70);
        a.cubicTo(84, 78, 111, 21, 125, 38); a.cubicTo(140, 55, 150, 39, 185, 22);
        a.lineTo(185, 120); a.lineTo(0, 120); a.close(); c.drawPath(a, fill(far));
        a.reset(); a.moveTo(0, 120); a.cubicTo(30, 105, 52, 72, 78, 80);
        a.cubicTo(106, 89, 131, 41, 149, 53); a.quadTo(156, 60, 185, 43);
        a.lineTo(185, 120); a.lineTo(0, 120); a.close(); c.drawPath(a, fill(mid));
        a.reset(); a.moveTo(0, 114); a.cubicTo(65, 100, 104, 114, 148, 78);
        a.quadTo(166, 64, 185, 61); a.lineTo(185,120); a.lineTo(0,120); a.close(); c.drawPath(a, fill(front));
    }
    private void cover(Canvas c) {
        int[] colors = {0xff954f39, 0xff31525e, 0xff557061, 0xff59445a, 0xff945f2d};
        int color = colors[(title.hashCode() & Integer.MAX_VALUE) % colors.length];
        Path clip = new Path();
        clip.addRoundRect(0, 0, 76, 106, 4, 4, Path.Direction.CW);
        c.clipPath(clip);
        c.drawColor(color);
        c.drawCircle(23, 63, 10, fill(0xffedbb84));
        c.save(); c.translate(-36, 46); c.scale(.65f, .55f);
        hills(c, 0x55f4dfbd, 0x6055ad9f, 0x950d2d33);
        c.restore();
        c.drawRect(0, 0, 6, 106, fill(0x33000000));
        c.drawLine(7, 0, 7, 106, stroke(0x55fffbea, .9f));
        c.drawRect(12, 5, 71, 101, stroke(0x88ffeaca, .6f));
        c.drawRect(42, 5, 65, 75, fill(PAPER));
        int count = Math.min(5, title.codePointCount(0, title.length()));
        float size = count == 5 ? 11 : 13;
        p.setTextAlign(Paint.Align.CENTER); p.setTextSize(size); p.setTypeface(Typeface.DEFAULT_BOLD);
        for (int i = 0, at = 0; i < count; i++) {
            int end = title.offsetByCodePoints(at, 1);
            c.drawText(title.substring(at, end), 53.5f, 11 + size + i * (size + 1), fill(0xff26372e));
            at = end;
        }
        c.drawRect(50, 80, 58, 89, fill(0xffc55537));
        c.drawRect(52, 82, 56, 87, stroke(PAPER, .6f));
    }
    private void openBook(Canvas c) {
        c.drawCircle(120, 77, 71, fill(0xffe6ecdf));
        c.drawCircle(154, 42, 18, fill(0xffd8815d));
        c.save();
        Path clip = new Path(); clip.addCircle(120, 77, 71, Path.Direction.CW); c.clipPath(clip);
        c.translate(36, 10);
        hills(c, 0xffc2d5c8, 0xff94b7a5, 0xff548977);
        c.restore();
        c.drawOval(30, 130, 210, 144, fill(0x150b4131));
        for (int side : new int[]{-1, 1}) {
            c.save(); c.translate(120, 0); c.scale(side, 1);
            Path leaf = new Path();
            leaf.moveTo(0, 85); leaf.quadTo(28, 66, 102, 76);
            leaf.lineTo(89, 135); leaf.quadTo(33, 128, 0, 141); leaf.close();
            c.drawPath(leaf, fill(0xff155742)); c.drawPath(leaf, stroke(INK, 1.4f));
            for (int k = 0; k < 3; k++) {
                leaf.reset(); float width = 96 - k * 6, y = 72 - k * 8;
                leaf.moveTo(0, 82); leaf.quadTo(32, y - 12, width, y);
                leaf.lineTo(width - 11, y + 56); leaf.quadTo(28, y + 49, 0, 136); leaf.close();
                c.drawPath(leaf, fill(k == 2 ? 0xfffffdf4 : 0xffe6decc));
                c.drawPath(leaf, stroke(INK, 1.35f));
            }
            for (int n = 0; n < 4; n++) {
                leaf.reset(); leaf.moveTo(12, 84 + n * 9);
                leaf.quadTo(30, 69 + n * 9, 66 - (n == 3 ? 18 : 0), 71 + n * 9);
                c.drawPath(leaf, stroke(0xffa5b7a8, 1.5f));
            }
            c.restore();
        }
        Path bookmark = new Path();
        bookmark.moveTo(159, 55); bookmark.lineTo(171, 53); bookmark.lineTo(159, 130);
        bookmark.lineTo(154, 124); bookmark.lineTo(147, 132); bookmark.close();
        c.drawPath(bookmark, fill(RUST));
        for (int i : new int[]{0, 1}) {
            c.save(); c.translate(64 + i * 27, 37 - i * 13); c.scale(1 - i * .26f, 1 - i * .26f);
            Path bird = new Path(); bird.moveTo(-10, -3); bird.quadTo(-4,-3,0,2); bird.quadTo(3,-4,10,-5);
            c.drawPath(bird, stroke(INK, 1.6f)); c.restore();
        }
    }
}
