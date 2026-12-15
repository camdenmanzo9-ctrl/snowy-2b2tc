package com.snowy.anarchy;

import java.util.function.Predicate;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.ClipContext;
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
	private static boolean aimed;

	private Util() { }

	static void newTick() {
		aimed = false;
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
			InteractionHand hand = slot < 0 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
			int old = mc.player.getInventory().getSelectedSlot();
			if (slot >= 0) mc.player.getInventory().setSelectedSlot(slot);
			mc.gameMode.useItemOn(mc.player, hand, b);
			mc.player.swing(hand);
			mc.player.getInventory().setSelectedSlot(old);
			claim();
			return true;
		}
		aimAt(top(p));
		return false;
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
		return p != mc.player && p.isAlive() && !p.isSpectator() && !p.isCreative()
				&& !Client.FRIENDS.contains(name(p));
	}

	public static String name(Player p) {
		return p.getGameProfile().name();
	}
}
