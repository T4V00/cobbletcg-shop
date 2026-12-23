package dev.tcgshop.client.binder;

/**
 * 1.5.0: a generation counter that moves whenever the watched object is replaced (by identity), for data the server
 * sends as a whole new object each time (ClientSocial.displays). A cache keyed on {@link #of} can never miss a new
 * packet, and an unchanged reference keeps the same generation. Pure Java (no client classes): GuiCacheSelfTest checks
 * it on a server.
 */
public final class RefGen {
    private Object seen;
    private boolean started;
    private int gen;

    /** The generation of {@code current}: unchanged while it is the same object as the last call's. */
    public synchronized int of(Object current) {
        if (!started || current != seen) {
            seen = current;
            started = true;
            gen++;
        }
        return gen;
    }
}
