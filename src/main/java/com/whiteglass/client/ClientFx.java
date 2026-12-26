package com.whiteglass.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.whiteglass.Network;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** All world-space visual effects. */
final class ClientFx {
    private static final class Effect {
        final int kind, life;
        final Vec3 pos, dir;
        final float value;
        int age;

        Effect(int kind, Vec3 pos, Vec3 dir, float value, int life) {
            this.kind = kind;
            this.pos = pos;
            this.dir = dir;
            this.value = value;
            this.life = life;
        }
    }

    private static final int DOT = 100, TRAIL = 101, SHARD = 102;
    private static final List<Effect> EFFECTS = new ArrayList<>();
    private static final Random RANDOM = new Random();

    static void clear() {
        EFFECTS.clear();
    }

    private static Vec3 jitter(double s) {
        return new Vec3((RANDOM.nextDouble() - 0.5) * s, (RANDOM.nextDouble() - 0.5) * s, (RANDOM.nextDouble() - 0.5) * s);
    }

    static void add(Network.Fx fx) {
        switch (fx.kind()) {
            case Network.FX_SHARDS -> {
                for (int i = 0; i < (int) fx.value(); i++) {
                    EFFECTS.add(new Effect(SHARD, fx.pos().add(fx.dir().scale(0.7)), jitter(0.3), 0.18F, 18));
                }
            }
            case Network.FX_BLAST -> {
                EFFECTS.add(new Effect(Network.FX_THRUST, fx.pos(), fx.dir().scale(-1), 0.04F, 12));
                for (int i = 0; i < 40; i++) {
                    EFFECTS.add(new Effect(SHARD, fx.pos(), fx.dir().scale(-0.6).add(jitter(0.6)), 0.12F, 16));
                }
            }
            case Network.FX_DISSOLVE -> {
                for (int i = 0; i < 120; i++) {
                    EFFECTS.add(new Effect(SHARD, fx.pos().add(jitter(0.8)).add(0, 1, 0), jitter(0.15).add(0, 0.05, 0), 0.08F, 40));
                }
            }
            case Network.FX_SLASH -> EFFECTS.add(new Effect(fx.kind(), fx.pos(), fx.dir(), fx.value(), 8));
            case Network.FX_BIG_SLASH -> EFFECTS.add(new Effect(fx.kind(), fx.pos(), fx.dir(), fx.value(), 8));
            case Network.FX_THRUST -> EFFECTS.add(new Effect(fx.kind(), fx.pos(), fx.dir(), 1F, 100));
            case Network.FX_PULSE -> EFFECTS.add(new Effect(fx.kind(), fx.pos().add(fx.dir()), fx.dir(), 0, 12));
            case Network.FX_BEAM -> EFFECTS.add(new Effect(fx.kind(), fx.pos(), fx.dir(), fx.value(), 40));
            default -> { }
        }
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        EFFECTS.removeIf(e -> ++e.age >= e.life);
        if (mc.level == null) return;
        for (Player p : mc.level.players()) {
            if (!ClientHooks.STATES.containsKey(p.getId()) || !p.isAlive()) continue;
            boolean hidden = p == mc.player && mc.options.getCameraType().isFirstPerson();
            if (!hidden && p.tickCount % 3 == 0) {
                // anchored where spawned: they never follow the player
                EFFECTS.add(new Effect(DOT, p.position().add((RANDOM.nextDouble() - 0.5) * 0.9,
                        RANDOM.nextDouble() * 1.9, (RANDOM.nextDouble() - 0.5) * 0.9), Vec3.ZERO, 0.035F, 30));
            }
            if ((ClientHooks.poseOf(p.getId()) & Network.P_DASH) != 0) {
                Vec3 look = p.getLookAngle();
                Vec3 side = new Vec3(-look.z, 0, look.x).normalize().scale(0.8);
                for (int s = -1; s <= 1; s += 2) {
                    EFFECTS.add(new Effect(TRAIL, p.position().add(0, 0.9, 0).add(side.scale(s)), look, 2.5F, 8));
                }
            }
        }
    }

    static void render(PoseStack pose, Vec3 camera, float partial) {
        if (EFFECTS.isEmpty()) return;
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer c = buffers.getBuffer(RenderType.debugQuads());
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        Matrix4f m = pose.last().pose();
        for (Effect e : EFFECTS) draw(c, m, e, camera, e.age + partial);
        pose.popPose();
        buffers.endBatch(RenderType.debugQuads());
    }

