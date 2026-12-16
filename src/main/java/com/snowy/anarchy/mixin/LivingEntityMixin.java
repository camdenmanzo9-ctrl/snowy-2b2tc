package com.snowy.anarchy.mixin;

import com.snowy.anarchy.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	@Inject(method = "handleEntityEvent", at = @At("HEAD"))
	private void snowy$totemPop(byte event, CallbackInfo ci) {
		if (event == EntityEvent.PROTECTED_FROM_DEATH) Hooks.totemPopped((LivingEntity) (Object) this);
	}
}
