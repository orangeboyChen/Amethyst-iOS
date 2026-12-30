package com.nowcent.homelab.minecraftclient.performance;

import com.nowcent.homelab.minecraftclient.performance.mixin.ShapeGrid;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

// Preserve the complete coordinate grid, including interior boundaries.
// A list of bounding boxes can lose boundaries when Minecraft merges boxes.
final class LeafGeometry extends ArrayVoxelShape {
    private LeafGeometry(DiscreteVoxelShape grid, double[] x, double[] y, double[] z) {
        super(grid, x, y, z);
    }

    private static double[] axis(DataInput input) throws IOException {
        int size = input.readUnsignedByte();
        if (size == 0 || size > 64) throw new IOException("Invalid shape size");
        double[] points = new double[size + 1];
        for (int i = 0; i <= size; i++) {
            double value = input.readDouble();
            if (!Double.isFinite(value) || (i > 0 && value <= points[i - 1]))
                throw new IOException("Invalid axis");
            points[i] = value;
        }
        return points;
    }

    static VoxelShape read(DataInput input) throws IOException {
        double[] x = axis(input), y = axis(input), z = axis(input);
        var grid = new BitSetDiscreteVoxelShape(x.length - 1, y.length - 1, z.length - 1);
        int bits = 0;
        for (int i = 0; i < x.length - 1; i++) {
            for (int j = 0; j < y.length - 1; j++) {
                for (int k = 0; k < z.length - 1; k++) {
                    if (bits == 0) bits = 256 | input.readUnsignedByte();
                    if ((bits & 1) != 0) grid.fill(i, j, k);
                    bits >>>= 1;
                    if (bits == 1) bits = 0;
                }
            }
        }
        return new LeafGeometry(grid, x, y, z);
    }

    static void write(DataOutput output, VoxelShape shape) throws IOException {
        DiscreteVoxelShape grid = ((ShapeGrid)shape).homelab$grid();
        for (Axis axis : Axis.values()) {
            var points = shape.getCoords(axis);
            if (points.size() < 2 || points.size() > 65) throw new IOException("Unsupported shape size");
            output.writeByte(points.size() - 1);
            for (int i = 0; i < points.size(); i++) output.writeDouble(points.getDouble(i));
        }
        int bits = 0, mask = 1;
        for (int i = 0; i < grid.getXSize(); i++) {
            for (int j = 0; j < grid.getYSize(); j++) {
                for (int k = 0; k < grid.getZSize(); k++) {
                    if (grid.isFull(i, j, k)) bits |= mask;
                    mask <<= 1;
                    if (mask == 256) {
                        output.writeByte(bits);
                        bits = 0;
                        mask = 1;
                    }
                }
            }
        }
        if (mask != 1) output.writeByte(bits);
    }
}
