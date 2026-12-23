package com.snowy.anarchy;

import java.util.function.Function;
import java.util.function.Predicate;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.minecraft.util.StringDecomposer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;

/** Checks that each module does its job, with the same module off first where that matters. */
final class MoreTests {
	private final GameTest t;

	MoreTests(GameTest t) {
		this.t = t;
	}

	private void part(String name, Runnable r) {
		try {
			if (!t.game.computeOnClient(mc -> mc.player.isAlive())) {
				System.out.println("SNOWY SAY dead before " + name);
				t.game.runOnClient(mc -> {
					mc.player.respawn();
					mc.setScreen(null);
				});
				t.game.waitTicks(40);
			}
			t.reset();
			t.cmd("execute at @s align xyz run tp @s ~0.5 ~ ~0.5 0 0", "execute at @s run fill ~-8 ~ ~-8 ~8 ~8 ~40 air",
					"execute at @s run fill ~-8 ~-1 ~-8 ~8 ~-1 ~40 grass_block");
			t.game.waitTicks(10);
			t.cmd("clear @s", "kill @e[type=item]");
			r.run();
		} catch (Throwable e) {
			System.out.println("SNOWY FAIL " + name + " broke the test: " + e);
			t.failed.add(name + " broke the test");
		}
		t.game.runOnClient(mc -> {
			if (mc.screen != null) mc.setScreen(null);
		});
	}

	private void hold(Function<Options, KeyMapping> key, int ticks) {
		t.game.getInput().holdKeyFor(key, ticks);
		t.game.waitTicks(2);
	}

	private void look(float yaw, float pitch) {
		t.game.runOnClient(mc -> {
			mc.player.setYRot(yaw);
			mc.player.setXRot(pitch);
		});
		t.game.waitTicks(3);
	}

	private static int count(Minecraft mc, Item item) {
		int n = 0;
		for (int i = 0; i < 41; i++) if (mc.player.getInventory().getItem(i).is(item)) n += mc.player.getInventory().getItem(i).getCount();
		return n;
	}

	private int count(Item item) {
		return t.game.computeOnClient(mc -> count(mc, item));
	}

	private void foeAt(double x, double y, double z) {
		t.game.runOnClient(mc -> GameTest.foe.snapTo(mc.player.getX() + x, mc.player.getY() + y, mc.player.getZ() + z, 0, 0));
		t.game.waitTicks(5);
	}

	private static boolean is(Minecraft mc, BlockPos p, net.minecraft.world.level.block.Block b) {
		return mc.level.getBlockState(p).is(b);
	}

	private void yes(String name, Predicate<Minecraft> p) {
		t.result(name, p);
	}

