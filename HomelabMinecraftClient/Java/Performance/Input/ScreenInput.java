package com.nowcent.homelab.minecraftclient.performance;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;

public final class ScreenInput {
    private static boolean active;

    private ScreenInput() {}

    public static void show(EditBox field, boolean address, Consumer<String> commit) {
        Minecraft mc = Minecraft.getInstance();
        Screen owner = mc.screen;
        if (active || owner == null) return;
        String initial = field.getValue();
        active = true;
        Thread worker = new Thread(() -> {
            String result = null;
            try {
                Class<?> prompt = ClassLoader.getSystemClassLoader().loadClass("KeyboardPrompt");
                result = (String)prompt.getMethod("read", String.class, boolean.class)
                    .invoke(null, initial, address);
            } catch (ReflectiveOperationException ex) {
                System.err.println("Screen keyboard unavailable: " + ex.getClass().getSimpleName());
            } finally {
                String text = result;
                mc.execute(() -> {
                    active = false;
                    if (mc.screen != owner || text == null) return;
                    field.setValue(text);
                    commit.accept(field.getValue());
                });
            }
        }, "Homelab screen keyboard");
        worker.setDaemon(true);
        worker.start();
    }
}
