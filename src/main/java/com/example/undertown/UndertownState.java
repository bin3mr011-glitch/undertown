package com.example.undertown;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

import java.util.*;

/** Saved per-world: which villages have an Undertown, and how far each one has been restored. */
public class UndertownState extends PersistentState {

    public static class Village {
        public BlockPos center = BlockPos.ORIGIN;
        public BlockPos entrance = BlockPos.ORIGIN;
        public BlockPos secret = BlockPos.ORIGIN;
        public int hubY;
        public boolean generated;   // false = village had no valid hatch spot, skipped for good
        public boolean mayorGift;
        public final Set<String> roles = new LinkedHashSet<>();
        public final Set<String> done = new HashSet<>();
        public final Set<String> upgrades = new HashSet<>();
    }

    public static final PersistentState.Type<UndertownState> TYPE =
        new PersistentState.Type<>(UndertownState::new, UndertownState::fromNbt, null);

    public final Map<Long, Village> villages = new HashMap<>();

    public static UndertownState get(ServerWorld world) {
        return world.getServer().getOverworld().getPersistentStateManager().getOrCreate(TYPE, "undertown");
    }

    private static NbtList strings(Set<String> set) {
        NbtList l = new NbtList();
        for (String s : set) l.add(NbtString.of(s));
        return l;
    }

    private static void read(NbtCompound c, String key, Set<String> into) {
        NbtList l = c.getList(key, NbtElement.STRING_TYPE);
        for (int i = 0; i < l.size(); i++) into.add(l.getString(i));
    }

    public static UndertownState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        UndertownState s = new UndertownState();
        NbtList list = nbt.getList("villages", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound c = list.getCompound(i);
            Village v = new Village();
            v.center = BlockPos.fromLong(c.getLong("center"));
            v.entrance = BlockPos.fromLong(c.getLong("entrance"));
            v.secret = BlockPos.fromLong(c.getLong("secret"));
            v.hubY = c.getInt("hubY");
            v.generated = c.getBoolean("generated");
            v.mayorGift = c.getBoolean("gift");
            read(c, "roles", v.roles);
            read(c, "done", v.done);
            read(c, "upgrades", v.upgrades);
            s.villages.put(c.getLong("key"), v);
        }
        return s;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        NbtList list = new NbtList();
        for (Map.Entry<Long, Village> e : villages.entrySet()) {
            Village v = e.getValue();
            NbtCompound c = new NbtCompound();
            c.putLong("key", e.getKey());
            c.putLong("center", v.center.asLong());
            c.putLong("entrance", v.entrance.asLong());
            c.putLong("secret", v.secret.asLong());
            c.putInt("hubY", v.hubY);
            c.putBoolean("generated", v.generated);
            c.putBoolean("gift", v.mayorGift);
            c.put("roles", strings(v.roles));
            c.put("done", strings(v.done));
            c.put("upgrades", strings(v.upgrades));
            list.add(c);
        }
        nbt.put("villages", list);
        return nbt;
    }
}
