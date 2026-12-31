#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
app=$(cd "${1:?Pass the built app}" && pwd)
dir=$(mktemp -d /private/tmp/HomelabParcel.XXXXXX)
trap 'rm -rf "$dir"' EXIT
cp="$app/homelabclientperf.jar:$(find "$app/libraries" -name '*.jar' | paste -sd: -)"
# Provide a counting codec so the cache can be checked without a running registry.
# NBT hashing, equality, deep copying and sizing come from the shipped game.
cat > "$dir/HolderLookup.java" <<'JAVA'
package net.minecraft.core;
public interface HolderLookup { final class Provider {} }
JAVA
cat > "$dir/ItemStack.java" <<'JAVA'
package net.minecraft.world.item;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
public final class ItemStack {
    public static int parses;
    public int count = 1;
    public boolean isEmpty() { return count == 0; }
    public ItemStack copy() { ItemStack stack = new ItemStack(); stack.count=count; return stack; }
    public static Optional<ItemStack> parse(HolderLookup.Provider registry,Tag tag) {
        parses++;
        return ((CompoundTag)tag).getBoolean("invalid") ? Optional.empty() : Optional.of(new ItemStack());
    }
}
JAVA
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin
"$java/javac" --release 21 -proc:none -cp "$cp" -d "$dir" "$dir"/{HolderLookup,ItemStack}.java Tests/Java/ParcelCheck.java
cd "$dir"
"$java/java" -Xint -Xverify:all -cp "$dir:$cp" ParcelCheck
