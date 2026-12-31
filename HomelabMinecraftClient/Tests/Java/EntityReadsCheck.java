import net.minecraft.network.syncher.*;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import java.util.*;

public class EntityReadsCheck {
    public static void main(String[] args) throws Exception {
        var node = new ClassNode();
        new ClassReader(SynchedEntityData.class.getName()).accept(node,0);
        var get = node.methods.stream().filter(m -> m.name.equals("get")).findFirst().orElseThrow();
        var ops = new ArrayList<String>();
        for (var i : get.instructions) {
            if (i instanceof MethodInsnNode m) ops.add(m.name);
            if (i instanceof FieldInsnNode f) ops.add(f.name);
        }
        if (!ops.equals(List.of("itemsById","id","getValue"))) throw new AssertionError(ops);
        var ctor = SynchedEntityData.class.getDeclaredConstructor(SyncedDataHolder.class, SynchedEntityData.DataItem[].class);
        ctor.setAccessible(true);
        var slots = new SynchedEntityData.DataItem<?>[255];
        var holder = new SyncedDataHolder() {
            int notifications;
            @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) { notifications++; }
            @Override public void onSyncedDataUpdated(List<SynchedEntityData.DataValue<?>> updates) {
                throw new AssertionError("Unexpected batch update");
            }
        };
        var data = ctor.newInstance(holder, slots);
        for (int i=0; i<slots.length; ++i) {
            var key = new EntityDataAccessor<Integer>(i,null);
            var slot = new SynchedEntityData.DataItem<>(key,i);
            slots[i] = slot;
            if (data.get(key) != i || key.id() != i) throw new AssertionError("id");
            for (int j=0; j<512; ++j) {
                slot.setValue(i+j);
                if (data.get(key) != i+j) throw new AssertionError("stale read");
            }
            data.set(key,i);
            data.set(key,i);
            data.set(key,i,true);
            if (holder.notifications != (i+1)*2 || !data.isDirty() || !slot.isDirty() || data.get(key) != i)
                throw new AssertionError("update dispatch");
            slots[i] = new SynchedEntityData.DataItem<Integer>(key,0) {
                @Override public Integer getValue() { return -1; }
            };
            if (data.get(key) != -1) throw new AssertionError("virtual getter");
        }
        try { data.get(new EntityDataAccessor<>(255,null)); throw new AssertionError("invalid id"); }
        catch (ArrayIndexOutOfBoundsException expected) {}
        try { data.get(null); throw new AssertionError("null accessor"); }
        catch (NullPointerException expected) {}
        System.out.println("PASS entity lookup, 255 ids, 130560 live updates, dirty flags, callbacks, custom getters and invalid keys");
    }
}
