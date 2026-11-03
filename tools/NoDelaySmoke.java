package me.flashyreese.mods.sodiumextra.compat;

/** Simulates vanilla's decrement/use/reset cycle against the real late-attach cooldown adjustment. */
public class NoDelaySmoke {
    public static void main(String[] args) {
        FeatureConfiguration.NO_DELAY = new FeatureConfiguration.FeatureEntry("delay-test", FeatureConfiguration.Category.MISC, true, -1, null);
        for (int ms : new int[]{0,50,100,150,200,250,300,350,400,450,500}) {
            FeatureConfiguration.noDelayMs=ms;
            int desired=NoDelayFeature.itemUseCooldownTicks(4);
            check(desired==ms/50,"slider conversion "+ms);
            int counter=0, last=-1, uses=0;
            for(int tick=0;tick<100;tick++) {
                counter=Math.min(counter,desired);
                int before=counter;
                if(counter>0)counter--;
                if(counter==0) {
                    if(last>=0) check(tick-last==Math.max(1,desired),"held-use interval "+ms);
                    last=tick; uses++; counter=4;
                }
                counter=NoDelayFeature.afterItemUse(before,counter,desired);
            }
            check(uses>1,"repeated uses "+ms);
        }
        check(NoDelayFeature.afterItemUse(5,4,10)==4,"500ms countdown does not get stuck at four");
        check(NoDelayFeature.afterItemUse(2,4,0)==0,"manual use resets cooldown");
        var enabled=field();
        try { enabled.setBoolean(FeatureConfiguration.NO_DELAY,false); }catch(Exception e){throw new AssertionError(e);}
        check(NoDelayFeature.itemUseCooldownTicks(4)==4,"disabled keeps vanilla delay");
        System.out.println("PASS: NoDelay 0–500ms held-use intervals, countdown, manual use, disabled state");
    }
    static java.lang.reflect.Field field() {
        try { var f=FeatureConfiguration.FeatureEntry.class.getDeclaredField("enabled");f.setAccessible(true);return f; }
        catch(Exception e){throw new AssertionError(e);}
    }
    static void check(boolean value,String message) { if(!value)throw new AssertionError(message); }
}
