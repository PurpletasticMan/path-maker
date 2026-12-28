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
    // send to players but don't poke the neighbours
    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static final TagKey<Block> LOGS = tag("logs"), LEAVES = tag("leaves"), FLOWERS = tag("flowers");

    private static TagKey<Block> tag(String id) {
        return TagKey.create(Registries.BLOCK, Identifier.withDefaultNamespace(id));
    }

    private record Column(double distance, int y, boolean bridge, double top) {}

    // one spot along the line. top is the deck height if this spot is on a bridge
    private static final class Spot {
        final double x, y, z;
        double along, top;
        int water = Integer.MIN_VALUE;
        boolean bridge;

        Spot(double[] p) {
            x = p[0];
            y = p[1];
            z = p[2];
        }
    }

    public static LinkedHashMap<BlockPos, BlockState> build(ServerLevel level, List<BlockPos> points, Net.Action a) {
        PathStyle style = PathStyle.byId(a.style());
        int width = Math.max(1, Math.min(9, a.width()));
        int spacing = Math.max(4, Math.min(24, a.spacing()));
        double half = (width - 1) / 2.0;
        double core = half + 0.45;
        double outer = a.edges() ? core + 1 : core;
        int reach = (int) Math.ceil(outer);

        List<Spot> spots = survey(level, points, a.bridges());

        // work out everything before placing anything, so the bridge doesn't see itself as land
        Map<Long, Column> columns = new LinkedHashMap<>();
        for (Spot s : spots) {
            double limit = s.bridge ? core : outer;
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    int x = (int) Math.floor(s.x) + dx;
                    int z = (int) Math.floor(s.z) + dz;
                    double d = Math.hypot(x + 0.5 - s.x, z + 0.5 - s.z);
                    if (d > limit) continue;
                    long key = BlockPos.asLong(x, 0, z);
                    Column old = columns.get(key);
                    if (old == null || d < old.distance()) {
                        columns.put(key, new Column(d, (int) Math.round(s.y), s.bridge, s.top));
                    }
                }
            }
        }

        // railings go on every empty square touching the deck
        Map<Long, Double> rails = new LinkedHashMap<>();
        for (Map.Entry<Long, Column> e : columns.entrySet()) {
            Column c = e.getValue();
            if (!c.bridge() || c.distance() > core) continue;
            BlockPos flat = BlockPos.of(e.getKey());
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    long key = BlockPos.asLong(flat.getX() + dx, 0, flat.getZ() + dz);
                    if (!columns.containsKey(key)) rails.merge(key, c.top(), Math::max);
                }
            }
        }

        Map<Long, BlockPos> grounds = new HashMap<>();
        for (Map.Entry<Long, Column> e : columns.entrySet()) {
            if (e.getValue().bridge()) continue;
            BlockPos flat = BlockPos.of(e.getKey());
            BlockPos ground = ground(level, flat.getX(), e.getValue().y(), flat.getZ());
            if (ground != null) grounds.put(e.getKey(), ground);
        }

        LinkedHashMap<BlockPos, BlockState> before = new LinkedHashMap<>();
        for (Map.Entry<Long, Column> e : columns.entrySet()) {
            BlockPos flat = BlockPos.of(e.getKey());
            Column c = e.getValue();
            boolean middle = style.runner != null && width >= 3 && c.distance() <= Math.max(0.5, half - 1);

            if (c.bridge()) {
                int y = (int) Math.floor(c.top());
                BlockPos deck = new BlockPos(flat.getX(), y, flat.getZ());
                if (!canReplace(level, deck)) continue;
                set(level, deck, (middle ? style.runner : style.deck).defaultBlockState(), before);
                if (c.top() > y) {
                    set(level, deck.above(), style.slab.defaultBlockState(), before);
                    clearAbove(level, deck.above(), a.clear(), before);
                } else {
                    clearAbove(level, deck, a.clear(), before);
                }
                continue;
            }

            BlockPos ground = grounds.get(e.getKey());
            if (ground == null || !canReplace(level, ground)) continue;

            Block block;
            if (c.distance() > core) block = pick(style.edge, ground);
            else if (middle) block = style.runner;
            else block = pick(style.surface, ground);

            if (block instanceof FallingBlock && level.getBlockState(ground.below()).canBeReplaced()) {
                set(level, ground.below(), Blocks.COBBLESTONE.defaultBlockState(), before);
            }
            set(level, ground, block.defaultBlockState(), before);
            clearAbove(level, ground, a.clear(), before);
        }

        List<BlockPos> posts = new ArrayList<>();
        for (Map.Entry<Long, Double> e : rails.entrySet()) {
            BlockPos flat = BlockPos.of(e.getKey());
            BlockPos base = new BlockPos(flat.getX(), (int) Math.ceil(e.getValue()), flat.getZ());
            if (!canReplace(level, base) || !level.getBlockState(base.above()).canBeReplaced()) continue;
            set(level, base, style.deck.defaultBlockState(), before);
            set(level, base.above(), style.rail.defaultBlockState(), before);
            posts.add(base.above());
        }

        supports(level, style, spots, core, before);
        if (a.lamps()) lamps(level, style, spots, columns, outer, spacing, before);

        // fences and walls only join up if we ask them to
        for (BlockPos post : posts) {
            level.setBlock(post, Block.updateFromNeighbourShapes(level.getBlockState(post), level, post), FLAGS);
        }
        return before;
    }

    // walks the line and marks the parts that go over water or a big drop
    private static List<Spot> survey(ServerLevel level, List<BlockPos> points, boolean bridges) {
        List<Spot> spots = new ArrayList<>();
        Spot last = null;
        for (double[] p : curve(points)) {
            Spot s = new Spot(p);
            if (last != null) s.along = last.along + Math.hypot(s.x - last.x, s.z - last.z);
            spots.add(s);
            last = s;
        }
        if (!bridges) return spots;

        int land = points.get(0).getY();
        int[] height = new int[spots.size()];
        for (int i = 0; i < spots.size(); i++) {
            Spot s = spots.get(i);
            int x = (int) Math.floor(s.x), z = (int) Math.floor(s.z);
            BlockPos g = ground(level, x, land, z);
            if (g == null) {
                height[i] = land;
                continue;
            }
            BlockState state = level.getBlockState(g);
            boolean wet = !state.getFluidState().isEmpty();
            boolean drop = state.canBeReplaced() || g.getY() < Math.min(land, (int) Math.round(s.y)) - 3;
            if (wet) s.water = g.getY();
            s.bridge = wet || drop;
            if (!s.bridge) land = g.getY();
            height[i] = land;
        }

        int i = 0;
        while (i < spots.size()) {
            if (!spots.get(i).bridge) {
                i++;
                continue;
            }
            int end = i;
            while (end + 1 < spots.size() && spots.get(end + 1).bridge) end++;

            Spot from = spots.get(Math.max(0, i - 1));
            Spot to = spots.get(Math.min(spots.size() - 1, end + 1));
            int startY = height[Math.max(0, i - 1)];
            int endY = end + 1 < spots.size() ? height[end + 1] : points.get(points.size() - 1).getY();
            double length = Math.max(1, to.along - from.along);
            double rise = Math.min(3, length / 8);

            for (int n = i; n <= end; n++) {
                Spot s = spots.get(n);
                double t = Math.max(0, Math.min(1, (s.along - from.along) / length));
                double top = startY + (endY - startY) * t + rise * Math.sin(Math.PI * t);
                if (s.water != Integer.MIN_VALUE) {
                    top = Math.max(top, s.water + Math.min(1, Math.min(s.along - from.along, to.along - s.along)));
                }
                s.top = Math.round(top * 2) / 2.0;
            }
            i = end + 1;
        }
        return spots;
    }

    // a pillar down each side every few blocks, with a lantern on the railing above
    private static void supports(ServerLevel level, PathStyle style, List<Spot> spots, double core,
                                 Map<BlockPos, BlockState> before) {
        double next = 0;
        for (int i = 1; i < spots.size(); i++) {
            Spot s = spots.get(i), prev = spots.get(i - 1);
            if (!s.bridge) continue;
            if (!prev.bridge) next = s.along + 3;
            if (s.along < next) continue;
            next += 6;

            double mx = s.x - prev.x, mz = s.z - prev.z, step = Math.hypot(mx, mz);
            if (step < 0.001) continue;
            for (int side = -1; side <= 1; side += 2) {
                int x = (int) Math.floor(s.x - mz / step * (core + 0.6) * side);
                int z = (int) Math.floor(s.z + mx / step * (core + 0.6) * side);
                int top = (int) Math.floor(s.top);

                BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, top - 1, z);
                for (int n = 0; n < 32 && level.isInsideBuildHeight(pos.getY()); n++) {
                    BlockState there = level.getBlockState(pos);
                    if (!there.canBeReplaced()) break;
                    set(level, pos, style.pillar.defaultBlockState(), before);
                    pos.move(0, -1, 0);
                }

                for (int y = top + 3; y >= top; y--) {
                    BlockPos rail = new BlockPos(x, y, z);
                    if (level.getBlockState(rail).is(style.rail) && level.getBlockState(rail.above()).isAir()) {
                        set(level, rail.above(), LANTERN.get().defaultBlockState(), before);
                        break;
                    }
                }
            }
        }
    }

    // lamp posts beside the path on dry land
    private static void lamps(ServerLevel level, PathStyle style, List<Spot> spots, Map<Long, Column> columns,
                              double outer, int spacing, Map<BlockPos, BlockState> before) {
        double next = 0;
        int side = 1;
        for (int i = 1; i < spots.size(); i++) {
            Spot s = spots.get(i), prev = spots.get(i - 1);
            double mx = s.x - prev.x, mz = s.z - prev.z, step = Math.hypot(mx, mz);
            if (step < 0.001 || s.along < next) continue;
            next += spacing;
            if (s.bridge) continue;

            double off = outer + 1;
            int x = (int) Math.floor(s.x - mz / step * off * side);
            int z = (int) Math.floor(s.z + mx / step * off * side);
            side = -side;
            if (columns.containsKey(BlockPos.asLong(x, 0, z))) continue;

            BlockPos base = ground(level, x, (int) Math.round(s.y), z);
            if (base == null || !level.getBlockState(base).getFluidState().isEmpty()
                    || level.getBlockState(base).canBeReplaced()) continue;
            boolean free = true;
            for (int n = 1; n <= 4; n++) free &= level.getBlockState(base.above(n)).canBeReplaced();
            if (!free) continue;
            for (int n = 1; n <= 3; n++) set(level, base.above(n), style.post.defaultBlockState(), before);
            set(level, base.above(4), LANTERN.get().defaultBlockState(), before);
        }
    }

    private static boolean canReplace(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.isInsideBuildHeight(pos.getY())) return false;
        BlockState state = level.getBlockState(pos);
        return !state.hasBlockEntity() && !state.is(Blocks.BEDROCK);
    }

    private static final java.util.function.Supplier<Block> LANTERN =
            () -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("lantern"));

    // catmull-rom, so corners come out round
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

    // top block near y. if there is nothing there we just bridge at y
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

    // grass and flowers always go, logs and leaves only if asked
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
