package com.nowcent.homelab.minecraftclient.performance;

import com.google.common.collect.ArrayTable;
import com.nowcent.homelab.minecraftclient.performance.mixin.NeighbourTable;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.stream.IntStream;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public final class StateLinks {
    private static final boolean VERIFY = Boolean.getBoolean("homelab.verifyStateLinks");
    private static final boolean DISABLED = Boolean.getBoolean("homelab.disableStateLinks");

    private StateLinks() {}

    // StateDefinition enumerates properties by name, with the last varying
    // fastest. Check the entire product before installing any tables.
    public static boolean link(Collection<?> states) {
        if (DISABLED) return false;
        Object[] ordered = states.toArray();
        Property<?>[] keys = ((BlockState)ordered[0]).getProperties().toArray(Property<?>[]::new);
        Arrays.sort(keys, Comparator.comparing(Property::getName));
        Comparable<?>[][] values = new Comparable<?>[keys.length][];
        int[] stride = new int[keys.length];
        int count = 1;
        for (int i = keys.length - 1; i >= 0; i--) {
            values[i] = keys[i].getPossibleValues().toArray(Comparable<?>[]::new);
            stride[i] = count;
            if (values[i].length < 2 || values[i].length > ordered.length / count) return false;
            count *= values[i].length;
        }
        if (count != ordered.length) return false;
        for (int index = 0; index < count; index++) {
            Object item = ordered[index];
            if (item.getClass() != BlockState.class || ((NeighbourTable)item).homelab$neighbours() != null)
                return false;
            var actual = ((BlockState)item).getValues();
            if (actual.size() != keys.length) return false;
            for (int i = 0; i < keys.length; i++)
                if (!values[i][index / stride[i] % values[i].length].equals(actual.get(keys[i]))) return false;
        }
        // ArrayTable copies share immutable key indices. Every state still
        // owns its cells. Unchanged and invalid values keep null cells.
        var columns = new LinkedHashSet<Comparable<?>>();
        for (var row : values) columns.addAll(Arrays.asList(row));
        ArrayTable<Property<?>, Comparable<?>, BlockState> template =
            ArrayTable.create(Arrays.asList(keys), columns);
        IntStream indices = IntStream.range(0, count);
        if (count >= 96) indices = indices.parallel();
        indices.forEach(index -> {
            var table = ArrayTable.create(template);
            for (int i = 0; i < keys.length; i++) {
                int current = index / stride[i] % values[i].length;
                for (int j = 0; j < values[i].length; j++) {
                    if (j == current) continue;
                    int target = index + (j - current) * stride[i];
                    table.put(keys[i], values[i][j], (BlockState)ordered[target]);
                }
            }
            ((NeighbourTable)ordered[index]).homelab$neighbours(table);
        });
        if (VERIFY) {
            for (Object item : ordered) {
                var state = (BlockState)item;
                for (int i = 0; i < keys.length; i++) {
                    for (var value : values[i]) {
                        BlockState next = change(state, keys[i], value);
                        for (var key : keys) {
                            var expected = key == keys[i] ? value : state.getValues().get(key);
                            if (!expected.equals(next.getValues().get(key))) throw new AssertionError(key);
                        }
                    }
                }
            }
            System.err.println("[HOMELAB] verified state links=" + count);
        }
        return true;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static BlockState change(BlockState state, Property key, Comparable value) {
        return state.setValue(key, value);
    }
}
