package me.flashyreese.mods.sodiumextra.compat.mixin;

import me.flashyreese.mods.sodiumextra.compat.PvpUtilityFeatures;
import me.flashyreese.mods.sodiumextra.compat.TestAura2;
import net.minecraft.client.input.Input;
import net.minecraft.client.input.KeyboardInput;
import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public abstract class MovementInputMixin extends Input {
    @Redirect(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/option/KeyBinding;isPressed()Z"))
    private boolean movic$readMovementKey(KeyBinding key) {
        return PvpUtilityFeatures.movementKeyPressed(key);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void movic$applyMovementCorrection(CallbackInfo ci) {
        var fix = TestAura2.INSTANCE.calculateMoveFix(this.playerInput);
        if (fix != null) {
            this.playerInput = fix.playerInput();
            this.movementVector = fix.movementVector();
        }
    }
}