    private static void draw(VertexConsumer c, Matrix4f m, Effect e, Vec3 camera, float age) {
        float t = Math.min(1F, age / e.life), alpha = 1F - t;
        Vec3 side = e.dir.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : side.normalize();
        Vec3 up = side.cross(e.dir).normalize();
        switch (e.kind) {
            case DOT -> {
                Vec3 to = camera.subtract(e.pos).normalize();
                Vec3 r = to.cross(new Vec3(0, 1, 0)).normalize().scale(e.value);
                Vec3 u = r.cross(to).normalize().scale(e.value);
                Draw.quad(c, m, e.pos.add(u), e.pos.add(r), e.pos.subtract(u), e.pos.subtract(r), Draw.white(alpha));
            }
            case SHARD -> {
                Vec3 p = e.pos.add(e.dir.scale(age)).add(0, -0.006 * age * age, 0);
                double s = e.value, a = age * 0.6;
                Draw.tri(c, m, p.add(Math.cos(a) * s, s, 0), p.add(-s, Math.sin(a) * s, s * 0.5),
                        p.add(0, -s, -s), Draw.white(alpha * 0.85F));
            }
            case TRAIL -> {
                Vec3 end = e.pos.subtract(e.dir.scale(e.value));
                Vec3 w = new Vec3(0, 0.03, 0);
                Draw.quad(c, m, e.pos.add(w), e.pos.subtract(w), end.subtract(w), end.add(w), Draw.white(alpha * 0.6F));
            }
            case Network.FX_SLASH -> {
                Vec3 across = side.scale(Math.cos(e.value)).add(up.scale(-Math.sin(e.value)));
                crescent(c, m, e.pos.add(e.dir.scale(2.5 + age * 0.3)), e.dir, across, 3.0, 0.45, alpha * 0.7F);
            }
            case Network.FX_BIG_SLASH ->
                    crescent(c, m, e.pos.add(e.dir.scale(t * 200)), e.dir, side, 25, 5, 0.75F);
            case Network.FX_THRUST -> {
                // value 1 = long thrust, otherwise a short rear blast
                float fast = Math.min(1F, age / 4F);
                if (e.value == 1F) {
                    for (int d = 20; d <= 300; d += 40) {
                        if (d <= fast * 300) ring(c, m, e.pos.add(e.dir.scale(d)), side, up,
                                8 + 42 * Math.min(1, age / 25F), 1.2, Draw.white(alpha * 0.55F));
                    }
                    beamQuad(c, m, e.pos.add(e.dir.scale(1)), e.pos.add(e.dir.scale(fast * 300)), side, up, 0.3 * alpha, Draw.white(alpha));
                } else {
                    ring(c, m, e.pos.add(e.dir.scale(age * 0.5)), side, up, 0.5 + age * 0.4, 0.3, Draw.white(alpha));
                }
            }
            case Network.FX_PULSE ->
                    ring(c, m, e.pos, side, up, 0.2 + age * 0.35, 0.18, ((int) (alpha * 255) << 24) | 0xFF1530);
            case Network.FX_BEAM -> {
                Vec3 start = e.pos.add(e.dir.scale(1.2)), end = e.pos.add(e.dir.scale(e.value));
                beamQuad(c, m, start, end, side, up, 0.8 * alpha, ((int) (alpha * 230) << 24) | 0xD00020);
                beamQuad(c, m, start, end, side, up, 2.0 + t * 8, Draw.white(alpha * 0.25F));
                for (int i = 1; i <= 8; i++) {
                    ring(c, m, e.pos.add(e.dir.scale(e.value * i / 8.0 * Math.min(1, age / 6F))), side, up,
                            2 + age * 0.8, 1.5, Draw.white(alpha * 0.6F));
                }
            }
            default -> { }
        }
    }

    private static void beamQuad(VertexConsumer c, Matrix4f m, Vec3 a, Vec3 b, Vec3 side, Vec3 up, double w, int color) {
        Vec3 s = side.scale(w), u = up.scale(w);
        Draw.quad(c, m, a.add(s), a.subtract(s), b.subtract(s), b.add(s), color);
        Draw.quad(c, m, a.add(u), a.subtract(u), b.subtract(u), b.add(u), color);
    }

    private static void ring(VertexConsumer c, Matrix4f m, Vec3 center, Vec3 side, Vec3 up, double radius, double width, int color) {
        for (int i = 0; i < 32; i++) {
            double a = i * Math.PI / 16, b = (i + 1) * Math.PI / 16;
            Vec3 p = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            Vec3 q = side.scale(Math.cos(b)).add(up.scale(Math.sin(b)));
            Draw.quad(c, m, center.add(p.scale(radius)), center.add(q.scale(radius)),
                    center.add(q.scale(radius + width)), center.add(p.scale(radius + width)), color);
        }
    }

    private static void crescent(VertexConsumer c, Matrix4f m, Vec3 center, Vec3 forward, Vec3 across,
                                 double half, double depth, float alpha) {
        for (int i = 0; i < 16; i++) {
            double a = -1 + i / 8.0, b = -1 + (i + 1) / 8.0;
            Vec3 p = center.add(across.scale(a * half)).subtract(forward.scale(a * a * depth));
            Vec3 q = center.add(across.scale(b * half)).subtract(forward.scale(b * b * depth));
            Draw.quad(c, m, p, q, q.subtract(forward.scale(depth * (1 - b * b))),
                    p.subtract(forward.scale(depth * (1 - a * a))), Draw.white(alpha));
        }
    }
}
