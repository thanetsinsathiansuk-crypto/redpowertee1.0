package com.whiteglass.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** POSITION_COLOR quad helpers. */
final class Draw {
    static void quad(VertexConsumer c, Matrix4f m, Vec3 a, Vec3 b, Vec3 d, Vec3 e, int argb) {
        vertex(c, m, a, argb);
        vertex(c, m, b, argb);
        vertex(c, m, d, argb);
        vertex(c, m, e, argb);
    }

    static void tri(VertexConsumer c, Matrix4f m, Vec3 a, Vec3 b, Vec3 d, int argb) {
        quad(c, m, a, b, d, d, argb);
    }

    private static void vertex(VertexConsumer c, Matrix4f m, Vec3 v, int argb) {
        c.addVertex(m, (float) v.x, (float) v.y, (float) v.z)
                .setColor((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, (argb >>> 24) & 255);
    }

    static int white(float alpha) {
        return (Math.max(0, Math.min(255, (int) (alpha * 255))) << 24) | 0xF4FBFF;
    }
}
