package com.snowy.anarchy.mixin;

import com.snowy.anarchy.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import net.minecraft.client.renderer.LevelRenderer;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
	/** Draws the world like spectator mode, so it doesn't vanish when the camera is inside blocks. */
	@ModifyArg(method = "update", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;cullTerrain(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;Z)V"))
	private boolean snowy$seeThroughBlocks(boolean spectator) {
		return spectator || Hooks.freecam() != null;
	}
}
