package com.snowy.anarchy;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

final class Hud {
	private Hud() { }

	static void draw(GuiGraphicsExtractor g, DeltaTracker time) {
		var mc = Module.mc;
		if (mc.player == null || mc.level == null || mc.options.hideGui) return;
		if (Client.NAME_TAGS.enabled()) Client.NAME_TAGS.draw(g);
		if (Client.INFO.enabled()) Client.INFO.draw(g);
		if (Client.MODULE_LIST.enabled()) Client.MODULE_LIST.draw(g);
	}

	static final class Info extends Module {
		final Setting totems = toggle("Totem count", true);
		final Setting storage = toggle("Storage count", true);

		Info() {
			super("Coordinates", Category.HUD, "Your coordinates, with the matching Nether or Overworld spot.");
		}

		void draw(GuiGraphicsExtractor g) {
			double x = mc.player.getX(), y = mc.player.getY(), z = mc.player.getZ();
			int line = g.guiHeight() - 12;
			g.text(mc.font, String.format("XYZ %.0f %.0f %.0f", Math.floor(x), Math.floor(y), Math.floor(z)), 4, line, 0xFFFFFFFF, true);
			String other = mc.level.dimension() == Level.NETHER ? String.format("Overworld %.0f %.0f", x * 8, z * 8)
					: mc.level.dimension() == Level.OVERWORLD ? String.format("Nether %.0f %.0f", x / 8, z / 8) : null;
			if (other != null) g.text(mc.font, other, 4, line -= 10, 0xFFA8B3C0, true);
			if (totems.on()) {
				int n = mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING) ? 1 : 0;
				for (int i = 0; i < 36; i++) if (mc.player.getInventory().getItem(i).is(Items.TOTEM_OF_UNDYING)) n++;
				g.text(mc.font, "Totems " + n, 4, line -= 10, n == 0 ? 0xFFFF5C5C : 0xFFFFC857, true);
			}
			if (storage.on() && Client.STORAGE_ESP.enabled()) {
				g.text(mc.font, "Storage nearby " + Client.STORAGE_ESP.found.size(), 4, line - 10, 0xFFFFB84D, true);
			}
		}
	}

	static final class ModuleList extends Module {
		ModuleList() {
			super("Module List", Category.HUD, "Shows what's turned on, at the top right.");
		}

		void draw(GuiGraphicsExtractor g) {
			int y = 4;
			for (Module m : Client.MODULES) {
				if (!m.enabled() || m.category == Category.HUD) continue;
				g.text(mc.font, m.name, g.guiWidth() - mc.font.width(m.name) - 4, y, 0xFFBFE3FF, true);
				y += 10;
			}
		}
	}
}
