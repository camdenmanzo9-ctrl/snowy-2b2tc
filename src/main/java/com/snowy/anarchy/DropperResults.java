package com.snowy.anarchy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Shows what really came out of a dropper: only items the server spawned at its mouth are counted. */
final class DropperResults extends Module {
	static final class Count {
		final ItemStack item;
		int times;

		Count(ItemStack item) {
			this.item = item;
		}
	}

	private static final int W = 122, HISTORY = 6, ROWS = 4;
	final Setting range = slider("Range", 8, 3, 32, 1);
	final Setting sound = toggle("Sound", true);
	/** Newest first. */
	final List<ItemStack> last = new ArrayList<>();
	final List<Count> counts = new ArrayList<>();
	int total, streak;
	private Set<Integer> known;
	private Object world;
	private long popped;

	DropperResults() {
		super("Dropper Results", Category.VISUALS, "Shows the real items droppers near you give, with counts. Turn it off to reset.");
	}

	@Override
	public void tick() {
		if (world != mc.level) known = null;
		world = mc.level;
		boolean first = known == null;
		Set<Integer> now = new HashSet<>();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof ItemEntity item)) continue;
			now.add(e.getId());
			if (first || known.contains(e.getId()) || item.getItem().isEmpty()) continue;
			if (e.distanceTo(mc.player) <= range.get() && fromDropper(item)) add(item.getItem().copyWithCount(1));
		}
		known = now;
	}

	/** Droppers put items just outside their face, already moving. */
	private boolean fromDropper(ItemEntity e) {
		Vec3 move = e.getDeltaMovement();
		for (Direction d : Direction.values()) {
			Vec3 out = new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
			if (d.getAxis().isHorizontal() ? move.dot(out) < 0.05 : move.lengthSqr() < 0.0025) continue;
			for (double back = 0.75; back < 1.5; back += 0.5) {
				BlockPos at = BlockPos.containing(e.position().subtract(out.scale(back)));
				BlockState s = mc.level.getBlockState(at);
				if (!(s.getBlock() instanceof DispenserBlock) || s.getValue(DispenserBlock.FACING) != d) continue;
				Vec3 from = e.position().subtract(Vec3.atCenterOf(at));
				double along = from.dot(out);
				if (along > 0.4 && along < 1.8 && from.subtract(out.scale(along)).length() < 0.6) return true;
			}
		}
		return false;
	}

	private static boolean same(ItemStack a, ItemStack b) {
		return ItemStack.isSameItemSameComponents(a, b);
	}

	private void add(ItemStack item) {
		streak = !last.isEmpty() && same(last.getFirst(), item) ? streak + 1 : 1;
		last.addFirst(item);
		if (last.size() > HISTORY) last.removeLast();
		total++;
		Count c = counts.stream().filter(x -> same(x.item, item)).findFirst().orElse(null);
		if (c == null) counts.add(c = new Count(item));
		c.times++;
		counts.sort((a, b) -> b.times - a.times);
		popped = System.currentTimeMillis();
		if (sound.on()) {
			mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.6f, 1.3f, false);
		}
	}

	@Override
	protected void onDisable() {
		last.clear();
		counts.clear();
		total = streak = 0;
		known = null;
	}

	void draw(GuiGraphicsExtractor g) {
		int rows = Math.min(ROWS, counts.size());
		int h = last.isEmpty() ? 34 : 84 + rows * 18, x = 5, y = (g.guiHeight() - h) / 2;
		Look.round(g, x, y, W, h, 6, Look.OVERLAY);
		Look.text(g, "Dropper", x + 9, y + 7, Look.WHITE, Look.Type.BOLD);
		if (last.isEmpty()) {
			Look.text(g, "Waiting for a drop", x + 9, y + 19, Look.DIM, Look.Type.TEXT);
			return;
		}
		Look.right(g, total + (total == 1 ? " drop" : " drops"), x + W - 9, y + 7, Look.DIM, Look.Type.TEXT);

		// Jumps past full size, then settles.
		double t = Math.min(1, (System.currentTimeMillis() - popped) / 350.0), b = t - 1;
		float size = (float) (2 * (1 + 2.7 * b * b * b + 1.7 * b * b));
		ItemStack now = last.getFirst();
		Look.round(g, x + 9, y + 20, 36, 36, 6, Look.mix(Look.ICE, Look.RAISED, t));
		g.pose().pushMatrix();
		g.pose().translate(x + 27, y + 38);
		g.pose().scale(Math.max(0.01f, size));
		g.item(now, -8, -8);
		g.pose().popMatrix();
		List<String> name = Look.wrap(now.getHoverName().getString(), W - 62);
		for (int i = 0; i < Math.min(2, name.size()); i++) Look.text(g, name.get(i), x + 52, y + 23 + i * 10, Look.WHITE, Look.Type.BOLD);
		if (streak > 1) Look.text(g, streak + " in a row", x + 52, y + 24 + Math.min(2, name.size()) * 10, Look.ICE, Look.Type.TEXT);

		for (int i = 1; i < last.size(); i++) g.item(last.get(i), x + 9 + (i - 1) * 21, y + 61);
		for (int i = 0; i < rows; i++) {
			Count c = counts.get(i);
			int row = y + 81 + i * 18;
			g.item(c.item, x + 9, row);
			Look.round(g, x + 30, row + 7, 46, 3, 1.5, Look.TRACK);
			Look.round(g, x + 30, row + 7, Math.max(3, 46.0 * c.times / total), 3, 1.5, Look.ICE);
			Look.right(g, c.times + "  " + Math.round(100.0 * c.times / total) + "%", x + W - 9, row + 4, Look.TEXT, Look.Type.TEXT);
		}
	}
}
