package com.nowcent.homelab.minecraftclient.performance.mixin;

import com.mojang.blaze3d.shaders.Uniform;
import com.nowcent.homelab.minecraftclient.performance.UniformUpload;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = Uniform.class, remap = false)
abstract class UniformUploadMixin implements UniformUpload {
    @Shadow private int location;
    @Shadow @Final private int type;
    @Shadow @Final private IntBuffer intValues;
    @Shadow @Final private FloatBuffer floatValues;
    @Shadow private boolean dirty;

    // Uniform owns direct buffers. Read the current location, data and limit on
    // every upload, even when dirty is false. Veil can relink programs and
    // other renderers can edit their GL state between consecutive applies.
    @Override
    public void homelab$uploadBound() {
        if (type < 0 || type > 10) {
            ((Uniform)(Object)this).upload();
            return;
        }
        dirty = false;
        // Vectors use rewind (preserve the caller's limit), matrices clear
        // (restore full capacity). Both reset position and discard any mark.
        if (type <= 3) {
            int n = intValues.rewind().limit() / (type + 1);
            long src = MemoryUtil.memAddress0(intValues);
            switch (type) {
                case 0 -> GL20C.nglUniform1iv(location, n, src);
                case 1 -> GL20C.nglUniform2iv(location, n, src);
                case 2 -> GL20C.nglUniform3iv(location, n, src);
                case 3 -> GL20C.nglUniform4iv(location, n, src);
            }
        } else if (type <= 7) {
            int n = floatValues.rewind().limit() / (type - 3);
            long src = MemoryUtil.memAddress0(floatValues);
            switch (type) {
                case 4 -> GL20C.nglUniform1fv(location, n, src);
                case 5 -> GL20C.nglUniform2fv(location, n, src);
                case 6 -> GL20C.nglUniform3fv(location, n, src);
                case 7 -> GL20C.nglUniform4fv(location, n, src);
            }
        } else {
            int n = floatValues.clear().limit();
            long src = MemoryUtil.memAddress0(floatValues);
            switch (type) {
                case 8 -> GL20C.nglUniformMatrix2fv(location, n / 4, false, src);
                case 9 -> GL20C.nglUniformMatrix3fv(location, n / 9, false, src);
                case 10 -> GL20C.nglUniformMatrix4fv(location, n / 16, false, src);
            }
        }
    }
}
