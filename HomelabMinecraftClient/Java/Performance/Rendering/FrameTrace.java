package com.nowcent.homelab.minecraftclient.performance;

import java.io.*;
import net.minecraft.client.Minecraft;

public final class FrameTrace {
    private static final boolean enabled = "1".equals(System.getenv("HOMELAB_PROFILE"));
    private static final FrameWindow window = enabled ? new FrameWindow() : null;
    private static long start;

    public static void beforeTick() {
        if (enabled) window.beforeTick(System.nanoTime());
    }

    public static void afterTick() {
        if (enabled) window.afterTick(System.nanoTime());
    }

    public static void frame(Minecraft mc) {
        if (!enabled) return;
        if (mc.level == null || mc.player == null || mc.screen != null || mc.getOverlay() != null) {
            window.reset();
            return;
        }
        long now = System.nanoTime();
        if (start == 0) {
            start = now;
            Thread render = Thread.currentThread();
            Thread sampler = new Thread(() -> sample(render), "Render sampler");
            sampler.setDaemon(true);
            sampler.start();
        }
        if (window.frame(now)) {
            System.err.println("[FrameTrace] elapsed=" + ((now-start)/1000000) + " ms frames=" + window.frames()
                + " ms/frame=" + window.averageMillis());
            System.err.println("[FrameBudget] " + window.report());
            window.restart(now);
        }
    }

    private static void sample(Thread render) {
        try (PrintWriter writer = new PrintWriter(new BufferedWriter(new FileWriter("render-samples.txt")))) {
            for (int i=0; i<2200 && render.isAlive(); i++) {
                Thread.sleep(14+i%7);
                StackTraceElement[] stack=render.getStackTrace();
                StringBuilder line=new StringBuilder().append((System.nanoTime()-start)/1000000);
                for (StackTraceElement f : stack) {
                    line.append(' ').append(f.getClassName()).append('.').append(f.getMethodName());
                    if (f.getMethodName().equals("runTick")) break;
                }
                writer.println(line);
                if (i%60==0) writer.flush();
            }
        } catch (Exception e) { System.err.println("[FrameTrace] " + e.getClass().getName()); }
    }
}
