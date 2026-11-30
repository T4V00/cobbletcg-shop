package dev.tcgshop.client.binder;

import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.function.Predicate;

/**
 * 1.4.0 (O, B2): a LinkedHashSet that counts its modifications, so a screen can cache what it derives from the set
 * (selection totals, a filtered layout) and recompute only when the set really changed, instead of walking it every frame.
 * Every mutation path bumps {@link #mods()} when it changes the contents: add, remove, clear, removeIf, retainAll,
 * removeAll, addAll (through add) and the iterator's remove. Pure Java (no client classes): GuiCacheSelfTest checks it on
 * a dedicated server.
 */
public final class TrackedSet<E> extends LinkedHashSet<E> {
    private int mods;

    /** Changes whenever the contents changed (never goes back to an older value while the set lives). */
    public int mods() { return mods; }

    @Override
    public boolean add(E e) {
        boolean changed = super.add(e);
        if (changed) mods++;
        return changed;
    }

    @Override
    public boolean remove(Object o) {
        boolean changed = super.remove(o);
        if (changed) mods++;
        return changed;
    }

    @Override
    public void clear() {
        if (!isEmpty()) mods++;
        super.clear();
    }

    @Override
    public boolean removeIf(Predicate<? super E> filter) {
        boolean changed = super.removeIf(filter);
        if (changed) mods++;
        return changed;
    }

    @Override
    public boolean retainAll(Collection<?> c) {
        boolean changed = super.retainAll(c);
        if (changed) mods++;
        return changed;
    }

    @Override
    public boolean removeAll(Collection<?> c) {
        boolean changed = super.removeAll(c);
        if (changed) mods++;
        return changed;
    }

    @Override
    public Iterator<E> iterator() {
        Iterator<E> it = super.iterator();
        return new Iterator<>() {
            @Override public boolean hasNext() { return it.hasNext(); }

            @Override public E next() { return it.next(); }

            @Override
            public void remove() {
                it.remove();
                mods++;
            }
        };
    }
}
