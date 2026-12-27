package com.purpletasticman.pathmaker;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;

/** Path Maker by PurpletasticMan. */
public class PathMaker implements ModInitializer {
    public static final String ID = "pathmaker";

    private static final ResourceKey<Item> WAND_KEY = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(ID, "path_wand"));
    public static final Item WAND = new PathWandItem(new Item.Properties().stacksTo(1).setId(WAND_KEY));

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.ITEM, WAND_KEY.identifier(), WAND);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(tab -> tab.accept(WAND));

        PayloadTypeRegistry.clientboundPlay().register(Net.OpenMenu.TYPE, Net.OpenMenu.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Net.Action.TYPE, Net.Action.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Net.Action.TYPE,
                (payload, context) -> PathSessions.handle(context.player(), payload));

        ServerTickEvents.END_SERVER_TICK.register(PathSessions::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PathSessions.forget(handler.player.getUUID()));
    }
}
