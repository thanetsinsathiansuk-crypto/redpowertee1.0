package com.whiteglass.client;

import com.whiteglass.Network;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.util.HashMap;
import java.util.Map;

public final class ClientHooks {
    static final Map<Integer, Network.Sync> STATES = new HashMap<>();
    private static DeathChoiceScreen death;
    private static boolean whiteDeath;
    private static int flash;

    public static void sync(Network.Sync s) {
        if (s.white()) STATES.put(s.entity(), s);
        else STATES.remove(s.entity());
    }

    public static void fx(Network.Fx fx) {
        ClientFx.add(fx);
    }

    public static void whiteDeath() {
        whiteDeath = true;
    }

    static boolean selfWhite() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && STATES.containsKey(mc.player.getId());
    }

    static int poseOf(int id) {
        Network.Sync s = STATES.get(id);
        return s == null ? 0 : s.pose();
    }

    static void reset() {
        STATES.clear();
        ClientFx.clear();
        death = null;
        whiteDeath = false;
        flash = 0;
    }

    static void screenOpening(ScreenEvent.Opening event) {
        if (!(event.getNewScreen() instanceof DeathScreen)) return;
        Minecraft mc = Minecraft.getInstance();
        if (death == null) {
            if (!whiteDeath && (mc.gameMode == null || mc.gameMode.getPlayerMode() != GameType.SURVIVAL)) return;
            boolean hardcore = mc.level != null && mc.level.getLevelData().isHardcore();
            death = new DeathChoiceScreen(hardcore, whiteDeath);
        }
        event.setNewScreen(death);
    }

    static void revived() {
        flash = 30;
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (flash > 0) flash--;
        if (death != null && mc.player != null && mc.player.isAlive()) {
            death = null;
            whiteDeath = false;
            if (mc.screen instanceof DeathChoiceScreen) mc.setScreen(null);
        }
    }

    static void hud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (flash > 0) g.fill(0, 0, g.guiWidth(), g.guiHeight(), (Math.min(255, flash * 9) << 24) | 0xFFFFFF);
        if (mc.player == null || mc.options.hideGui) return;
        Network.Sync s = STATES.get(mc.player.getId());
        if (s == null) return;
        String text = String.format("HP %d / %d    Guard %d    %d:%02d", (int) Math.ceil(mc.player.getHealth()),
                (int) mc.player.getMaxHealth(), s.guard(), s.ticks() / 1200, s.ticks() / 20 % 60);
        g.drawCenteredString(mc.font, text, g.guiWidth() / 2, g.guiHeight() - 62, 0xFFFFFFFF);
    }

    private static void set(ModelPart part, float x, float y, float z) {
        part.xRot = x;
        part.yRot = y;
        part.zRot = z;
    }

    /** Third-person arm poses, applied after vanilla animation. */
    public static void pose(PlayerModel<?> m, LivingEntity entity, float age) {
        int pose = poseOf(entity.getId());
        if ((pose & Network.P_DASH) != 0) {
            set(m.rightArm, 0.15F, 0, 0.15F);
            set(m.leftArm, 0.15F, 0, -0.15F);
            set(m.rightLeg, 0, 0, 0.05F);
            set(m.leftLeg, 0, 0, -0.05F);
        } else if ((pose & Network.P_IMPALE) != 0) {
            set(m.rightArm, -1.5F, -0.25F, 0);
            set(m.leftArm, -1.5F, 0.55F, 0);
        } else if ((pose & Network.P_GUARD) != 0) {
            float swing = (float) Math.sin(m.attackTime * Math.PI);
            if ((pose & Network.P_REAR) != 0) {
                set(m.rightArm, -3.0F, 0, 0.2F);
                set(m.leftArm, -3.0F, 0, -0.2F);
            } else if ((pose & Network.P_LOW) != 0) {
                set(m.rightArm, -1.3F, -0.5F, 0);
                set(m.leftArm, -1.2F, 0.8F, 0);
            } else {
                set(m.rightArm, -1.3F, -0.6F + swing * 1.4F, 0);
            }
        } else if ((pose & Network.P_SLASH) != 0) {
            set(m.rightArm, -1.57F + m.head.xRot, m.head.yRot, 0);
        }
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightPants.copyFrom(m.rightLeg);
        m.leftPants.copyFrom(m.leftLeg);
    }
}
