package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.CollisionSection;
import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PalettedContainer.class, remap = false)
abstract class CollisionPaletteMixin<T> implements CollisionSection {
    @Shadow private volatile PalettedContainer.Data<T> data;
    @Shadow @Final private PalettedContainer.Strategy strategy;
    @Unique private Palette<T> homelab$palette;
    @Unique private byte[] homelab$flags;
    @Unique private byte[] homelab$suffocation;
    @Unique private long[] homelab$contacts;

    // Packet reads may repopulate the same palette in a different order.
    @Inject(method = "read", at = @At("HEAD"), require = 1)
    private void homelab$invalidate(CallbackInfo ci) {
        homelab$palette = null;
        homelab$flags = null;
        homelab$contacts = null;
        homelab$suffocation = null;
    }

    @Unique
    private boolean homelab$prepare(BitStorage storage, Palette<T> palette) {
        if (strategy != PalettedContainer.Strategy.SECTION_STATES || storage.getClass() != SimpleBitStorage.class
                || storage.getSize() != 4096 || (palette.getClass() != LinearPalette.class
                && palette.getClass() != HashMapPalette.class)) return false;
        int n = palette.getSize();
        if (n < 1 || n > 256) return false;
        // Palette IDs are append-only between reads. Resizes replace the
        // palette. Only immutable state properties are cached, never positions.
        if (palette != homelab$palette || homelab$flags.length != n) {
            byte[] flags = new byte[n];
            for (int i=0; i<n; i++) {
                if (!(palette.valueFor(i) instanceof BlockState state)) return false;
                if (state != Blocks.AIR.defaultBlockState())
                    flags[i] = (byte)(1 | (state.hasLargeCollisionShape() ? 2 : 0)
                                        | (state.is(Blocks.MOVING_PISTON) ? 4 : 0));
                // Only a literal Block with its own cached full shape can
                // stand in for a floor. No contextual or subclass callbacks.
                if (flags[i] == 1 && state.getClass() == BlockState.class
                        && state.getBlock().getClass() == Block.class && !state.getBlock().hasDynamicShape()
                        && state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) == Shapes.block())
                    flags[i] |= 16;
                // The stock getter reads the cached fluidState field. Never
                // memoize a mod subclass's potentially dynamic override.
                if (state.getClass() != BlockState.class || state.getFluidState() != Fluids.EMPTY.defaultFluidState())
                    flags[i] |= 8;
            }
            homelab$flags = flags;
            homelab$contacts = null;
            homelab$suffocation = null;
            homelab$palette = palette;
        }
        return true;
    }

    // Only these exact stock Create classes select geometry entirely by
    // block state. Unknown shapes keep a zero count, forcing vanilla handling.
    @Unique
    private long[] homelab$buildContacts(Palette<T> palette) {
        int n = homelab$flags.length, end = n+1;
        long[] table = new long[end+6*n];
        table[0] = n;
        for (int i=0; i<n; ++i) {
            table[i+1] = homelab$flags[i] & 7;
            if (table[i+1] == 0) continue;
            var state = (BlockState)palette.valueFor(i);
            if (state.getClass() != BlockState.class || state.getBlock().hasDynamicShape()) continue;
            if ((homelab$flags[i]&16) == 0) {
                String name = state.getBlock().getClass().getName();
                if (!name.equals("com.simibubi.create.content.kinetics.simpleRelays.CogWheelBlock")
                        && !name.equals("com.simibubi.create.content.kinetics.simpleRelays.ShaftBlock")
                        && !name.equals("com.simibubi.create.content.kinetics.motor.CreativeMotorBlock")) continue;
            }
            var boxes = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
            if (boxes.isEmpty() || boxes.size()>64 || end+6*boxes.size()>24833) continue;
            if (end + boxes.size()*6 > table.length)
                table = java.util.Arrays.copyOf(table, Math.max(2*table.length,end+boxes.size()*6));
            table[i+1] |= ((long)end<<16) | (boxes.size()<<8);
            // Preserve all six coordinates. Modded shapes may include small
            // offsets outside the model grid, even on a standard machine.
            for (var b : boxes) {
                table[end++]=Double.doubleToRawLongBits(b.minX);
                table[end++]=Double.doubleToRawLongBits(b.minY);
                table[end++]=Double.doubleToRawLongBits(b.minZ);
                table[end++]=Double.doubleToRawLongBits(b.maxX);
                table[end++]=Double.doubleToRawLongBits(b.maxY);
                table[end++]=Double.doubleToRawLongBits(b.maxZ);
            }
        }
        return java.util.Arrays.copyOf(table,end);
    }

    @Override
    public int homelab$contact(int x, int y, int z, int w, int h, int d, double left, double feet, double back) {
        var current = data;
        var storage = current.storage();
        if (!homelab$prepare(storage, current.palette())) return -1;
        if (homelab$contacts == null) homelab$contacts = homelab$buildContacts(current.palette());
        try {
            return (int)CollisionSection.CONTACT.invokeExact(storage.getRaw(), storage.getBits(),
                homelab$contacts, x,y,z,w,h,d,left,feet,back);
        } catch (Throwable error) {
            throw new IllegalStateException("Native contact scan failed", error);
        }
    }

    @Override
    public boolean homelab$floor(int x, int y, int z, int w, int d) {
        var current = data;
        var storage = current.storage();
        if (!homelab$prepare(storage, current.palette())) return false;
        try {
            return (boolean)CollisionSection.FLOOR.invokeExact(storage.getRaw(), storage.getBits(),
                homelab$flags, x,y,z,w,d);
        } catch (Throwable error) {
            throw new IllegalStateException("Native floor scan failed", error);
        }
    }

    @Override
    public boolean homelab$dry(int x, int y, int z, int w, int h, int d) {
        var current = data;
        var storage = current.storage();
        if (CollisionSection.DRY == null || !homelab$prepare(storage, current.palette())) return false;
        try {
            return (boolean)CollisionSection.DRY.invokeExact(storage.getRaw(), storage.getBits(),
                homelab$flags, x, y, z, w, h, d);
        } catch (Throwable error) {
            throw new IllegalStateException("Native fluid scan failed", error);
        }
    }

    @Override
    public int homelab$first(int x, int y, int z, int w, int h, int d, int start, boolean suffocation) {
        var current = data;
        var storage = current.storage();
        if (!homelab$prepare(storage, current.palette())) return -1;
        int n = homelab$flags.length;
        // BlockCollisions invokes isSuffocating before testing edge shape
        // flags. Preserve every non-air callback, even on faces and edges.
        if (suffocation && homelab$suffocation == null) {
            byte[] all = new byte[n];
            for (int i=0; i<n; i++) if ((homelab$flags[i] & 1) != 0) all[i] = 7;
            homelab$suffocation = all;
        }
        byte[] table = suffocation ? homelab$suffocation : homelab$flags;
        try {
            return (int)CollisionSection.FIRST.invokeExact(storage.getRaw(), storage.getBits(),
                table, x, y, z, w, h, d, start);
        } catch (Throwable error) {
            throw new IllegalStateException("Native block scan failed", error);
        }
    }
}
