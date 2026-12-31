package com.snowy.anarchy;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;

import net.minecraft.client.Camera;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;

final class Render {
	static final int ENEMY = 0xFFFF5C5C, FRIEND = 0xFF6EE7A8;

	/** Lines that ignore depth, so they show through blocks. */
	private static final RenderPipeline PIPELINE = RenderPipelines.register(
			RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
					.withLocation(Identifier.fromNamespaceAndPath("snowy2b2t", "pipeline/lines"))
					.withDepthStencilState(Optional.empty())
					.build());
	private static final RenderPipeline FILL_PIPELINE = RenderPipelines.register(
			RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
					.withLocation(Identifier.fromNamespaceAndPath("snowy2b2t", "pipeline/fill"))
					.withDepthStencilState(DepthStencilState.DEFAULT).withCull(false).build());
	private static final RenderPipeline SEE_FILL_PIPELINE = RenderPipelines.register(
			RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
					.withLocation(Identifier.fromNamespaceAndPath("snowy2b2t", "pipeline/see_fill"))
					.withDepthStencilState(Optional.empty()).withCull(false).build());
	/** See-through sides. The second one also shows through blocks. */
	static final RenderType FILL = RenderType.create("snowy2b2t:fill", RenderSetup.builder(FILL_PIPELINE).createRenderSetup());
	static final RenderType SEE_FILL = RenderType.create("snowy2b2t:see_fill", RenderSetup.builder(SEE_FILL_PIPELINE).createRenderSetup());
	private static final RenderType LINES = RenderType.create("snowy2b2t:lines",
			RenderSetup.builder(PIPELINE).createRenderSetup());

	private Render() { }

	static int color(Player p) {
		return Client.FRIENDS.contains(Util.name(p)) ? FRIEND : ENEMY;
	}

	static float partial() {
		return Module.mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
	}

	/** Where the entity is drawn this frame, between its last two ticks. */
	static Vec3 smooth(Player p, float t) {
		return new Vec3(Mth.lerp(t, p.xOld, p.getX()), Mth.lerp(t, p.yOld, p.getY()), Mth.lerp(t, p.zOld, p.getZ()));
	}

	static void world(LevelRenderContext ctx) {
		var mc = Module.mc;
		if (mc.level == null || mc.player == null) return;
		boolean players = Client.PLAYER_ESP.enabled(), storage = Client.STORAGE_ESP.enabled(), tracers = Client.TRACERS.enabled();
		if (!players && !storage && !tracers) return;

		Camera camera = mc.gameRenderer.getMainCamera();
		Vec3 cam = camera.position();
		Vec3 ahead = Vec3.directionFromRotation(camera.xRot(), camera.yRot()).scale(10);
		PoseStack.Pose pose = ctx.poseStack().last();
		VertexConsumer out = ctx.bufferSource().getBuffer(LINES);
		float t = partial();

		for (Player p : mc.level.players()) {
			if (p == mc.player || !p.isAlive()) continue;
			Vec3 at = smooth(p, t);
			AABB box = p.getBoundingBox().move(at.subtract(p.position())).move(cam.reverse());
			if (players) box(pose, out, box, color(p));
			if (tracers && Client.TRACERS.players.on()) line(pose, out, ahead, box.getCenter(), color(p));
		}
		if (storage) {
			for (StorageEsp.Found f : Client.STORAGE_ESP.found) {
				AABB box = f.box.move(cam.reverse());
				box(pose, out, box, f.color);
				if (tracers && Client.TRACERS.storage.on()) line(pose, out, ahead, box.getCenter(), f.color);
			}
		}
		ctx.bufferSource().endBatch(LINES);
	}

