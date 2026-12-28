package cn.moye.reader;

/**
 * Pixel coordinates local to the first visible chapter. No absolute scroll range or
 * pre-layout of preceding chapters is needed, even after jumping deep into a book.
 * A chapter's span includes its trailing gap, except at the very end of the book.
 */
final class ScrollPosition {
    interface Heights { int at(int chapter); }

    final int viewport;
    private final int count;
    private final Heights heights;
    int first, bottomChapter;
    double offset, bottomOffset;
    boolean atEnd;

    ScrollPosition(int count, int viewport, Heights heights) {
        this.count = count;
        this.viewport = viewport;
        this.heights = heights;
    }

    void reset(int chapter, double y) {
        first = chapter;
        offset = y;
        move(0);
    }

    private void rewind() {
        while (offset < 0 && first > 0) offset += heights.at(--first);
        offset = Math.max(0, offset);
    }

    boolean move(double delta) {
        int oldChapter = first;
        double oldY = offset;
        offset += delta;
        rewind();
        while (first < count - 1 && offset >= heights.at(first)) {
            offset -= heights.at(first++);
        }

        bottomChapter = first;
        bottomOffset = offset + viewport;
        while (bottomChapter < count - 1 && bottomOffset > heights.at(bottomChapter)) {
            bottomOffset -= heights.at(bottomChapter++);
        }
        int height = heights.at(bottomChapter);
        atEnd = bottomChapter == count - 1 && bottomOffset >= height;
        if (atEnd) {
            // A short final chapter can share the screen with the previous one.
            offset -= bottomOffset - height;
            bottomOffset = height;
            rewind();
        }
        return first != oldChapter || Math.abs(offset - oldY) > 0.00001;
    }
}
