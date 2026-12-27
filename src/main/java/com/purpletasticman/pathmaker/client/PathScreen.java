package com.purpletasticman.pathmaker.client;

import com.purpletasticman.pathmaker.Net;
import com.purpletasticman.pathmaker.PathStyle;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class PathScreen extends Screen {
    private static final int W = 300, H = 224;
    private static final int PANEL = 0xF0160F24, CARD = 0xFF241A38, HOVER = 0xFF352653;
    private static final int PURPLE = 0xFF9D4EDD, LIGHT = 0xFFE0C3FC, GREY = 0xFF9A8FB0, GREEN = 0xFF2E9E5B;

    // Remembered while the game is open
    private static int style = 0, pathWidth = 3, spacing = 8;
    private static boolean edges = true, lamps = false, clear = true;

    private record Hit(int x, int y, int w, int h, Runnable run) {}

    private final List<Hit> hits = new ArrayList<>();
    private final int points;

    public PathScreen(int points) {
        super(Component.literal("Path Maker"));
        this.points = points;
    }

    public boolean isPauseScreen() { return false; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        hits.clear();
        int left = (width - W) / 2, top = (height - H) / 2;

        g.fill(left, top, left + W, top + H, PANEL);
        outline(g, left, top, W, H, PURPLE);
        g.fill(left + 1, top + 1, left + W - 1, top + 22, 0xFF3C1F66);
        g.text(font, "✦ PATH MAKER", left + 10, top + 8, LIGHT, true);
        String count = points + (points == 1 ? " point" : " points");
        g.text(font, count, left + W - 10 - font.width(count), top + 8, points < 2 ? GREY : 0xFF7CF2A5, false);

        // Style cards, five per row
        for (PathStyle s : PathStyle.values()) {
            int i = s.ordinal();
            int x = left + 10 + (i % 5) * 57, y = top + 29 + (i / 5) * 40;
            boolean over = inside(mouseX, mouseY, x, y, 52, 36);
            g.fill(x, y, x + 52, y + 36, over || i == style ? HOVER : CARD);
            if (i == style) outline(g, x, y, 52, 36, PURPLE);
            g.item(new ItemStack(s.icon), x + 18, y + 4);
            g.centeredText(font, s.label, x + 26, y + 25, i == style ? LIGHT : GREY);
            hits.add(new Hit(x, y, 52, 36, () -> style = i));
        }

        stepper(g, mouseX, mouseY, left + 10, top + 112, "Width", pathWidth,
                () -> pathWidth = Math.max(1, pathWidth - 1), () -> pathWidth = Math.min(9, pathWidth + 1));
        stepper(g, mouseX, mouseY, left + 154, top + 112, "Lamp gap", spacing,
                () -> spacing = Math.max(4, spacing - 2), () -> spacing = Math.min(24, spacing + 2));

        toggle(g, mouseX, mouseY, left + 10, top + 140, "Edges", edges, () -> edges = !edges);
        toggle(g, mouseX, mouseY, left + 106, top + 140, "Lamps", lamps, () -> lamps = !lamps);
        toggle(g, mouseX, mouseY, left + 202, top + 140, "Cut trees", clear, () -> clear = !clear);

        button(g, mouseX, mouseY, left + 10, top + 168, 280, 22, "BUILD PATH",
                points >= 2 ? GREEN : CARD, () -> send(Net.BUILD));
        button(g, mouseX, mouseY, left + 10, top + 196, 137, 18, "Undo last", CARD, () -> send(Net.UNDO));
        button(g, mouseX, mouseY, left + 153, top + 196, 137, 18, "Clear points", CARD, () -> send(Net.CLEAR));
    }

    private void stepper(GuiGraphicsExtractor g, int mx, int my, int x, int y, String label, int value, Runnable less, Runnable more) {
        g.fill(x, y, x + 136, y + 22, CARD);
        g.text(font, label + ": " + value, x + 26, y + 7, LIGHT, false);
        button(g, mx, my, x + 2, y + 2, 18, 18, "-", HOVER, less);
        button(g, mx, my, x + 116, y + 2, 18, 18, "+", HOVER, more);
    }

    private void toggle(GuiGraphicsExtractor g, int mx, int my, int x, int y, String label, boolean on, Runnable run) {
        button(g, mx, my, x, y, 88, 22, label + (on ? ": ON" : ": OFF"), on ? 0xFF5A2D91 : CARD, run);
    }

    private void button(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, int h, String text, int colour, Runnable run) {
        g.fill(x, y, x + w, y + h, colour);
        if (inside(mx, my, x, y, w, h)) outline(g, x, y, w, h, LIGHT);
        g.centeredText(font, text, x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
        hits.add(new Hit(x, y, w, h, run));
    }

    private static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int colour) {
        g.fill(x, y, x + w, y + 1, colour);
        g.fill(x, y + h - 1, x + w, y + h, colour);
        g.fill(x, y + 1, x + 1, y + h - 1, colour);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, colour);
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void send(int action) {
        ClientPlayNetworking.send(new Net.Action(action, style, pathWidth, edges, lamps, spacing, clear));
        onClose();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == 0) {
            for (Hit hit : hits) {
                if (inside(mouseX, mouseY, hit.x, hit.y, hit.w, hit.h)) {
                    minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                    hit.run.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }
}
