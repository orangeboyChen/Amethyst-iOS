package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.nowcent.homelab.minecraftclient.performance.HudBatch;
import java.lang.invoke.*;
import java.nio.ByteBuffer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.gui.MapRenderer$MapInstance", remap = false)
abstract class MapPixelsMixin {
    @Shadow private MapItemSavedData data;
    @Shadow @Final private DynamicTexture texture;
    @Unique private static final int[] homelab$palette = new int[256];
    @Unique private static final MethodHandle homelab$map = homelab$lookupMap();
    @Unique private static boolean homelab$reportedMap;

    @Unique private static MethodHandle homelab$lookupMap() {
        if (!HudBatch.enabled || Boolean.getBoolean("homelab.disableMapPixels")) return null;
        try {
            return MethodHandles.publicLookup().findStatic(ClassLoader.getSystemClassLoader().loadClass("LightGrid"),
                "map", MethodType.methodType(boolean.class, byte[].class, int[].class, ByteBuffer.class));
        } catch (ReflectiveOperationException e) { return null; }
    }

    @Inject(method = "updateTexture", at = @At("HEAD"), cancellable = true, require = 1)
    private void homelab$updateMap(CallbackInfo ci) throws Throwable {
        if (homelab$map == null || !RenderSystem.isOnRenderThread() || texture.getClass() != DynamicTexture.class) return;
        NativeImage image = texture.getPixels();
        if (image == null || image.getClass() != NativeImage.class || image.getWidth() != 128 ||
                image.getHeight() != 128 || image.format() != NativeImage.Format.RGBA) return;
        long address = ((LightImageAccess)(Object)image).homelab$lightAddress();
        if (address == 0) return;
        for (int i = 0; i < 256; ++i) homelab$palette[i] = MapColor.getColorFromPackedId((byte)i);
        if (!(boolean)homelab$map.invokeExact(data.colors, homelab$palette, MemoryUtil.memByteBuffer(address, 65536))) return;
        texture.upload();
        if (!homelab$reportedMap) {
            homelab$reportedMap = true;
            if ("1".equals(System.getenv("HOMELAB_PROFILE"))) System.err.println("[MapPixels] native map active");
        }
        ci.cancel();
    }
}
