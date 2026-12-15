package com.snowy.anarchy;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/** Opens the menu and prints what real key presses put in the search bar. */
public final class RealTyping implements ClientModInitializer {
	private int ticks;

	@Override
	public void onInitializeClient() {
		if (!Boolean.getBoolean("snowy.typing")) return;
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.getOverlay() != null) return;
			ticks++;
			if (ticks == 100) {
				mc.setScreen(new ClickGui());
				System.out.println("SNOWY TYPING READY");
			}
			if (ticks == 500) {
				try {
					var f = ClickGui.class.getDeclaredField("search");
					f.setAccessible(true);
					System.out.println("SNOWY TYPED [" + (mc.screen instanceof ClickGui ? f.get(mc.screen) : "menu closed: " + mc.screen) + "]");
				} catch (ReflectiveOperationException e) {
					e.printStackTrace();
				}
				mc.stop();
			}
		});
	}
}
