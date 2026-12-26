package com.whiteglass.client;

import com.mojang.math.Axis;
import com.whiteglass.Network;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class DeathChoiceScreen extends Screen {
    private enum Stage { ASK, WAIT, FINAL, CRACK, SHATTER, SENT }

    private record Line(float x, float y, float angle, float length, int order) {}

    private final boolean hardcore;
    private Stage stage;
    private int ticks;
    private final List<Line> cracks = new ArrayList<>();
    private final Random random = new Random();

    DeathChoiceScreen(boolean hardcore, boolean finalOnly) {
        super(Component.literal("Choice"));
        this.hardcore = hardcore;
        this.stage = finalOnly ? Stage.FINAL : Stage.ASK;
    }

    private void change(Stage next) {
        stage = next;
        ticks = 0;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        int x = width / 2 - 100, y = height / 2;
        if (stage == Stage.ASK) {
            addRenderableWidget(Button.builder(Component.literal("Yes"), b -> change(Stage.WAIT))
                    .bounds(width / 2 - 50, y, 100, 20).build());
        } else if (stage == Stage.FINAL) {
            Component first = Component.translatable(hardcore ? "deathScreen.spectate" : "deathScreen.respawn");
            addRenderableWidget(Button.builder(first, b -> {
                minecraft.player.respawn();
                b.active = false;
            }).bounds(x, y, 200, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("deathScreen.titleScreen"), b -> {
                if (minecraft.level != null) minecraft.level.disconnect();
                minecraft.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
                minecraft.setScreen(new TitleScreen());
                ClientHooks.reset();
            }).bounds(x, y + 24, 200, 20).build());
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (stage == Stage.ASK && button == 0 && Math.abs(mx - width / 2.0) < 24 && my > height / 2.0 + 24 && my < height / 2.0 + 46) {
            buildCracks();
            change(Stage.CRACK);
            sound(0.7F);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private void sound(float pitch) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.GLASS_BREAK, pitch, 1.0F));
    }

    private void buildCracks() {
        cracks.clear();
        for (int branch = 0; branch < 14; branch++) {
            float x = width / 2F, y = height / 2F;
            float angle = branch * 25.7F + random.nextFloat() * 18;
            for (int i = 0; i < 12; i++) {
                float a = angle + random.nextFloat() * 50 - 25;
                float len = 12 + random.nextFloat() * width / 20F;
                cracks.add(new Line(x, y, a, len, i));
                x += (float) Math.cos(Math.toRadians(a)) * len;
                y += (float) Math.sin(Math.toRadians(a)) * len;
                if (random.nextInt(4) == 0) cracks.add(new Line(x, y, a + 70, len * 0.7F, i + 1));
            }
        }
    }

    @Override
    public void tick() {
        ticks++;
        if (stage == Stage.WAIT && ticks >= 60) change(Stage.FINAL);
        else if (stage == Stage.CRACK) {
            if (ticks % 10 == 0) sound(0.8F + ticks / 60F);
            if (ticks >= 45) {
                change(Stage.SHATTER);
                sound(0.5F);
                sound(1.3F);
            }
        } else if (stage == Stage.SHATTER && ticks >= 24) {
            change(Stage.SENT);
            ClientHooks.revived();
            PacketDistributor.sendToServer(new Network.Action(Network.CHOOSE_NO, 0));
        } else if (stage == Stage.SENT && ticks >= 200) {
            change(Stage.FINAL);
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, stage == Stage.SENT ? 0xFFFFFFFF : 0xFF000000);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        if (stage == Stage.ASK) {
            g.drawCenteredString(font, "Are you ready to leave this world?", width / 2, height / 2 - 30, 0xFFFFFFFF);
            int jx = random.nextInt(3) - 1, jy = random.nextInt(3) - 1;
            if (random.nextInt(12) == 0) {
                jx += random.nextInt(11) - 5;
                g.drawCenteredString(font, "No", width / 2 - jx, height / 2 + 30, 0xFFFF3355);
                g.drawCenteredString(font, "No", width / 2 + jx, height / 2 + 30, 0xFF33DDFF);
            }
            g.drawCenteredString(font, "No", width / 2 + jx, height / 2 + 30 + jy, 0xFFFFFFFF);
        } else if (stage == Stage.CRACK) {
            float shown = (ticks + partial) / 3F;
            for (Line line : cracks) {
                if (line.order() > shown) continue;
                g.pose().pushPose();
                g.pose().translate(line.x(), line.y(), 0);
                g.pose().mulPose(Axis.ZP.rotationDegrees(line.angle()));
                g.fill(0, 0, (int) line.length() + 1, line.order() < 4 ? 2 : 1, 0xFFFFFFFF);
                g.pose().popPose();
            }
        } else if (stage == Stage.SHATTER) {
            float t = ticks + partial;
            Random shard = new Random(7);
            for (int i = 0; i < 220; i++) {
                double a = shard.nextDouble() * Math.PI * 2;
                double d = shard.nextDouble() * 40 + t * (4 + shard.nextDouble() * 14);
                g.pose().pushPose();
                g.pose().translate(width / 2.0 + Math.cos(a) * d, height / 2.0 + Math.sin(a) * d, 0);
                g.pose().mulPose(Axis.ZP.rotationDegrees((float) (t * 12 + i * 37)));
                int size = 3 + shard.nextInt(14);
                for (int row = 0; row < size; row++) g.fill(-row / 3, row, row / 3 + 1, row + 1, 0xD0FFFFFF);
                g.pose().popPose();
            }
            int alpha = (int) Math.min(255, Math.max(0, (t - 8) * 16));
            if (alpha > 4) g.fill(0, 0, width, height, (alpha << 24) | 0xFFFFFF);
        } else if (stage == Stage.FINAL && ticks < 30) {
            int alpha = 255 - ticks * 8;
            if (hardcore || alpha > 8) g.fill(0, 0, width, height, (Math.max(5, alpha / 3) << 24) | 0xFFFFFF);
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
