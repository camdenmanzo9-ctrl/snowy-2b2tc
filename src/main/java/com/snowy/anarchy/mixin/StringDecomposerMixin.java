package com.snowy.anarchy.mixin;

import com.snowy.anarchy.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import net.minecraft.util.StringDecomposer;

@Mixin(StringDecomposer.class)
public abstract class StringDecomposerMixin {
	/** All text on screen goes through here, so this is where Name Protect swaps your name. */
	@ModifyArg(method = "iterateFormatted(Ljava/lang/String;ILnet/minecraft/network/chat/Style;Lnet/minecraft/util/FormattedCharSink;)Z",
			at = @At(value = "INVOKE", ordinal = 0,
					target = "Lnet/minecraft/util/StringDecomposer;iterateFormatted(Ljava/lang/String;ILnet/minecraft/network/chat/Style;Lnet/minecraft/network/chat/Style;Lnet/minecraft/util/FormattedCharSink;)Z"),
			index = 0)
	private static String snowy$hideName(String text) {
		return Hooks.text(text);
	}
}
