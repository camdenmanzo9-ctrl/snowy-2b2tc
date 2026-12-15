package com.snowy.anarchy.mixin;

import com.snowy.anarchy.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.Entity;

@Mixin(Entity.class)
public abstract class EntityMixin {
	@Inject(method = "lerpMotion", at = @At("HEAD"), cancellable = true)
	private void snowy$ignorePush(CallbackInfo ci) {
		if (Hooks.ignorePush((Entity) (Object) this)) ci.cancel();
	}
}
