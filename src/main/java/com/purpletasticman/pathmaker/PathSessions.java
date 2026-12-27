package com.purpletasticman.pathmaker;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/** Each player's points and undo history. Kept until they leave. */
public final class PathSessions {
    private static final int MAX_POINTS = 64;
    private static final int MAX_GAP = 128;
    private static final int MAX_UNDO = 10;

    private record Edit(ResourceKey<Level> dimension, LinkedHashMap<BlockPos, BlockState> before) {}

    private static final class Session {
        ResourceKey<Level> dimension;
        final List<BlockPos> points = new ArrayList<>();
        final Deque<Edit> undo = new ArrayDeque<>();
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private static Session of(ServerPlayer player) {
        Session s = SESSIONS.computeIfAbsent(player.getUUID(), id -> new Session());
        if (s.dimension != player.level().dimension()) {
            s.dimension = player.level().dimension();
            s.points.clear();
        }
        return s;
    }

    public static List<BlockPos> points(ServerPlayer player) { return of(player).points; }

    public static void forget(UUID id) { SESSIONS.remove(id); }

    private static boolean allowed(ServerPlayer player) {
        return player.hasInfiniteMaterials() || player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    private static void tell(ServerPlayer player, String text) {
        player.sendOverlayMessage(Component.literal("§d[Path Maker] §f" + text));
    }

    public static void addPoint(ServerPlayer player, BlockPos pos) {
        Session s = of(player);
        if (!allowed(player)) { tell(player, "You need creative mode or op."); return; }
        if (s.points.size() >= MAX_POINTS) { tell(player, "Point limit reached."); return; }
        if (!s.points.isEmpty() && !s.points.get(s.points.size() - 1).closerThan(pos, MAX_GAP)) {
            tell(player, "Too far from the last point (max " + MAX_GAP + ").");
            return;
        }
        s.points.add(pos.immutable());
        tell(player, "Point " + s.points.size() + " set. Click the air to open the menu.");
    }

    public static void removeLast(ServerPlayer player) {
        Session s = of(player);
        if (!s.points.isEmpty()) s.points.remove(s.points.size() - 1);
        tell(player, s.points.size() + " points left.");
    }

    public static void handle(ServerPlayer player, Net.Action a) {
        if (!allowed(player)) { tell(player, "You need creative mode or op."); return; }
        Session s = of(player);
        if (a.action() == Net.CLEAR) {
            s.points.clear();
            tell(player, "Points cleared.");
        } else if (a.action() == Net.UNDO) {
            undo(player, s);
        } else if (a.action() == Net.BUILD) {
            if (s.points.size() < 2) { tell(player, "Set at least 2 points first."); return; }
            LinkedHashMap<BlockPos, BlockState> before = PathBuilder.build(player.level(), s.points, a);
            if (before.isEmpty()) { tell(player, "Nothing could be built there."); return; }
            s.undo.push(new Edit(s.dimension, before));
            while (s.undo.size() > MAX_UNDO) s.undo.removeLast();
            s.points.clear();
            tell(player, "Path built: " + before.size() + " blocks changed.");
        }
    }

    private static void undo(ServerPlayer player, Session s) {
        Edit edit = s.undo.peek();
        if (edit == null) { tell(player, "Nothing to undo."); return; }
        ServerLevel level = player.level().getServer().getLevel(edit.dimension());
        if (level == null) return;
        s.undo.pop();
        List<BlockPos> order = new ArrayList<>(edit.before().keySet());
        Collections.reverse(order);
        for (BlockPos pos : order) {
            level.setBlock(pos, edit.before().get(pos), PathBuilder.FLAGS);
        }
        tell(player, "Undone.");
    }

    /** Sparkles on each point while the wand is held. */
    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 10 != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!player.getMainHandItem().is(PathMaker.WAND)) continue;
            for (BlockPos p : of(player).points) {
                player.level().sendParticles(ParticleTypes.WITCH,
                        p.getX() + 0.5, p.getY() + 1.4, p.getZ() + 0.5, 8, 0.1, 0.3, 0.1, 0);
            }
        }
    }
}
