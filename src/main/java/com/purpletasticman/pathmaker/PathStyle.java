package com.purpletasticman.pathmaker;

import net.minecraft.world.item.Item;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;

/** Add a new line here to add a new style. The menu picks it up by itself. */
public enum PathStyle {
    DIRT("Dirt", i("dirt_path"), list(b("dirt_path"), b("dirt_path"), b("dirt_path"), b("coarse_dirt")), list(b("coarse_dirt"), b("rooted_dirt")), null, b("oak_fence")),
    ROYAL("Royal", i("gold_block"), list(b("polished_blackstone_bricks")), list(b("gold_block")), b("red_wool"), b("polished_blackstone_wall")),
    STONE("Stone", i("stone_bricks"), list(b("stone_bricks"), b("stone_bricks"), b("cracked_stone_bricks"), b("mossy_stone_bricks")), list(b("polished_andesite")), null, b("stone_brick_wall")),
    COBBLE("Cobble", i("cobblestone"), list(b("cobblestone"), b("gravel"), b("andesite")), list(b("mossy_cobblestone")), null, b("cobblestone_wall")),
    WOOD("Wooden", i("oak_planks"), list(b("oak_planks"), b("oak_planks"), b("spruce_planks")), list(b("stripped_spruce_wood")), null, b("spruce_fence")),
    SAND("Desert", i("sandstone"), list(b("smooth_sandstone"), b("sandstone")), list(b("cut_sandstone")), null, b("sandstone_wall")),
    SNOW("Snowy", i("packed_ice"), list(b("packed_ice"), b("snow_block")), list(b("spruce_planks")), null, b("spruce_fence")),
    NETHER("Nether", i("nether_bricks"), list(b("nether_bricks"), b("nether_bricks"), b("cracked_nether_bricks")), list(b("red_nether_bricks")), null, b("nether_brick_fence")),
    AMETHYST("Amethyst", i("amethyst_block"), list(b("purpur_block"), b("amethyst_block")), list(b("purpur_pillar")), b("purple_concrete"), b("purpur_pillar"));

    public final String label;
    public final Item icon;
    public final Block[] surface;
    public final Block[] edge;
    public final Block runner;
    public final Block post;

    PathStyle(String label, Item icon, Block[] surface, Block[] edge, Block runner, Block post) {
        this.label = label;
        this.icon = icon;
        this.surface = surface;
        this.edge = edge;
        this.runner = runner;
        this.post = post;
    }

    private static Block[] list(Block... blocks) { return blocks; }

    private static Block b(String id) {
        return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id));
    }

    private static Item i(String id) {
        return BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(id));
    }

    public static PathStyle byId(int id) {
        return values()[Math.floorMod(id, values().length)];
    }
}
