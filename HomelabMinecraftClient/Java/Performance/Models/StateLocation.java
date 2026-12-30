package com.nowcent.homelab.minecraftclient.performance;

import net.minecraft.client.resources.model.ModelResourceLocation;

public interface StateLocation {
    void homelab$record(ModelResourceLocation location);
    ModelResourceLocation homelab$takeLocation();
}
