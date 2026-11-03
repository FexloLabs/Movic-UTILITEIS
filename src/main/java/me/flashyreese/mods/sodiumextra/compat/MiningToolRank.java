package me.flashyreese.mods.sodiumextra.compat;

/** Harvest eligibility outranks speed; equal tools leave the current slot unchanged. */
public record MiningToolRank(boolean canHarvest, float speed) implements Comparable<MiningToolRank> {
    public MiningToolRank { speed=Float.isFinite(speed)?Math.max(0,speed):1f; }
    public static MiningToolRank of(boolean requiresTool,boolean suitable,float speed) { return new MiningToolRank(!requiresTool||suitable,speed); }
    @Override public int compareTo(MiningToolRank other) {
        int harvest=Boolean.compare(canHarvest,other.canHarvest);
        return harvest!=0?harvest:Float.compare(speed,other.speed);
    }
}
