import com.nowcent.homelab.minecraftclient.performance.ParcelCache;
import com.nowcent.homelab.minecraftclient.performance.MachineLoad;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

public final class ParcelCheck {
    private static void check(boolean result) { if (!result) throw new AssertionError(); }
    public static void main(String[] args) {
        var cache = new ParcelCache();
        var registry = new HolderLookup.Provider();
        var tag = new CompoundTag();
        var inner = new CompoundTag();
        tag.putString("id","create:cardboard_package_10x8");
        tag.put("components",inner);
        inner.putString("address","A");
        var saved = tag.copy();
        var item = cache.read(registry,tag).orElseThrow();
        item.count = 0;
        inner.putString("address","B");
        var copy = cache.read(registry,saved).orElseThrow();
        check(copy != item && copy.count == 1 && ItemStack.parses == 1);
        check(cache.read(registry,tag).isPresent() && ItemStack.parses == 2);
        registry = new HolderLookup.Provider();
        check(cache.read(registry,tag).isPresent() && ItemStack.parses == 3);
        for (int i=0;i<65;i++) {
            tag.putInt("Slot",i);
            cache.read(registry,tag);
        }
        tag.putInt("Slot",0);
        cache.read(registry,tag);
        check(ItemStack.parses == 69);
        tag.putString("id","minecraft:stone");
        for (int i=0;i<2;i++) cache.read(registry,tag);
        check(ItemStack.parses == 71);
        tag.putString("id","create:rare_simi_package");
        tag.putByteArray("contents",new byte[33000]);
        for (int i=0;i<2;i++) cache.read(registry,tag);
        check(ItemStack.parses == 73);
        tag.remove("contents");
        tag.putBoolean("invalid",true);
        for (int i=0;i<2;i++) check(cache.read(registry,tag).isEmpty());
        check(ItemStack.parses == 75);
        check(!MachineLoad.reducePanel(256) && MachineLoad.reducePanel(257));
        check(!MachineLoad.supported("net.minecraft.world.level.block.entity.ChestBlockEntity"));
        check(MachineLoad.supported("com.simibubi.create.content.fluids.pipes.FluidPipeBlockEntity"));
        check(!MachineLoad.supported("other.mod.FluidPipeBlockEntity"));
        System.out.println("PASS real nested NBT keys, isolation, registry switch, eviction, failed decode, size and machine limits");
    }
}
