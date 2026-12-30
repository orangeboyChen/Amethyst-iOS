package com.nowcent.homelab.minecraftclient.performance;

public interface UniformUpload {
    // Only called inside ShaderInstance.apply after its render-thread assertion.
    void homelab$uploadBound();
}
