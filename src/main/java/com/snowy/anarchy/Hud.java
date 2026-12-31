package com.snowy.anarchy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

final class Hud {
	private Hud() { }

	static void draw(GuiGraphicsExtractor g, DeltaTracker time) {
		var mc = Module.mc;
		if (mc.player == null || mc.level == null || mc.options.hideGui) return;
		if (Client.WAYPOINTS.enabled()) Client.WAYPOINTS.draw(g);
		if (Client.HIT_EFFECTS.enabled()) Client.HIT_EFFECTS.draw(g);
		if (Client.NAME_TAGS.enabled()) Client.NAME_TAGS.draw(g);
		if (Client.INFO.enabled()) Client.INFO.draw(g);
		if (Client.MODULE_LIST.enabled()) Client.MODULE_LIST.draw(g);
		if (Client.DROPPER_RESULTS.enabled()) Client.DROPPER_RESULTS.draw(g);
	}

	static final class Info extends Module {
		final Setting speed = toggle("Speed", true);
		final Setting ping = toggle("Ping", true);
		final Setting elytra = toggle("Elytra", true);
		final Setting totems = toggle("Totem count", true);
		final Setting storage = toggle("Storage count", true);

		Info() {
			super("Coordinates", Category.HUD, "Your coordinates, with the matching Nether or Overworld spot.");
		}

		void draw(GuiGraphicsExtractor g) {
			double x = mc.player.getX(), y = mc.player.getY(), z = mc.player.getZ();
			List<String[]> rows = new ArrayList<>();
			List<Integer> colors = new ArrayList<>();
			add(rows, colors, "XYZ", String.format("%.0f  %.0f  %.0f", Math.floor(x), Math.floor(y), Math.floor(z)), Look.WHITE);
			if (mc.level.dimension() == Level.NETHER) add(rows, colors, "Overworld", String.format("%.0f  %.0f", x * 8, z * 8), Look.TEXT);
			else if (mc.level.dimension() == Level.OVERWORLD) add(rows, colors, "Nether", String.format("%.0f  %.0f", x / 8, z / 8), Look.TEXT);
			if (speed.on()) {
				double dx = x - mc.player.xOld, dz = z - mc.player.zOld;
				add(rows, colors, "Speed", String.format("%.1f b/s", Math.sqrt(dx * dx + dz * dz) * 20), Look.WHITE);
			}
			PlayerInfo me = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
			if (ping.on() && me != null) add(rows, colors, "Ping", me.getLatency() + " ms", Look.WHITE);
			ItemStack wings = mc.player.getItemBySlot(EquipmentSlot.CHEST);
			if (elytra.on() && wings.has(DataComponents.GLIDER) && wings.isDamageableItem()) {
				int left = 100 * (wings.getMaxDamage() - wings.getDamageValue()) / wings.getMaxDamage();
				add(rows, colors, "Elytra", left + "%", left < 10 ? Look.BAD : Look.WHITE);
			}
			if (totems.on()) {
				int n = mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING) ? 1 : 0;
				for (int i = 0; i < 36; i++) if (mc.player.getInventory().getItem(i).is(Items.TOTEM_OF_UNDYING)) n++;
				add(rows, colors, "Totems", String.valueOf(n), n == 0 ? Look.BAD : Look.WHITE);
			}
			if (storage.on() && Client.STORAGE_ESP.enabled()) add(rows, colors, "Storage", String.valueOf(Client.STORAGE_ESP.found.size()), Look.WHITE);

			int left = 0, right = 0;
			for (String[] r : rows) {
				left = Math.max(left, Look.width(r[0], Look.Type.TEXT));
				right = Math.max(right, Look.width(r[1], Look.Type.BOLD));
			}
			int h = rows.size() * 11 + 7, top = 5; // the bottom left corner belongs to chat
			Look.cut(g, 5, top, left + right + 26, h, 6, Look.OVERLAY);
			for (int i = 0; i < rows.size(); i++) {
				Look.text(g, rows.get(i)[0], 13, top + 5 + i * 11, Look.DIM, Look.Type.TEXT);
				Look.text(g, rows.get(i)[1], 23 + left, top + 5 + i * 11, colors.get(i), Look.Type.BOLD);
			}
		}

		private static void add(List<String[]> rows, List<Integer> colors, String name, String value, int color) {
			rows.add(new String[] {name, value});
			colors.add(color);
		}
	}

	static final class ModuleList extends Module {
		ModuleList() {
			super("Module List", Category.HUD, "Shows what's turned on, longest name first, at the top right.");
		}

		void draw(GuiGraphicsExtractor g) {
			int y = 5;
			List<Module> on = Client.MODULES.stream().filter(m -> m.enabled() && m.category != Category.HUD && m.category != Category.VISUALS)
					.sorted(Comparator.comparingInt(m -> -Look.width(m.name, Look.Type.TEXT))).toList();
			for (Module m : on) {
				int w = Look.width(m.name, Look.Type.TEXT) + 18, x = g.guiWidth() - w - 5;
				Look.cut(g, x, y, w, 12, 4, 0, Look.OVERLAY);
				Look.text(g, m.name, x + 7, y + 2, Look.WHITE, Look.Type.TEXT);
				Look.slant(g, x + w - 7, y + 2.5, 2, 7, Look.ICE);
				y += 13;
			}
		}
	}
}
