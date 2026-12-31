package com.snowy.anarchy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** A saved set of which modules are on. Settings and keys are shared by all of them. */
final class Profile {
	static final List<Profile> ALL = new ArrayList<>();

	final String name;
	final Set<String> on = new TreeSet<>();
	int key = -1;

	Profile(String name) {
		this.name = name;
	}

	/** Saves what's on right now. A name that's already there gets saved over. */
	static Profile save(String name) {
		Profile p = ALL.stream().filter(x -> x.name.equalsIgnoreCase(name)).findFirst().orElse(null);
		if (p == null) ALL.add(p = new Profile(name));
		p.copy();
		return p;
	}

	void copy() {
		on.clear();
		for (Module m : Client.MODULES) if (m.enabled()) on.add(m.name);
	}

	/** Turns everything else off first, so two modules never fight over the same thing. */
	void use() {
		for (Module m : Client.MODULES) if (!on.contains(m.name)) m.setEnabled(false);
		for (Module m : Client.MODULES) if (on.contains(m.name)) m.setEnabled(true);
	}

	/** True if exactly these modules are on. */
	boolean active() {
		for (Module m : Client.MODULES) if (m.enabled() != on.contains(m.name)) return false;
		return true;
	}

	static JsonArray toJson() {
		JsonArray all = new JsonArray();
		for (Profile p : ALL) {
			JsonObject o = new JsonObject();
			o.addProperty("name", p.name);
			o.addProperty("key", p.key);
			JsonArray on = new JsonArray();
			p.on.forEach(on::add);
			o.add("on", on);
			all.add(o);
		}
		return all;
	}

	static void fromJson(JsonArray all) {
		ALL.clear();
		for (JsonElement e : all) {
			JsonObject o = e.getAsJsonObject();
			Profile p = new Profile(o.get("name").getAsString());
			p.key = o.get("key").getAsInt();
			for (JsonElement m : o.getAsJsonArray("on")) p.on.add(m.getAsString());
			ALL.add(p);
		}
	}
}
