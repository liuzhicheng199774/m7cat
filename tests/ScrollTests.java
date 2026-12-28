package cn.moye.reader;

import java.util.Random;

/** Compare a bounded chapter window with an independently flattened book. */
public final class ScrollTests {
    private static int checks;

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Scroll check " + checks);
        checks++;
    }

    private static void verify(ScrollPosition p, int[] prefix, double top) {
        int total = prefix[prefix.length - 1];
        check(p.offset >= 0 && p.offset < prefix[p.first + 1] - prefix[p.first]);
        check(Math.abs(prefix[p.first] + p.offset - top) < .00001);
        check(p.bottomOffset > 0 && p.bottomOffset <= prefix[p.bottomChapter + 1] - prefix[p.bottomChapter]);
        check(Math.abs(prefix[p.bottomChapter] + p.bottomOffset - Math.min(total, top + p.viewport)) < .00001);
        check(p.atEnd == (top + p.viewport >= total));
    }

    public static void main(String[] args) {
        Random rng = new Random(2468);
        for (int count : new int[]{1, 2, 3, 14, 100}) {
            int[] start = new int[count + 1];
            for (int i = 0; i < count; i++)
                start[i+1] = start[i] + 1 + rng.nextInt(700);
            for (int viewport : new int[]{1, 580, 1234, 4096}) {
                ScrollPosition p = new ScrollPosition(count, viewport, i -> start[i+1] - start[i]);
                double max = Math.max(0, start[count] - viewport), y = 0;
                p.reset(0, 0);
                verify(p, start, 0);
                for (int i = 0; i < 400; i++) {
                    if (i % 17 == 0) {
                        int ch = rng.nextInt(count);
                        p.reset(ch, .25);
                        y = Math.min(max, start[ch] + .25);
                    } else {
                        double delta = i % 7 == 0 ? .125 : rng.nextInt(6001) - 3000;
                        double next = Math.min(max, Math.max(0, y + delta));
                        check(p.move(delta) == (next != y));
                        y = next;
                    }
                    verify(p, start, y);
                }
            }
        }
        int[] loaded = {0};
        ScrollPosition longBook = new ScrollPosition(50000, 1200, i -> {
            check(i == 40000 || i == 40001);
            loaded[0]++;
            return 1000;
        });
        longBook.reset(40000, 11.5);
        check(loaded[0] < 10);
        System.out.println("PASS " + checks + " scroll checks including 8,000 moves and jumps");
    }
}
