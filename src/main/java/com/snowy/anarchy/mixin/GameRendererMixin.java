package com.snowy.anarchy.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.snowy.anarchy.Hooks;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Inject(method = "renderLevel", at = @At(value = "INVOKE_STRING",
			target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V", args = "ldc=hand"))
	private void snowy$saveCamera(DeltaTracker time, CallbackInfo ci,
			@Local(name = "projectionMatrix") Matrix4f projection, @Local(name = "modelViewMatrix") Matrix4fc view) {
		Hooks.camera(projection, view);
	}

	@Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
	private void snowy$hideHand(CallbackInfo ci) {
		if (Hooks.freecam() != null) ci.cancel();
	}
}
