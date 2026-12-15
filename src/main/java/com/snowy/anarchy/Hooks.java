package com.snowy.anarchy;

import org.joml.Matrix4fc;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** What the mixins call. */
public final class Hooks {
	private Hooks() { }

	public static void camera(Matrix4fc projection, Matrix4fc view) {
		Client.NAME_TAGS.capture(projection, view);
	}

	/** The flying camera, or null when Freecam is off. */
	public static Freecam freecam() {
		return Minecraft.getInstance().player != null && Client.FREECAM.active() ? Client.FREECAM : null;
	}

	public static boolean hideNameTag(Entity e) {
		return e instanceof Player && Client.NAME_TAGS.enabled();
	}
}
