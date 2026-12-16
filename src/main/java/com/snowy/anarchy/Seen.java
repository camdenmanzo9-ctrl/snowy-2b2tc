package com.snowy.anarchy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Remembers what other players have held, nine items each, like a hotbar. The server never sends
 * anyone's real hotbar, so the slot order is just the order the items were first seen in.
 */
final class Seen {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("snowy2b2t-seen.json");
	private static final int MAX_PLAYERS = 1000;
	static final int SLOTS = 9;

	static final class Person {
		final ItemStack[] items = new ItemStack[SLOTS];
		/** When each item was last in their hands, in milliseconds. */
		final long[] at = new long[SLOTS];
		/** Since they last died or you restarted the game. */
		int pops, gaps;
		private int lastGaps;

		int slot(ItemStack s) {
			for (int i = 0; i < SLOTS; i++) if (items[i] != null && items[i].is(s.getItem())) return i;
			return -1;
		}

		long newest() {
			long best = 0;
			for (long t : at) best = Math.max(best, t);
			return best;
		}

		/** Returns true if it's an item we hadn't seen. */
		private boolean add(ItemStack s, long now) {
			if (s.isEmpty()) return false;
			int i = slot(s);
			boolean fresh = i < 0;
			if (fresh) {
				// An empty slot if there is one, otherwise whichever item is the oldest.
				i = 0;
				for (int k = 1; k < SLOTS; k++) if (at[k] < at[i]) i = k;
			}
			items[i] = s.copy();
			at[i] = now;
			return fresh;
		}
	}

	private static final Map<String, Person> PEOPLE = new HashMap<>();
	private static boolean loaded, changed;
	private static int age;

	private Seen() { }

	static Person get(Player p) {
		load();
		return PEOPLE.computeIfAbsent(p.getUUID().toString(), k -> new Person());
	}

	static void popped(Player p) {
		get(p).pops++;
	}

	static void tick() {
		var mc = Module.mc;
		long now = System.currentTimeMillis();
		for (Player p : mc.level.players()) {
			if (p == mc.player) continue;
			Person who = get(p);
			if (!p.isAlive()) {
				who.pops = who.gaps = who.lastGaps = 0;
				continue;
			}
			changed |= who.add(p.getMainHandItem(), now) | who.add(p.getOffhandItem(), now);
			int gaps = gapples(p.getMainHandItem()) + gapples(p.getOffhandItem());
			if (gaps == who.lastGaps - 1) who.gaps++; // one less in hand means they ate it
			who.lastGaps = gaps;
		}
		if (++age % 200 == 0 && changed) save();
	}

	private static int gapples(ItemStack s) {
		return s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE) ? s.getCount() : 0;
	}

	private static void save() {
		changed = false;
		JsonObject root = new JsonObject();
		PEOPLE.entrySet().stream().filter(e -> e.getValue().newest() > 0 && !fake(e.getValue()))
				.sorted((a, b) -> Long.compare(b.getValue().newest(), a.getValue().newest())).limit(MAX_PLAYERS).forEach(e -> {
			JsonArray items = new JsonArray();
			for (int i = 0; i < SLOTS; i++) {
				JsonObject o = new JsonObject();
				if (e.getValue().items[i] != null) {
					o.addProperty("item", BuiltInRegistries.ITEM.getKey(e.getValue().items[i].getItem()).toString());
					o.addProperty("count", e.getValue().items[i].getCount());
					o.addProperty("at", e.getValue().at[i]);
				}
				items.add(o);
			}
			root.add(e.getKey(), items);
		});
		try {
			Files.writeString(FILE, new Gson().toJson(root));
		} catch (IOException e) {
			Client.LOG.warn("Couldn't save seen items", e);
		}
	}

	private static boolean fake(Person p) {
		Player body = Client.FAKE_PLAYER.body;
		return body != null && PEOPLE.get(body.getUUID().toString()) == p;
	}

	private static void load() {
		if (loaded) return;
		loaded = true;
		if (!Files.exists(FILE)) return;
		try {
			for (var e : JsonParser.parseString(Files.readString(FILE)).getAsJsonObject().entrySet()) {
				Person p = new Person();
				JsonArray items = e.getValue().getAsJsonArray();
				for (int i = 0; i < Math.min(SLOTS, items.size()); i++) {
					JsonObject o = items.get(i).getAsJsonObject();
					JsonElement id = o.get("item");
					if (id == null) continue;
					ItemStack s = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id.getAsString())), o.get("count").getAsInt());
					if (s.isEmpty()) continue;
					p.items[i] = s;
					p.at[i] = o.get("at").getAsLong();
				}
				PEOPLE.put(e.getKey(), p);
			}
		} catch (IOException | RuntimeException e) {
			Client.LOG.warn("Couldn't read seen items, starting fresh", e);
		}
	}

	/** "now", "5m", "3h" or "2d". */
	static String ago(long at) {
		long m = (System.currentTimeMillis() - at) / 60000;
		return m < 1 ? "now" : m < 60 ? m + "m" : m < 1440 ? m / 60 + "h" : m / 1440 + "d";
	}
}
