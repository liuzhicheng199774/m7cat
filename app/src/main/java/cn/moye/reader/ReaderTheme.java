package cn.moye.reader;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;

/** Reading preferences are shared by all books, including the last non-night palette. */
final class ReaderTheme {
    static final int[] PAPERS = {0xFFFFFEFB, 0xFFF5EBD7, 0xFFE0EDDE, 0xFF171B1A};
    private static final int[] INKS = {0xFF292B2B, 0xFF302A23, 0xFF24362D, 0xFFC2C8BF};
    private final Context context;
    private final SharedPreferences prefs;
    int paper, font, line, margin, light, seconds;
    PageGesture.Mode swipeMode;
    boolean night, slide, volume, continuous;

    ReaderTheme(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("reader", Context.MODE_PRIVATE);
        paper = prefs.getInt("paper", 1);
        night = prefs.getBoolean("night", false);
        font = prefs.getInt("font", 20);
        line = prefs.getInt("line", 1);
        margin = prefs.getInt("margin", 1);
        light = prefs.getInt("light", -1);
        seconds = prefs.getInt("seconds", 12);
        continuous = prefs.getBoolean("continuous", true);
        slide = prefs.getBoolean("slide", true);
        swipeMode = PageGesture.Mode.valueOf(prefs.getString("swipeMode", PageGesture.Mode.BOTH.name()));
        volume = prefs.getBoolean("volume", false);
    }

    void save() {
        prefs.edit().putInt("paper", paper).putBoolean("night", night).putInt("font", font)
            .putInt("line", line).putInt("margin", margin).putInt("light", light)
            .putInt("seconds", seconds).putBoolean("slide", slide).putBoolean("volume", volume)
            .putBoolean("continuous", continuous).putString("swipeMode", swipeMode.name()).apply();
    }

    int palette() { return night ? 3 : paper; }
    int bg() { return PAPERS[palette()]; }
    int ink() { return INKS[palette()]; }
    int primary() { return night ? 0xFF91D0B6 : 0xFF17624E; }
    int contrast() { return night ? 0xFF12382C : Color.WHITE; }
    int muted() { return night ? 0xFF99A79F : 0xFF666B63; }
    int stamp() { return night ? 0xFFE49577 : 0xFFAF503A; }
    int sheet() { return night ? 0xFF212826 : 0xFFFFFDF8; }
    int tint() { return night ? 0xFF313E39 : 0xFFF0F2EC; }
    int border() { return night ? 0xFF3C4540 : 0xFFE6E6DF; }
    int dp(float n) { return Math.round(context.getResources().getDisplayMetrics().density * n); }
    float sp(float n) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, n, context.getResources().getDisplayMetrics());
    }
    int inset() { return dp(12 + 10 * margin); }

    GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    void touch(View v, Drawable shape, Runnable action) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x328DAA9A), shape,
            round(Color.WHITE, 12)));
        v.setFocusable(true);
        v.setOnClickListener(view -> action.run());
    }

    TextView label(String text, int size, int color) {
        TextView v = new TextView(context);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.min(sp(size), dp(size * 1.3f)));
        v.setTextColor(color);
        v.setText(text);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine();
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    TextView button(String text, Runnable action) {
        TextView v = label(text, 14, ink());
        v.setMinHeight(dp(48));
        v.setMinWidth(dp(48));
        touch(v, null, action);
        return v;
    }

    TextView tool(String title, String icon, Runnable action) {
        TextView v = button(title, action);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.min(sp(13), dp(15)));
        v.setCompoundDrawables(null, glyph(icon, ink()), null, null);
        v.setCompoundDrawablePadding(dp(6));
        v.setMinimumHeight(dp(68));
        return v;
    }

    ImageButton icon(String title, String icon, int color, Runnable action) {
        ImageButton v = new ImageButton(context);
        v.setImageDrawable(glyph(icon, color));
        v.setContentDescription(title);
        v.setMinimumWidth(dp(48));
        v.setMinimumHeight(dp(48));
        v.setPadding(0, 0, 0, 0);
        touch(v, null, action);
        return v;
    }

    private Drawable glyph(String name, int color) {
        Drawable d = new Glyph(name, color, dp(24));
        d.setBounds(0, 0, dp(24), dp(24));
        return d;
    }

    private static final class Glyph extends Drawable {
        final String name;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int side;
        Glyph(String name, int color, int side) {
            this.name = name;
            this.side = side;
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(1.75f);
        }
        @Override public int getIntrinsicWidth() { return side; }
        @Override public int getIntrinsicHeight() { return side; }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

        @Override public void draw(Canvas canvas) {
            canvas.save();
            canvas.translate(getBounds().left, getBounds().top);
            canvas.scale(getBounds().width() / 24f, getBounds().height() / 24f);
            p.setStyle(Paint.Style.STROKE);
            Path path = new Path();
            switch (name) {
                case "back":
                    path.moveTo(15, 4); path.lineTo(7, 12); path.lineTo(15, 20);
                    break;
                case "marked":
                case "mark":
                    if ("marked".equals(name)) p.setStyle(Paint.Style.FILL_AND_STROKE);
                    path.moveTo(5, 4); path.quadTo(5, 3, 6, 3);
                    path.lineTo(18, 3); path.quadTo(19, 3, 19, 4);
                    path.lineTo(19, 21); path.lineTo(12, 16); path.lineTo(5, 21); path.close();
                    break;
                case "search":
                    canvas.drawCircle(10, 10, 6.8f, p);
                    canvas.drawLine(15, 15, 21, 21, p);
                    break;
                case "list":
                    for (int i = 5; i < 20; i += 7) {
                        canvas.drawPoint(3, i, p);
                        canvas.drawLine(8, i, 21, i, p);
                    }
                    break;
                case "moon":
                    path.moveTo(21, 14); path.cubicTo(19, 24, 3, 23, 3, 12);
                    path.quadTo(3, 5, 10, 3); path.cubicTo(7, 11, 15, 17, 21, 14); path.close();
                    break;
                case "sun":
                    canvas.drawCircle(12, 12, 5, p);
                    for (int i = 0; i < 8; i++) {
                        canvas.drawLine(12, 2, 12, 4, p);
                        canvas.rotate(45, 12, 12);
                    }
                    break;
                case "play":
                    canvas.drawCircle(12, 12, 9, p);
                    p.setStyle(Paint.Style.FILL);
                    path.moveTo(10, 7); path.lineTo(17, 12); path.lineTo(10, 17); path.close();
                    break;
                case "settings":
                    for (int y = 5; y < 20; y += 7) {
                        int x = y == 12 ? 8 : 16;
                        canvas.drawLine(3, y, x - 2, y, p);
                        canvas.drawCircle(x, y, 2, p);
                        canvas.drawLine(x + 2, y, 21, y, p);
                    }
                    break;
            }
            canvas.drawPath(path, p);
            canvas.restore();
        }
    }
}
