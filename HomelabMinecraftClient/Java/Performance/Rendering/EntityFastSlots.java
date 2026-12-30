package com.nowcent.homelab.minecraftclient.performance;

import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Zero interprets a full VarHandle dispatch on every AtomicReferenceArray.get.
 * Keep the storage creator's reads local while that thread is the sole writer.
 * A foreign write retires the mirror before touching the authoritative array.
 */
public final class EntityFastSlots {
    private final Thread owner = Thread.currentThread();
    private volatile Object[] local;

    // Only for a newly constructed, empty chunk storage.
    public EntityFastSlots(int count) {
        local = new Object[count];
    }

    public Object read(AtomicReferenceArray<Object> slots, int index) {
        Object[] mirror = local;
        return mirror != null && Thread.currentThread() == owner ? mirror[index] : slots.get(index);
    }

    private Object[] writer() {
        if (Thread.currentThread() != owner) local = null;
        return local;
    }

    public Object replace(AtomicReferenceArray<Object> slots, int index, Object value) {
        Object[] mirror = writer();
        Object old = slots.getAndSet(index, value);
        if (mirror != null) mirror[index] = value;
        return old;
    }

    public boolean compare(AtomicReferenceArray<Object> slots, int index, Object old, Object value) {
        Object[] mirror = writer();
        boolean updated = slots.compareAndSet(index, old, value);
        if (updated && mirror != null) mirror[index] = value;
        return updated;
    }
}
