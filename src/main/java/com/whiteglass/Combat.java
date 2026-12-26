package com.whiteglass;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class Combat {
    private static final float DAMAGE = 500F;
    private static final int BLOCKS_PER_TICK = 5000;

    private record Job(ServerLevel level, BlockPos pos) {}
    private static final ArrayDeque<Job> CARVE = new ArrayDeque<>();
    private static final List<Wave> WAVES = new ArrayList<>();
    private static final Set<UUID> IMPALED = new HashSet<>();

    /** A travelling slash: advances over several ticks, damaging and carving as it goes. */
    private static final class Wave {
        final ServerPlayer owner;
        final ServerLevel level;
        final Vec3 origin, dir, side, up;
        final Set<UUID> hit = new HashSet<>();
        int step, explosions;

        Wave(ServerPlayer owner) {
            this.owner = owner;
            this.level = owner.serverLevel();
            this.origin = owner.getEyePosition();
            this.dir = owner.getLookAngle();
            Vec3 cross = dir.cross(new Vec3(0, 1, 0));
            this.side = cross.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : cross.normalize();
            this.up = side.cross(dir).normalize();
        }

        boolean tick() {
            double from = step * 25.0, to = from + 25.0;
            for (LivingEntity e : inCylinder(level, owner, origin.add(dir.scale(from)), dir, 25, 25)) {
                if (hit.add(e.getUUID())) {
                    hurt(owner, e);
                    if (explosions < 16) {
                        explosions++;
                        e.invulnerableTime = 0;
                        level.explode(owner, e.getX(), e.getY(0.5), e.getZ(), 3F, Level.ExplosionInteraction.NONE);
                    }
                }
            }
            for (double d = Math.max(3, from); d < to; d += 1) {
                for (int w = -25; w <= 25; w++) {
                    for (int h = -2; h <= 2; h++) {
                        Vec3 v = origin.add(dir.scale(d)).add(side.scale(w)).add(up.scale(h));
                        CARVE.add(new Job(level, BlockPos.containing(v)));
                    }
                }
            }
            for (int w = -18; w <= 18; w += 18) {
                Vec3 v = origin.add(dir.scale(to)).add(side.scale(w));
                BlockPos pos = BlockPos.containing(v);
                if (level.hasChunkAt(pos) && !level.getBlockState(pos).isAir()) {
                    level.explode(owner, v.x, v.y, v.z, 6F, Level.ExplosionInteraction.TNT);
                }
            }
            return ++step >= 8;
        }
    }

    static void clear() {
        CARVE.clear();
        WAVES.clear();
        IMPALED.clear();
    }

    static boolean isImpaled(UUID id) {
        return IMPALED.contains(id);
    }

    static void serverTick() {
        for (Iterator<Wave> it = WAVES.iterator(); it.hasNext();) {
            if (it.next().tick()) it.remove();
        }
        for (int i = 0; i < BLOCKS_PER_TICK && !CARVE.isEmpty(); i++) {
            Job job = CARVE.poll();
            if (!job.level().isInWorldBounds(job.pos()) || !job.level().hasChunkAt(job.pos())) continue;
            BlockState state = job.level().getBlockState(job.pos());
            if (state.isAir() || state.hasBlockEntity() || state.getDestroySpeed(job.level(), job.pos()) < 0) continue;
            job.level().setBlock(job.pos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static List<LivingEntity> inCylinder(ServerLevel level, Entity owner, Vec3 start, Vec3 dir, double length, double radius) {
        AABB box = new AABB(start, start.add(dir.scale(length))).inflate(radius);
        return level.getEntitiesOfClass(LivingEntity.class, box, e -> {
            if (e == owner || !e.isAlive() || e.isSpectator()) return false;
            Vec3 rel = e.getBoundingBox().getCenter().subtract(start);
            double along = rel.dot(dir);
            return along >= 0 && along <= length && rel.subtract(dir.scale(along)).length() <= radius;
        });
    }

    private static void hurt(ServerPlayer p, LivingEntity e) {
        e.invulnerableTime = 0;
        e.hurt(p.damageSources().playerAttack(p), DAMAGE);
    }

    static void playerTick(ServerPlayer p, WhiteState s) {
        long now = p.level().getGameTime();
        boolean holding = p.getMainHandItem().is(GlassMod.GLASS_BLADE.get());
        int flags = holding ? s.flags : 0;

        // left click: tap = thrust, hold and sweep = slash
        if ((flags & Network.ATTACK) != 0) {
            float yaw = p.getYRot(), pitch = p.getXRot();
            if (s.attackTicks++ == 0) {
                s.sweep = 0;
            } else {
                float dy = Mth.wrapDegrees(yaw - s.lastYaw), dp = pitch - s.lastPitch;
                s.sweep += dy;
                if (s.attackTicks >= 5 && Math.abs(dy) + Math.abs(dp) > 4) {
                    Network.fx(p, Network.FX_SLASH, p.getEyePosition(), p.getLookAngle(), (float) Math.atan2(dp, dy));
                }
            }
            s.lastYaw = yaw;
            s.lastPitch = pitch;
        } else if (s.attackTicks > 0) {
            if (s.attackTicks < 5) {
                if (now >= s.thrustReady) thrust(p, s, now);
            } else if (Math.abs(s.sweep) >= 30 && now >= s.slashReady) {
                s.slashReady = now + 20;
                WAVES.add(new Wave(p));
                Network.fx(p, Network.FX_BIG_SLASH, p.getEyePosition(), p.getLookAngle(), 0);
                p.level().playSound(null, p.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 2F, 0.6F);
            }
            s.attackTicks = 0;
        }

        dash(p, s, now, (flags & Network.DASH) != 0);
        impale(p, s, now, (flags & Network.IMPALE) != 0);
    }

    private static void thrust(ServerPlayer p, WhiteState s, long now) {
        s.thrustReady = now + 20;
        Vec3 eye = p.getEyePosition(), dir = p.getLookAngle();
        for (LivingEntity e : inCylinder(p.serverLevel(), p, eye, dir, 300, 50)) hurt(p, e);
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        Network.fx(p, Network.FX_THRUST, eye, dir, 0);
        p.level().playSound(null, p.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 2F, 1.6F);
    }

    private static void dash(ServerPlayer p, WhiteState s, long now, boolean held) {
        if (held && (s.dashing || now >= s.dashReady)) {
            if (!s.dashing) {
                s.dashing = true;
                s.dashHit.clear();
                Network.fx(p, Network.FX_BLAST, p.position().add(0, 1, 0), p.getLookAngle(), 0);
                p.level().playSound(null, p.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1F, 1.5F);
            }
            for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(4),
                    e -> e != p && e.isAlive())) {
                if (s.dashHit.add(e.getUUID())) {
                    e.hurt(p.damageSources().playerAttack(p), 20F);
                    e.knockback(2.0, p.getX() - e.getX(), p.getZ() - e.getZ());
                }
            }
            p.setDeltaMovement(p.getLookAngle().scale(2.5));
            p.hurtMarked = true;
            p.resetFallDistance();
        } else if (s.dashing) {
            s.dashing = false;
            s.dashReady = now + 20;
            p.setDeltaMovement(p.getLookAngle().scale(0.5));
            p.hurtMarked = true;
        }
    }

    private static void impale(ServerPlayer p, WhiteState s, long now, boolean held) {
        if (held && now >= s.impaleReady) {
            s.impaling = true;
            for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(3),
                    e -> e instanceof Mob && e.isAlive() && e.distanceTo(p) <= 3.5F)) {
                if (!s.impaled.containsKey(e.getUUID())
                        && e.position().subtract(p.position()).normalize().dot(p.getLookAngle()) > 0.3) {
                    s.impaled.put(e.getUUID(), e.position().subtract(p.position()));
                    IMPALED.add(e.getUUID());
                }
            }
            for (Map.Entry<UUID, Vec3> entry : s.impaled.entrySet()) {
                if (p.serverLevel().getEntity(entry.getKey()) instanceof Mob mob && mob.isAlive()) {
                    Vec3 to = p.position().add(entry.getValue());
                    mob.teleportTo(to.x, to.y, to.z);
                    mob.setDeltaMovement(Vec3.ZERO);
                    mob.getNavigation().stop();
                    mob.resetFallDistance();
                }
            }
        } else if (s.impaling) {
            s.impaling = false;
            if (!s.impaled.isEmpty()) {
                s.impaleReady = now + 400;
                beam(p);
            }
            IMPALED.removeAll(s.impaled.keySet());
            s.impaled.clear();
        }
    }

    private static void beam(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition(), dir = p.getLookAngle();
        HitResult hit = level.clip(new ClipContext(eye, eye.add(dir.scale(500)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        double length = hit.getLocation().distanceTo(eye);
        int explosions = 0;
        for (LivingEntity e : inCylinder(level, p, eye, dir, Math.max(length, 5), 12)) {
            hurt(p, e);
            if (explosions++ < 16) {
                e.invulnerableTime = 0;
                level.explode(p, e.getX(), e.getY(0.5), e.getZ(), 4F, Level.ExplosionInteraction.NONE);
            }
        }
        if (hit.getType() != HitResult.Type.MISS) {
            Vec3 at = hit.getLocation();
            level.explode(p, at.x, at.y, at.z, 16F, Level.ExplosionInteraction.TNT);
        }
        Network.fx(p, Network.FX_PULSE, eye, dir, 0);
        Network.fx(p, Network.FX_BEAM, eye, dir, (float) length);
        level.playSound(null, p.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.PLAYERS, 3F, 1F);
    }
}
