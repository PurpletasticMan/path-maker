package com.purpletasticman.pathmaker;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

public final class PathBuilder {
    /** Update clients, but leave neighbouring blocks alone. */
    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static final TagKey<Block> LOGS = tag("logs"), LEAVES = tag("leaves"), FLOWERS = tag("flowers");

    private static TagKey<Block> tag(String id) {
        return TagKey.create(Registries.BLOCK, Identifier.withDefaultNamespace(id));
    }

    private record Column(double distance, int y) {}

    public static LinkedHashMap<BlockPos, BlockState> build(ServerLevel level, List<BlockPos> points, Net.Action a) {
        PathStyle style = PathStyle.byId(a.style());
        int width = Math.max(1, Math.min(9, a.width()));
        int spacing = Math.max(4, Math.min(24, a.spacing()));
        double half = (width - 1) / 2.0;
        double core = half + 0.45;
        double outer = a.edges() ? core + 1 : core;
        int reach = (int) Math.ceil(outer);

        Map<Long, Column> columns = new LinkedHashMap<>();
        List<double[]> lamps = new ArrayList<>();
        double travelled = 0, nextLamp = 0;
        int side = 1;
        double[] last = null;

        for (double[] s : curve(points)) {
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    int x = (int) Math.floor(s[0]) + dx;
                    int z = (int) Math.floor(s[2]) + dz;
                    double d = Math.hypot(x + 0.5 - s[0], z + 0.5 - s[2]);
                    if (d > outer) continue;
                    long key = BlockPos.asLong(x, 0, z);
                    Column old = columns.get(key);
                    if (old == null || d < old.distance()) columns.put(key, new Column(d, (int) Math.round(s[1])));
                }
            }
            if (last != null) {
                double mx = s[0] - last[0], mz = s[2] - last[2];
                double step = Math.hypot(mx, mz);
                travelled += step;
                if (a.lamps() && step > 0.001 && travelled >= nextLamp) {
                    double off = outer + 1;
                    lamps.add(new double[]{s[0] - mz / step * off * side, s[1], s[2] + mx / step * off * side});
                    side = -side;
                    nextLamp += spacing;
                }
            }
            last = s;
        }

        LinkedHashMap<BlockPos, BlockState> before = new LinkedHashMap<>();
        for (Map.Entry<Long, Column> e : columns.entrySet()) {
            BlockPos flat = BlockPos.of(e.getKey());
            Column c = e.getValue();
            BlockPos ground = ground(level, flat.getX(), c.y(), flat.getZ());
            if (ground == null) continue;
            BlockState current = level.getBlockState(ground);
            if (current.hasBlockEntity() || current.is(Blocks.BEDROCK)) continue;

            Block block;
            if (c.distance() > core) block = pick(style.edge, ground);
            else if (style.runner != null && width >= 3 && c.distance() <= Math.max(0.5, half - 1)) block = style.runner;
            else block = pick(style.surface, ground);

            if (block instanceof FallingBlock && level.getBlockState(ground.below()).canBeReplaced()) {
                set(level, ground.below(), Blocks.COBBLESTONE.defaultBlockState(), before);
            }
            set(level, ground, block.defaultBlockState(), before);
            clearAbove(level, ground, a.clear(), before);
        }

        for (double[] l : lamps) {
            int x = (int) Math.floor(l[0]), z = (int) Math.floor(l[2]);
            if (columns.containsKey(BlockPos.asLong(x, 0, z))) continue;
            BlockPos base = ground(level, x, (int) Math.round(l[1]), z);
            if (base == null || !level.getBlockState(base).getFluidState().isEmpty()) continue;
            boolean free = true;
            for (int i = 1; i <= 4; i++) free &= level.getBlockState(base.above(i)).canBeReplaced();
            if (!free) continue;
            for (int i = 1; i <= 3; i++) set(level, base.above(i), style.post.defaultBlockState(), before);
            set(level, base.above(4), LANTERN.get().defaultBlockState(), before);
        }
        return before;
    }

    private static final java.util.function.Supplier<Block> LANTERN =
            () -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("lantern"));

    /** Smooth Catmull-Rom curve through the clicked points. */
    private static List<double[]> curve(List<BlockPos> p) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < p.size() - 1; i++) {
            BlockPos a = p.get(Math.max(0, i - 1)), b = p.get(i), c = p.get(i + 1), d = p.get(Math.min(p.size() - 1, i + 2));
            int steps = Math.max(1, (int) Math.ceil(Math.sqrt(b.distSqr(c)) * 5));
            for (int n = 0; n <= steps; n++) {
                double t = n / (double) steps;
                out.add(new double[]{
                        spline(a.getX(), b.getX(), c.getX(), d.getX(), t) + 0.5,
                        b.getY() + (c.getY() - b.getY()) * t,
                        spline(a.getZ(), b.getZ(), c.getZ(), d.getZ(), t) + 0.5});
            }
        }
        return out;
    }

    private static double spline(double a, double b, double c, double d, double t) {
        return 0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
    }

    /** The top solid block (or water surface) near y. Over a drop, returns y so the path bridges it. */
    private static BlockPos ground(ServerLevel level, int x, int y, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, y, z);
        if (!level.hasChunkAt(pos)) return null;
        for (int dy = 6; dy >= -6; dy--) {
            pos.setY(y + dy);
            if (!level.isInsideBuildHeight(pos.getY())) continue;
            BlockState s = level.getBlockState(pos);
            if (!s.getFluidState().isEmpty()) return pos.immutable();
            if (s.canBeReplaced() || s.is(LOGS) || s.is(LEAVES)
                    || s.getCollisionShape(level, pos).isEmpty()) continue;
            return pos.immutable();
        }
        BlockPos flat = new BlockPos(x, y, z);
        return level.isInsideBuildHeight(y) ? flat : null;
    }

    /** Always removes grass and flowers; "clear" also removes logs and leaves. */
    private static void clearAbove(ServerLevel level, BlockPos ground, boolean clear, Map<BlockPos, BlockState> before) {
        for (int i = 1; i <= 3; i++) {
            BlockPos pos = ground.above(i);
            BlockState s = level.getBlockState(pos);
            if (s.isAir() || !s.getFluidState().isEmpty() || s.hasBlockEntity()) continue;
            boolean plant = s.canBeReplaced() || s.is(FLOWERS);
            boolean tree = clear && (s.is(LOGS) || s.is(LEAVES));
            if (plant || tree) set(level, pos, Blocks.AIR.defaultBlockState(), before);
        }
    }

    private static Block pick(Block[] palette, BlockPos pos) {
        long mix = pos.asLong() * 0x9E3779B97F4A7C15L;
        return palette[(int) Math.floorMod(mix >>> 32, (long) palette.length)];
    }

    private static void set(ServerLevel level, BlockPos pos, BlockState state, Map<BlockPos, BlockState> before) {
        if (!level.isInsideBuildHeight(pos.getY())) return;
        before.putIfAbsent(pos.immutable(), level.getBlockState(pos));
        level.setBlock(pos, state, FLAGS);
    }
}
