package com.whiteglass.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** The 3D Glass Blade, built from translucent quads. Y axis runs from pommel to tip. */
public class GlassBladeRenderer extends BlockEntityWithoutLevelRenderer {
    GlassBladeRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    private static Vec3 v(double x, double y, double z) {
        return new Vec3(x, y, z);
    }

    private static void box(VertexConsumer c, Matrix4f m, double x, double y0, double y1, double z, int color) {
        Vec3 a = v(-x, y0, -z), b = v(x, y0, -z), d = v(x, y0, z), e = v(-x, y0, z);
        Vec3 f = v(-x, y1, -z), g = v(x, y1, -z), h = v(x, y1, z), i = v(-x, y1, z);
        Draw.quad(c, m, a, b, g, f, color);
        Draw.quad(c, m, e, d, h, i, color);
        Draw.quad(c, m, a, e, i, f, color);
        Draw.quad(c, m, b, d, h, g, color);
        Draw.quad(c, m, f, g, h, i, color);
        Draw.quad(c, m, a, b, d, e, color);
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                             int light, int overlay) {
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        Matrix4f m = pose.last().pose();
        VertexConsumer c = buffers.getBuffer(RenderType.debugQuads());

        // long grip, no crossguard, with pommel
        box(c, m, 0.035, -0.36, 0.30, 0.035, 0xA0DDEAF2);
        box(c, m, 0.05, -0.42, -0.36, 0.05, 0xD0F4FBFF);

        // straight double-edged blade: diamond cross-section with a sharp tip
        double w = 0.085, t = 0.035, y0 = 0.30, y1 = 2.55, tip = 2.90;
        Vec3[] base = {v(-w, y0, 0), v(0, y0, t), v(w, y0, 0), v(0, y0, -t)};
        Vec3[] top = {v(-w, y1, 0), v(0, y1, t), v(w, y1, 0), v(0, y1, -t)};
        int[] shades = {0x90E8F6FF, 0x70FFFFFF, 0x90D8ECFA, 0x70F4FBFF};
        for (int i = 0; i < 4; i++) {
            int n = (i + 1) % 4;
            Draw.quad(c, m, base[i], base[n], top[n], top[i], shades[i]);
            Draw.tri(c, m, top[i], top[n], v(0, tip, 0), shades[i]);
        }

        // fractured wing-like shards at the base
        for (int side = -1; side <= 1; side += 2) {
            Draw.tri(c, m, v(side * 0.07, 0.30, 0), v(side * 0.42, 0.62, 0.01), v(side * 0.12, 0.48, 0), 0x80EAF7FF);
            Draw.tri(c, m, v(side * 0.10, 0.44, 0), v(side * 0.34, 0.95, -0.01), v(side * 0.11, 0.66, 0), 0x68FFFFFF);
            Draw.tri(c, m, v(side * 0.09, 0.27, 0), v(side * 0.30, 0.20, 0), v(side * 0.17, 0.37, 0.01), 0x70DDF0FF);
        }

        // crimson orb inside the grip
        VertexConsumer glow = buffers.getBuffer(RenderType.lightning());
        for (double r : new double[]{0.02, 0.034, 0.05}) {
            Vec3 up = v(0, 0.12 + r * 1.4, 0), down = v(0, 0.12 - r * 1.4, 0);
            Vec3[] ring = {v(r, 0.12, 0), v(0, 0.12, r), v(-r, 0.12, 0), v(0, 0.12, -r)};
            for (int i = 0; i < 4; i++) {
                Draw.tri(glow, m, ring[i], ring[(i + 1) % 4], up, 0x90FF1030);
                Draw.tri(glow, m, ring[(i + 1) % 4], ring[i], down, 0x90FF1030);
            }
        }
        pose.popPose();
    }
}
