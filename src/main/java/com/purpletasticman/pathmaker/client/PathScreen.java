package com.purpletasticman.pathmaker.client;

import com.purpletasticman.pathmaker.Net;
import com.purpletasticman.pathmaker.PathStyle;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

// Plain vanilla buttons, so it feels like part of the game
public class PathScreen extends Screen {
    private static final int W = 270, H = 242;

    // static so your settings stick until you close the game
    private static int style = 0;
    private static int pathWidth = 3;
    private static int lampGap = 8;
    private static boolean edges = true;
    private static boolean lamps = false;
    private static boolean cutTrees = false;
    private static boolean bridges = true;

    private final int points;
    private int left, top;

    public PathScreen(int points) {
        super(Component.literal("Path Maker"));
        this.points = points;
    }

    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;

        for (PathStyle s : PathStyle.values()) {
            int i = s.ordinal();
            // the two spaces leave room for the block icon
            Button b = button("    " + s.label, left + 8 + (i % 3) * 86, top + 24 + (i / 3) * 22, 82, () -> style = i);
            b.active = i != style;
        }

        button("-", left + 8, top + 96, 20, () -> pathWidth = Math.max(1, pathWidth - 1));
        button("+", left + 110, top + 96, 20, () -> pathWidth = Math.min(9, pathWidth + 1));
        button("-", left + 140, top + 96, 20, () -> lampGap = Math.max(4, lampGap - 2));
        button("+", left + 242, top + 96, 20, () -> lampGap = Math.min(24, lampGap + 2));

        button("Edges: " + onOff(edges), left + 8, top + 120, 82, () -> edges = !edges);
        button("Lamps: " + onOff(lamps), left + 94, top + 120, 82, () -> lamps = !lamps);
        button("Trees: " + (cutTrees ? "Cut" : "Keep"), left + 180, top + 120, 82, () -> cutTrees = !cutTrees);

        button("Bridges: " + onOff(bridges), left + 8, top + 144, 254, () -> bridges = !bridges);

        addRenderableWidget(Button.builder(Component.literal("Build path"), b -> send(Net.BUILD))
                .bounds(left + 8, top + 172, 254, 20).build()).active = points >= 2;
        addRenderableWidget(Button.builder(Component.literal("Undo last path"), b -> send(Net.UNDO))
                .bounds(left + 8, top + 196, 125, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Clear points"), b -> send(Net.CLEAR))
                .bounds(left + 137, top + 196, 125, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(left + 85, top + 219, 100, 20).build());
    }

    // a button that changes a setting and then redraws the menu
    private Button button(String text, int x, int y, int w, Runnable change) {
        return addRenderableWidget(Button.builder(Component.literal(text), b -> {
            change.run();
            rebuildWidgets();
        }).bounds(x, y, w, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        g.fill(left, top, left + W, top + H, 0xC0101010);
        g.fill(left, top, left + W, top + 2, 0xFF8A4FBF);

        super.extractRenderState(g, mouseX, mouseY, delta);

        g.centeredText(font, "Path Maker", width / 2, top + 9, 0xFFFFFFFF);
        g.text(font, "Points: " + points, left + 8, top + 9, 0xFFAAAAAA, true);
        g.centeredText(font, "Width: " + pathWidth, left + 69, top + 102, 0xFFFFFFFF);
        g.centeredText(font, "Lamp gap: " + lampGap, left + 201, top + 102, 0xFFFFFFFF);

        for (PathStyle s : PathStyle.values()) {
            int i = s.ordinal();
            g.item(new ItemStack(s.icon), left + 10 + (i % 3) * 86, top + 26 + (i / 3) * 22);
        }
    }

    private static String onOff(boolean value) {
        return value ? "On" : "Off";
    }

    private void send(int action) {
        ClientPlayNetworking.send(new Net.Action(action, style, pathWidth, edges, lamps, lampGap, cutTrees, bridges));
        onClose();
    }
}
