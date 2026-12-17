package com.snowy.anarchy.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.snowy.anarchy.Freecam;
import com.snowy.anarchy.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@WrapOperation(method = "turnPlayer(D)V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void snowy$turnCamera(LocalPlayer player, double dx, double dy, Operation<Void> original) {
		Freecam cam = Hooks.freecam();
		double slow = Hooks.mouse();
		dx *= slow;
		dy *= slow;
		if (cam != null) cam.turn(dx, dy);
		else original.call(player, dx, dy);
	}
}
