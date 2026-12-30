package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.nowcent.homelab.minecraftclient.performance.RemoteMob;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.*;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.injection.Redirect;
import com.nowcent.homelab.minecraftclient.performance.ClientRenderOptions;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = LivingEntity.class, remap = false)
abstract class MobInterpolation extends Entity implements RemoteMob {
    @Shadow protected int lerpSteps, lerpHeadSteps;
    @Shadow protected double lerpX, lerpY, lerpZ, lerpYRot, lerpXRot, lerpYHeadRot;
    @Shadow public float yHeadRot, yHeadRotO;
    @Unique private double[] homelab$pose;
    @Unique private static boolean homelab$reportedMotion;

    protected MobInterpolation(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Unique private static final boolean homelab$fastFrost = HudBatch.enabled
        && !Boolean.getBoolean("homelab.disableFrostGuard");
    @Unique private static final boolean homelab$profile = "1".equals(System.getenv("HOMELAB_PROFILE"));
    @Unique private static int homelab$frostSkips;
    @Unique private byte homelab$mobType;
    @Unique private static final boolean homelab$pushGuard = HudBatch.enabled
        && !Boolean.getBoolean("homelab.disablePushGuard");
    @Unique private static int homelab$pushSkips;

    @Unique
    private boolean homelab$stockMob() {
        if (homelab$mobType == 0)
            homelab$mobType = (byte)(((Object)this instanceof Mob
                && getClass().getName().startsWith("net.minecraft.world.entity.")) ? 1 : -1);
        return homelab$mobType == 1;
    }

    // In 1.21.1 the client query targets only Player, and pushableBy
    // requires isLocalPlayer(). Keep the full query for contact, unknown
    // player types, transitions and worlds with transformed entity lookups.
    @Inject(method = "pushEntities()V", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$noPlayerContact(CallbackInfo ci) {
        if (!homelab$pushGuard || !(level() instanceof ClientLevel level)
                || level.getClass() != ClientLevel.class || !homelab$stockMob()) return;
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread() || mc.level != level || mc.hasSingleplayerServer()) return;
        LocalPlayer self = mc.player;
        if (self == null || self.getClass() != LocalPlayer.class || self.level() != level
                || self.isRemoved() || getBoundingBox().intersects(self.getBoundingBox())) return;
        var players = level.players();
        boolean tracked = false;
        for (int i = 0, n = players.size(); i < n; ++i) {
            var player = players.get(i);
            if (player == self) tracked = true;
            else if (player.getClass() != RemotePlayer.class) return;
        }
        if (!tracked) return;
        var container = SubLevelContainer.getContainer(level);
        if (container == null || container.getLoadedCount() != 0) return;
        if (homelab$profile && ++homelab$pushSkips % 2000 == 0)
            System.err.println("[Collision] no player contact=" + homelab$pushSkips);
        ci.cancel();
    }

    // aiStep removes any old modifier before calling tryAddFrost. The latter
    // can only add a new one with positive frozen ticks. Check that cheap,
    // live condition before looking up the supporting block a second time.
    @Inject(method = "tryAddFrost", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$unfrozen(CallbackInfo ci) {
        if (!homelab$fastFrost || !(level() instanceof ClientLevel)) return;
        if (!homelab$stockMob() || getTicksFrozen() > 0) return;
        if (homelab$profile && ++homelab$frostSkips % 1000 == 0)
            System.err.println("[Collision] unfrozen mobs=" + homelab$frostSkips);
        ci.cancel();
    }

    @Unique private byte homelab$livestock;
    @Unique private static int homelab$fireSkips, homelab$controlSkips, homelab$controlChecks;

    @Unique
    private boolean homelab$clientLivestock() {
        if (!ClientRenderOptions.mobWork || !HudBatch.enabled) return false;
        if (homelab$livestock == 0) {
            Class<?> type = getClass();
            homelab$livestock = (byte)((type == Cow.class || type == Sheep.class ||
                type == Chicken.class || type == Pig.class) ? 1 : -1);
        }
        return homelab$livestock > 0 && level().getClass() == ClientLevel.class;
    }

    // Only the second alive branch decides whether to extinguish. On the
    // client extinguishFire only writes zero to remainingFireTicks. Avoid
    // the rain, bubble and fluid probes when this would be a no-op. Keep
    // the original branch for fluid predicates and any intervening fire.
    @Redirect(method = "baseTick()V", require = 1, allow = 1, at = @At(value = "INVOKE", ordinal = 1,
        target = "Lnet/minecraft/world/entity/LivingEntity;isAlive()Z"))
    private boolean homelab$needsExtinguishCheck(LivingEntity self) {
        if (!homelab$clientLivestock() || self.getRemainingFireTicks() != 0 || self.isInFluidType())
            return self.isAlive();
        if (homelab$profile && ++homelab$fireSkips % 5000 == 0)
            System.err.println("[Collision] redundant fire=" + homelab$fireSkips);
        return false;
    }

    // Without a passenger the control test resolves to isEffectiveAi,
    // always false for these client-only mobs. Keep the original travel,
    // interpolation and animation paths. Check the live passenger list.
    @Redirect(method = {"aiStep()V", "travel(Lnet/minecraft/world/phys/Vec3;)V"},
        require = 2, allow = 2, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LivingEntity;isControlledByLocalInstance()Z"))
    private boolean homelab$remoteControl(LivingEntity self) {
        if (!homelab$clientLivestock() || self.isVehicle()) return self.isControlledByLocalInstance();
        if (homelab$profile) {
            if ((homelab$controlSkips & 127) == 0) {
                if (self.isControlledByLocalInstance()) throw new AssertionError("Livestock control mismatch");
                homelab$controlChecks++;
            }
            if (++homelab$controlSkips % 10000 == 0)
                System.err.println("[Collision] remote control=" + homelab$controlSkips + " checked=" + homelab$controlChecks);
        }
        return false;
    }

    @Unique private static int homelab$steps, homelab$checked;

    // Accelerate the actual AI step, without skipping a tick. LivingEntity
    // still owns both countdowns, head tracking, packet sync and velocity.
    @Redirect(method = "aiStep", require = 1, allow = 1, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LivingEntity;lerpPositionAndRotationStep(IDDDDD)V"))
    private void homelab$move(LivingEntity self, int steps, double x, double y, double z, double yaw, double pitch) {
        Class<?> type = self.getClass();
        if (ClientRenderOptions.mobStep && HudBatch.enabled && self == (Object)this && steps > 0
                && (type == Cow.class || type == Sheep.class || type == Pig.class || type == Chicken.class)
                && level() == Minecraft.getInstance().level && !isPassenger() && !isVehicle()) {
            if (homelab$pose == null) homelab$pose = new double[12];
            double[] p = homelab$pose;
            p[0] = getX(); p[1] = getY(); p[2] = getZ();
            p[3] = getYRot(); p[4] = getXRot();
            p[6] = x; p[7] = y; p[8] = z; p[9] = yaw; p[10] = pitch;
            if (RemoteMob.Step.advance(p, steps, 0)) {
                if (homelab$profile) {
                    if ((homelab$steps & 31) == 0) {
                        double t = 1.0 / steps;
                        if (p[0] != Mth.lerp(t,getX(),x) || p[1] != Mth.lerp(t,getY(),y)
                                || p[2] != Mth.lerp(t,getZ(),z) || p[3] != Mth.rotLerp(t,getYRot(),yaw)
                                || p[4] != Mth.lerp(t,getXRot(),pitch)) throw new AssertionError("Mob pose mismatch");
                        homelab$checked++;
                    }
                    if (++homelab$steps % 500 == 0)
                        System.err.println("[Collision] normal poses=" + homelab$steps + " checked=" + homelab$checked);
                }
                double px = p[0], py = p[1], pz = p[2];
                float ry = (float)p[3], rx = (float)p[4];
                setPos(px, py, pz);
                setRot(ry, rx);
                return;
            }
        }
        lerpPositionAndRotationStep(steps,x,y,z,yaw,pitch);
    }

    @Override
    public boolean homelab$advanceRemotePose() {
        if (lerpSteps <= 0 && lerpHeadSteps <= 0) return true;
        if (homelab$pose == null) homelab$pose = new double[12];
        double[] p = homelab$pose;
        p[0] = getX(); p[1] = getY(); p[2] = getZ();
        p[3] = getYRot(); p[4] = getXRot(); p[5] = yHeadRot;
        p[6] = lerpX; p[7] = lerpY; p[8] = lerpZ;
        p[9] = lerpYRot; p[10] = lerpXRot; p[11] = lerpYHeadRot;
        if (!RemoteMob.Step.advance(p, lerpSteps, lerpHeadSteps)) return false;
        // Use vanilla setters to retain bounding boxes and section notifications.
        setOldPosAndRot();
        yHeadRotO = yHeadRot;
        if (lerpSteps > 0) {
            setPos(p[0], p[1], p[2]);
            setRot((float)p[3], (float)p[4]);
            lerpSteps--;
        }
        if (lerpHeadSteps > 0) {
            yHeadRot = (float)p[5];
            lerpHeadSteps--;
        }
        if (!homelab$reportedMotion) {
            homelab$reportedMotion = true;
            System.err.println("[HOMELAB] native remote pose active");
        }
        return true;
    }
}
