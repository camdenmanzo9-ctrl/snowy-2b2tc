package com.snowy.anarchy;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import org.lwjgl.glfw.GLFW;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;

/** Changes how the game looks on your own screen. Nothing here is sent to the server. */
final class Visuals {
	private Visuals() { }

	static void world(LevelRenderContext ctx) {
		var mc = Module.mc;
		if (mc.level == null || mc.player == null) return;
		if (Client.PLAYER_GLOW.enabled() && Client.PLAYER_GLOW.fill.on()) Client.PLAYER_GLOW.draw(ctx);
		if (Client.TRAILS.enabled()) Client.TRAILS.draw(ctx);
	}

	static final class Crosshair extends Module {
		final Setting shape = choice("Shape", "Cross", "Dot", "Circle", "T", "X");
		final Setting size = slider("Size", 5, 1, 16, 1);
		final Setting gap = slider("Gap", 2, 0, 10, 1);
		final Setting thick = slider("Thickness", 1, 0.5, 4, 0.5);
		final Setting color = color("Color", 204, 22);
		final Setting edge = toggle("Dark edge", true);

		Crosshair() {
			super("Crosshair", Category.VISUALS, "Your own crosshair shape, size and color.");
		}

		void draw(GuiGraphicsExtractor g) {
			if (!mc.options.getCameraType().isFirstPerson() || mc.options.hideGui) return;
			double x = g.guiWidth() / 2.0, y = g.guiHeight() / 2.0;
			if (edge.on()) shape(g, x, y, 0.5, 0xA0000000);
			g.nextStratum();
			shape(g, x, y, 0, color.rgb());
			float ready = mc.player.getAttackStrengthScale(0);
			if (ready < 1) { // how long until a full hit
				double low = y + (shape.get() == 1 ? 4 : size.get() + gap.get()) + 5;
				Look.round(g, x - 8, low, 16, 2, 1, 0xA0000000);
				g.nextStratum();
				Look.round(g, x - 8, low, 16 * ready, 2, 1, color.rgb());
			}
		}

		/** Grown by a little for the dark edge behind it. */
		private void shape(GuiGraphicsExtractor g, double x, double y, double grow, int c) {
			double t = thick.get() + grow * 2, from = gap.get() - grow, far = gap.get() + size.get() + grow;
			switch ((int) shape.get()) {
				case 1 -> {
					double r = size.get() / 2 + grow;
					Look.round(g, x - r, y - r, r * 2, r * 2, r, c);
				}
				case 2 -> {
					double r = size.get();
					int parts = 24 + (int) r * 3;
					double w = Math.PI * 2 * (r + t / 2) / parts + 0.2;
					for (int i = 0; i < parts; i++) { // short straight pieces, each turned a bit more
						g.pose().pushMatrix();
						g.pose().rotateAbout((float) (Math.PI * 2 * i / parts), (float) x, (float) y);
						Look.round(g, x - w / 2, y - r - t / 2, w, t, 0, c | 0xFF000000);
						g.pose().popMatrix();
					}
				}
				case 4 -> {
					g.pose().pushMatrix();
					g.pose().rotateAbout((float) Math.PI / 4, (float) x, (float) y);
					cross(g, x, y, from, far, t, true, c);
					g.pose().popMatrix();
				}
				default -> cross(g, x, y, from, far, t, shape.get() == 0, c);
			}
		}

		private static void cross(GuiGraphicsExtractor g, double x, double y, double from, double far, double t, boolean top, int c) {
			Look.round(g, x - far, y - t / 2, far - from, t, 0, c);
			Look.round(g, x + from, y - t / 2, far - from, t, 0, c);
			Look.round(g, x - t / 2, y + from, t, far - from, 0, c);
			if (top) Look.round(g, x - t / 2, y - far, t, far - from, 0, c);
		}
	}

	static final class HitEffects extends Module {
		final Setting particles = choice("Particles", "Color", "Crit", "Hearts", "Snow", "Soul fire", "End rod", "Totem", "None");
		final Setting amount = slider("Amount", 12, 2, 40, 1);
		final Setting sound = choice("Sound", "Ding", "Bell", "Pling", "Amethyst", "Glass", "None");
		final Setting volume = slider("Volume", 0.5, 0.1, 1, 0.1);
		final Setting flash = toggle("Screen flash", false);
		final Setting color = color("Color", 204, 22);
		private LivingEntity target;
		private int wait;
		private long flashed;
		int landed;

		HitEffects() {
			super("Hit Effects", Category.VISUALS, "Particles, a sound and a flash when your hit lands.");
		}

