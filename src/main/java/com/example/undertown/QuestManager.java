package com.example.undertown;

import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.village.TradeOffer;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/** Handles right-clicking an Undertown resident: quests, shops, hints, and applying upgrades. */
public final class QuestManager {
    public static final String TAG = "undertown_resident";
    private static final Map<UUID, Long> RESTOCK = new HashMap<>();

    private QuestManager() {}

    public static ActionResult onUse(PlayerEntity player, World world, Hand hand, Entity entity, @Nullable EntityHitResult hit) {
        if (!(entity instanceof VillagerEntity v) || !v.getCommandTags().contains(TAG)) return ActionResult.PASS;
        if (world.isClient || !(player instanceof ServerPlayerEntity sp) || !(world instanceof ServerWorld sw)) return ActionResult.PASS;
        if (hand != Hand.MAIN_HAND) return ActionResult.SUCCESS;

        Role role = null;
        long key = 0;
        for (String t : v.getCommandTags()) {
            if (t.startsWith("ut_r:")) role = Role.valueOf(t.substring(5));
            else if (t.startsWith("ut_v:")) key = Long.parseLong(t.substring(5));
        }
        UndertownState state = UndertownState.get(sw);
        UndertownState.Village vil = state.villages.get(key);
        if (role == null || vil == null) return ActionResult.PASS;

        if (sp.isSneaking()) { say(sp, v, role.idle[sw.random.nextInt(role.idle.length)]); return ActionResult.SUCCESS; }

        switch (role) {
            case MAYOR -> mayor(sw, sp, v, vil, state);
            case MERCHANT -> shop(sw, sp, v);
            default -> {
                if (vil.done.contains(role.name())) shop(sw, sp, v);
                else quest(sw, sp, v, vil, state, role);
            }
        }
        return ActionResult.SUCCESS;
    }

    private static void say(ServerPlayerEntity p, VillagerEntity v, String line) {
        p.sendMessage(Text.empty()
            .append(v.getName().copy().formatted(Formatting.GOLD))
            .append(Text.literal(": " + line).formatted(Formatting.WHITE)), false);
    }

    private static void shop(ServerWorld sw, ServerPlayerEntity p, VillagerEntity v) {
        long day = sw.getTimeOfDay() / 24000L;
        Long last = RESTOCK.get(v.getUuid());
        if (last == null || last != day) {
            for (TradeOffer o : v.getOffers()) o.resetUses();
            RESTOCK.put(v.getUuid(), day);
        }
        v.setCustomer(p);
        v.sendOffers(p, v.getDisplayName(), 3);
    }

    private static int count(ServerPlayerEntity p, Role role) {
        int n = 0;
        for (int i = 0; i < p.getInventory().size(); i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (s.isOf(role.item)) n += s.getCount();
        }
        return n;
    }

    private static void take(ServerPlayerEntity p, Role role) {
        int left = role.count;
        for (int i = 0; i < p.getInventory().size() && left > 0; i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (!s.isOf(role.item)) continue;
            int t = Math.min(left, s.getCount());
            s.decrement(t);
            left -= t;
        }
    }

