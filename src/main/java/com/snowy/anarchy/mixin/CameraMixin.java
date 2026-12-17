package com.snowy.anarchy.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.snowy.anarchy.Freecam;
import com.snowy.anarchy.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.world.phys.Vec3;

@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow
	private boolean detached;

	@Shadow
	protected abstract void setPosition(Vec3 pos);

	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@Inject(method = "update(Lnet/minecraft/client/DeltaTracker;)V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/Camera;alignWithEntity(F)V", shift = At.Shift.AFTER))
	private void snowy$freecam(DeltaTracker time, CallbackInfo ci) {
		Freecam cam = Hooks.freecam();
		if (cam == null) return;
		detached = true; // draws your own body
		setPosition(cam.position(time.getGameTimeDeltaPartialTick(true)));
		setRotation(cam.yaw(), cam.pitch());
	}

	@ModifyReturnValue(method = "calculateFov(F)F", at = @At("RETURN"))
	private float snowy$zoom(float normal) {
		return Hooks.fov(normal);
	}
}
