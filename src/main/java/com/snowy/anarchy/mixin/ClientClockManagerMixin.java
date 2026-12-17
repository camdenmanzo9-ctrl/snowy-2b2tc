package com.snowy.anarchy.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.snowy.anarchy.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.ClientClockManager;

@Mixin(ClientClockManager.class)
public abstract class ClientClockManagerMixin {
	@ModifyReturnValue(method = "getTotalTicks", at = @At("RETURN"))
	private long snowy$time(long real) {
		return Hooks.time(real);
	}
}
