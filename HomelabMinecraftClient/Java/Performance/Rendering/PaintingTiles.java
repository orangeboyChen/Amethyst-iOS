package com.nowcent.homelab.minecraftclient.performance;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

// Captured from the game's own renderer with identity pose, one six-face
// block per tile. UVs already address the atlas, including the side strips.
public record PaintingTiles(int width, int height, int[][] vertices) {
    public static PaintingTiles capture(int width, int height, ByteBuffer data) {
        if (width <= 0 || width > 16 || height <= 0 || height > 16
                || data.remaining() != width * height * 24 * 36) return null;
        var src = data.duplicate().order(ByteOrder.nativeOrder()).asIntBuffer();
        int[][] tiles = new int[width * height][24 * 9];
        for (int[] tile : tiles) src.get(tile);
        return new PaintingTiles(width, height, tiles);
    }

    public BlockPos lightPosition(int index, Direction facing, double x, double y, double z,
                                  int blockX, int blockZ) {
        // Vanilla visits columns before rows. Reverse the horizontal offset
        // for the south and west walls, sampling the center of each block.
        double dx = index / height + 0.5 - width * 0.5;
        double dy = index % height + 0.5 - height * 0.5;
        if (facing == Direction.NORTH) blockX = (int)Math.floor(x + dx);
        if (facing == Direction.SOUTH) blockX = (int)Math.floor(x - dx);
        if (facing == Direction.WEST) blockZ = (int)Math.floor(z - dx);
        if (facing == Direction.EAST) blockZ = (int)Math.floor(z + dx);
        return new BlockPos(blockX, (int)Math.floor(y + dy), blockZ);
    }
}
