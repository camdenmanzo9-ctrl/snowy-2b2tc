package com.snowy.anarchy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Mining and building for you. */
final class Build {
	private Build() { }

	static final class AutoMiner extends Module {
		final Setting tunnel = toggle("Dig a tunnel", false);
		final Setting safe = toggle("Stop at lava or drops", true);
		private boolean warned;

		AutoMiner() {
			super("Auto Miner", Category.PLAYER, "Keeps mining the block you look at. Tunnel mode walks forward and digs a 1 by 2 tunnel.");
		}

		@Override
		public void tick() {
			if (mc.screen != null) {
				release();
				return;
			}
			Direction ahead = mc.player.getDirection();
			BlockPos feet = mc.player.blockPosition(), low = feet.relative(ahead), high = low.above();
			boolean danger = safe.on() && danger(ahead, feet);
			if (danger && !warned) mc.player.sendOverlayMessage(Component.literal("Auto Miner stopped: lava or a drop ahead"));
			warned = danger;
			if (danger) {
				release();
				return;
			}
			boolean mining;
			if (tunnel.on()) {
				// The top block first, so the bottom one doesn't leave a gap for gravel to fall into.
				BlockPos target = solid(high) ? high : solid(low) ? low : null;
				if (target != null) Util.aimAt(Vec3.atCenterOf(target).subtract(ahead.getStepX() * 0.5, 0, ahead.getStepZ() * 0.5));
				else Util.aim(ahead.toYRot(), 0);
				mining = target != null && lookingAt(target);
				mc.options.keyUp.setDown(target == null);
			} else {
				mining = mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK;
			}
			mc.options.keyAttack.setDown(mining);
		}

		private boolean solid(BlockPos p) {
			BlockState s = mc.level.getBlockState(p);
			return !s.isAir() && s.getFluidState().isEmpty() && s.getDestroySpeed(mc.level, p) >= 0;
		}

		private boolean lookingAt(BlockPos p) {
			return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(p);
		}

		/** Lava touching the next spot, or a fall of more than 3 blocks right in front. */
		private boolean danger(Direction ahead, BlockPos feet) {
			BlockPos next = feet.relative(ahead);
			for (int up = -1; up <= 2; up++) {
				for (Direction d : Direction.values()) {
					if (mc.level.getFluidState(next.above(up).relative(d)).is(FluidTags.LAVA)) return true;
				}
			}
			if (!tunnel.on()) return false;
			for (int down = 1; down <= 3; down++) if (!mc.level.getBlockState(next.below(down)).isAir()) return false;
			return true;
		}

		private void release() {
			mc.options.keyAttack.setDown(false);
			mc.options.keyUp.setDown(false);
		}

		@Override
		protected void onDisable() {
			release();
			warned = false;
		}
	}

	static final class AutoBuilder extends Module {
		final Setting shape = choice("Shape", "Floor", "Wall", "Stairs", "Pillar");
		final Setting size = choice("Size", "3", "5");
		private BlockPos start;
		private Direction facing;

		AutoBuilder() {
			super("Auto Builder", Category.PLAYER, "Builds a floor under you, or a wall, stairs or pillar in front, with the blocks in your hotbar.");
		}

		@Override
		protected void onEnable() {
			start = mc.player.blockPosition();
			facing = mc.player.getDirection();
		}

		@Override
		public void tick() {
			if (start == null) onEnable();
			if (Util.busy() || mc.player.isUsingItem()) return;
			int slot = mc.player.getMainHandItem().getItem() instanceof BlockItem ? mc.player.getInventory().getSelectedSlot()
					: Util.hotbar(s -> s.getItem() instanceof BlockItem);
			if (slot < 0) {
				mc.player.sendOverlayMessage(Component.literal("Auto Builder needs blocks in your hotbar"));
				setEnabled(false);
				return;
			}
			List<BlockPos> left = new ArrayList<>();
			for (BlockPos p : spots()) if (mc.level.getBlockState(p).canBeReplaced()) left.add(p);
			if (left.isEmpty()) {
				mc.player.sendOverlayMessage(Component.literal("Auto Builder: done"));
				setEnabled(false);
				return;
			}
			AABB me = mc.player.getBoundingBox();
			for (BlockPos p : left) {
				if (me.intersects(new AABB(p)) || !Util.free(p)) continue;
				if (Vec3.atCenterOf(p).distanceTo(mc.player.getEyePosition()) > mc.player.blockInteractionRange()) continue;
				if (Util.place(p, slot)) return; // one block at a time, turning to each
			}
			for (BlockPos p : left) {
				if (me.intersects(new AABB(p)) || !Util.free(p)) continue;
				if (Util.placeBlind(p, slot)) return;
			}
		}

		/** Every spot of the shape, bottom first so each block has something to sit on. */
		private List<BlockPos> spots() {
			int n = size.get() == 0 ? 3 : 5, half = n / 2;
			Direction side = facing.getClockWise();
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
			all.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingDouble(p -> p.distSqr(start)));
			return all;
		}

		@Override
		protected void onDisable() {
			start = null;
		}
	}
}
