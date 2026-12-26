package com.whiteglass.mixin;

import com.whiteglass.client.ClientHooks;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void whiteglass$pose(LivingEntity entity, float a, float b, float age, float yaw, float pitch, CallbackInfo ci) {
        ClientHooks.pose((PlayerModel<?>) (Object) this, entity, age);
    }
}
