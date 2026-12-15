package com.snowy.anarchy;

import org.joml.Matrix4fc;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** What the mixins call. */
public final class Hooks {
	private Hooks() { }

	public static void camera(Matrix4fc projection, Matrix4fc view) {
		Client.NAME_TAGS.capture(projection, view);
	}

	public static boolean hideNameTag(Entity e) {
		return e instanceof Player && Client.NAME_TAGS.enabled();
	}
}
