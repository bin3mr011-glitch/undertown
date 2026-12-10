package com.example.undertown;

import net.minecraft.block.*;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.block.enums.Attachment;
import net.minecraft.block.enums.BlockHalf;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.LootTables;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.village.TradeOfferList;
import net.minecraft.village.VillagerType;
import net.minecraft.world.Heightmap;

import java.util.*;

/**
 * Builds one Undertown beneath a village. Everything is derived from a seeded Random,
 * so each village gets a different layout, palette, room set, and cast.
 *
 * Layout: a circular hub under the village centre, 4-6 winding tunnels radiating from it,
 * each ending in a themed room (market + 2-4 quest rooms) or a sealed secret chamber,
 * plus a hidden trapdoor-and-ladder shaft somewhere in the village above.
 */
public final class UndertownGenerator {

    private static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;
    private static final int LOAD_RADIUS = 60; // all chunks this close to the centre must be loaded

    private static final Set<Block> GROUND = Set.of(
        Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.DIRT_PATH, Blocks.COARSE_DIRT, Blocks.PODZOL,
        Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL, Blocks.SANDSTONE, Blocks.SNOW_BLOCK);

    private record Pal(Block wall, Block alt, Block alt2, Block floor, Block floorAlt, Block log) {}
    private record Leg(int x, int z, int dx, int dz, int len) {}
    private record Room(Role role, int x, int z, int dx, int dz) {} // role == null -> secret chamber

    private static final Pal PLAINS  = new Pal(Blocks.STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.OAK_LOG);
    private static final Pal DESERT  = new Pal(Blocks.CUT_SANDSTONE, Blocks.SMOOTH_SANDSTONE, Blocks.SANDSTONE, Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.ACACIA_LOG);
    private static final Pal SAVANNA = new Pal(Blocks.MUD_BRICKS, Blocks.PACKED_MUD, Blocks.TERRACOTTA, Blocks.PACKED_MUD, Blocks.COARSE_DIRT, Blocks.ACACIA_LOG);
    private static final Pal TAIGA   = new Pal(Blocks.MOSSY_COBBLESTONE, Blocks.COBBLESTONE, Blocks.STONE, Blocks.SPRUCE_PLANKS, Blocks.GRAVEL, Blocks.SPRUCE_LOG);
    private static final Pal SNOWY   = new Pal(Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.PACKED_ICE, Blocks.SPRUCE_PLANKS, Blocks.STONE, Blocks.SPRUCE_LOG);
    private static final Pal DEEP    = new Pal(Blocks.DEEPSLATE_BRICKS, Blocks.CRACKED_DEEPSLATE_BRICKS, Blocks.DEEPSLATE_TILES, Blocks.POLISHED_DEEPSLATE, Blocks.COBBLED_DEEPSLATE, Blocks.DARK_OAK_LOG);

    private UndertownGenerator() {}

