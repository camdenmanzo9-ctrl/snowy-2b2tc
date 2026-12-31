package com.snowy.anarchy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;

/** Mining and building for you. */
final class Build {
	private Build() { }

	/** The see-through blocks Auto Builder still has to place. */
	static void world(LevelRenderContext ctx) {
		if (Module.mc.level == null || !Client.AUTO_BUILDER.enabled() || Client.AUTO_BUILDER.left.isEmpty()) return;
		Vec3 cam = Module.mc.gameRenderer.getMainCamera().position();
		VertexConsumer out = ctx.bufferSource().getBuffer(Render.FILL);
		int color = Look.fade(Look.ICE, 0.28), drawn = 0;
		for (BlockPos p : Client.AUTO_BUILDER.left) {
			if (Vec3.atCenterOf(p).distanceToSqr(cam) > 32 * 32 || ++drawn > 3000) continue;
			Render.sides(ctx.poseStack().last(), out, new AABB(p).deflate(0.08).move(cam.reverse()), color);
		}
		ctx.bufferSource().endBatch(Render.FILL);
	}

	static final class AutoMiner extends Module {
		final Setting bottom = slider("Stop at Y", -60, -64, 320, 1);
		final Setting safe = toggle("Stop at lava", true);
		private int cx, cz;

		AutoMiner() {
			super("Auto Miner", Category.BUILD, "Digs a 3 by 3 hole straight down under you, one layer at a time.");
		}

		@Override
		protected void onEnable() {
			BlockPos p = mc.player.blockPosition();
			cx = p.getX();
			cz = p.getZ();
		}

		@Override
		public void tick() {
			if (mc.screen != null) {
				release();
				return;
			}
			int y = mc.player.blockPosition().getY() - 1;
			if (y < bottom.get()) {
				stop("reached Y " + (int) bottom.get());
				return;
			}
			if (safe.on() && lava(y)) {
				stop("lava below");
				return;
			}
			// The 8 around you first, and the one you're standing on last, so you drop straight down.
			List<BlockPos> layer = new ArrayList<>();
			for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (dx != 0 || dz != 0) layer.add(new BlockPos(cx + dx, y, cz + dz));
			layer.add(new BlockPos(cx, y, cz));
			BlockPos target = null;
			boolean bedrock = false;
			for (BlockPos p : layer) {
				BlockState s = mc.level.getBlockState(p);
				if (s.isAir() || !s.getFluidState().isEmpty()) continue;
				if (s.getDestroySpeed(mc.level, p) < 0) {
					bedrock = true;
					continue;
				}
				target = p;
				break;
			}
			if (target == null) {
				release();
				if (bedrock) stop("can't dig further");
				return; // falling to the next layer
			}
			Util.aimAt(Util.top(target));
			mc.options.keyAttack.setDown(mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
					&& hit.getBlockPos().equals(target));
		}

		/** Lava in this layer, the one under it, or right beside the hole. */
		private boolean lava(int y) {
			for (int dy = -1; dy <= 0; dy++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
				if (mc.level.getFluidState(new BlockPos(cx + dx, y + dy, cz + dz)).is(FluidTags.LAVA)) return true;
			}
			return false;
		}

		private void stop(String why) {
			mc.player.sendOverlayMessage(Component.literal("Auto Miner stopped: " + why));
			setEnabled(false);
		}

		private void release() {
			mc.options.keyAttack.setDown(false);
		}

		@Override
		protected void onDisable() {
			release();
		}
	}

	static final class AutoBuilder extends Module {
		final Setting shape = choice("Shape", "Floor", "Wall", "Stairs", "Pillar");
		final Setting size = choice("Size", "3", "5");
		/** The schematic being built, or null to build the shape. */
		private Schematic plan;
		private Map<BlockPos, Block> target = Map.of();
		/** What still has to be placed, lowest and nearest first. */
		final List<BlockPos> left = new ArrayList<>();
		private int nagged;

		AutoBuilder() {
			super("Auto Builder", Category.BUILD, "Builds a shape, or a schematic from the Build tab, with blocks from your hotbar. It builds in front of you.");
		}

		/** Starts building a schematic in front of you. */
		void build(Schematic s) {
			setEnabled(false);
			plan = s;
			setEnabled(true);
		}

		boolean building(Schematic s) {
			return enabled() && plan != null && plan.file.equals(s.file);
		}

