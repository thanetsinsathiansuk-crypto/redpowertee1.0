package com.whiteglass.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.whiteglass.GlassMod;
import com.whiteglass.Network;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import com.mojang.math.Axis;

@Mod(value = GlassMod.ID, dist = Dist.CLIENT)
public class ClientMod {
    private static final String CATEGORY = "key.categories.whiteglass";
    private static final KeyMapping DIMENSION = key("dimension", GLFW.GLFW_KEY_J);
    private static final KeyMapping IMPALE = key("impale", GLFW.GLFW_KEY_R);
    private static final KeyMapping DASH = key("dash", GLFW.GLFW_KEY_LEFT_CONTROL);
    private static int lastFlags;

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.whiteglass." + name, InputConstants.Type.KEYSYM, code, CATEGORY);
    }

    public ClientMod(IEventBus bus) {
        bus.addListener((RegisterKeyMappingsEvent e) -> {
            e.register(DIMENSION);
            e.register(IMPALE);
            e.register(DASH);
        });
        bus.addListener(ClientMod::extensions);
        NeoForge.EVENT_BUS.addListener(ClientMod::tick);
        NeoForge.EVENT_BUS.addListener(ClientHooks::screenOpening);
        NeoForge.EVENT_BUS.addListener((InputEvent.InteractionKeyMappingTriggered e) -> {
            if (holdingWhiteBlade() && (e.isAttack() || e.isUseItem())) {
                e.setSwingHand(false);
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderGuiLayerEvent.Pre e) -> {
            if (ClientHooks.selfWhite() && e.getName().equals(VanillaGuiLayers.PLAYER_HEALTH)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Post e) -> ClientHooks.hud(e.getGuiGraphics()));
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
                ClientFx.render(e.getPoseStack(), e.getCamera().getPosition(), e.getPartialTick().getGameTimeDeltaPartialTick(false));
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderPlayerEvent.Pre e) -> {
            int pose = ClientHooks.poseOf(e.getEntity().getId());
            PoseStack stack = e.getPoseStack();
            stack.pushPose();
            if ((pose & Network.P_DASH) != 0) {
                float yaw = e.getEntity().getViewYRot(e.getPartialTick());
                stack.translate(0, 0.9, 0);
                stack.mulPose(Axis.YP.rotationDegrees(-yaw));
                stack.mulPose(Axis.XP.rotationDegrees(90 + e.getEntity().getViewXRot(e.getPartialTick())));
                stack.mulPose(Axis.YP.rotationDegrees(yaw));
                stack.translate(0, -0.9, 0);
            } else if ((pose & Network.P_GUARD) != 0 && (pose & Network.P_REAR) != 0) {
                stack.mulPose(Axis.YP.rotationDegrees((e.getEntity().tickCount + e.getPartialTick()) * 36));
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderPlayerEvent.Post e) -> e.getPoseStack().popPose());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            ClientHooks.reset();
            lastFlags = 0;
        });
    }

    private static boolean holdingWhiteBlade() {
        LocalPlayer p = Minecraft.getInstance().player;
        return p != null && ClientHooks.selfWhite() && p.getMainHandItem().is(GlassMod.GLASS_BLADE.get());
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        ClientHooks.tick();
        ClientFx.tick();
        while (DIMENSION.consumeClick()) {
            if (ClientHooks.selfWhite() && mc.screen == null) mc.setScreen(new DimensionScreen());
        }
        int flags = 0;
        if (mc.screen == null && holdingWhiteBlade()) {
            if (mc.options.keyAttack.isDown()) flags |= Network.ATTACK;
            if (mc.options.keyUse.isDown()) flags |= Network.GUARD;
            if (DASH.isDown()) flags |= Network.DASH;
            if (IMPALE.isDown()) flags |= Network.IMPALE;
        }
        if (flags != lastFlags) {
            lastFlags = flags;
            PacketDistributor.sendToServer(new Network.Input(flags));
        }
    }

    private static void extensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            private BlockEntityWithoutLevelRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) renderer = new GlassBladeRenderer();
                return renderer;
            }

            @Override
            public boolean applyForgeHandTransform(PoseStack stack, LocalPlayer player, HumanoidArm arm, ItemStack item,
                                                   float partialTick, float equip, float swing) {
                int pose = ClientHooks.poseOf(player.getId());
                if ((pose & (Network.P_SLASH | Network.P_IMPALE | Network.P_GUARD)) == 0) return false;
                int side = arm == HumanoidArm.RIGHT ? 1 : -1;
                if ((pose & Network.P_GUARD) != 0) {
                    stack.translate(side * 0.25, -0.35, -0.8);
                    float sweep = swing > 0 ? (float) Math.sin(swing * Math.PI) * 60 : 0;
                    stack.mulPose(Axis.ZP.rotationDegrees(side * (65 - sweep)));
                } else {
                    boolean two = (pose & Network.P_IMPALE) != 0;
                    stack.translate(side * (two ? 0.15 : 0.4), -0.35, -0.7);
                    stack.mulPose(Axis.XP.rotationDegrees(-78));
                }
                return true;
            }
        }, GlassMod.GLASS_BLADE.get());
    }
}
