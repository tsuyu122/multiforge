import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import net.multiforge.core.ColumnTreeSet;

/** The column index answers like a walk over the whole set, after any mix of changes. */
public final class ColumnTreeSetTest {

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }

    public static void main(String[] args) {
        Comparator<int[]> order = Comparator.<int[]>comparingInt(e -> e[2]).thenComparingInt(e -> e[3]);
        ColumnTreeSet<int[]> set = new ColumnTreeSet<>(order, e -> e[0], e -> e[1]);
        Random random = new Random(7);
        int id = 0;
        for (int step = 0; step < 20000; step++) {
            int action = random.nextInt(10);
            if (action < 6) {
                set.add(new int[] {random.nextInt(161) - 80, random.nextInt(161) - 80, random.nextInt(50), id++});
            } else if (action == 6 && !set.isEmpty()) {
                set.remove(set.first());
            } else if (action == 7 && !set.isEmpty()) {
                Iterator<int[]> it = set.iterator();
                int skip = random.nextInt(set.size());
                for (int i = 0; i < skip; i++) {
                    it.next();
                }
                it.next();
                it.remove();
            } else if (action == 8 && random.nextInt(20) == 0) {
                set.pollLast();
            } else if (action == 9) {
                int minX = random.nextInt(161) - 80;
                int minZ = random.nextInt(161) - 80;
                int maxX = minX + random.nextInt(40);
                int maxZ = minZ + random.nextInt(40);
                List<int[]> expected = new ArrayList<>();
                for (int[] e : set) {
                    if (e[0] >= minX && e[0] < maxX && e[1] >= minZ && e[1] < maxZ) {
                        expected.add(e);
                    }
                }
                List<int[]> got = set.within(minX, maxX, minZ, maxZ);
                check(got.equals(expected), "step " + step + ": " + got.size() + " != " + expected.size());
                if (random.nextInt(8) == 0) {
                    set.removeAll(got);
                    check(set.within(minX, maxX, minZ, maxZ).isEmpty(), "removed elements still indexed");
                }
            }
        }
        set.add(new int[] {200, 200, 1, -5});
        check(set.take(null, 500, 501, 500, 501, false) == null, "nothing found keeps null");
        check(set.agrees(null, 500, 501, 500, 501), "agrees on nothing");
        check(set.take(null, 200, 201, 200, 201, true).size() == 1, "take");
        check(set.within(200, 201, 200, 201).isEmpty(), "taken out");
        set.removeIf(e -> e[0] < 0);
        check(set.within(-80, 0, -80, 81).isEmpty(), "removeIf");
        set.clear();
        check(set.within(-80, 81, -80, 81).isEmpty(), "clear");
        set.addAll(Arrays.asList(new int[] {-1, -1, 1, 1}, new int[] {16, 16, 0, 2}));
        check(set.within(-2, 18, -2, 18).size() == 2 && set.within(-2, 18, -2, 18).get(0)[3] == 2, "addAll and order");
        System.out.println("ColumnTreeSetTest OK");
    }
}
