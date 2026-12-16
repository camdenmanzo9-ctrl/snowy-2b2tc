package com.snowy.anarchy;

import org.joml.Matrix4fc;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** What the mixins call. */
public final class Hooks {
	/** Set once the mod has loaded. Text gets drawn before that. */
	static boolean ready;

	private Hooks() { }

	public static void camera(Matrix4fc projection, Matrix4fc view) {
		Client.NAME_TAGS.capture(projection, view);
	}

	/** The flying camera, or null when Freecam is off. */
	public static Freecam freecam() {
		return Minecraft.getInstance().player != null && Client.FREECAM.active() ? Client.FREECAM : null;
	}

	public static String text(String s) {
		return ready && s != null && Client.NAME_PROTECT.enabled() ? Client.NAME_PROTECT.hide(s) : s;
	}

	public static double hitRange(Player p, double normal) {
		return reaching(p) ? Math.max(normal, Client.REACH.hits.get()) : normal;
	}

	public static double blockRange(Player p, double normal) {
		return reaching(p) ? Math.max(normal, Client.REACH.blocks.get()) : normal;
	}

	private static boolean reaching(Player p) {
		return ready && Client.REACH.enabled() && p == Minecraft.getInstance().player;
	}

	public static boolean mineThroughPlayers() {
		return ready && Client.NO_MINING_TRACE.active();
	}

	public static boolean screensInPortals() {
		return ready && Client.PORTALS.enabled();
	}

	/** Getting hit makes the server push you. While flying that would knock you out of the air. */
	public static boolean ignorePush(Entity e) {
		return ready && Client.FLY.enabled() && e == Minecraft.getInstance().player;
	}

	public static void totemPopped(Entity e) {
		var mc = Minecraft.getInstance();
		if (ready && e instanceof Player p && p != mc.player && p.level() == mc.level && Client.NAME_TAGS.enabled()) Seen.popped(p);
	}

	public static boolean hideNameTag(Entity e) {
		return e instanceof Player && Client.NAME_TAGS.enabled();
	}
}
