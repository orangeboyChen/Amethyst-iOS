package net.neoforged.bus;

import java.lang.invoke.MethodHandle;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventListener;

// Bus 8.0.5 normally writes and defines a hidden class per subscriber. The
// only dynamic data in the two invoke bodies are the adapted target and receiver.
// Keep both per listener, including when multiple instances share one method.
final class BoundListeners {
    // In Bus 8.0.5 ListenerList identity is stable for the lifetime of its
    // owning bus. Its arrays and cancellation policy must still be read by
    // the original post path. Store only canonical lists returned by the bus.
    static final class Index {
        private static final int MASK = 255;
        private volatile Entry[] slots = new Entry[MASK + 1];

        ListenerList find(Class<?> type) {
            for (Entry e = slots[type.hashCode() & MASK]; e != null; e = e.next)
                if (type == e.type) return e.list;
            return null;
        }

        // Only cold posts publish. Never hold this monitor while the bus
        // constructs parent lists or calls mod code.
        synchronized ListenerList remember(ListenerList list, Class<?> type) {
            if (find(type) == null) {
                int bucket = type.hashCode() & MASK;
                Entry[] copy = slots.clone();
                copy[bucket] = new Entry(type, list, copy[bucket]);
                slots = copy;
            }
            return list;
        }
    }

    private static final class Entry {
        final Class<?> type;
        final ListenerList list;
        final Entry next;
        Entry(Class<?> type, ListenerList list, Entry next) {
            this.type = type;
            this.list = list;
            this.next = next;
        }
    }

    static EventListener create(MethodHandle target) { return new Static(target); }
    static EventListener create(MethodHandle target, Object receiver) { return new Instance(target, receiver); }

    // MethodHandle.invokeExact can propagate checked exceptions even though
    // EventListener.invoke has no throws clause. Preserve the exact throwable.
    @SuppressWarnings("unchecked")
    private static <T extends Throwable> void rethrow(Throwable t) throws T { throw (T)t; }

    private static final class Static extends GeneratedEventListener {
        private final MethodHandle target;
        Static(MethodHandle target) { this.target = target; }
        public void invoke(Event event) {
            try { target.invokeExact(event); }
            catch (Throwable t) { BoundListeners.<RuntimeException>rethrow(t); }
        }
    }
    private static final class Instance extends GeneratedEventListener {
        private final MethodHandle target;
        private final Object receiver;
        Instance(MethodHandle target, Object receiver) { this.target = target; this.receiver = receiver; }
        public void invoke(Event event) {
            try { target.invokeExact(receiver, event); }
            catch (Throwable t) { BoundListeners.<RuntimeException>rethrow(t); }
        }
    }
}
