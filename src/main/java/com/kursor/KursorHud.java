package com.kursor;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

public class KursorHud implements ClientModInitializer {
    // Bentuk panah mouse: X = garis hitam, o = isi berwarna
    private static final String[] ARROW = {
        "X", "XX", "XoX", "XooX", "XoooX", "XooooX", "XoooooX", "XooooooX", "XooooXXXX", "XoXooX", "XX XooX", "    XX"
    };

    @Override
    public void onInitializeClient() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kursor", "hud"), this::draw);
    }

    private void draw(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        float pt = delta.getGameTimeDeltaPartialTick(false);
        Vec3 eye = mc.player.getEyePosition(pt);
        float yaw = mc.player.getViewYRot(pt);
        Vec3 f = Vec3.directionFromRotation(mc.player.getViewXRot(pt), yaw);
        Vec3 r = Vec3.directionFromRotation(0, yaw + 90);
        Vec3 u = r.cross(f);
        int w = g.guiWidth(), h = g.guiHeight();
        double scale = h / 2.0 / Math.tan(Math.toRadians(mc.options.fov().get()) / 2);

        int idle = 0;
        for (Cursor.View v : KursorMod.views) {
            if (!v.busy() && ++idle > 20) continue;
            Vec3 d = v.pos().subtract(eye);
            double z = Math.max(Math.abs(d.dot(f)), 0.5);
            int x = (int) Math.clamp(w / 2.0 + d.dot(r) / z * scale, 2, w - 40);
            int y = (int) Math.clamp(h / 2.0 - d.dot(u) / z * scale, 2, h - 24);
            for (int row = 0; row < ARROW.length; row++)
                for (int col = 0; col < ARROW[row].length(); col++) {
                    char px = ARROW[row].charAt(col);
                    if (px != ' ') g.fill(x + col, y + row, x + col + 1, y + row + 1, px == 'X' ? 0xFF000000 : v.job().color);
                }
            if (v.busy()) {
                g.drawString(mc.font, v.job().name(), x + 10, y + 8, v.job().color);
                g.fill(x + 10, y + 18, x + 10 + (int) (24 * Math.min(1, v.progress())), y + 20, v.job().color);
            }
        }
    }
}
