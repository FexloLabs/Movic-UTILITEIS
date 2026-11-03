package me.flashyreese.mods.sodiumextra.compat;

public final class SafeWalkMath {
    @FunctionalInterface public interface Support { boolean exists(double x,double z); }
    private SafeWalkMath() {}
    public static boolean atEdge(double minX,double maxX,double minZ,double maxZ,double dx,double dz,Support support) {
        for(double x:new double[]{minX+dx,maxX+dx})for(double z:new double[]{minZ+dz,maxZ+dz})if(!support.exists(x,z))return true;
        return false;
    }
}
