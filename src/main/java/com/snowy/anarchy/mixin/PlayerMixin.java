package com.snowy.anarchy.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.snowy.anarchy.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.entity.player.Player;

@Mixin(Player.class)
public abstract class PlayerMixin {
	@ModifyReturnValue(method = "entityInteractionRange()D", at = @At("RETURN"))
	private double snowy$hitRange(double normal) {
		return Hooks.hitRange((Player) (Object) this, normal);
	}

	@ModifyReturnValue(method = "blockInteractionRange()D", at = @At("RETURN"))
	private double snowy$blockRange(double normal) {
		return Hooks.blockRange((Player) (Object) this, normal);
	}
}
