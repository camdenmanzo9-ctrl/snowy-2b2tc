package com.snowy.anarchy.mixin;

import com.snowy.anarchy.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin<T extends Entity> {
	/** Hides the normal tag while ours is on, so they don't overlap. */
	@Inject(method = "getNameTag", at = @At("HEAD"), cancellable = true)
	private void snowy$hideNameTag(T entity, CallbackInfoReturnable<Component> cir) {
		if (Hooks.hideNameTag(entity)) cir.setReturnValue(null);
	}
}
