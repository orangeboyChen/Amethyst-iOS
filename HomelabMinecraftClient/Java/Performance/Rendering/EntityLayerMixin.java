package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.nowcent.homelab.minecraftclient.performance.ClientRenderOptions;
import java.util.function.BiFunction;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

// Vanilla permanently memoizes this function with a Pair key. Repeated
// animal textures can reuse its actual result without building that key.
// Only touch these bounded slots on the render thread.
@Mixin(value=RenderType.class, remap=false)
abstract class EntityLayerMixin {
    @Unique private static final Object[] homelab$textures = new Object[8];
    @Unique private static final Object[] homelab$layers = new Object[8];
    @Unique private static int homelab$next;

    @Redirect(method="entityCutoutNoCull(Lnet/minecraft/resources/ResourceLocation;Z)Lnet/minecraft/client/renderer/RenderType;",
        at=@At(value="INVOKE",target="Ljava/util/function/BiFunction;apply(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
        require=1,allow=1)
    private static Object homelab$cutout(BiFunction<Object,Object,Object> lookup, Object texture, Object outline) {
        if (!ClientRenderOptions.drawReuse || outline!=Boolean.TRUE || texture==null
                || !RenderSystem.isOnRenderThread()) return lookup.apply(texture,outline);
        for (int i=0;i<8;i++) if (homelab$textures[i]==texture) return homelab$layers[i];
        Object value=lookup.apply(texture,outline);
        int slot=homelab$next++ & 7;
        homelab$layers[slot]=value;
        homelab$textures[slot]=texture;
        return value;
    }
}