    private static void quest(ServerWorld sw, ServerPlayerEntity p, VillagerEntity v,
                              UndertownState.Village vil, UndertownState state, Role role) {
        int have = count(p, role);
        if (have < role.count) {
            say(p, v, String.format(role.pitch, role.count, role.item.getName().getString()));
            p.sendMessage(Text.literal("  (you have " + have + "/" + role.count + ")").formatted(Formatting.GRAY), false);
            return;
        }
        take(p, role);
        vil.done.add(role.name());
        vil.upgrades.add(role.upgrade.name());
        state.markDirty();
        applyNow(sw, role.upgrade, vil.center, sw.random);

        say(p, v, role.thanks);
        p.getInventory().offerOrDrop(new ItemStack(Items.EMERALD, 6 + sw.random.nextInt(7)));
        p.sendMessage(Text.literal("Village upgrade unlocked: " + role.upgrade.title).formatted(Formatting.GREEN, Formatting.BOLD), false);
        p.sendMessage(Text.literal(role.upgrade.blurb).formatted(Formatting.GREEN), false);
        p.sendMessage(Text.literal("Undertown Restored: " + role.upgrade.title).formatted(Formatting.GREEN), true);
        sw.playSound(null, v.getBlockPos(), SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.NEUTRAL, 1f, 1f);
        sw.spawnParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getY() + 1.2, v.getZ(), 30, 0.5, 0.6, 0.5, 0.0);
        shopHint(p);
    }

    private static void shopHint(ServerPlayerEntity p) {
        p.sendMessage(Text.literal("They'll trade with you now. Right-click again. Sneak + click for gossip.").formatted(Formatting.GRAY), false);
    }

    private static void mayor(ServerWorld sw, ServerPlayerEntity p, VillagerEntity v,
                              UndertownState.Village vil, UndertownState state) {
        long total = vil.roles.stream().filter(r -> Role.valueOf(r).upgrade != null).count();
        int done = vil.done.size();

        if (done >= total && !vil.mayorGift) {
            vil.mayorGift = true;
            state.markDirty();
            say(p, v, "Every light is lit, every forge is roaring. The Undertown is whole again. Take this, with our thanks.");
            p.getInventory().offerOrDrop(new ItemStack(Items.EMERALD, 24));
            p.getInventory().offerOrDrop(new ItemStack(Items.TOTEM_OF_UNDYING));
            sw.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, v.getX(), v.getY() + 1, v.getZ(), 40, 0.6, 0.8, 0.6, 0.2);
            return;
        }
        if (done >= total) { say(p, v, "The Undertown thrives, friend. Visit anytime. Mind the hatch."); return; }

        say(p, v, "We're " + done + " of " + total + " rooms back on our feet. Help the rest and your village above will feel it.");
        if (!vil.upgrades.isEmpty()) {
            StringBuilder sb = new StringBuilder("Already granted: ");
            for (String u : vil.upgrades) sb.append(Upgrade.valueOf(u).title).append(", ");
            p.sendMessage(Text.literal(sb.substring(0, sb.length() - 2)).formatted(Formatting.GRAY), false);
        }
        if (done >= 1) {
            double ang = Math.toDegrees(Math.atan2(vil.secret.getZ() - vil.center.getZ(), vil.secret.getX() - vil.center.getX()));
            String[] names = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
            int idx = ((int) Math.round(ang / 45.0) % 8 + 8) % 8;
            say(p, v, "Between us... one of the old tunnels ends in a wall that sounds hollow. Somewhere to the " + names[idx] + ". Bring a pickaxe.");
        }
    }

    // ---- one-time effects when an upgrade unlocks (passive ones run from the server tick) ----
    static void applyNow(ServerWorld w, Upgrade u, BlockPos center, Random rnd) {
        switch (u) {
            case IRON_WATCH -> {
                for (int i = 0; i < 2; i++) {
                    for (int attempt = 0; attempt < 12; attempt++) {
                        int x = center.getX() + rnd.nextBetween(-12, 12), z = center.getZ() + rnd.nextBetween(-12, 12);
                        if (w.getChunkManager().getWorldChunk(x >> 4, z >> 4) == null) continue;
                        int top = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
                        BlockPos pos = new BlockPos(x, top, z);
                        if (!w.getBlockState(pos.down()).isSolid() || !w.getBlockState(pos).isAir()) continue;
                        IronGolemEntity g = EntityType.IRON_GOLEM.create(w);
                        if (g == null) break;
                        g.refreshPositionAndAngles(x + 0.5, top, z + 0.5, rnd.nextFloat() * 360f, 0f);
                        g.setPersistent();
                        g.setCustomName(Text.literal("Undertown Watchman"));
                        w.spawnEntity(g);
                        break;
                    }
                }
            }
            case LIT_STREETS -> {
                List<BlockPos> placed = new ArrayList<>();
                for (int i = 0; i < 900 && placed.size() < 40; i++) {
                    int x = center.getX() + rnd.nextBetween(-40, 40), z = center.getZ() + rnd.nextBetween(-40, 40);
                    if (w.getChunkManager().getWorldChunk(x >> 4, z >> 4) == null) continue;
                    int top = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
                    BlockPos g = new BlockPos(x, top - 1, z);
                    if (!w.getBlockState(g).isOf(Blocks.DIRT_PATH)) continue;
                    if (!w.getBlockState(g.up()).isReplaceable() || !w.getBlockState(g.up(2)).isReplaceable()) continue;
                    boolean close = false;
                    for (BlockPos o : placed) if (o.getSquaredDistance(g) < 36) { close = true; break; }
                    if (close) continue;
                    w.setBlockState(g.up(), Blocks.OAK_FENCE.getDefaultState());
                    w.setBlockState(g.up(2), Blocks.LANTERN.getDefaultState());
                    placed.add(g);
                }
            }
            default -> {}
        }
    }
}
