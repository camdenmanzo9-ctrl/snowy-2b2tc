package com.snowy.anarchy.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.Minecraft;

@Mixin(Minecraft.class)
public interface MinecraftAccessor {
	@Accessor("rightClickDelay")
	int snowy$getRightClickDelay();

	@Accessor("rightClickDelay")
	void snowy$setRightClickDelay(int ticks);
}
