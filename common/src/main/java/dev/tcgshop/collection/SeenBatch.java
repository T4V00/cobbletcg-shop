package dev.tcgshop.collection;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 1.4.0 (X): sends a batch of "card seen" ids safely (client.binder.ClientCollection; shared so the selftest can run it on
 * a dedicated server). The ids are copied before joining, so a change to the pending set while sending (e.g. a reset
 * from another thread on disconnect) cannot throw a ConcurrentModificationException; only the ids that were actually
 * sent are removed afterwards, and a send failure (no connection any more) is caught and leaves them pending.
 */
public final class SeenBatch {
    private SeenBatch() {}

    /**
     * @param pending the ids waiting to be sent (left untouched on failure)
     * @param send    sends the comma-joined ids (may throw when the connection is gone)
     * @return true when the batch was sent (or there was nothing to send)
     */
    public static boolean flush(Set<String> pending, Consumer<String> send) {
        List<String> copy;
        try {
            copy = new ArrayList<>(pending);
        } catch (RuntimeException e) {
            return false; // modified while copying: try again on the next flush
        }
        if (copy.isEmpty()) return true;
        try {
            send.accept(String.join(",", copy));
        } catch (RuntimeException e) {
            return false; // no connection: the server keeps them marked as new
        }
        copy.forEach(pending::remove);
        return true;
    }
}
