package com.snowy.anarchy;

import java.nio.file.Files;

import org.lwjgl.glfw.GLFW;

import net.fabricmc.loader.api.FabricLoader;

/** Waypoints, Base Finder, profiles and module keys. */
final class NewTests {
	private final GameTest t;

	NewTests(GameTest t) {
		this.t = t;
	}

	private static Places.Waypoint named(String n) {
		return Places.list().stream().filter(w -> w.name.startsWith(n)).findFirst().orElse(null);
	}

	private void type(String s) {
		t.game.getInput().typeChars(s);
		t.game.waitTick();
		t.game.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
		t.game.waitTicks(3);
	}

	void run() {
		t.game.getInput().resizeWindow(1920, 1080);
		t.game.runOnClient(mc -> {
			mc.options.guiScale().set(3);
			mc.resizeGui();
		});
		keys();
		waypoints();
		bases();
		profiles();
	}

	private void keys() {
		t.reset();
		t.game.runOnClient(mc -> GameTest.find("Fullbright").key = GLFW.GLFW_KEY_J);
		t.game.getInput().holdKeyFor(GLFW.GLFW_KEY_J, 3);
		t.game.waitTicks(2);
		t.result("A module key turns it on", mc -> GameTest.find("Fullbright").enabled());
		t.game.getInput().holdKeyFor(GLFW.GLFW_KEY_J, 3);
		t.game.waitTicks(2);
		t.result("The same key turns it off", mc -> !GameTest.find("Fullbright").enabled());
		t.game.runOnClient(mc -> GameTest.find("Fullbright").key = -1);
	}

	private void waypoints() {
		t.reset();
		t.set("Waypoints", true);
		t.game.setScreen(ClickGui::new);
		t.game.waitTicks(4);
		t.tab(3, 6);
		t.game.waitTicks(8);
		t.game.takeScreenshot("new_waypoints_empty");
		type("Home");
		t.result("Saves where you are", mc -> named("Home") != null && named("Home").distance() < 2);
		type("Stash 200 900");
		t.result("Saves a typed spot", mc -> named("Stash") != null && named("Stash").x == 200 && named("Stash").z == 900);
		type("Far base -104000 88000");
		t.game.waitTicks(8);
		t.game.takeScreenshot("new_waypoints");
		t.result("Saved to the file", mc -> {
			try {
				return Files.readString(FabricLoader.getInstance().getConfigDir().resolve("snowy2b2t-waypoints.json")).contains("Stash");
			} catch (java.io.IOException e) {
				return false;
			}
		});
		t.game.setScreen(() -> null);
		t.game.runOnClient(mc -> {
			mc.player.setYRot(-12.5f);
			mc.player.setXRot(-3);
		});
		t.game.waitTicks(5);
		t.game.takeScreenshot("new_markers");
		t.cmd("execute in the_nether run tp @s 0 100 0");
		t.game.waitTicks(60);
		t.result("Nether distance is 8 times smaller", mc -> Math.abs(named("Stash").here().z - 112.5) < 0.2);
		t.cmd("execute in overworld run tp @s 0 -60 0");
		t.game.waitTicks(60);
		for (int i = 0; i < 4; i++) {
			t.cmd("kill @s");
			t.game.waitTicks(10);
			t.game.runOnClient(mc -> {
				mc.player.respawn();
				mc.setScreen(null);
			});
			t.game.waitTicks(30);
		}
		t.result("Keeps the last 3 deaths", mc -> Places.list().stream().filter(w -> w.kind.equals("death")).count() == 3);
		t.game.runOnClient(mc -> Places.delete(named("Stash")));
		t.result("Delete works", mc -> named("Stash") == null);
	}

	private void bases() {
		t.reset();
		t.cmd("execute at @s run fill ~4 ~ ~4 ~7 ~1 ~5 barrel");
		t.set("Base Finder", true);
		t.game.waitTicks(30);
		t.result("Finds 16 barrels", mc -> named("Base 1") != null);
		t.game.waitTicks(50);
		t.result("Only once", mc -> named("Base 2") == null);
		t.game.runOnClient(mc -> Places.delete(named("Base 1")));
		t.game.waitTicks(50);
		t.result("A deleted base isn't found again", mc -> named("Base") == null);
		t.cmd("execute at @s run tp @s ~400 ~ ~");
		t.game.waitTicks(60);
		t.cmd("execute at @s run setblock ~3 ~ ~3 chest");
		t.game.waitTicks(50);
		t.result("One chest isn't a base", mc -> named("Base") == null);
		t.cmd("execute at @s run setblock ~4 ~ ~3 shulker_box");
		t.game.waitTicks(50);
		t.result("One shulker is", mc -> named("Base 2") != null);
		t.set("Base Finder", false);
	}

	void knockback() {
		for (boolean on : new boolean[] {false, true}) {
			t.reset();
			t.cmd("execute at @s run summon zombie ~ ~ ~2 {NoAI:1b,Silent:1b}");
			t.set("Anti KB", on);
			t.game.waitTicks(10);
			var from = t.game.computeOnClient(mc -> mc.player.position());
			t.cmd("damage @s 2 mob_attack by @e[type=zombie,limit=1,sort=nearest]");
			t.game.waitTicks(20);
			System.out.println("SNOWY SAY pushed " + t.game.computeOnClient(mc -> mc.player.position().distanceTo(from)) + " health " + t.game.computeOnClient(mc -> mc.player.getHealth()));
			t.result("The hit landed", mc -> mc.player.getHealth() < 20);
			if (on) t.result("Anti KB: a hit doesn't move you", mc -> mc.player.position().distanceTo(from) < 0.05);
			else t.result("Without Anti KB a hit pushes you", mc -> mc.player.position().distanceTo(from) > 0.3);
		}
		t.set("Anti KB", false);
	}

	private void profiles() {
		t.reset();
		t.set("Kill Aura", true);
		t.set("Auto Totem", true);
		t.game.setScreen(ClickGui::new);
		t.game.waitTicks(4);
		t.tab(3, 7);
		type("PvP");
		t.game.runOnClient(mc -> {
			for (Module m : Client.MODULES) m.setEnabled(false);
			GameTest.find("Fullbright").setEnabled(true);
		});
		type("Travel");
		t.game.waitTicks(8);
		t.game.takeScreenshot("new_profiles");
		t.row(3, 0, 0);
		t.result("Clicking a profile switches to it", mc -> GameTest.find("Kill Aura").enabled() && GameTest.find("Auto Totem").enabled() && !GameTest.find("Fullbright").enabled());
		t.game.setScreen(() -> null);
		t.game.runOnClient(mc -> Profile.ALL.get(1).key = GLFW.GLFW_KEY_K);
		t.game.getInput().holdKeyFor(GLFW.GLFW_KEY_K, 3);
		t.game.waitTicks(2);
		t.result("A profile key switches to it", mc -> !GameTest.find("Kill Aura").enabled() && GameTest.find("Fullbright").enabled());
		t.result("Profiles survive a restart", mc -> {
			var saved = Profile.toJson();
			Profile.fromJson(saved);
			return Profile.ALL.size() == 2 && Profile.ALL.get(1).key == GLFW.GLFW_KEY_K && Profile.ALL.getFirst().on.contains("Kill Aura");
		});
	}
}
