package com.whiteglass.client;

import com.whiteglass.Network;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

public class DimensionScreen extends Screen {
    DimensionScreen() {
        super(Component.literal("Choose a world"));
    }

    @Override
    protected void init() {
        String[] names = {"Overworld", "Nether", "The End"};
        for (int i = 0; i < names.length; i++) {
            int choice = i;
            addRenderableWidget(Button.builder(Component.literal(names[i]), b -> {
                PacketDistributor.sendToServer(new Network.Action(Network.DIMENSION, choice));
                onClose();
            }).bounds(width / 2 - 75, height / 2 - 30 + i * 24, 150, 20).build());
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        g.drawCenteredString(font, title, width / 2, height / 2 - 48, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