	private static void box(PoseStack.Pose pose, VertexConsumer out, AABB b, int color) {
		double[] x = {b.minX, b.maxX}, y = {b.minY, b.maxY}, z = {b.minZ, b.maxZ};
		for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) {
			line(pose, out, new Vec3(x[0], y[i], z[j]), new Vec3(x[1], y[i], z[j]), color);
			line(pose, out, new Vec3(x[i], y[0], z[j]), new Vec3(x[i], y[1], z[j]), color);
			line(pose, out, new Vec3(x[i], y[j], z[0]), new Vec3(x[i], y[j], z[1]), color);
		}
	}

	static void line(PoseStack.Pose pose, VertexConsumer out, Vec3 a, Vec3 b, int color) {
		line(pose, out, a, b, color, color, 2);
	}

	/** Fades from one color to the other. */
	static void line(PoseStack.Pose pose, VertexConsumer out, Vec3 a, Vec3 b, int from, int to, float width) {
		Vec3 n = b.subtract(a).normalize();
		vertex(pose, out, a, n, from, width);
		vertex(pose, out, b, n, to, width);
	}

	static void sides(PoseStack.Pose pose, VertexConsumer out, AABB b, int color) {
		float x1 = (float) b.minX, y1 = (float) b.minY, z1 = (float) b.minZ, x2 = (float) b.maxX, y2 = (float) b.maxY, z2 = (float) b.maxZ;
		float[][] all = {
				{x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2}, {x1, y2, z1, x1, y2, z2, x2, y2, z2, x2, y2, z1},
				{x1, y1, z1, x1, y2, z1, x2, y2, z1, x2, y1, z1}, {x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2},
				{x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1}, {x2, y1, z1, x2, y2, z1, x2, y2, z2, x2, y1, z2}};
		for (float[] q : all) for (int i = 0; i < 12; i += 3) out.addVertex(pose, q[i], q[i + 1], q[i + 2]).setColor(color);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer out, Vec3 v, Vec3 n, int color, float width) {
		out.addVertex(pose, (float) v.x, (float) v.y, (float) v.z).setColor(color)
				.setNormal(pose, (float) n.x, (float) n.y, (float) n.z).setLineWidth(width);
	}

	static final class PlayerEsp extends Module {
		PlayerEsp() {
			super("Player ESP", Category.RENDER, "Boxes around players, through walls. Middle click adds a friend.");
		}
	}

	static final class Tracers extends Module {
		final Setting players = toggle("Players", true);
		final Setting storage = toggle("Storage", false);

		Tracers() {
			super("Tracers", Category.RENDER, "Lines to players. Storage lines also need Storage ESP on.");
		}
	}

	static final class StorageEsp extends Module {
		record Found(AABB box, int color) { }

		final Setting enderChests = toggle("Ender chests", true);
		List<Found> found = List.of();
		private int age;

		StorageEsp() {
			super("Storage ESP", Category.RENDER, "Boxes around chests, barrels and shulkers, through walls.");
		}

		@Override
		public void tick() {
			if (age++ % 20 != 0) return;
			List<Found> list = new ArrayList<>();
			int cx = mc.player.getBlockX() >> 4, cz = mc.player.getBlockZ() >> 4;
			int r = mc.options.getEffectiveRenderDistance() + 1;
			for (int x = cx - r; x <= cx + r; x++) for (int z = cz - r; z <= cz + r; z++) {
				if (!mc.level.hasChunk(x, z)) continue;
				for (BlockEntity b : mc.level.getChunk(x, z).getBlockEntities().values()) {
					int c = colorOf(b);
					if (c != 0) list.add(new Found(new AABB(b.getBlockPos()).deflate(0.06), c));
				}
			}
			found = list;
		}

		private int colorOf(BlockEntity b) {
			if (b instanceof ShulkerBoxBlockEntity) return 0xFFE58CFF;
			if (b instanceof EnderChestBlockEntity) return enderChests.on() ? 0xFF4FD1C5 : 0;
			if (b instanceof ChestBlockEntity) return 0xFFFFB84D;
			if (b instanceof BarrelBlockEntity) return 0xFFD99A5B;
			return 0;
		}

		@Override
		protected void onEnable() {
			age = 0;
		}

		@Override
		protected void onDisable() {
			found = List.of();
		}
	}

	static final class Fullbright extends Module {
		Fullbright() {
			super("Fullbright", Category.RENDER, "See in the dark. Only you see it.");
		}

		@Override
		public void tick() {
			if (!mc.player.hasEffect(MobEffects.NIGHT_VISION)) {
				mc.player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, -1, 0, false, false, false));
			}
		}

		@Override
		protected void onDisable() {
			mc.player.removeEffect(MobEffects.NIGHT_VISION);
		}
	}

	static final class NameTags extends Module {
		private static final EquipmentSlot[] GEAR = {EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST,
				EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND};
		/** Items not held for this long look faded. */
		private static final long OLD = 5 * 60 * 1000;
		final Setting scale = slider("Size", 1, 0.5, 2, 0.1);
		final Setting gear = toggle("Armor + items", true);
		final Setting ping = toggle("Ping", true);
		final Setting remember = toggle("Remember items", true);
		final Setting range = slider("Hotbar range", 64, 8, 128, 8);
		private final Matrix4f matrix = new Matrix4f();

		NameTags() {
			super("Name Tags", Category.RENDER, "Name, health, distance, ping and gear above players, through walls.");
		}

		@Override
		public void tick() {
			if (remember.on()) Seen.tick();
		}

		/** Saved by GameRendererMixin each frame so tags line up with the world. */
		void capture(Matrix4fc projection, Matrix4fc view) {
			matrix.set(projection).mul(view);
		}

		/** Where a spot in the world is on screen, measured from the camera, or null if it's behind you. */
		float[] screen(GuiGraphicsExtractor g, Vec3 from) {
			Vector4f v = matrix.transform(new Vector4f((float) from.x, (float) from.y, (float) from.z, 1));
			if (v.w <= 0) return null;
			// On whole screen pixels, or thin lines show between the pieces of a box.
			float x = (v.x / v.w * 0.5f + 0.5f) * g.guiWidth(), y = (0.5f - v.y / v.w * 0.5f) * g.guiHeight(), s = (float) mc.getWindow().getGuiScale();
			return new float[] {Math.round(x * s) / s, Math.round(y * s) / s};
		}

		void draw(GuiGraphicsExtractor g) {
			float t = partial();
			Vec3 cam = mc.gameRenderer.getMainCamera().position();
			List<Player> list = new ArrayList<>();
			for (Player p : mc.level.players()) if (p != mc.player && p.isAlive()) list.add(p);
			list.sort((a, b) -> Double.compare(b.distanceToSqr(cam), a.distanceToSqr(cam))); // closest drawn last, on top
			for (Player p : list) {
				Vec3 at = smooth(p, t).add(0, p.getBbHeight() + 0.45, 0).subtract(cam);
				float[] spot = screen(g, at);
				if (spot == null) continue;
				g.pose().pushMatrix();
				g.pose().translate(spot[0], spot[1]);
				g.pose().scale((float) scale.get());
				tag(g, p);
				g.pose().popMatrix();
			}
		}

		private void tag(GuiGraphicsExtractor g, Player p) {
			String name = Util.name(p), hp = "  " + Math.round(Util.health(p));
			String rest = "  " + Math.round(p.distanceTo(mc.player)) + "m";
			PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(p.getUUID());
			if (ping.on() && info != null) rest += "  " + info.getLatency() + "ms";

			Seen.Person seen = remember.on() ? Seen.get(p) : null;
			if (seen != null && seen.pops > 0) rest += "  " + seen.pops + (seen.pops == 1 ? " pop" : " pops");
			if (seen != null && seen.gaps > 0) rest += "  " + seen.gaps + (seen.gaps == 1 ? " gap" : " gaps");

			int a = Look.width(name, Look.Type.BOLD), b = Look.width(hp, Look.Type.BOLD);
			int w = a + b + Look.width(rest, Look.Type.TEXT), x = -w / 2;
			float full = Mth.clamp(p.getHealth() / p.getMaxHealth(), 0, 1);
			int hpColor = full > 0.6f ? Look.GOOD : full > 0.3f ? Look.WARN : Look.BAD;
			Look.cut(g, x - 6, -17, w + 12, 17, 4, Look.OVERLAY);
			Look.rect(g, x - 1, -3, w, 1, Look.TRACK);
			Look.rect(g, x - 1, -3, w * full, 1, hpColor);
			Look.text(g, name, x, -14, Client.FRIENDS.contains(name) ? Look.GOOD : Look.WHITE, Look.Type.BOLD);
			Look.text(g, hp, x + a, -14, hpColor, Look.Type.BOLD);
			Look.text(g, rest, x + a + b, -14, Look.TEXT, Look.Type.TEXT);

			boolean bar = seen != null && seen.newest() > 0 && p.distanceTo(mc.player) <= range.get();
			if (bar) hotbar(g, p, seen);
			if (!gear.on()) return;
			List<ItemStack> items = new ArrayList<>();
			for (EquipmentSlot s : GEAR) if ((!bar || s.isArmor()) && !p.getItemBySlot(s).isEmpty()) items.add(p.getItemBySlot(s));
			int ix = -items.size() * 8, iy = bar ? -59 : -35;
			for (ItemStack s : items) {
				g.item(s, ix, iy);
				g.itemDecorations(mc.font, s, ix, iy);
				ix += 16;
			}
		}

		/** Everything we've seen them hold. Blue is their main hand, green their offhand. */
		private void hotbar(GuiGraphicsExtractor g, Player p, Seen.Person seen) {
			long now = System.currentTimeMillis();
			int x = -Seen.SLOTS * 10, y = -41;
			Look.cut(g, x - 2, y - 1, Seen.SLOTS * 20 + 4, 22, 5, Look.OVERLAY);
			for (int i = 0; i < Seen.SLOTS; i++, x += 20) {
				ItemStack s = seen.items[i];
				boolean main = s != null && p.getMainHandItem().is(s.getItem()), off = s != null && p.getOffhandItem().is(s.getItem());
				if (main || off) Look.cut(g, x, y, 20, 20, 4, main ? Look.ICE : Look.GOOD);
				Look.cut(g, x + 1, y + 1, 18, 18, 3.5, Look.RAISED);
				if (s == null) continue;
				g.item(s, x + 2, y + 2);
				g.itemDecorations(mc.font, s, x + 2, y + 2);
				if (now - seen.at[i] > OLD) {
					Look.cut(g, x + 1, y + 1, 18, 18, 3.5, 0xA01B2A36);
					String ago = Seen.ago(seen.at[i]);
					Look.text(g, ago, x + 10 - Look.width(ago, Look.Type.BOLD) / 2, y + 6, Look.WHITE, Look.Type.BOLD);
				}
			}
		}
	}
}
