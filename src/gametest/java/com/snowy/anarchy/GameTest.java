package com.snowy.anarchy;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

public final class GameTest implements FabricClientGameTest {
	final List<String> failed = new ArrayList<>();
	ClientGameTestContext game;
	private TestSingleplayerContext world;

	@Override
	public void runTest(ClientGameTestContext context) {
		game = context;
		try (TestSingleplayerContext w = context.worldBuilder().create()) {
			world = w;
			w.getClientLevel().waitForChunksRender();
			cmd("gamerule advance_time false", "time set day", "kill @e[type=!player]");
			reset();
			System.out.println("SNOWY start at " + context.computeOnClient(mc -> mc.player.position().toString()));

			for (Module m : Client.MODULES) {
				if (m.name.equals("Auto Disconnect")) continue;
				set(m.name, true);
				game.waitTicks(4);
				set(m.name, false);
				game.waitTick();
				System.out.println("SNOWY ran " + m.name);
			}
			for (Module m : Client.MODULES) if (!m.name.equals("Auto Disconnect")) set(m.name, true);
			game.waitTicks(40);
			for (Module m : Client.MODULES) set(m.name, false);
			System.out.println("SNOWY ran all together");

			game.setScreen(ClickGui::new);
			game.waitTicks(5);
			game.getInput().scroll(-3);
			game.waitTicks(3);
			game.setScreen(() -> null);
			System.out.println("SNOWY menu opened");
			new VisualTests(this).run();
			looks();

			reset();
			cmd("give @s totem_of_undying");
			check("Auto Totem", 20, mc -> mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING));
			reset();
			cmd("give @s diamond_chestplate", "give @s iron_chestplate", "give @s diamond_helmet", "give @s iron_boots");
			check("Auto Armor", 60, mc -> mc.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE)
					&& mc.player.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIAMOND_HELMET) && mc.player.getItemBySlot(EquipmentSlot.FEET).is(Items.IRON_BOOTS));
			cmd("give @s elytra");
			check("Chest Swap", 20, mc -> mc.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA));
			reset();
			cmd("give @s end_crystal 8");
			check("Offhand Switch", 20, mc -> mc.player.getOffhandItem().is(Items.END_CRYSTAL));
			reset();
			cmd("give @s obsidian 64");
			check("Surround", 60, mc -> around(mc, 0) == 4);
			reset();
			cmd("give @s obsidian 64");
			check("Self Trap", 160, mc -> around(mc, 0) == 4 && around(mc, 1) == 4
					&& mc.level.getBlockState(mc.player.blockPosition().above(2)).is(Blocks.OBSIDIAN));
			reset();
			cmd("give @s cobweb 4");
			check("Self Web", 40, mc -> mc.level.getBlockState(mc.player.blockPosition()).is(Blocks.COBWEB));
			reset();
			cmd("give @s diamond_sword", "execute at @s run summon zombie ~ ~ ~2 {NoAI:1b,Silent:1b,Health:8f}");
			game.waitTicks(10);
			check("Kill Aura", 120, mc -> zombies(mc) == 0);
			reset();
			cmd("give @s diamond_sword", "execute at @s run summon zombie ~ ~ ~2 {NoAI:1b,Silent:1b,Health:20f}");
			game.waitTicks(10);
			set("Criticals", true);
			check("Kill Aura", 160, mc -> zombies(mc) == 0);
			set("Criticals", false);
			for (boolean aimed : new boolean[] {false, true}) {
				reset();
				cmd("item replace entity @s weapon.mainhand with diamond_sword", "execute at @s run summon zombie ~ ~ ~2 {NoAI:1b,Silent:1b,Health:8f}");
				game.waitTicks(10);
				game.runOnClient(mc -> {
					mc.player.setYRot(aimed ? 0 : 90);
					mc.player.setXRot(15);
				});
				setting("Trigger Bot", "Hostile mobs", 1);
				if (aimed) check("Trigger Bot", "Trigger Bot hits what the crosshair is on", 120, mc -> zombies(mc) == 0);
				else {
					set("Trigger Bot", true);
					game.waitTicks(60);
					result("Trigger Bot leaves it alone when you look away", mc -> zombies(mc) == 1);
					result("Trigger Bot never moved the camera", mc -> Math.abs(mc.player.getYRot() - 90) < 0.1);
					set("Trigger Bot", false);
				}
			}
			reset();
			cmd("execute at @s run summon zombie ~ ~ ~2 {NoAI:1b,Silent:1b,Health:8f}");
			game.waitTicks(10);
			game.runOnClient(mc -> {
				mc.player.setYRot(0);
				mc.player.setXRot(15);
			});
			set("Trigger Bot", true);
			game.waitTicks(60);
			result("Trigger Bot waits for a weapon in your hand", mc -> zombies(mc) == 1);
			set("Trigger Bot", false);
			for (boolean reach : new boolean[] {false, true}) {
				reset();
				cmd("give @s diamond_sword", "execute at @s run summon zombie ~ ~ ~4.1 {NoAI:1b,Silent:1b,Health:4f}");
				game.waitTicks(10);
				set("Reach", reach);
				if (reach) {
					set("Kill Aura", true);
					check("Reach", "Reach hits from 3.8 blocks", 120, mc -> zombies(mc) == 0);
				} else {
					set("Kill Aura", true);
					game.waitTicks(40);
					result("No hit from 3.8 blocks without Reach", mc -> zombies(mc) == 1);
					set("Kill Aura", false);
				}
			}
			reset();
			cmd("give @s cooked_beef 8", "effect give @s hunger 8 200 true");
			game.waitTicks(170);
			cmd("effect clear @s");
			game.waitTicks(5);
			int hungry = food();
			check("Auto Eat", 120, mc -> mc.player.getFoodData().getFoodLevel() > hungry);
			System.out.println("SNOWY food went from " + hungry + " to " + food());
			reset();
			setting("No Fall", "Mode", 0);
			set("No Fall", true);
			cmd("execute at @s run tp @s ~ ~25 ~");
			game.waitTicks(90);
			result("No Fall straight", mc -> mc.player.getHealth() >= 20 && mc.player.onGround());
			set("No Fall", false);
			reset();
			cmd("execute at @s run tp @s ~ ~15 ~");
			game.waitTicks(60);
			result("Falling hurts without No Fall", mc -> mc.player.getHealth() < 20);
			reset();
			setting("No Fall", "Mode", 1);
			cmd("give @s water_bucket", "execute at @s run tp @s ~ ~25 ~");
			set("No Fall", true);
			game.waitTicks(90);
			result("No Fall water", mc -> mc.player.getHealth() >= 20 && mc.player.onGround() && mc.player.getInventory().getItem(0).is(Items.WATER_BUCKET));
			set("No Fall", false);
			reset();
			cmd("give @s experience_bottle 64", "item replace entity @s armor.chest with diamond_chestplate[damage=60,enchantments={mending:1}]");
			game.waitTicks(5);
			check("Auto Mend", 300, mc -> mc.player.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() < 30);
			reset();
			cmd("give @s stone 4", "give @s stone 4");
			cmd("item replace entity @s container.0 with stone 5", "item replace entity @s container.20 with stone 40");
			game.waitTicks(5);
			check("Auto Replenish", 30, mc -> mc.player.getInventory().getItem(0).getCount() > 30);
			reset();
			cmd("execute at @s run setblock ~3 ~ ~ chest");
			game.waitTicks(5);
			check("Storage ESP", 40, mc -> Client.STORAGE_ESP.found.size() == 1);
			Vec3 body = game.computeOnClient(mc -> mc.player.position());
			set("Freecam", true);
			game.getInput().holdKeyFor(o -> o.keyUp, 20);
			result("Freecam moves camera", mc -> mc.gameRenderer.getMainCamera().position().distanceTo(body) > 8);
			result("Freecam keeps body still", mc -> mc.player.position().distanceTo(body) < 0.1);
			set("Freecam", false);
			game.getInput().holdKeyFor(o -> o.keyUp, 10);
			result("Walking works after Freecam", mc -> mc.player.position().distanceTo(body) > 0.5);
			set("Fake Player", true);
			for (String s : List.of("Player ESP", "Name Tags", "Tracers")) set(s, true);
			game.waitTicks(20);
			result("Fake Player", mc -> mc.level.players().size() == 2);
			for (String s : List.of("Player ESP", "Name Tags", "Tracers", "Fake Player")) set(s, false);
			game.waitTicks(3);
			result("Fake Player removed", mc -> mc.level.players().size() == 1);
			reset();
			cmd("give @s dirt", "give @s diamond_pickaxe", "execute at @s run setblock ~ ~-1 ~ stone");
			game.runOnClient(mc -> mc.player.setXRot(90));
			set("Auto Tool", true);
			game.getInput().holdKeyFor(o -> o.keyAttack, 6);
			result("Auto Tool picks the pickaxe", mc -> mc.player.getInventory().getSelectedSlot() == 1);
			game.waitTicks(2);
			result("Auto Tool switches back", mc -> mc.player.getInventory().getSelectedSlot() == 0);
			set("Auto Tool", false);
			enemy("obsidian 64");
			check("Auto Trap", 200, mc -> around(mc, foe.blockPosition(), 0) == 4 && around(mc, foe.blockPosition(), 1) == 4
					&& mc.level.getBlockState(foe.blockPosition().above(2)).is(Blocks.OBSIDIAN));
			System.out.println("SNOWY trap: low " + game.computeOnClient(mc -> around(mc, foe.blockPosition(), 0) + ", high "
					+ around(mc, foe.blockPosition(), 1) + ", me " + mc.player.position() + ", foe " + foe.position()));
			endEnemy();
			enemy("cobweb 4");
			check("Auto Web", 40, mc -> mc.level.getBlockState(foe.blockPosition()).is(Blocks.COBWEB));
			endEnemy();
			enemy("end_crystal 64");
			System.out.println("SNOWY difficulty " + game.computeOnClient(mc -> mc.level.getDifficulty().name()));
			check("Crystal Aura", 100, mc -> mc.player.getInventory().getItem(0).getCount() <= 62);
			System.out.println("SNOWY crystals left " + game.computeOnClient(mc -> mc.player.getInventory().getItem(0).getCount()
					+ ", health " + mc.player.getHealth()));
			endEnemy();
			enemy("respawn_anchor 16");
			cmd("give @s glowstone 16");
			check("Anchor Aura", 160, mc -> mc.player.getInventory().getItem(1).getCount() <= 14);
			System.out.println("SNOWY anchors left " + game.computeOnClient(mc -> mc.player.getInventory().getItem(0).getCount()
					+ ", glowstone " + mc.player.getInventory().getItem(1).getCount() + ", health " + mc.player.getHealth()));
			endEnemy();
			reset();
			game.waitTicks(200); // the anchor test can leave us burning
			Vec3 ground = game.computeOnClient(mc -> mc.player.position());
			set("Fly", true);
			say("fly start");
			game.getInput().holdKeyFor(o -> o.keyJump, 20);
			say("fly after up");
			game.getInput().holdKeyFor(o -> o.keyUp, 40);
			say("fly after forward");
			game.waitTicks(120);
			say("fly after hover");
			result("Fly goes up and forward and stays up", mc -> mc.player.getY() > ground.y + 8 && mc.player.position().distanceTo(ground) > 18);
			set("No Fall", true);
			setting("No Fall", "Mode", 0);
			set("Fly", false);
			game.waitTicks(60);
			say("fly landed");
			result("No damage after Fly with No Fall", mc -> mc.player.getHealth() >= 20);
			reset();
			String wings = "item replace entity @s armor.chest with elytra";
			cmd(wings, "give @s firework_rocket 64");
			setting("Elytra Fly", "Mode", 0);
			setting("Elytra Fly", "Fly height", 80);
			fly("Elytra Fly rockets from the ground", 500, 300, 60);
			cmd(wings, "execute at @s run tp @s ~ 200 ~");
			setting("Elytra Fly", "Mode", 1);
			fly("Elytra Fly no rockets", 900, 500, 110);
			reset();
			cmd("kill @s");
			game.waitTicks(10);
			check("Auto Respawn", 60, mc -> mc.player != null && mc.player.isAlive() && mc.screen == null);
			game.waitTicks(40);
			new MoreTests(this).run();
		}
		System.out.println("SNOWY FAILED: " + failed);
		if (!failed.isEmpty()) throw new AssertionError("Failed: " + failed);
	}

	static net.minecraft.world.entity.player.Player foe;

	/** A fake player three blocks away that combat modules treat as real. */
	void enemy(String item) {
		reset();
		cmd("execute at @s align xyz run tp @s ~0.5 ~ ~0.5 0 0");
		cmd("execute at @s run fill ~-6 ~-1 ~-6 ~6 ~-1 ~6 obsidian", "give @s " + item);
		cmd("item replace entity @s armor.chest with netherite_chestplate[enchantments={protection:4}]", "item replace entity @s armor.legs with netherite_leggings[enchantments={protection:4}]",
				"item replace entity @s armor.head with netherite_helmet[enchantments={protection:4}]", "item replace entity @s armor.feet with netherite_boots[enchantments={protection:4}]");
		set("Fake Player", true);
		game.runOnClient(mc -> {
			foe = Client.FAKE_PLAYER.body;
			Client.FAKE_PLAYER.body = null;
			var at = mc.player.blockPosition().south(3);
			foe.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
		});
		set("Crystal Aura", false);
		game.waitTicks(5);
	}

	void endEnemy() {
		for (Module m : Client.MODULES) set(m.name, false);
		game.waitTicks(30);
		game.runOnClient(mc -> mc.level.removeEntity(foe.getId(), net.minecraft.world.entity.Entity.RemovalReason.DISCARDED));
		game.waitTicks(2);
	}

	private void looks() {
		reset();
		cmd("item replace entity @s armor.chest with netherite_chestplate", "item replace entity @s armor.legs with netherite_leggings",
				"item replace entity @s armor.head with netherite_helmet", "item replace entity @s armor.feet with netherite_boots",
				"give @s netherite_sword", "give @s totem_of_undying 1", "execute at @s run setblock ~4 ~ ~6 chest");
		set("Fake Player", true);
		game.runOnClient(mc -> {
			Player p = Client.FAKE_PLAYER.body;
			p.snapTo(mc.player.getX() + 1, mc.player.getY(), mc.player.getZ() + 5, 180, 0);
			mc.player.setYRot(0);
		});
		for (String s : List.of("Player ESP", "Name Tags", "Storage ESP", "Auto Totem", "Coordinates", "Module List", "Kill Aura", "Criticals")) set(s, true);
		hotbar();
		for (int scale : new int[] {3, 2, 4}) {
			game.getInput().resizeWindow(1920, 1080);
			game.runOnClient(mc -> {
				mc.options.guiScale().set(scale);
				mc.resizeGui();
			});
			game.waitTicks(25);
			game.takeScreenshot("hud_" + scale);
			game.setScreen(ClickGui::new);
			game.waitTicks(20);
			game.takeScreenshot("menu_" + scale);
			String[] combat = game.computeOnClient(mc -> Client.MODULES.stream().filter(m -> m.category == Module.Category.COMBAT)
					.map(m -> m.name).sorted().limit(2).toArray(String[]::new));
			tap(scale, "tab:Combat", false);
			game.waitTicks(12);
			tap(scale, combat[1], false);
			game.waitTicks(14);
			game.takeScreenshot("combat_" + scale);
			result("Clicking a card opens its settings, scale " + scale,
					mc -> mc.screen instanceof ClickGui gui && gui.picked() == find(combat[1]) && !find(combat[1]).enabled());
			tap(scale, combat[0], true);
			result("Switch turns " + combat[0] + " on, scale " + scale, mc -> find(combat[0]).enabled());
			tap(scale, combat[0], true);
			result("Switch turns " + combat[0] + " off, scale " + scale, mc -> !find(combat[0]).enabled());
			tap(scale, "tab:Player", false);
			game.waitTicks(10);
			game.getInput().scroll(-1);
			game.waitTicks(10);
			game.takeScreenshot("player_" + scale);
			game.getInput().typeChars("elytra");
			game.waitTicks(10);
			tap(scale, "Elytra Fly", false);
			game.waitTicks(14);
			game.takeScreenshot("search_" + scale);
			String slider = game.computeOnClient(mc -> find("Elytra Fly").settings.stream()
					.filter(x -> !x.isSwitch() && !x.isChoice() && !x.isColor()).findFirst().orElseThrow().name);
			game.runOnClient(mc -> {
				Setting x = find("Elytra Fly").settings.stream().filter(y -> y.name.equals(slider)).findFirst().orElseThrow();
				x.set(x.min);
			});
			double before = game.computeOnClient(mc -> find("Elytra Fly").settings.stream().filter(x -> x.name.equals(slider)).findFirst().orElseThrow().get());
			tap(scale, "setting:" + slider, false);
			game.waitTicks(3);
			result("Slider moves, scale " + scale,
					mc -> find("Elytra Fly").settings.stream().filter(x -> x.name.equals(slider)).findFirst().orElseThrow().get() != before);
			tap(scale, "tab:Render", false);
			game.waitTicks(14);
			game.takeScreenshot("render_" + scale);
			game.runOnClient(mc -> mc.screen.onClose());
			game.waitTicks(10);
			result("Menu closes after fading, scale " + scale, mc -> mc.screen == null);
		}
		for (Module m : Client.MODULES) set(m.name, false);
	}

	/** Has the fake player swap through items, pop a totem and eat a gapple. */
	private void hotbar() {
		var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
		var order = List.of(Items.NETHERITE_SWORD, Items.END_CRYSTAL, Items.OBSIDIAN, Items.ENDER_PEARL, Items.GOLDEN_APPLE, Items.NETHERITE_PICKAXE);
		game.runOnClient(mc -> Client.FAKE_PLAYER.body.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING)));
		for (var item : order) {
			game.runOnClient(mc -> Client.FAKE_PLAYER.body.setItemInHand(hand, new ItemStack(item, item == Items.END_CRYSTAL || item == Items.OBSIDIAN ? 64 : item == Items.ENDER_PEARL ? 16 : item == Items.GOLDEN_APPLE ? 12 : 1)));
			game.waitTicks(3);
			if (item == Items.GOLDEN_APPLE) {
				game.runOnClient(mc -> Client.FAKE_PLAYER.body.setItemInHand(hand, new ItemStack(item, 11)));
				game.waitTicks(3);
			}
		}
		result("Remembers every item they held", mc -> {
			Seen.Person s = Seen.get(Client.FAKE_PLAYER.body);
			return order.stream().allMatch(i -> s.slot(new ItemStack(i)) >= 0) && s.slot(new ItemStack(Items.TOTEM_OF_UNDYING)) >= 0;
		});
		result("Counts a gapple", mc -> Seen.get(Client.FAKE_PLAYER.body).gaps == 1);
		game.runOnClient(mc -> Client.FAKE_PLAYER.body.handleEntityEvent(net.minecraft.world.entity.EntityEvent.PROTECTED_FROM_DEATH));
		result("Counts a totem pop", mc -> Seen.get(Client.FAKE_PLAYER.body).pops == 1);
		game.runOnClient(mc -> {
			Seen.Person s = Seen.get(Client.FAKE_PLAYER.body);
			s.at[s.slot(new ItemStack(Items.ENDER_PEARL))] -= 2 * 86400000L;
			s.at[s.slot(new ItemStack(Items.OBSIDIAN))] -= 12 * 60000L;
		});
	}

	static Module find(String name) {
		return Client.MODULES.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
	}

	/** Clicks a spot measured from the menu window's corner. */
	/** Clicks something in the menu by its name. See ClickGui.where. */
	void tap(int scale, String what, boolean onSwitch) {
		double[] at = game.computeOnClient(mc -> mc.screen instanceof ClickGui gui ? gui.where(what, onSwitch) : null);
		if (at == null) {
			System.out.println("SNOWY SAY couldn't find " + what + " in the menu");
			return;
		}
		game.getInput().setCursorPos(at[0] * scale, at[1] * scale);
		game.waitTick();
		game.getInput().pressMouse(0);
		game.waitTick();
	}

	void click(int scale, double x, double y) {
		double[] at = game.computeOnClient(mc -> new double[] {(mc.getWindow().getGuiScaledWidth() - 440) / 2 + x, (mc.getWindow().getGuiScaledHeight() - 244) / 2 + y});
		game.getInput().setCursorPos(at[0] * scale, at[1] * scale);
		game.waitTick();
		game.getInput().pressMouse(0);
		game.waitTick();
	}

	void say(String what) {
		System.out.println("SNOWY SAY " + what + ": " + game.computeOnClient(mc -> mc.player.position() + " moving " + mc.player.getDeltaMovement()
				+ " health " + mc.player.getHealth() + " fire " + mc.player.isOnFire() + " fall " + mc.player.fallDistance + " on " + Client.MODULES.stream().filter(Module::enabled).map(m -> m.name).toList()));
	}

	private void fly(String label, int ticks, double far, double lowest) {
		Vec3 from = game.computeOnClient(mc -> mc.player.position());
		set("Elytra Fly", true);
		game.waitTicks(ticks);
		System.out.println("SNOWY " + label + ": " + game.computeOnClient(mc -> "from " + from + " to " + mc.player.position()
				+ ", speed " + Math.round(mc.player.getDeltaMovement().length() * 20) + ", rockets " + mc.player.getInventory().getItem(0).getCount()
				+ ", elytra damage " + mc.player.getItemBySlot(EquipmentSlot.CHEST).getDamageValue()));
		result(label, mc -> mc.player.isFallFlying() && mc.player.position().distanceTo(from) > far && mc.player.getY() > lowest);
		set("Elytra Fly", false);
	}

	void reset() {
		for (Module m : Client.MODULES) set(m.name, false);
		cmd("gamemode survival @s", "clear @s", "effect give @s instant_health 1 20 true", "effect give @s saturation 1 20 true",
				"kill @e[type=!player]", "execute at @s run fill ~-6 ~ ~-6 ~6 ~5 ~6 air");
		game.runOnClient(mc -> {
			mc.player.getInventory().setSelectedSlot(0);
			mc.player.setXRot(0);
		});
		game.waitTicks(25);
	}

	void cmd(String... all) {
		for (String c : all) world.getServer().runCommand(c.startsWith("gamerule") || c.startsWith("time") || c.startsWith("kill @e")
				? c : "execute as @p run " + c);
		game.waitTicks(2);
	}

	void set(String name, boolean on) {
		game.runOnClient(mc -> Client.MODULES.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow().setEnabled(on));
	}

	void setting(String module, String name, double value) {
		game.runOnClient(mc -> Client.MODULES.stream().filter(m -> m.name.equals(module)).findFirst().orElseThrow()
				.settings.stream().filter(s -> s.name.equals(name)).findFirst().orElseThrow().set(value));
	}

	int food() {
		return game.computeOnClient(mc -> mc.player.getFoodData().getFoodLevel());
	}

	void check(String name, int ticks, Predicate<Minecraft> test) {
		check(name, name, ticks, test);
	}

	void check(String name, String label, int ticks, Predicate<Minecraft> test) {
		set(name, true);
		int t = 0;
		while (t < ticks && !game.computeOnClient(test::test)) {
			game.waitTick();
			t++;
		}
		result(label + " (" + t + " ticks)", test);
		set(name, false);
	}

	void result(String name, Predicate<Minecraft> test) {
		boolean ok = game.computeOnClient(test::test);
		System.out.println("SNOWY " + (ok ? "PASS " : "FAIL ") + name);
		if (!ok) failed.add(name);
	}

	private static int around(Minecraft mc, int up) {
		return around(mc, mc.player.blockPosition(), up);
	}

	private static int around(Minecraft mc, net.minecraft.core.BlockPos feet, int up) {
		int n = 0;
		for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			if (mc.level.getBlockState(feet.above(up).relative(d)).is(Blocks.OBSIDIAN)) n++;
		}
		return n;
	}

	private static int zombies(Minecraft mc) {
		int n = 0;
		for (var e : mc.level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.monster.Enemy && e.isAlive()) n++;
		return n;
	}
}
