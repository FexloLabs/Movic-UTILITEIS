package me.flashyreese.mods.sodiumextra.compat;

public class ScopedReferencePatchSmoke {
    private static final class Holder { private final Object provider; Holder(Object provider){this.provider=provider;} Object get(){return provider;} }
    private record ImmutableHolder(Object provider) {}
    public static void main(String[] args) throws Exception {
        Object original=new Object(), replacement=new Object(), foreign=new Object();
        Holder storage=new Holder(original), cachedDispatcher=new Holder(original);
        var patch=ScopedReferencePatch.install(Object.class,original,replacement,storage,cachedDispatcher);
        check(storage.get()==replacement&&cachedDispatcher.get()==replacement&&patch.active(),"both cached owners receive the replacement");
        patch.restore();check(storage.get()==original&&cachedDispatcher.get()==original,"both owners restored");
        boolean rejected=false;
        try{ScopedReferencePatch.install(Object.class,original,replacement,storage,new Holder(foreign));}
        catch(IllegalStateException expected){rejected=true;}
        check(rejected&&storage.get()==original,"conflicting owner rejects transaction before changes");
        rejected=false;
        try{ScopedReferencePatch.install(Object.class,original,replacement,storage,new ImmutableHolder(original));}
        catch(IllegalAccessException expected){rejected=true;}
        check(rejected&&storage.get()==original,"failed second write rolls back first owner");
        patch=ScopedReferencePatch.install(Object.class,original,replacement,storage,cachedDispatcher);
        var field=Holder.class.getDeclaredField("provider");field.setAccessible(true);field.set(cachedDispatcher,foreign);
        check(!patch.active(),"detect subsequent renderer replacement");patch.restore();
        check(storage.get()==original&&cachedDispatcher.get()==foreign,"restore preserves another renderer's changes");
        System.out.println("PASS: cached render owners, transactional install, rollback, safe restoration");
    }
    private static void check(boolean valid,String message){if(!valid)throw new AssertionError(message);}
}
