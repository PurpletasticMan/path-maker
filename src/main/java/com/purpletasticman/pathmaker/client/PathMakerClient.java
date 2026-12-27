package com.purpletasticman.pathmaker.client;

import com.purpletasticman.pathmaker.Net;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class PathMakerClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Net.OpenMenu.TYPE,
                (payload, context) -> context.client().gui.setScreen(new PathScreen(payload.points())));
    }
}
