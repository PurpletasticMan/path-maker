package com.purpletasticman.pathmaker;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public class PathWandItem extends Item {
    public PathWandItem(Properties properties) {
        super(properties);
    }

    /** Click a block: add a point. Sneak-click: remove the last one. */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            if (player.isShiftKeyDown()) {
                PathSessions.removeLast(player);
            } else {
                PathSessions.addPoint(player, context.getClickedPos());
            }
        }
        return InteractionResult.SUCCESS;
    }

    /** Click the air: open the menu. */
    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer serverPlayer) {
            ServerPlayNetworking.send(serverPlayer, new Net.OpenMenu(PathSessions.points(serverPlayer).size()));
        }
        return InteractionResult.SUCCESS;
    }
}
