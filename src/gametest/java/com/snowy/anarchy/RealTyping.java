package com.snowy.anarchy;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/** Real key presses: first into a plain screen with no text box (how search used to work), then into the menu. */
public final class RealTyping implements ClientModInitializer {
	private static final class Plain extends Screen {
		String letters = "";
		int keys;

		Plain() {
			super(Component.literal("plain"));
		}

		@Override
		public boolean charTyped(CharacterEvent e) {
			letters += e.codepointAsString();
			return true;
		}

		@Override
		public boolean keyPressed(KeyEvent e) {
			keys++;
			return true;
		}
	}

	private final Plain plain = new Plain();
	private int ticks;

	@Override
	public void onInitializeClient() {
		if (!Boolean.getBoolean("snowy.typing")) return;
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.getOverlay() != null) return;
			ticks++;
			if (ticks == 100) {
				mc.setScreen(plain);
				System.out.println("SNOWY TYPING READY window " + mc.getWindow().getScreenWidth() + " platform " + org.lwjgl.glfw.GLFW.glfwGetPlatform());
			}
			if (ticks == 500) {
				System.out.println("SNOWY TYPED without a text box [" + plain.letters + "], " + plain.keys + " keys arrived");
				mc.setScreen(new ClickGui());
			}
			if (ticks == 900) {
				try {
					var f = ClickGui.class.getDeclaredField("search");
					f.setAccessible(true);
					System.out.println("SNOWY TYPED in the menu [" + (mc.screen instanceof ClickGui ? f.get(mc.screen) : "closed: " + mc.screen) + "]");
				} catch (ReflectiveOperationException e) {
					e.printStackTrace();
				}
				mc.stop();
			}
		});
	}
}
