package com.snowy.anarchy;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4fc;
import org.joml.Vector4f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** What the mixins call. */
public final class Hooks {
	/** Set once the mod has loaded. Text gets drawn before that. */
	static boolean ready;
	/** The little picture the game tints hurt mobs with. */
	public static DynamicTexture hurtTint;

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
		return ready && (Client.FLY.enabled() || Client.ANTI_KB.active()) && e == Minecraft.getInstance().player;
	}

	public static void totemPopped(Entity e) {
		var mc = Minecraft.getInstance();
		if (ready && e instanceof Player p && p != mc.player && p.level() == mc.level && Client.NAME_TAGS.enabled()) Seen.popped(p);
	}

	public static long time(long real) {
		return ready && Client.SKY.enabled() ? Client.SKY.time(real) : real;
	}

	public static int sky(int normal) {
		return ready && Client.SKY.enabled() && Client.SKY.changeSky.on() ? Client.SKY.sky.rgb() : normal;
	}

	public static void fog(Vector4f color) {
		if (!ready || !Client.SKY.enabled() || !Client.SKY.changeFog.on()) return;
		int c = Client.SKY.fog.rgb();
		color.set((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, color.w);
	}

	/** Outline color for this player, or 0 to leave it alone. */
	public static int glow(Entity e) {
		return ready && Client.PLAYER_GLOW.enabled() && Client.PLAYER_GLOW.outline.on() && e instanceof Player p
				&& p != Minecraft.getInstance().player ? Client.PLAYER_GLOW.colorOf(p) : 0;
	}

	public static void hand(PoseStack pose, InteractionHand hand) {
		if (ready && Client.HAND_VIEW.enabled()) Client.HAND_VIEW.move(pose, hand);
	}

	public static int swingTime(Entity e, int normal) {
		return ready && Client.HAND_VIEW.enabled() && e == Minecraft.getInstance().player ? (int) Client.HAND_VIEW.swing.get() : normal;
	}

	public static float fov(float normal) {
		return ready ? Client.ZOOM.fov(normal) : normal;
	}

	/** How much to slow the mouse while zoomed in. */
	public static double mouse() {
		return ready && Client.ZOOM.slow.on() ? 1 / Client.ZOOM.times() : 1;
	}

	public static net.minecraft.world.entity.player.PlayerSkin skin(net.minecraft.world.entity.player.PlayerSkin real) {
		return ready ? Client.CUSTOM_SKIN.apply(real) : real;
	}

	public static boolean hideNameTag(Entity e) {
		return e instanceof Player && Client.NAME_TAGS.enabled();
	}
}
