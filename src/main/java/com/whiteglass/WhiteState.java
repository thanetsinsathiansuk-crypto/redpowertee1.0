package com.whiteglass;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.common.util.INBTSerializable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class WhiteState implements INBTSerializable<CompoundTag> {
    public static final int DURATION = 20 * 60 * 10;
    public static final int MAX_GUARD = 2000;

    // saved
    public boolean white;
    public boolean pending;
    public int ticksLeft;
    public int guard = MAX_GUARD;
    public String deathDim = "minecraft:overworld";
    public double deathX, deathY, deathZ;
    public float deathYaw, deathPitch;
    public ListTag stash = new ListTag();

    // runtime only
    public int flags, attackTicks, regenTicks;
    public float lastYaw, lastPitch, sweep;
    public long slashReady, thrustReady, impaleReady, dashReady, rearUntil, lastHitFx;
    public boolean dashing, impaling;
    public final Map<UUID, net.minecraft.world.phys.Vec3> impaled = new HashMap<>();
    public final Set<UUID> dashHit = new HashSet<>();

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("white", white);
        t.putBoolean("pending", pending);
        t.putInt("ticks", ticksLeft);
        t.putInt("guard", guard);
        t.putString("dim", deathDim);
        t.putDouble("x", deathX);
        t.putDouble("y", deathY);
        t.putDouble("z", deathZ);
        t.putFloat("yaw", deathYaw);
        t.putFloat("pitch", deathPitch);
        t.put("stash", stash.copy());
        return t;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag t) {
        white = t.getBoolean("white");
        pending = t.getBoolean("pending");
        ticksLeft = t.getInt("ticks");
        guard = t.getInt("guard");
        deathDim = t.getString("dim");
        deathX = t.getDouble("x");
        deathY = t.getDouble("y");
        deathZ = t.getDouble("z");
        deathYaw = t.getFloat("yaw");
        deathPitch = t.getFloat("pitch");
        stash = t.getList("stash", Tag.TAG_COMPOUND);
    }
}
