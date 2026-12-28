package net.multiforge.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.ToIntFunction;

/**
 * A TreeSet that also files its elements by 16x16 column, so the elements inside a rectangle are
 * found without walking the whole set. Changes through {@code add}, {@code remove}, {@code clear},
 * {@code addAll}, {@code pollFirst}, {@code pollLast} and {@code iterator().remove} are tracked;
 * removing through a sub-set or descending view is not.
 */
public final class ColumnTreeSet<E> extends TreeSet<E> {

    private static final long serialVersionUID = 1L;

    /** Read here and not in the mixin: the 1.16.5 mixin library cannot inspect JDK classes on Java 21. */
    public static final boolean ENABLED = !"false".equals(System.getProperty("multiforge.tickIndex"));
    public static final boolean VERIFY = Boolean.getBoolean("multiforge.tickIndex.verify");

    private final transient Comparator<? super E> order;
    private final transient ToIntFunction<E> x;
    private final transient ToIntFunction<E> z;
    private final transient Map<Long, TreeSet<E>> columns = new HashMap<>();

    public ColumnTreeSet(Comparator<? super E> order, ToIntFunction<E> x, ToIntFunction<E> z) {
        super(order);
        this.order = order;
        this.x = x;
        this.z = z;
    }

    private static long key(int columnX, int columnZ) {
        return ((long) columnX << 32) | (columnZ & 0xFFFFFFFFL);
    }

    private long keyOf(E element) {
        return key(x.applyAsInt(element) >> 4, z.applyAsInt(element) >> 4);
    }

    private void unfile(E element) {
        long key = keyOf(element);
        TreeSet<E> column = columns.get(key);
        if (column != null) {
            column.remove(element);
            if (column.isEmpty()) {
                columns.remove(key);
            }
        }
    }

    @Override
    public boolean add(E element) {
        if (!super.add(element)) {
            return false;
        }
        columns.computeIfAbsent(keyOf(element), k -> new TreeSet<>(order)).add(element);
        return true;
    }

    @Override
    public boolean addAll(Collection<? extends E> elements) {
        boolean changed = false;
        for (E element : elements) {
            changed |= add(element);
        }
        return changed;
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean remove(Object element) {
        if (!super.remove(element)) {
            return false;
        }
        unfile((E) element);
        return true;
    }

    @Override
    public void clear() {
        super.clear();
        columns.clear();
    }

    @Override
    public E pollFirst() {
        E element = super.pollFirst();
        if (element != null) {
            unfile(element);
        }
        return element;
    }

    @Override
    public E pollLast() {
        E element = super.pollLast();
        if (element != null) {
            unfile(element);
        }
        return element;
    }

    @Override
    public Iterator<E> iterator() {
        Iterator<E> all = super.iterator();
        return new Iterator<E>() {
            private E last;

            @Override
            public boolean hasNext() {
                return all.hasNext();
            }

            @Override
            public E next() {
                last = all.next();
                return last;
            }

            @Override
            public void remove() {
                all.remove();
                unfile(last);
            }
        };
    }

    /** Elements with minX &lt;= x &lt; maxX and minZ &lt;= z &lt; maxZ, in the set's order. */
    public List<E> within(int minX, int maxX, int minZ, int maxZ) {
        List<E> found = new ArrayList<>();
        if (minX >= maxX || minZ >= maxZ) {
            return found;
        }
        for (int cx = minX >> 4; cx <= (maxX - 1) >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= (maxZ - 1) >> 4; cz++) {
                TreeSet<E> column = columns.get(key(cx, cz));
                if (column == null) {
                    continue;
                }
                for (E element : column) {
                    int ex = x.applyAsInt(element);
                    int ez = z.applyAsInt(element);
                    if (ex >= minX && ex < maxX && ez >= minZ && ez < maxZ) {
                        found.add(element);
                    }
                }
            }
        }
        found.sort(order);
        return found;
    }

    /**
     * {@link #within} appended to {@code result}, taking the elements out of the set if asked. A null
     * result stays null when nothing is found. Called from the mixin, which cannot use JDK methods.
     */
    public List<E> take(List<E> result, int minX, int maxX, int minZ, int maxZ, boolean remove) {
        List<E> found = within(minX, maxX, minZ, maxZ);
        if (found.isEmpty()) {
            return result;
        }
        if (remove) {
            for (E element : found) {
                remove(element);
            }
        }
        if (result == null) {
            return found;
        }
        result.addAll(found);
        return result;
    }

    /** Whether {@link #within} matches {@code walked}, the answer of a walk over the whole set. */
    public boolean agrees(List<E> walked, int minX, int maxX, int minZ, int maxZ) {
        List<E> found = within(minX, maxX, minZ, maxZ);
        return walked == null ? found.isEmpty() : found.equals(walked);
    }
}