		@Override
		protected void onEnable() {
			BlockPos start = mc.player.blockPosition();
			Direction facing = mc.player.getDirection(), side = facing.getClockWise();
			Map<BlockPos, Block> all = new LinkedHashMap<>();
			if (plan != null) {
				// Its corner is the block in front of you, and it goes forward and to your right.
				BlockPos corner = start.relative(facing, 1);
				for (Map.Entry<BlockPos, Block> e : plan.blocks.entrySet()) {
					BlockPos r = e.getKey();
					all.put(corner.relative(side, r.getX()).above(r.getY()).relative(facing, r.getZ()), e.getValue());
				}
			} else {
				for (BlockPos p : shape(start, facing, side)) all.put(p, null);
			}
			target = all;
			nagged = 0;
		}

		/** Every spot of the shape. */
		private List<BlockPos> shape(BlockPos start, Direction facing, Direction side) {
			int n = size.get() == 0 ? 3 : 5, half = n / 2;
			List<BlockPos> all = new ArrayList<>();
			switch ((int) shape.get()) {
				case 0 -> {
					for (int a = -half; a <= half; a++) for (int b = -half; b <= half; b++) all.add(start.below().relative(facing, a).relative(side, b));
				}
				case 1 -> {
					BlockPos middle = start.relative(facing, 2);
					for (int up = 0; up < n; up++) for (int a = -half; a <= half; a++) all.add(middle.relative(side, a).above(up));
				}
				case 2 -> {
					// Filled in underneath, so each step has a block next to it to be placed against.
					for (int i = 0; i < n; i++) for (int up = 0; up <= i; up++) all.add(start.relative(facing, i + 1).above(up));
				}
				default -> {
					for (int up = 0; up < n; up++) all.add(start.relative(facing, 1).above(up));
				}
			}
			return all;
		}

		@Override
		public void tick() {
			if (target.isEmpty()) onEnable();
			left.clear();
			for (BlockPos p : target.keySet()) if (mc.level.getBlockState(p).canBeReplaced()) left.add(p);
			BlockPos me = mc.player.blockPosition();
			left.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingDouble(p -> p.distSqr(me)));
			if (left.isEmpty()) {
				mc.player.sendOverlayMessage(Component.literal("Auto Builder: done"));
				setEnabled(false);
				return;
			}
			if (Util.busy() || mc.player.isUsingItem()) return;
			Set<Item> missing = new LinkedHashSet<>();
			AABB body = mc.player.getBoundingBox();
			List<BlockPos> ready = new ArrayList<>();
			for (BlockPos p : left) {
				if (body.intersects(new AABB(p)) || !Util.free(p)) continue;
				if (Vec3.atCenterOf(p).distanceTo(mc.player.getEyePosition()) > mc.player.blockInteractionRange()) continue;
				ready.add(p);
			}
			for (BlockPos p : ready) {
				int slot = slotFor(target.get(p), missing);
				if (slot >= 0 && Util.place(p, slot)) return; // one block at a time, turning to each
			}
			for (BlockPos p : ready) {
				int slot = slotFor(target.get(p), missing);
				if (slot >= 0 && Util.placeBlind(p, slot)) return;
			}
			if (!missing.isEmpty() && ++nagged % 60 == 1) {
				String names = String.join(", ", missing.stream().limit(3).map(i -> i.getDefaultInstance().getHoverName().getString()).toList());
				mc.player.sendOverlayMessage(Component.literal("Auto Builder needs " + names + (missing.size() > 3 ? " and more" : "") + " in your hotbar"));
			}
		}

		/** The hotbar slot with this block, or any block when it's null. Notes what's missing. */
		private int slotFor(Block block, Set<Item> missing) {
			if (block == null) {
				if (mc.player.getMainHandItem().getItem() instanceof BlockItem) return mc.player.getInventory().getSelectedSlot();
				int any = Util.hotbar(s -> s.getItem() instanceof BlockItem);
				if (any < 0) missing.add(net.minecraft.world.item.Items.COBBLESTONE);
				return any;
			}
			Item item = block.asItem();
			int slot = Util.hotbar(s -> s.is(item));
			if (slot < 0) missing.add(item);
			return slot;
		}

		@Override
		protected void onDisable() {
			plan = null;
			target = Map.of();
			left.clear();
		}
	}
}
