package com.snowy.anarchy.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;

@Mixin(MultiPlayerGameMode.class)
public interface GameModeAccessor {
	@Accessor("destroyDelay")
	int snowy$getDestroyDelay();

	@Accessor("destroyDelay")
	void snowy$setDestroyDelay(int ticks);
}
