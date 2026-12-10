package com.example.undertown;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.CropBlock;
import net.minecraft.block.BlockState;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructureStart;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.gen.structure.Structure;

import java.util.Map;

import static net.minecraft.server.command.CommandManager.literal;

public class UndertownMod implements ModInitializer {
    public static final String ID = "undertown";

    @Override
    public void onInitialize() {
        UseEntityCallback.EVENT.register(QuestManager::onUse);
        ServerTickEvents.END_WORLD_TICK.register(UndertownMod::tick);
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, env) -> registerCommands(dispatcher));
    }

    // ---------------------------------------------------------------- tick
    private static void tick(ServerWorld world) {
        if (world.getRegistryKey() != World.OVERWORLD || world.getTime() % 100 != 0) return;
        UndertownState state = UndertownState.get(world);
        for (ServerPlayerEntity p : world.getPlayers()) scanVillages(world, state, p);
        passiveUpgrades(world, state);
    }

    /** Finds village structure starts in loaded chunks near each player and gives each an Undertown. */
    private static void scanVillages(ServerWorld world, UndertownState state, ServerPlayerEntity player) {
        Registry<Structure> reg = world.getRegistryManager().get(RegistryKeys.STRUCTURE);
        ChunkPos pc = player.getChunkPos();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                WorldChunk chunk = world.getChunkManager().getWorldChunk(pc.x + dx, pc.z + dz);
                if (chunk == null) continue;
                for (Map.Entry<Structure, StructureStart> e : chunk.getStructureStarts().entrySet()) {
                    Identifier id = reg.getId(e.getKey());
                    if (id == null || !id.getPath().contains("village")) continue;
                    StructureStart start = e.getValue();
                    if (!start.hasChildren()) continue;
                    long key = start.getPos().toLong();
                    if (state.villages.containsKey(key)) continue;
                    UndertownGenerator.generate(world, state, key, start.getBoundingBox());
                    return; // at most one village per player per pass keeps lag spikes small
                }
            }
        }
    }

    /** Continuous effects of upgrades: faster crops, Hero of the Village, regeneration. */
    private static void passiveUpgrades(ServerWorld world, UndertownState state) {
        for (UndertownState.Village v : state.villages.values()) {
            if (!v.generated || v.upgrades.isEmpty()) continue;

            if (v.upgrades.contains(Upgrade.BOUNTIFUL_HARVEST.name())) {
                Random rnd = world.random;
                for (int i = 0; i < 250; i++) {
                    int x = v.center.getX() + rnd.nextBetween(-36, 36), z = v.center.getZ() + rnd.nextBetween(-36, 36);
                    if (world.getChunkManager().getWorldChunk(x >> 4, z >> 4) == null) continue;
                    BlockPos pos = new BlockPos(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                    BlockState s = world.getBlockState(pos);
                    if (s.getBlock() instanceof CropBlock crop && !crop.isMature(s)) crop.applyGrowth(world, pos, s);
                }
            }

            boolean hero = v.upgrades.contains(Upgrade.FAIR_PRICES.name());
            boolean regen = v.upgrades.contains(Upgrade.HOSPICE.name());
            if (!hero && !regen) continue;
            for (ServerPlayerEntity p : world.getPlayers()) {
                if (p.squaredDistanceTo(v.center.getX() + 0.5, p.getY(), v.center.getZ() + 0.5) > 70 * 70) continue;
                if (hero) p.addStatusEffect(new StatusEffectInstance(StatusEffects.HERO_OF_THE_VILLAGE, 260, 0, true, false, true));
                if (regen) p.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 120, 0, true, false, true));
            }
        }
    }

    // ------------------------------------------------------------ commands
    private static void registerCommands(CommandDispatcher<ServerCommandSource> d) {
        d.register(literal("undertown").requires(s -> s.hasPermissionLevel(2))
            .then(literal("locate").executes(ctx -> {
                UndertownState.Village v = nearest(ctx.getSource());
                if (v == null) {
                    ctx.getSource().sendError(Text.literal("No Undertown generated yet. Walk near a village first."));
                    return 0;
                }
                ctx.getSource().sendFeedback(() -> Text.literal("Nearest Undertown hatch: "
                    + v.entrance.getX() + " " + v.entrance.getY() + " " + v.entrance.getZ()), false);
                return 1;
            }))
            .then(literal("tp").executes(ctx -> {
                UndertownState.Village v = nearest(ctx.getSource());
                if (v == null) {
                    ctx.getSource().sendError(Text.literal("No Undertown generated yet."));
                    return 0;
                }
                ServerPlayerEntity p = ctx.getSource().getPlayerOrThrow();
                p.requestTeleport(v.center.getX() + 0.5, v.hubY, v.center.getZ() + 3.5);
                return 1;
            })));
    }

    private static UndertownState.Village nearest(ServerCommandSource src) {
        UndertownState st = UndertownState.get(src.getWorld());
        UndertownState.Village best = null;
        double bd = Double.MAX_VALUE;
        for (UndertownState.Village v : st.villages.values()) {
            if (!v.generated) continue;
            double dd = v.center.getSquaredDistance(src.getPosition().x, src.getPosition().y, src.getPosition().z);
            if (dd < bd) { bd = dd; best = v; }
        }
        return best;
    }
}