    private static int top(ServerWorld w, int x, int z) {
        return w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    private static <T> void shuffle(List<T> list, Random rnd) {
        for (int i = list.size() - 1; i > 0; i--) Collections.swap(list, i, rnd.nextInt(i + 1));
    }

    private static Direction dir(int dx, int dz) {
        if (dx > 0) return Direction.EAST;
        if (dx < 0) return Direction.WEST;
        return dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** @return false if the surrounding chunks aren't loaded yet (try again later), true once handled. */
    public static boolean generate(ServerWorld world, UndertownState state, long key, BlockBox box) {
        final BlockPos c = box.getCenter();
        final int cx = c.getX(), cz = c.getZ();

        for (int chx = (cx - LOAD_RADIUS) >> 4; chx <= (cx + LOAD_RADIUS) >> 4; chx++)
            for (int chz = (cz - LOAD_RADIUS) >> 4; chz <= (cz + LOAD_RADIUS) >> 4; chz++)
                if (world.getChunkManager().getWorldChunk(chx, chz) == null) return false;

        Random rnd = Random.create(world.getSeed() ^ (key * 0x9E3779B97F4A7C15L));
        UndertownState.Village vil = new UndertownState.Village();
        vil.center = c;

        // ---- 1. find the hidden hatch spot on open ground inside the village ----
        BlockPos hatch = null;
        for (int i = 0; i < 100 && hatch == null; i++) {
            int x = rnd.nextBetween(Math.max(box.getMinX() + 3, cx - 28), Math.min(box.getMaxX() - 3, cx + 28));
            int z = rnd.nextBetween(Math.max(box.getMinZ() + 3, cz - 28), Math.min(box.getMaxZ() - 3, cz + 28));
            if (Math.abs(z - cz) < 4) continue; // keep the shaft's ladder wall clear of the entry tunnel
            int t = top(world, x, z);
            BlockPos g = new BlockPos(x, t - 1, z);
            if (!GROUND.contains(world.getBlockState(g).getBlock())) continue;
            if (!world.getBlockState(g.up()).isReplaceable() || !world.getBlockState(g.up(2)).isReplaceable()) continue;
            hatch = g;
        }
        if (hatch == null) { // nowhere sensible for a hatch: skip this village forever
            vil.generated = false;
            state.villages.put(key, vil);
            state.markDirty();
            return true;
        }

        // ---- 2. choose the cast, palette and layout ----
        String biome = world.getBiome(c).getKey().map(k -> k.getValue().getPath()).orElse("plains");
        Pal pal;
        if (rnd.nextInt(5) == 0) pal = DEEP;
        else if (biome.contains("desert")) pal = DESERT;
        else if (biome.contains("snow") || biome.contains("ice") || biome.contains("frozen")) pal = SNOWY;
        else if (biome.contains("savanna")) pal = SAVANNA;
        else if (biome.contains("taiga")) pal = TAIGA;
        else pal = PLAINS;

        List<Role> quest = new ArrayList<>(List.of(Role.SMITH, Role.FARMER, Role.LAMPLIGHTER, Role.LIBRARIAN, Role.HERBALIST));
        shuffle(quest, rnd);
        List<Role> roomRoles = new ArrayList<>();
        roomRoles.add(Role.MERCHANT);
        roomRoles.addAll(quest.subList(0, 2 + rnd.nextInt(3)));  // 2-4 quest rooms
        roomRoles.add(null);                                      // the secret chamber
        shuffle(roomRoles, rnd);

        List<Leg> legs = new ArrayList<>();
        List<Room> rooms = new ArrayList<>();
        int n = roomRoles.size();
        double base = rnd.nextDouble() * Math.PI * 2;
        for (int i = 0; i < n; i++) {
            double a = base + i * (Math.PI * 2 / n) + (rnd.nextDouble() - 0.5) * 0.4;
            int sx = Math.cos(a) >= 0 ? 1 : -1, sz = Math.sin(a) >= 0 ? 1 : -1;
            int dx, dz;
            if (Math.abs(Math.cos(a)) >= Math.abs(Math.sin(a))) { dx = sx; dz = 0; } else { dx = 0; dz = sz; }
            int x = cx, z = cz, segs = 3 + rnd.nextInt(2);
            for (int s = 0; s < segs; s++) {
                int len = 5 + rnd.nextInt(4) + (s == 0 ? 6 : 0);
                legs.add(new Leg(x, z, dx, dz, len));
                x += dx * len; z += dz * len;
                if (s < segs - 1 && rnd.nextFloat() < 0.65f) { // wander: swap to the other outward axis
                    if (dx != 0) { dx = 0; dz = sz; } else { dz = 0; dx = sx; }
                }
            }
            legs.add(new Leg(x, z, dx, dz, 5));
            rooms.add(new Room(roomRoles.get(i), x + dx * 5, z + dz * 5, dx, dz));
        }

        // entry tunnel: shaft bottom -> along z -> along x -> hub
        int ex = hatch.getX(), ez = hatch.getZ();
        int shaftDz = cz > ez ? 1 : -1;
        legs.add(new Leg(ex, ez, 0, shaftDz, Math.abs(cz - ez)));
        legs.add(new Leg(ex, cz, cx > ex ? 1 : -1, 0, Math.abs(cx - ex)));

        // ---- 3. pick a depth that keeps >= 8 blocks of rock over everything ----
        int minH = Math.min(top(world, ex, ez), top(world, cx, cz));
        for (Leg l : legs) minH = Math.min(minH, top(world, l.x(), l.z()));
        for (Room r : rooms) minH = Math.min(minH, top(world, r.x(), r.z()));
        int fy = Math.max(world.getBottomY() + 8, minH - 15);

        // ---- 4. build ----
        Builder b = new Builder(world, rnd, pal, fy);
        for (Leg l : legs) b.line(l.x(), l.z(), l.dx(), l.dz(), l.len());
        b.hub(cx, cz);
        for (Room r : rooms) {
            if (r.role() == null) { b.secret(r); vil.secret = new BlockPos(r.x(), fy + 1, r.z()); }
            else b.room(r);
        }
        b.shaft(hatch, shaftDz);
        b.apply();
        b.fillSecretChest();

        // ---- 5. populate ----
        spawn(world, cx + 2.5, fy + 1, cz + 2.5, Role.MAYOR, rnd, key, 0f);
        vil.roles.add(Role.MAYOR.name());
        for (Room r : rooms) {
            if (r.role() == null) continue;
            float yaw = (float) Math.toDegrees(Math.atan2(r.dx(), -r.dz()));
            spawn(world, r.x() + 0.5, fy + 1, r.z() + 0.5, r.role(), rnd, key, yaw);
            vil.roles.add(r.role().name());
        }

        vil.entrance = hatch;
        vil.hubY = fy + 1;
        vil.generated = true;
        state.villages.put(key, vil);
        state.markDirty();
        return true;
    }

    private static void spawn(ServerWorld w, double x, double y, double z, Role role, Random rnd, long key, float yaw) {
        VillagerEntity v = EntityType.VILLAGER.create(w);
        if (v == null) return;
        String name = role.names[rnd.nextInt(role.names.length)];
        v.refreshPositionAndAngles(x, y, z, yaw, 0f);
        v.setHeadYaw(yaw);
        v.setBodyYaw(yaw);
        v.setVillagerData(v.getVillagerData()
            .withType(VillagerType.forBiome(w.getBiome(BlockPos.ofFloored(x, y, z))))
            .withProfession(role.profession)
            .withLevel(3));
        v.setCustomName(Text.literal(name));
        v.setCustomNameVisible(true);
        v.setAiDisabled(true);      // they stay put in their rooms
        v.setPersistent();
        v.setInvulnerable(true);
        v.addCommandTag(QuestManager.TAG);
        v.addCommandTag("ut_r:" + role.name());
        v.addCommandTag("ut_v:" + key);
        TradeOfferList offers = v.getOffers();
        offers.clear();
        role.stock(offers);
        w.spawnEntity(v);
    }

    // =====================================================================
    private static final class Builder {
        final ServerWorld w;
        final Random r;
        final Pal pal;
        final int fy;
        final Set<Long> in = new HashSet<>();
        final Set<Long> floor = new HashSet<>();
        final Map<Long, BlockState> decor = new HashMap<>();
        final List<BlockPos> shaftWalls = new ArrayList<>();
        BlockPos chestPos;

        Builder(ServerWorld w, Random r, Pal pal, int fy) {
            this.w = w; this.r = r; this.pal = pal; this.fy = fy;
        }

        static BlockState st(Block b) { return b.getDefaultState(); }

        /** Interior column (height h) with a floor tile beneath. */
        void column(int x, int z, int h) {
            floor.add(BlockPos.asLong(x, fy, z));
            for (int y = 1; y <= h; y++) in.add(BlockPos.asLong(x, fy + y, z));
        }

        /** Decoration at height y relative to the floor (0 = replace the floor tile). */
        void d(int x, int y, int z, BlockState s) { decor.put(BlockPos.asLong(x, fy + y, z), s); }

        BlockState lantern(boolean hanging) { return st(Blocks.LANTERN).with(LanternBlock.HANGING, hanging); }
        BlockState log(Direction.Axis axis) { return st(pal.log()).with(PillarBlock.AXIS, axis); }

        Block wallBlock() {
            float f = r.nextFloat();
            return f < 0.6f ? pal.wall() : f < 0.85f ? pal.alt() : pal.alt2();
        }

        // ---- tunnels: 3 wide, 4 tall, with a timber arch and lantern every 6 blocks ----
        void line(int x0, int z0, int dx, int dz, int len) {
            int px = dz != 0 ? 1 : 0, pz = dx != 0 ? 1 : 0; // lateral axis
            for (int i = 0; i <= len + 1; i++) {
                int x = x0 + dx * i, z = z0 + dz * i;
                for (int l = -1; l <= 1; l++) column(x + px * l, z + pz * l, 4);
                if (i % 6 == 3 && i <= len) arch(x, z, px, pz);
            }
        }

        void arch(int x, int z, int px, int pz) {
            Direction.Axis lateral = px != 0 ? Direction.Axis.X : Direction.Axis.Z;
            for (int l = -2; l <= 2; l++) {
                int bx = x + px * l, bz = z + pz * l;
                if (Math.abs(l) == 2) {
                    column(bx, bz, 4);
                    for (int y = 1; y <= 3; y++) d(bx, y, bz, log(Direction.Axis.Y));
                }
                d(bx, 4, bz, log(lateral));
            }
            if (r.nextFloat() < 0.75f) d(x, 3, z, lantern(true)); // some have burned out
            if (r.nextInt(6) == 0) d(x + px, 3, z + pz, st(Blocks.COBWEB));
        }

        // ---- town square ----
        void hub(int cx, int cz) {
            for (int dx = -6; dx <= 6; dx++)
                for (int dz = -6; dz <= 6; dz++) {
                    int dd = dx * dx + dz * dz;
                    if (dd > 32) continue;
                    column(cx + dx, cz + dz, 7);
                    if (dd <= 6) d(cx + dx, 0, cz + dz, st(pal.alt()));
                }
            for (int sx = -1; sx <= 1; sx += 2)
                for (int sz = -1; sz <= 1; sz += 2)
                    for (int y = 1; y <= 7; y++)
                        d(cx + 4 * sx, y, cz + 4 * sz, y == 3 ? st(Blocks.SHROOMLIGHT) : log(Direction.Axis.Y));
            d(cx, 7, cz, st(Blocks.BELL).with(BellBlock.ATTACHMENT, Attachment.CEILING).with(BellBlock.FACING, Direction.NORTH));
            d(cx + 2, 7, cz, lantern(true)); d(cx - 2, 7, cz, lantern(true));
            d(cx, 7, cz + 2, lantern(true)); d(cx, 7, cz - 2, lantern(true));
        }

        // ---- themed rooms ----
        void room(Room rm) {
            int cx = rm.x(), cz = rm.z();
            for (int dx = -4; dx <= 4; dx++)
                for (int dz = -4; dz <= 4; dz++) {
                    if (Math.abs(dx) == 4 && Math.abs(dz) == 4) continue;
                    column(cx + dx, cz + dz, 6);
                }
            for (int sx = -1; sx <= 1; sx += 2)
                for (int sz = -1; sz <= 1; sz += 2)
                    d(cx + 2 * sx, 6, cz + 2 * sz, lantern(true));
            dress(rm.role(), cx, cz);
        }

        void dress(Role role, int cx, int cz) {
            final int[][] Q = {{1, 1}, {-1, 1}, {1, -1}, {-1, -1}};
            final Block[] goods = {Blocks.MELON, Blocks.PUMPKIN, Blocks.HAY_BLOCK};
            final Block[] wool = {Blocks.RED_WOOL, Blocks.YELLOW_WOOL, Blocks.ORANGE_WOOL, Blocks.WHITE_WOOL};
            final Block[] flora = {Blocks.FERN, Blocks.DANDELION, Blocks.BLUE_ORCHID, Blocks.LILY_OF_THE_VALLEY};

            // room-wide touches (the central cross stays free so you can always walk through)
            switch (role) {
                case FARMER -> {
                    for (int dx = -3; dx <= 3; dx++)
                        for (int dz = -3; dz <= 3; dz++) {
                            if (r.nextFloat() < 0.55f) d(cx + dx, 0, cz + dz, st(r.nextBoolean() ? Blocks.MYCELIUM : Blocks.PODZOL));
                            if (Math.abs(dx) >= 2 && Math.abs(dz) >= 2 && r.nextFloat() < 0.25f)
                                d(cx + dx, 1, cz + dz, st(r.nextBoolean() ? Blocks.RED_MUSHROOM : Blocks.BROWN_MUSHROOM));
                        }
                }
                case HERBALIST -> {
                    for (int dx = -3; dx <= 3; dx++)
                        for (int dz = -3; dz <= 3; dz++) {
                            if (r.nextFloat() < 0.7f) d(cx + dx, 0, cz + dz, st(Blocks.MOSS_BLOCK));
                            if (Math.abs(dx) >= 2 && Math.abs(dz) >= 2 && r.nextFloat() < 0.3f)
                                d(cx + dx, 1, cz + dz, st(flora[r.nextInt(flora.length)]));
                        }
                    for (int i = 0; i < 8; i++)
                        d(cx + r.nextBetween(-3, 3), 6, cz + r.nextBetween(-3, 3), st(Blocks.SPORE_BLOSSOM));
                }
                case LAMPLIGHTER -> {
                    for (int i = 0; i < 14; i++) {
                        int x = cx + r.nextBetween(-3, 3), z = cz + r.nextBetween(-3, 3);
                        d(x, 6, z, st(Blocks.CHAIN)); d(x, 5, z, st(Blocks.CHAIN)); d(x, 4, z, lantern(true));
                    }
                }
                default -> {}
            }

            for (int k = 0; k < 4; k++) {
                int sx = Q[k][0], sz = Q[k][1];
                int bx = cx + 3 * sx, bz = cz + 3 * sz;   // quadrant anchor
                int ox = bx - sx, oz = bz;                // neighbour toward the middle (x)
                int qx = bx, qz = bz - sz;                // neighbour toward the middle (z)
                Direction face = sx > 0 ? Direction.WEST : Direction.EAST;
                switch (role) {
                    case MERCHANT -> {
                        d(bx, 1, bz, st(Blocks.BARREL).with(BarrelBlock.FACING, Direction.UP));
                        d(bx, 2, bz, lantern(false));
                        d(ox, 1, oz, st(Blocks.SPRUCE_SLAB)); d(ox, 2, oz, st(goods[k % 3]));
                        d(qx, 1, qz, st(Blocks.SPRUCE_SLAB)); d(qx, 2, qz, st(goods[(k + 1) % 3]));
                        for (int ax = 2; ax <= 4; ax++)       // striped awning
                            for (int az = 2; az <= 4; az++)
                                if (!(ax == 4 && az == 4)) d(cx + sx * ax, 5, cz + sz * az, st(wool[k]));
                    }
                    case SMITH -> {
                        switch (k) {
                            case 0 -> { d(bx, 1, bz, st(Blocks.BLAST_FURNACE).with(Properties.HORIZONTAL_FACING, face).with(Properties.LIT, true)); d(ox, 1, oz, st(Blocks.LAVA_CAULDRON)); }
                            case 1 -> { d(bx, 1, bz, st(Blocks.ANVIL).with(Properties.HORIZONTAL_FACING, face)); d(ox, 1, oz, st(Blocks.GRINDSTONE)); }
                            case 2 -> { d(bx, 1, bz, st(Blocks.SMITHING_TABLE)); d(ox, 1, oz, st(Blocks.BARREL).with(BarrelBlock.FACING, Direction.UP)); }
                            default -> { d(bx, 1, bz, st(Blocks.COAL_BLOCK)); d(bx, 2, bz, st(Blocks.COAL_BLOCK)); d(ox, 1, oz, st(Blocks.COAL_BLOCK)); }
                        }
                    }
                    case FARMER -> {
                        d(bx, 1, bz, st(Blocks.MUSHROOM_STEM)); d(bx, 2, bz, st(Blocks.MUSHROOM_STEM));
                        d(bx, 3, bz, st(Blocks.SHROOMLIGHT));
                        Block cap = (k % 2 == 0) ? Blocks.RED_MUSHROOM_BLOCK : Blocks.BROWN_MUSHROOM_BLOCK;
                        for (int ax = -1; ax <= 1; ax++)
                            for (int az = -1; az <= 1; az++) d(bx + ax, 4, bz + az, st(cap));
                    }
                    case LAMPLIGHTER -> {
                        switch (k) {
                            case 0 -> { d(bx, 1, bz, st(Blocks.CRAFTING_TABLE)); d(ox, 1, oz, st(Blocks.BARREL).with(BarrelBlock.FACING, Direction.UP)); }
                            case 1 -> { d(bx, 1, bz, st(Blocks.BIRCH_SLAB)); d(bx, 2, bz, lantern(false)); d(ox, 1, oz, st(Blocks.BIRCH_SLAB)); d(ox, 2, oz, lantern(false)); }
                            case 2 -> { d(bx, 1, bz, st(Blocks.CAMPFIRE).with(CampfireBlock.LIT, false)); d(ox, 1, oz, st(Blocks.CAULDRON)); }
                            default -> { d(bx, 1, bz, st(Blocks.GLOWSTONE)); d(ox, 1, oz, st(Blocks.GLOWSTONE)); d(bx, 2, bz, st(Blocks.GLOWSTONE)); }
                        }
                    }
                    case LIBRARIAN -> {
                        if (k == 0) {
                            d(bx, 1, bz, st(Blocks.LECTERN).with(LecternBlock.FACING, face));
                            d(ox, 1, oz, st(Blocks.ENCHANTING_TABLE));
                            d(qx, 1, qz, st(Blocks.CANDLE).with(CandleBlock.LIT, true));
                        } else {
                            for (int y = 1; y <= 3; y++) {
                                d(bx, y, bz, st(Blocks.BOOKSHELF));
                                d(ox, y, oz, st(Blocks.BOOKSHELF));
                                d(qx, y, qz, st(Blocks.BOOKSHELF));
                            }
                            d(bx, 4, bz, st(Blocks.CANDLE).with(CandleBlock.LIT, true));
                        }
                    }
                    case HERBALIST -> {
                        switch (k) {
                            case 0 -> { d(bx, 1, bz, st(Blocks.BREWING_STAND)); d(ox, 1, oz, st(Blocks.CAULDRON)); }
                            case 1 -> { d(bx, 1, bz, st(Blocks.FLOWERING_AZALEA)); d(ox, 1, oz, st(Blocks.AZALEA)); }
                            case 2 -> { for (int[] p : new int[][]{{bx, bz}, {ox, oz}, {qx, qz}}) d(p[0], 1, p[1], st(Blocks.CANDLE).with(CandleBlock.LIT, true)); }
                            default -> { d(bx, 1, bz, st(Blocks.POTTED_FERN)); d(ox, 1, oz, st(Blocks.POTTED_FERN)); }
                        }
                    }
                    default -> {}
                }
            }
        }

        // ---- the sealed chamber: the plug is indistinguishable from the tunnel wall ----
        void secret(Room rm) {
            int cx = rm.x(), cz = rm.z(), dx = rm.dx(), dz = rm.dz();
            for (int x = -2; x <= 2; x++)
                for (int z = -2; z <= 2; z++) column(cx + x, cz + z, 4);

            int px = dz != 0 ? 1 : 0, pz = dx != 0 ? 1 : 0;
            int plugX = cx - dx * 3, plugZ = cz - dz * 3;
            for (int l = -1; l <= 1; l++)
                for (int y = 1; y <= 4; y++)
                    d(plugX + px * l, y, plugZ + pz * l, st(r.nextFloat() < 0.7f ? pal.wall() : pal.alt2()));

            chestPos = new BlockPos(cx + dx * 2, fy + 1, cz + dz * 2);
            Direction face = dir(-dx, -dz);
            d(chestPos.getX(), 1, chestPos.getZ(), st(Blocks.CHEST).with(ChestBlock.FACING, face));
            d(cx + dx * 2 + px, 1, cz + dz * 2 + pz, st(Blocks.CANDLE).with(CandleBlock.LIT, true));
            d(cx + dx * 2 - px, 1, cz + dz * 2 - pz, st(Blocks.BONE_BLOCK));
            for (int sx = -2; sx <= 2; sx += 4)
                for (int sz = -2; sz <= 2; sz += 4) d(cx + sx, 4, cz + sz, st(Blocks.COBWEB));
            d(cx, 4, cz, lantern(true));
        }

        // ---- hatch: spruce trapdoor in the ground over a ladder shaft ----
        void shaft(BlockPos hatch, int legDz) {
            Direction facing = legDz > 0 ? Direction.SOUTH : Direction.NORTH;
            for (int y = fy + 1; y <= hatch.getY() - 1; y++) {
                in.add(BlockPos.asLong(hatch.getX(), y, hatch.getZ()));
                decor.put(BlockPos.asLong(hatch.getX(), y, hatch.getZ()), st(Blocks.LADDER).with(LadderBlock.FACING, facing));
                shaftWalls.add(new BlockPos(hatch.getX(), y, hatch.getZ()).offset(facing.getOpposite()));
            }
            decor.put(hatch.asLong(), st(Blocks.SPRUCE_TRAPDOOR).with(TrapdoorBlock.HALF, BlockHalf.BOTTOM).with(TrapdoorBlock.OPEN, false));
        }

        // ---- write everything to the world ----
        void apply() {
            for (long k : in) w.setBlockState(BlockPos.fromLong(k), Blocks.AIR.getDefaultState(), FLAGS);
            for (long k : floor)
                w.setBlockState(BlockPos.fromLong(k), st(r.nextInt(4) == 0 ? pal.floorAlt() : pal.floor()), FLAGS);

            // line the rock: seal anything open or watery, and ruin-ify some of the solid rock
            Set<Long> done = new HashSet<>();
            for (long k : in) {
                BlockPos p = BlockPos.fromLong(k);
                for (Direction dir : Direction.values()) seal(p.offset(dir), done);
            }
            for (long k : floor) seal(BlockPos.fromLong(k).down(), done);

            for (Map.Entry<Long, BlockState> e : decor.entrySet())
                w.setBlockState(BlockPos.fromLong(e.getKey()), e.getValue(), FLAGS);
            for (BlockPos p : shaftWalls)
                if (!in.contains(p.asLong())) w.setBlockState(p, st(pal.wall()), FLAGS);
        }

        void seal(BlockPos p, Set<Long> done) {
            long pk = p.asLong();
            if (in.contains(pk) || floor.contains(pk) || !done.add(pk)) return;
            BlockState s = w.getBlockState(p);
            boolean weak = !s.isSolidBlock(w, p) || !s.getFluidState().isEmpty();
            if (weak || r.nextFloat() < 0.45f) w.setBlockState(p, st(wallBlock()), FLAGS);
        }

        void fillSecretChest() {
            if (chestPos == null || !(w.getBlockEntity(chestPos) instanceof ChestBlockEntity chest)) return;
            String[] lore = {
                "...the Lamplighter's debt is still unpaid.",
                "...I sealed it from the inside. Sorry.",
                "...Mayor swears the bell rang by itself.",
                "...we hid the good stuff where nobody would knock."};
            ItemStack note = new ItemStack(Items.PAPER);
            note.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Torn Note").formatted(Formatting.GOLD));
            note.set(DataComponentTypes.LORE, new LoreComponent(List.of(Text.literal(lore[r.nextInt(lore.length)]).formatted(Formatting.GRAY))));
            chest.setStack(0, note);
            chest.setStack(1, new ItemStack(Items.EMERALD, 8 + r.nextInt(12)));
            chest.setStack(2, new ItemStack(Items.DIAMOND, 1 + r.nextInt(3)));
            LootableContainerBlockEntity.setLootTable(w, r, chestPos, LootTables.ABANDONED_MINESHAFT_CHEST);
        }
    }
}
