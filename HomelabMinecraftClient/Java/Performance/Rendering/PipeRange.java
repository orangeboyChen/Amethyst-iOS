package com.nowcent.homelab.minecraftclient.performance;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

// Adjacent connections on a single pipe ask the same question during one
// block entity pass. The first answer always comes from the transformed mod.
public final class PipeRange {
    public static final PipeRange CLIENT = new PipeRange();
    private Thread owner;
    private BlockPos pos;
    private Vec3 eye;
    private int camera;
    private boolean result;

    public void begin() {
        pos = null;
        owner = Thread.currentThread();
    }

    public void end() {
        owner = null;
        pos = null;
        eye = null;
    }

    public boolean active() { return owner == Thread.currentThread(); }

    public boolean matches(BlockPos p, Vec3 view, int id) {
        return p == pos && view == eye && id == camera;
    }

    public boolean value() { return result; }

    public boolean remember(BlockPos p, Vec3 view, int id, boolean visible) {
        pos = p;
        eye = view;
        camera = id;
        return result = visible;
    }
}
