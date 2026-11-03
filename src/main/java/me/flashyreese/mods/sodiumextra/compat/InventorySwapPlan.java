package me.flashyreese.mods.sodiumextra.compat;

import java.util.Objects;

/** Snapshot guard for delayed inventory actions; elapsed time is monotonic nanoseconds. */
public record InventorySwapPlan(int source, int destination, Object world, Object block, long started) {
    public boolean ready(long now) { return now - started >= 200_000_000L; }
    public boolean valid(Object currentWorld, Object currentBlock, int selected, boolean screenValid, boolean cursorEmpty, boolean attackHeld) {
        return world == currentWorld && Objects.equals(block,currentBlock) && selected == destination && screenValid && cursorEmpty && attackHeld;
    }
    public int handlerSlot() {
        if(source<0||source>=36)throw new IllegalStateException("Invalid inventory slot");
        return source < 9 ? source + 36 : source;
    }
}
