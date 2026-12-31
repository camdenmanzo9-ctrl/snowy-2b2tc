package com.snowy.anarchy;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Aiming and placing. The view really turns: the server is told the new angle on the next tick,
 * and only then do modules hit or place. One module may aim per tick.
 */
public final class Util {
	private static final Minecraft mc = Minecraft.getInstance();
	private static final List<KeyMapping> TAPPED = new ArrayList<>();
	private static final double[] SPOTS = {0, 0.42, -0.42};
	private static boolean aimed;
	/** True while a module clicks a block, so No Interact lets it through. */
	static boolean acting;

	private Util() { }

	static void newTick() {
		aimed = false;
		TAPPED.forEach(k -> k.setDown(false));
		TAPPED.clear();
	}

	/** Presses a key for one tick. */
	public static void tap(KeyMapping key) {
		key.setDown(true);
		TAPPED.add(key);
	}

	/** True if a module already turned or acted this tick, so others should wait. */
	public static boolean busy() {
		return aimed;
	}

	public static void claim() {
		aimed = true;
	}

	public static void aimAt(Vec3 target) {
		Vec3 d = target.subtract(mc.player.getEyePosition());
		double flat = Math.sqrt(d.x * d.x + d.z * d.z);
		aim((float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, (float) -Math.toDegrees(Math.atan2(d.y, flat)));
	}

	public static void aim(float yaw, float pitch) {
		float now = mc.player.getYRot();
		mc.player.setYRot(now + Mth.wrapDegrees(yaw - now));
		mc.player.setXRot(Mth.clamp(pitch, -90, 90));
		aimed = true;
	}

	public static boolean lookingAt(AABB box, double range) {
		Vec3 eye = mc.player.getEyePosition();
		return box.contains(eye) || box.clip(eye, eye.add(mc.player.getViewVector(1).scale(range))).isPresent();
	}

	/** The point of the box closest to the player's eyes. */
	public static Vec3 closest(AABB b) {
		Vec3 e = mc.player.getEyePosition();
		return new Vec3(Mth.clamp(e.x, b.minX, b.maxX), Mth.clamp(e.y, b.minY, b.maxY), Mth.clamp(e.z, b.minZ, b.maxZ));
	}

	public static double distance(AABB b) {
		return closest(b).distanceTo(mc.player.getEyePosition());
	}

	public static BlockHitResult ray(Vec3 from, Vec3 to) {
		return mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
	}

	public static boolean clear(Vec3 from, Vec3 to) {
		return ray(from, to).getType() == HitResult.Type.MISS;
	}

	public static Vec3 top(BlockPos p) {
		return new Vec3(p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5);
	}

	/** True if the top of this block is in reach and nothing is in the way. */
	public static boolean canReachTop(BlockPos p) {
		Vec3 eye = mc.player.getEyePosition(), top = top(p);
		if (eye.y <= top.y || eye.distanceTo(top) > mc.player.blockInteractionRange() - 0.1) return false;
		BlockHitResult hit = ray(eye, top.add(0, -0.01, 0));
		return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(p) && hit.getDirection() == Direction.UP;
	}

	/** Turns to the top of the block first, then uses the item on it. Slot -1 is the offhand. Returns true once used. */
	public static boolean placeOnTop(BlockPos p, int slot) {
		HitResult hit = mc.player.pick(mc.player.blockInteractionRange(), 1, false);
		if (hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
				&& b.getBlockPos().equals(p) && b.getDirection() == Direction.UP) {
			useOn(b, slot);
			claim();
			return true;
		}
		aimAt(top(p));
		return false;
	}

	private static void useOn(BlockHitResult hit, int slot) {
		InteractionHand hand = slot < 0 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		int old = mc.player.getInventory().getSelectedSlot();
		if (slot >= 0) mc.player.getInventory().setSelectedSlot(slot);
		acting = true;
		mc.gameMode.useItemOn(mc.player, hand, hit);
		acting = false;
		mc.player.swing(hand);
		mc.player.getInventory().setSelectedSlot(old);
	}

	/** Turns to one side of a block, then clicks it. Returns false if that side can't be reached or seen. */
	private static boolean touch(BlockPos p, Direction face, int slot) {
		Vec3 out = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
		double reach = mc.player.blockInteractionRange();
		Vec3 point = visible(p, face, out, reach - 0.1);
		if (point == null) return false;
		if (mc.player.pick(reach, 1, false) instanceof BlockHitResult now && isSide(now, p, face)) {
			useOn(now, slot);
			claim();
		} else {
			aimAt(point);
		}
		return true;
	}

	/** A spot on this side of the block you can see: the middle if possible, otherwise nearer an edge. */
	private static Vec3 visible(BlockPos p, Direction face, Vec3 out, double reach) {
		Vec3 eye = mc.player.getEyePosition(), middle = Vec3.atCenterOf(p).add(out.scale(0.5));
		for (double a : SPOTS) for (double b : SPOTS) {
			Vec3 point = switch (face.getAxis()) {
				case X -> middle.add(0, a, b);
				case Y -> middle.add(a, 0, b);
				case Z -> middle.add(b, a, 0);
			};
			if (eye.distanceTo(point) <= reach && isSide(ray(eye, point.subtract(out.scale(0.01))), p, face)) return point;
		}
		return null;
	}

	private static boolean isSide(BlockHitResult hit, BlockPos p, Direction face) {
		return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(p) && hit.getDirection() == face;
	}

	/** Right clicks a block. Returns true if it's turning to it or clicked it. */
	public static boolean interact(BlockPos p, int slot) {
		for (Direction d : Direction.values()) if (touch(p, d, slot)) return true;
		return false;
	}

	/** Places a block here against any solid neighbor. Returns true if it's turning or placed it. */
	public static boolean place(BlockPos p, int slot) {
		for (Direction d : Direction.values()) {
			BlockPos n = p.relative(d);
			BlockState s = mc.level.getBlockState(n);
			if (s.canBeReplaced() || s.hasBlockEntity()) continue;
			if (touch(n, d.getOpposite(), slot)) return true;
		}
		return false;
	}

	/**
	 * Places against a side of a neighbor even when that side is out of sight, like the top of a block
	 * above your eyes. Returns false if no neighbor is in reach.
	 */
	public static boolean placeBlind(BlockPos p, int slot) {
		Vec3 eye = mc.player.getEyePosition();
		for (Direction d : Direction.values()) {
			BlockPos n = p.relative(d);
			BlockState s = mc.level.getBlockState(n);
			if (s.canBeReplaced() || s.hasBlockEntity()) continue;
			Direction face = d.getOpposite();
			Vec3 point = Vec3.atCenterOf(n).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
			if (eye.distanceTo(point) > mc.player.blockInteractionRange() - 0.1) continue;
			aimAt(point);
			useOn(new BlockHitResult(point, face, n, false), slot);
			claim();
			return true;
		}
		return false;
	}

	/** 3 blocks, unless Reach makes it longer. */
	public static double hitRange() {
		return Client.REACH.enabled() ? mc.player.entityInteractionRange() : Math.min(3, mc.player.entityInteractionRange());
	}

	/** True if no player, mob or crystal is in the way of a solid block. */
	public static boolean free(BlockPos p) {
		return mc.level.getEntities(null, new AABB(p)).stream().noneMatch(e -> e instanceof LivingEntity || e instanceof EndCrystal);
	}

	public static Player nearestEnemy(double range) {
		Player best = null;
		for (Player p : mc.level.players()) {
			double d = p.distanceTo(mc.player);
			if (d <= range && isEnemy(p)) {
				best = p;
				range = d;
			}
		}
		return best;
	}

	/** Puts an inventory item on in this armor slot, and the old piece where it came from. */
	public static void wear(int slot, EquipmentSlot type) {
		int from = menuSlot(slot);
		click(from, 0, ContainerInput.PICKUP);
		click(8 - type.getIndex(), 0, ContainerInput.PICKUP);
		if (!mc.player.containerMenu.getCarried().isEmpty()) click(from, 0, ContainerInput.PICKUP);
	}

	/** Uses a hotbar item, then goes back to the old slot. */
	public static void use(int slot) {
		int old = mc.player.getInventory().getSelectedSlot();
		mc.player.getInventory().setSelectedSlot(slot);
		mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
		mc.player.getInventory().setSelectedSlot(old);
	}

	/** False while a chest is open or an item is on the cursor. */
	public static boolean canClickInventory() {
		return mc.player.containerMenu == mc.player.inventoryMenu && mc.player.containerMenu.getCarried().isEmpty();
	}

	public static void click(int menuSlot, int button, ContainerInput type) {
		mc.gameMode.handleContainerInput(mc.player.inventoryMenu.containerId, menuSlot, button, type, mc.player);
	}

	/** In the menu, hotbar slots are numbered 36-44. */
	public static int menuSlot(int slot) {
		return slot < 9 ? slot + 36 : slot;
	}

	/** Swaps the item into the offhand. Returns false if you don't have one. */
	public static boolean toOffhand(Item item) {
		if (mc.player.getOffhandItem().is(item)) return true;
		int slot = find(s -> s.is(item), 36);
		if (slot < 0) return false;
		if (canClickInventory()) click(menuSlot(slot), 40, ContainerInput.SWAP);
		return true;
	}

	public static int enchant(ItemStack stack, ResourceKey<Enchantment> type) {
		for (var e : stack.getEnchantments().entrySet()) {
			if (e.getKey().is(type)) return e.getIntValue();
		}
		return 0;
	}

	/** True if a tool or armor piece is nearly broken. */
	public static boolean nearlyBroken(ItemStack s) {
		return s.isDamageableItem() && s.getMaxDamage() - s.getDamageValue() <= 10;
	}

	/** First hotbar slot with a matching item, or -1. */
	public static int hotbar(Predicate<ItemStack> test) {
		return find(test, 9);
	}

	public static int find(Predicate<ItemStack> test, int slots) {
		for (int i = 0; i < slots; i++) {
			if (test.test(mc.player.getInventory().getItem(i))) return i;
		}
		return -1;
	}

	public static float health(Player p) {
		return p.getHealth() + p.getAbsorptionAmount();
	}

	public static boolean isEnemy(Player p) {
		return p != mc.player && p.isAlive() && !p.isSpectator() && !p.isCreative() && p != Client.FAKE_PLAYER.body
				&& !Client.FRIENDS.contains(name(p));
	}

	public static String name(Player p) {
		return p.getGameProfile().name();
	}
}
