package com.snowy.anarchy.mixin;

import com.mojang.authlib.GameProfile;
import com.snowy.anarchy.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;

@Mixin(PlayerInfo.class)
public abstract class PlayerInfoMixin {
	@Shadow
	public abstract GameProfile getProfile();

	/** Only your own skin changes, and only on your screen. */
	@Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
	private void snowy$skin(CallbackInfoReturnable<PlayerSkin> cir) {
		var me = Minecraft.getInstance().player;
		if (me != null && getProfile().id().equals(me.getUUID())) cir.setReturnValue(Hooks.skin(cir.getReturnValue()));
	}
}