		void register() {
			AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
				if (enabled() && player == mc.player && entity instanceof LivingEntity e) {
					target = e;
					wait = 20;
				}
				return InteractionResult.PASS;
			});
		}

		/** Waits for the target to turn red, which is the server saying the hit counted. */
		@Override
		public void tick() {
			if (target == null) return;
			if (target.hurtTime >= 8) {
				landed++;
				burst(target);
				target = null;
			} else if (--wait <= 0) {
				target = null;
			}
		}

		private void burst(LivingEntity e) {
			ParticleOptions p = switch ((int) particles.get()) {
				case 0 -> new DustParticleOptions(color.rgb() & 0xFFFFFF, 1);
				case 1 -> ParticleTypes.CRIT;
				case 2 -> ParticleTypes.HEART;
				case 3 -> ParticleTypes.SNOWFLAKE;
				case 4 -> ParticleTypes.SOUL_FIRE_FLAME;
				case 5 -> ParticleTypes.END_ROD;
				case 6 -> ParticleTypes.TOTEM_OF_UNDYING;
				default -> null;
			};
			var r = mc.level.getRandom();
			for (int i = 0; p != null && i < amount.get(); i++) {
				mc.level.addParticle(p, e.getX() + (r.nextDouble() - 0.5) * e.getBbWidth() * 1.3, e.getY() + e.getBbHeight() * (0.2 + 0.7 * r.nextDouble()),
						e.getZ() + (r.nextDouble() - 0.5) * e.getBbWidth() * 1.3, r.nextGaussian() * 0.12, r.nextDouble() * 0.15, r.nextGaussian() * 0.12);
			}
			SoundEvent s = switch ((int) sound.get()) {
				case 0 -> SoundEvents.ARROW_HIT_PLAYER;
				case 1 -> SoundEvents.NOTE_BLOCK_BELL.value();
				case 2 -> SoundEvents.NOTE_BLOCK_PLING.value();
				case 3 -> SoundEvents.AMETHYST_BLOCK_HIT;
				case 4 -> SoundEvents.GLASS_BREAK;
				default -> null;
			};
			if (s != null) mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(), s, SoundSource.PLAYERS, (float) volume.get(), 1.2f, false);
			flashed = System.currentTimeMillis();
		}

		void draw(GuiGraphicsExtractor g) {
			double left = 1 - (System.currentTimeMillis() - flashed) / 250.0;
			if (flash.on() && left > 0) g.fill(0, 0, g.guiWidth(), g.guiHeight(), Look.fade(color.rgb(), left * 0.22));
		}
	}

	static final class HitColor extends Module {
		private static final int NORMAL = 0xB2FF0000;
		final Setting color = color("Color", 280, 50);
		final Setting strength = slider("Strength %", 50, 10, 100, 5);
		private int shown = NORMAL;

		HitColor() {
			super("Hit Color", Category.VISUALS, "Changes the red color players and mobs turn when hit.");
		}

		@Override
		public void tick() {
			paint((int) Math.round((1 - strength.get() / 100) * 255) << 24 | color.rgb() & 0xFFFFFF);
		}

		@Override
		protected void onDisable() {
			paint(NORMAL);
		}

		/** The game keeps the tint in a tiny picture, where the top half is the hurt color. */
		private void paint(int argb) {
			DynamicTexture t = Hooks.hurtTint;
			if (t == null || t.getPixels() == null || argb == shown) return;
			for (int y = 0; y < 8; y++) for (int x = 0; x < 16; x++) t.getPixels().setPixel(x, y, argb);
			t.upload();
			shown = argb;
		}
	}

	static final class HandView extends Module {
		final Setting size = slider("Size", 1, 0.2, 2, 0.1);
		final Setting x = slider("Sideways", 0, -1, 1, 0.1);
		final Setting y = slider("Up", 0, -1, 1, 0.1);
		final Setting z = slider("Closer", 0, -1, 1, 0.1);
		final Setting tiltX = slider("Tilt", 0, -180, 180, 5);
		final Setting tiltY = slider("Turn", 0, -180, 180, 5);
		final Setting tiltZ = slider("Roll", 0, -180, 180, 5);
		final Setting swing = slider("Swing time", 6, 2, 30, 1);

		HandView() {
			super("Hand View", Category.VISUALS, "Moves, resizes and tilts what you hold. A higher swing time is slower.");
		}

		/** Mirrored for the left hand, so both move outward together. */
		void move(PoseStack pose, InteractionHand hand) {
			boolean right = (hand == InteractionHand.MAIN_HAND) == (mc.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT);
			int side = right ? 1 : -1;
			pose.translate(x.get() * side, y.get(), z.get());
			pose.mulPose(Axis.XP.rotationDegrees((float) tiltX.get()));
			pose.mulPose(Axis.YP.rotationDegrees((float) tiltY.get() * side));
			pose.mulPose(Axis.ZP.rotationDegrees((float) tiltZ.get() * side));
			float s = (float) size.get();
			pose.scale(s, s, s);
		}
	}

	static final class BlockOutline extends Module {
		final Setting color = color("Color", 204, 22);
		final Setting width = slider("Width", 3, 1, 8, 0.5);
		final Setting fill = toggle("Fill", true);
		final Setting strength = slider("Fill %", 20, 5, 80, 5);

		BlockOutline() {
			super("Block Outline", Category.VISUALS, "Your own color and fill on the block you look at.");
		}

		/** Returns false to stop the normal black outline. */
		boolean draw(LevelRenderContext ctx, BlockOutlineRenderState state) {
			if (!enabled()) return true;
			Vec3 move = Vec3.atLowerCornerOf(state.pos()).subtract(mc.gameRenderer.getMainCamera().position());
			PoseStack.Pose pose = ctx.poseStack().last();
			List<AABB> boxes = state.shape().toAabbs();
			if (fill.on()) {
				VertexConsumer out = ctx.bufferSource().getBuffer(Render.FILL);
				for (AABB b : boxes) Render.sides(pose, out, b.inflate(0.003).move(move), Look.fade(color.rgb(), strength.get() / 100));
				ctx.bufferSource().endBatch(Render.FILL);
			}
			RenderType type = RenderTypes.linesTranslucent();
			VertexConsumer out = ctx.bufferSource().getBuffer(type);
			Vec3 mid = state.shape().bounds().getCenter();
			state.shape().forAllEdges((x1, y1, z1, x2, y2, z2) -> Render.line(pose, out, grow(new Vec3(x1, y1, z1), mid).add(move),
					grow(new Vec3(x2, y2, z2), mid).add(move), color.rgb(), color.rgb(), (float) width.get()));
			ctx.bufferSource().endBatch(type);
			return false;
		}

		/** Lifted off the block a tiny bit, or it flickers into it. */
		private static Vec3 grow(Vec3 v, Vec3 mid) {
			return v.subtract(mid).scale(1.006).add(mid);
		}
	}

	static final class Sky extends Module {
		final Setting changeTime = toggle("Change time", true);
		final Setting hour = slider("Hour", 18, 0, 23.5, 0.5);
		final Setting changeSky = toggle("Change sky", false);
		final Setting sky = color("Sky", 270, 50);
		final Setting changeFog = toggle("Change fog", false);
		final Setting fog = color("Fog", 320, 35);

		Sky() {
			super("Sky", Category.VISUALS, "Your own time of day, sky and fog. Others still see the real ones.");
		}

		/** The game's day starts at 6 in the morning. */
		long time(long real) {
			return changeTime.on() ? real - Math.floorMod(real, 24000L) + Math.floorMod(Math.round((hour.get() - 6) * 1000), 24000L) : real;
		}
	}

	static final class PlayerGlow extends Module {
		final Setting outline = toggle("Outline", true);
		final Setting fill = toggle("Fill", false);
		final Setting strength = slider("Fill %", 25, 5, 80, 5);
		final Setting own = toggle("Own color", false);
		final Setting color = color("Color", 204, 22);

		PlayerGlow() {
			super("Player Glow", Category.VISUALS, "A glowing outline around players, through walls. Friends are green.");
		}

		int colorOf(Player p) {
			return own.on() ? color.rgb() : Render.color(p);
		}

		void draw(LevelRenderContext ctx) {
			Vec3 cam = mc.gameRenderer.getMainCamera().position();
			VertexConsumer out = ctx.bufferSource().getBuffer(Render.SEE_FILL);
			float t = Render.partial();
			for (Player p : mc.level.players()) {
				if (p == mc.player || !p.isAlive()) continue;
				AABB box = p.getBoundingBox().move(Render.smooth(p, t).subtract(p.position())).move(cam.reverse());
				Render.sides(ctx.poseStack().last(), out, box, Look.fade(colorOf(p), strength.get() / 100));
			}
			ctx.bufferSource().endBatch(Render.SEE_FILL);
		}
	}

	static final class Trails extends Module {
		record Spot(Vec3 at, int tick) { }

		final Setting self = toggle("Behind you", true);
		final Setting pearls = toggle("Behind pearls", true);
		final Setting seconds = slider("Seconds", 2, 0.5, 10, 0.5);
		final Setting width = slider("Width", 4, 1, 10, 1);
		final Setting color = color("Color", 204, 22);
		final Map<Integer, Deque<Spot>> paths = new HashMap<>();
		private Object world;
		private int now;

		Trails() {
			super("Trails", Category.VISUALS, "A fading line behind you and behind ender pearls.");
		}

		@Override
		public void tick() {
			if (world != mc.level) paths.clear();
			world = mc.level;
			now++;
			if (self.on()) add(mc.player, 0.1);
			if (pearls.on()) for (Entity e : mc.level.entitiesForRendering()) if (e instanceof ThrownEnderpearl) add(e, 0.12);
			for (Iterator<Deque<Spot>> it = paths.values().iterator(); it.hasNext(); ) {
				Deque<Spot> path = it.next();
				while (!path.isEmpty() && now - path.peekFirst().tick > seconds.get() * 20) path.removeFirst();
				if (path.isEmpty()) it.remove();
			}
		}

		private void add(Entity e, double up) {
			Deque<Spot> path = paths.computeIfAbsent(e.getId(), k -> new ArrayDeque<>());
			Vec3 at = e.position().add(0, up, 0);
			if (!path.isEmpty()) {
				double far = path.peekLast().at.distanceToSqr(at);
				if (far < 0.0001) return;
				if (far > 400) path.clear(); // teleported
			}
			path.addLast(new Spot(at, now));
		}

		void draw(LevelRenderContext ctx) {
			if (paths.isEmpty()) return;
			Vec3 cam = mc.gameRenderer.getMainCamera().position();
			RenderType type = RenderTypes.linesTranslucent();
			VertexConsumer out = ctx.bufferSource().getBuffer(type);
			float t = Render.partial();
			for (Map.Entry<Integer, Deque<Spot>> e : paths.entrySet()) {
				Spot last = null;
				for (Spot s : e.getValue()) {
					if (last != null) line(ctx, out, last.at.subtract(cam), s.at.subtract(cam), life(last, t), life(s, t));
					last = s;
				}
			}
			ctx.bufferSource().endBatch(type);
		}

		private double life(Spot s, float t) {
			return 1 - (now - s.tick + t) / (seconds.get() * 20);
		}

		private void line(LevelRenderContext ctx, VertexConsumer out, Vec3 a, Vec3 b, double from, double to) {
			Render.line(ctx.poseStack().last(), out, a, b, Look.fade(color.rgb(), from), Look.fade(color.rgb(), to), (float) width.get());
		}

		@Override
		protected void onDisable() {
			paths.clear();
		}
	}

	static final class Theme extends Module {
		final Setting style = choice("Style", java.util.Arrays.stream(Look.STYLES).map(Look.Palette::name).toArray(String[]::new));
		final Setting own = toggle("Own color", false);
		final Setting color = color("Color", 280, 30);

		Theme() {
			super("Theme", Category.VISUALS, "Picks the look of this menu and the HUD: the sky, the glass and the accent color.");
		}

		@Override
		public void tick() {
			Look.use((int) style.get(), own.on() ? color.rgb() : 0);
		}

		@Override
		public boolean runsDead() {
			return true;
		}

		@Override
		protected void onDisable() {
			Look.use(0, 0);
		}
	}

	/** Your own skin and cape from files, on your screen only. Everyone else still sees your real skin. */
	static final class CustomSkin extends Module {
		static final java.nio.file.Path SKINS = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("snowy2b2t").resolve("skins");
		static final java.nio.file.Path CAPES = SKINS.resolveSibling("capes");
		private static final String NONE = "None";
		final Setting skin = choice("Skin", files(SKINS, "Add a skin first"));
		final Setting slim = toggle("Slim arms", false);
		final Setting cape = choice("Cape", files(CAPES, NONE));
		private final Map<java.nio.file.Path, net.minecraft.core.ClientAsset.Texture> loaded = new HashMap<>();
		private net.minecraft.core.ClientAsset.Texture body, back;
		private int made;

		CustomSkin() {
			super("Custom Skin", Category.VISUALS, "Wears a skin and cape from your skins and capes folders. Only you see it.");
		}

		/** The picture files in a folder, without .png. The folder is made if it isn't there. */
		private static String[] files(java.nio.file.Path dir, String empty) {
			java.util.List<String> names = new java.util.ArrayList<>();
			if (empty.equals(NONE)) names.add(NONE);
			try {
				java.nio.file.Files.createDirectories(dir);
				try (var all = java.nio.file.Files.list(dir)) {
					all.map(p -> p.getFileName().toString()).filter(n -> n.toLowerCase(java.util.Locale.ROOT).endsWith(".png"))
							.sorted(String.CASE_INSENSITIVE_ORDER).limit(40).forEach(n -> names.add(n.substring(0, n.length() - 4)));
				}
			} catch (java.io.IOException e) {
				Client.LOG.warn("Couldn't read {}", dir, e);
			}
			if (names.isEmpty()) names.add(empty);
			return names.toArray(String[]::new);
		}

		/** Looks in the folders again, so a skin you just added shows up. */
		void rescan() {
			skin.choices(files(SKINS, "Add a skin first"));
			cape.choices(files(CAPES, NONE));
			loaded.clear();
		}

		@Override
		public void tick() {
			body = texture(SKINS, skin.text(), true);
			back = cape.text().equals(NONE) ? null : texture(CAPES, cape.text(), false);
		}

		@Override
		protected void onDisable() {
			body = back = null;
		}

		private net.minecraft.core.ClientAsset.Texture texture(java.nio.file.Path dir, String name, boolean isSkin) {
			java.nio.file.Path file = dir.resolve(name + ".png");
			if (loaded.containsKey(file)) return loaded.get(file);
			net.minecraft.core.ClientAsset.Texture t = null;
			if (java.nio.file.Files.isRegularFile(file)) {
				try (var in = java.nio.file.Files.newInputStream(file)) {
					var image = com.mojang.blaze3d.platform.NativeImage.read(in);
					if (isSkin && (image.getWidth() != 64 || image.getHeight() != 64)) {
						Client.LOG.warn("{} isn't a 64x64 skin, so it was skipped", file.getFileName());
						image.close();
					} else {
						var id = net.minecraft.resources.Identifier.fromNamespaceAndPath("snowy2b2t", "custom/" + made++);
						mc.getTextureManager().register(id, new DynamicTexture(() -> "snowy2b2t custom " + name, image));
						t = new net.minecraft.core.ClientAsset.ResourceTexture(id, id);
					}
				} catch (java.io.IOException | RuntimeException e) {
					Client.LOG.warn("Couldn't load {}", file, e);
				}
			}
			loaded.put(file, t);
			return t;
		}

		net.minecraft.world.entity.player.PlayerSkin apply(net.minecraft.world.entity.player.PlayerSkin real) {
			if (!enabled() || body == null && back == null) return real;
			var model = body == null ? real.model()
					: slim.on() ? net.minecraft.world.entity.player.PlayerModelType.SLIM : net.minecraft.world.entity.player.PlayerModelType.WIDE;
			return new net.minecraft.world.entity.player.PlayerSkin(body != null ? body : real.body(), back != null ? back : real.cape(),
					back != null ? back : real.elytra(), model, real.secure());
		}
	}

	static final class SmoothCamera extends Module {
		SmoothCamera() {
			super("Smooth Camera", Category.VISUALS, "Turns the camera slowly and smoothly, for recording.");
		}

		@Override
		public void tick() {
			mc.options.smoothCamera = true;
		}

		@Override
		protected void onDisable() {
			mc.options.smoothCamera = false;
		}
	}

	static final class Zoom extends Module {
		final Setting amount = slider("Amount", 4, 1.5, 12, 0.5);
		final Setting slow = toggle("Slow mouse", true);
		final Setting smooth = toggle("Smooth camera", false);
		/** 0 is normal, 1 is fully zoomed. */
		private double in;
		private long last = System.nanoTime();
		private boolean smoothing;

		Zoom() {
			super("Zoom", Category.VISUALS, "Hold the key below to zoom in. Turn this on first.");
			key = GLFW.GLFW_KEY_C;
		}

		@Override
		public boolean holds() {
			return true;
		}

		private boolean held() {
			return enabled() && key >= 0 && mc.player != null && mc.screen == null && InputConstants.isKeyDown(mc.getWindow(), key);
		}

		@Override
		public void tick() {
			boolean want = smooth.on() && held();
			if (want == smoothing) return;
			smoothing = want;
			mc.options.smoothCamera = want || Client.SMOOTH_CAMERA.enabled();
		}

		@Override
		protected void onDisable() {
			if (smoothing) mc.options.smoothCamera = Client.SMOOTH_CAMERA.enabled();
			smoothing = false;
		}

		double times() {
			return 1 + (amount.get() - 1) * in;
		}

		/** Runs every frame, so it glides in and out. */
		float fov(float normal) {
			long now = System.nanoTime();
			in += ((held() ? 1 : 0) - in) * (1 - Math.exp(-Math.min(0.1, (now - last) / 1e9) * 14));
			last = now;
			if (in < 0.001) in = 0;
			return (float) (normal / times());
		}
	}
}
