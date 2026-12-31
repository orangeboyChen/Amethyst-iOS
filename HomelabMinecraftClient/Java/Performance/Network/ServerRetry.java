package com.nowcent.homelab.minecraftclient.performance;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DirectJoinServerScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

// One pending endpoint per game process. Tokens and server transfer cookies
// belong to the connection; never persist them in the retry action.
public final class ServerRetry {
    private static String endpoint;

    public static void remember(ServerData data, boolean transfer) {
        endpoint = transfer || data == null || data.isLan() ? null : data.ip;
    }

    public static String address() {
        return endpoint;
    }

    public static void open(Screen parent, String address, boolean edit) {
        Minecraft mc = Minecraft.getInstance();
        ServerData server = new ServerData(address, address, ServerData.Type.OTHER);
        if (edit) {
            // DirectJoinServerScreen seeds the text field from Options, not ServerData.
            mc.options.lastMpIp = address;
            mc.setScreen(new DirectJoinServerScreen(parent, accepted -> {
                if (accepted) open(parent, server.ip, false);
                else mc.setScreen(parent);
            }, server));
        } else {
            ConnectScreen.startConnecting(parent, mc, ServerAddress.parseString(address), server, false, null);
        }
    }
}