	void run() {
		part("Auto Weapon", () -> {
			t.cmd("item replace entity @s container.0 with dirt 5", "item replace entity @s container.3 with diamond_sword",
					"execute at @s run summon zombie ~ ~ ~2 {NoAI:1b,Silent:1b,Health:20f}");
			t.game.waitTicks(10);
			t.set("Auto Weapon", true);
			look(0, 20);
			t.game.getInput().pressKey(o -> o.keyAttack);
			t.game.waitTicks(3);
			yes("Auto Weapon on your own click", mc -> mc.player.getInventory().getSelectedSlot() == 3);
			t.game.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
			t.set("Kill Aura", true);
			t.game.waitTicks(40);
			yes("Auto Weapon with Kill Aura", mc -> mc.player.getInventory().getSelectedSlot() == 3);
		});
		part("Bow Spam", () -> {
			t.cmd("give @s bow", "give @s arrow 64");
			hold(o -> o.keyUse, 40);
			int slow = 64 - count(Items.ARROW);
			t.set("Bow Spam", true);
			int before = count(Items.ARROW);
			hold(o -> o.keyUse, 60);
			int shot = before - count(Items.ARROW);
			System.out.println("SNOWY SAY bow spam " + shot + " arrows, " + slow + " without");
			yes("Bow Spam", mc -> shot >= 5);
		});
		part("Bow Aimbot", () -> {
			t.enemy("bow");
			t.cmd("give @s arrow 10");
			foeAt(12, 0, 9);
			t.set("Bow Aimbot", true);
			t.game.getInput().holdKey(o -> o.keyUse);
			t.game.waitTicks(25);
			yes("Bow Aimbot", mc -> Math.abs(Mth.wrapDegrees(mc.player.getYRot() + (float) Math.toDegrees(Math.atan2(12, 9)))) < 3);
			t.game.getInput().releaseKey(o -> o.keyUse);
			t.endEnemy();
		});
		part("Quiver", () -> {
			t.cmd("item replace entity @s container.4 with bow", "give @s arrow 10");
			t.set("Quiver", true);
			t.game.waitTicks(20);
			System.out.println("SNOWY SAY quiver arrows " + count(Items.ARROW));
			yes("Quiver shoots once and goes back", mc -> count(mc, Items.ARROW) == 9 && mc.player.getInventory().getSelectedSlot() == 0 && !GameTest.find("Quiver").enabled());
		});
		for (boolean on : new boolean[] {false, true}) part("Arrow Dodge", () -> {
			t.set("Arrow Dodge", on);
			t.cmd("execute at @s run summon arrow ~ ~1.3 ~14 {Motion:[0.0,0.18,-1.8]}");
			t.game.waitTicks(40);
			yes(on ? "Arrow Dodge" : "The test arrow hits without Arrow Dodge", mc -> on == mc.player.getHealth() >= 20);
		});
		part("Auto City", () -> {
			t.enemy("diamond_pickaxe[enchantments={efficiency:5}]");
			t.cmd("effect give @s haste 30 2 true", "execute at @s run fill ~-1 ~ ~2 ~1 ~ ~4 obsidian", "execute at @s run setblock ~ ~ ~3 air");
			foeAt(0, 0, 3);
			t.check("Auto City", 200, mc -> is(mc, GameTest.foe.blockPosition().north(), Blocks.AIR));
			t.endEnemy();
		});
		part("Hole Filler", () -> {
			t.enemy("obsidian 10");
			t.cmd("execute at @s run fill ~1 ~ ~1 ~3 ~ ~3 obsidian", "execute at @s run setblock ~2 ~ ~2 air");
			foeAt(2, 1, 4);
			t.check("Hole Filler", 60, mc -> is(mc, mc.player.blockPosition().offset(2, 0, 2), Blocks.OBSIDIAN));
			t.endEnemy();
		});
		part("Anti Anvil", () -> {
			t.cmd("give @s obsidian 5", "execute at @s run setblock ~1 ~2 ~ stone");
			t.set("Anti Anvil", true);
			t.cmd("execute at @s run setblock ~ ~14 ~ anvil");
			t.game.waitTicks(40);
			yes("Anti Anvil", mc -> is(mc, mc.player.blockPosition().above(2), Blocks.OBSIDIAN) && mc.player.getHealth() >= 20);
		});
		part("Auto Anvil", () -> {
			t.enemy("anvil 5");
			t.cmd("execute at @s run setblock ~ ~2 ~4 stone");
			t.check("Auto Anvil", 60, mc -> count(mc, Items.ANVIL) < 5);
			t.endEnemy();
		});
		part("Self Anvil", () -> {
			t.cmd("give @s anvil 5", "execute at @s run setblock ~1 ~2 ~ stone");
			t.check("Self Anvil", 60, mc -> count(mc, Items.ANVIL) == 4);
			t.game.waitTicks(30);
			yes("Self Anvil only drops one", mc -> count(mc, Items.ANVIL) == 4);
		});
		part("Anti Bed", () -> {
			t.cmd("give @s string 5");
			t.check("Anti Bed", 40, mc -> is(mc, mc.player.blockPosition(), Blocks.TRIPWIRE));
		});
		part("Auto Gap", () -> {
			t.cmd("give @s golden_apple 5", "damage @s 13");
			t.check("Auto Gap", 80, mc -> count(mc, Items.GOLDEN_APPLE) < 5);
		});
		part("Auto Exp", () -> {
			t.cmd("give @s experience_bottle 64", "item replace entity @s armor.chest with diamond_chestplate[damage=420,enchantments={mending:1}]");
			t.check("Auto Exp", 400, mc -> mc.player.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() < 120);
		});
		part("Exp Thrower", () -> {
			t.cmd("give @s experience_bottle 64");
			t.check("Exp Thrower", 60, mc -> count(mc, Items.EXPERIENCE_BOTTLE) < 55);
		});
		for (boolean on : new boolean[] {false, true}) part("Air Place", () -> {
			t.cmd("give @s stone 64");
			look(0, -30);
			t.set("Air Place", on);
			hold(o -> o.keyUse, 12);
			yes(on ? "Air Place" : "No air placing without Air Place", mc -> on == count(mc, Items.STONE) < 64);
		});
		for (boolean on : new boolean[] {false, true}) part("Liquid Interact", () -> {
			t.cmd("give @s stone 64", "execute at @s run fill ~-3 ~-1 ~1 ~3 ~-1 ~9 water");
			look(0, 30);
			t.set("Liquid Interact", on);
			hold(o -> o.keyUse, 12);
			yes(on ? "Liquid Interact" : "The water test starts clean", mc -> on == count(mc, Items.STONE) < 64);
		});
		part("Ghost Hand", () -> {
			t.cmd("execute at @s run setblock ~ ~1 ~2 stone", "execute at @s run setblock ~ ~1 ~3 chest");
			t.set("Ghost Hand", true);
			hold(o -> o.keyUse, 2);
			t.game.waitTicks(10);
			yes("Ghost Hand", mc -> mc.screen != null);
		});
		part("Anti AFK", () -> {
			t.setting("Anti AFK", "Every (seconds)", 2);
			t.set("Anti AFK", true);
			t.game.waitTicks(50);
			yes("Anti AFK", mc -> mc.player.getYRot() != 0);
		});
		part("Auto Clicker", () -> {
			t.cmd("give @s diamond_sword", "execute at @s run summon zombie ~ ~ ~2 {NoAI:1b,Silent:1b,Health:20f}");
			look(0, 20);
			t.set("Auto Clicker", true);
			t.game.waitTicks(100);
			yes("Auto Clicker", mc -> {
				for (var e : mc.level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.monster.Enemy && e.isAlive()) return false;
				return true;
			});
		});
		part("Auto Fish", () -> {
			t.cmd("item replace entity @s weapon.mainhand with fishing_rod[enchantments={lure:3}]", "execute at @s run fill ~-4 ~-3 ~2 ~4 ~-1 ~12 water");
			look(0, 10);
			t.set("Auto Fish", true);
			t.game.waitTicks(900);
			System.out.println("SNOWY SAY auto fish, hook " + t.game.computeOnClient(mc -> mc.player.fishing == null ? "none" : mc.player.fishing.position() + " in water " + mc.player.fishing.isInWater()) + ", rod damage " + t.game.computeOnClient(mc -> mc.player.getMainHandItem().getDamageValue()));
			yes("Auto Fish", mc -> mc.player.getMainHandItem().getDamageValue() >= 1 && mc.player.fishing != null);
		});
		int[] dug = new int[2];
		for (int i = 0; i < 2; i++) {
			int n = i;
			part("Break Delay", () -> {
				t.cmd("give @s diamond_shovel[enchantments={efficiency:2}]", "execute at @s run fill ~ ~ ~ ~ ~29 ~ dirt", "execute at @s run tp @s ~ ~30 ~");
				t.setting("Break Delay", "Ticks", 0);
				t.set("Break Delay", n == 1);
				look(0, 90);
				double y = t.game.computeOnClient(mc -> mc.player.getY());
				hold(o -> o.keyAttack, 60);
				dug[n] = (int) Math.round(y - t.game.computeOnClient(mc -> mc.player.getY()));
			});
		}
		System.out.println("SNOWY SAY dug " + dug[0] + " normally, " + dug[1] + " with Break Delay");
		int[] threw = new int[2];
		for (int i = 0; i < 2; i++) {
			int n = i;
			part("Fast Use", () -> {
				t.cmd("give @s experience_bottle 64");
				look(0, -20);
				t.set("Fast Use", n == 1);
				hold(o -> o.keyUse, 40);
				threw[n] = 64 - count(Items.EXPERIENCE_BOTTLE);
			});
		}
		yes("Break Delay", mc -> dug[1] > dug[0]);
		System.out.println("SNOWY SAY threw " + threw[0] + " normally, " + threw[1] + " with Fast Use");
		yes("Fast Use", mc -> threw[1] > threw[0] * 1.5);
		part("Rotation", () -> {
			look(30, 0);
			t.set("Rotation", true);
			t.game.waitTicks(3);
			yes("Rotation", mc -> mc.player.getYRot() == 45);
		});
		part("Middle Click", () -> {
			t.cmd("give @s ender_pearl 5");
			look(0, -20);
			t.game.runOnClient(mc -> Client.MIDDLE_CLICK.use());
			t.game.waitTicks(5);
			yes("Middle Click throws", mc -> count(mc, Items.ENDER_PEARL) == 4);
		});
		part("Name Protect", () -> {
			t.set("Name Protect", true);
			yes("Name Protect", mc -> {
				StringBuilder out = new StringBuilder();
				StringDecomposer.iterateFormatted("<" + mc.getUser().getName() + "> hi", Style.EMPTY, (i, style, c) -> {
					out.appendCodePoint(c);
					return true;
				});
				return out.toString().equals("<Me> hi");
			});
		});
		for (boolean on : new boolean[] {false, true}) part("No Interact", () -> {
			t.cmd("execute at @s run setblock ~ ~1 ~2 chest");
			t.setting("No Interact", "Chests + more", 1);
			t.set("No Interact", on);
			hold(o -> o.keyUse, 2);
			t.game.waitTicks(10);
			yes(on ? "No Interact" : "Chest opens without No Interact", mc -> on == (mc.screen == null));
			t.setting("No Interact", "Chests + more", 0);
		});
		for (boolean on : new boolean[] {false, true}) part("No Mining Trace", () -> {
			t.cmd("give @s diamond_pickaxe", "execute at @s run fill ~-1 ~ ~3 ~1 ~2 ~3 stone", "execute at @s run summon zombie ~ ~ ~1.5 {NoAI:1b,Silent:1b}");
			t.set("No Mining Trace", on);
			look(0, 0);
			yes(on ? "No Mining Trace" : "Mob blocks mining without No Mining Trace", mc -> on == (mc.hitResult.getType() == HitResult.Type.BLOCK));
		});
		part("Portals", () -> {
			t.cmd("execute at @s run fill ~-1 ~-1 ~ ~2 ~3 ~ obsidian", "execute at @s run fill ~ ~ ~ ~1 ~2 ~ nether_portal");
			t.set("Portals", true);
			t.game.setScreen(() -> new net.minecraft.client.gui.screens.ChatScreen("", false));
			t.game.waitTicks(20);
			yes("Portals", mc -> mc.screen != null);
			t.game.setScreen(() -> null);
			t.cmd("execute at @s run fill ~-1 ~-1 ~ ~2 ~3 ~ air", "execute at @s run setblock ~ ~-1 ~ stone");
		});
		part("Fullbright", () -> t.check("Fullbright", 5, mc -> mc.player.hasEffect(MobEffects.NIGHT_VISION)));
		part("Fly on fire", () -> {
			t.set("Fly", true);
			hold(o -> o.keyJump, 20);
			double y = t.game.computeOnClient(mc -> mc.player.getY());
			for (int i = 0; i < 4; i++) {
				t.cmd("damage @s 1");
				t.game.waitTicks(15);
			}
			System.out.println("SNOWY SAY fly while hurt from " + y + " to " + t.game.computeOnClient(mc -> mc.player.getY()));
			yes("Fly holds its height while you get hurt", mc -> mc.player.getY() > y - 1);
		});
		part("Bed Aura", () -> {
			t.cmd("execute in the_nether run tp @s 0.5 101 0.5 0 0", "execute in the_nether run fill -8 100 -8 8 100 8 obsidian",
					"execute in the_nether run fill -8 101 -8 8 106 8 air", "execute in the_nether run tp @s 0.5 101 0.5 0 0");
			t.game.waitTicks(80);
			t.enemy("white_bed 1");
			t.cmd("give @s white_bed", "give @s white_bed", "give @s white_bed");
			foeAt(0, 0, 4);
			t.setting("Bed Aura", "Max self dmg", 20);
			t.check("Bed Aura", 120, mc -> count(mc, Items.WHITE_BED) <= 3);
			System.out.println("SNOWY SAY beds left " + count(Items.WHITE_BED) + " in " + t.game.computeOnClient(mc -> mc.level.dimension() == Level.NETHER) + " health "
					+ t.game.computeOnClient(mc -> mc.player.getHealth()));
			t.endEnemy();
		});
	}
}
