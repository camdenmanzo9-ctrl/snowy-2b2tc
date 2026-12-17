package com.snowy.anarchy.mixin;

import com.snowy.anarchy.Hooks;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.level.material.FogType;

@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	/** Water and lava keep their own color. */
	@Inject(method = "computeFogColor", at = @At("TAIL"))
	private void snowy$fogColor(Camera camera, float partial, ClientLevel level, int distance, float darken, Vector4f color, CallbackInfo ci) {
		if (camera.getFluidInCamera() == FogType.NONE) Hooks.fog(color);
	}
}
