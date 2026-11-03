package me.flashyreese.mods.sodiumextra.compat;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Updates all cached owners transactionally and restores only references still owned by this patch. */
public final class ScopedReferencePatch {
    private record Binding(Object owner,Field field) {}
    private final List<Binding> bindings=new ArrayList<>();
    private final Object original,replacement;
    private ScopedReferencePatch(Object original,Object replacement){this.original=original;this.replacement=replacement;}

    public static ScopedReferencePatch install(Class<?> fieldType,Object original,Object replacement,Object... owners) throws ReflectiveOperationException {
        ScopedReferencePatch patch=new ScopedReferencePatch(original,replacement);
        for(Object owner:owners) {
            Field found=null;
            for(Class<?> type=owner.getClass();type!=null;type=type.getSuperclass())for(Field field:type.getDeclaredFields()) {
                if(field.getType()==fieldType && !java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                    if(found!=null)throw new NoSuchFieldException("Ambiguous render reference in "+owner.getClass().getSimpleName());
                    found=field;
                }
            }
            if(found==null)throw new NoSuchFieldException(fieldType.getSimpleName());
            found.setAccessible(true);
            if(found.get(owner)!=original)throw new IllegalStateException("Рендер обводки уже изменён другим модом");
            patch.bindings.add(new Binding(owner,found));
        }
        try { for(Binding binding:patch.bindings)binding.field.set(binding.owner,replacement); }
        catch(ReflectiveOperationException|RuntimeException failure) {
            try { patch.restore(); }catch(ReflectiveOperationException cleanup){failure.addSuppressed(cleanup);}
            throw failure;
        }
        return patch;
    }

    public boolean active() throws IllegalAccessException {
        for(Binding binding:bindings)if(binding.field.get(binding.owner)!=replacement)return false;
        return true;
    }
    public void restore() throws IllegalAccessException {
        IllegalAccessException failure=null;
        for(Binding binding:bindings)try {
            if(binding.field.get(binding.owner)==replacement)binding.field.set(binding.owner,original);
        }catch(IllegalAccessException problem){if(failure==null)failure=problem;else failure.addSuppressed(problem);}
        if(failure!=null)throw failure;
    }
}
