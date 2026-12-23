package com.Hello.horror;

import dev.architectury.event.events.client.ClientGuiEvent;
import dev.architectury.event.events.client.ClientTickEvent;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.RandomSource;

/** Клиентские эффекты вблизи сталкера: затемнение, туннельное зрение, лёгкая тряска */
public class HorrorVisuals {
    private static final double RANGE = 28.0;
    private static final RandomSource RNG = RandomSource.create();
    private static float intensity = 0f; // 0..1, плавно меняется

    public static void init() {
        ClientTickEvent.CLIENT_POST.register(HorrorVisuals::tick);
        ClientGuiEvent.RENDER_HUD.register(HorrorVisuals::render);
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.isPaused()
                || mc.player.isCreative() || mc.player.isSpectator()) {
            intensity = 0f;
            return;
        }

        double nearest = Double.MAX_VALUE;
        for (StalkerEntity s : mc.level.getEntitiesOfClass(
                StalkerEntity.class, mc.player.getBoundingBox().inflate(RANGE + 2))) {
            nearest = Math.min(nearest, Math.sqrt(s.distanceToSqr(mc.player)));
        }

        float target = nearest > RANGE ? 0f : (float) (1.0 - nearest / RANGE);
        intensity += (target - intensity) * 0.08f;
        if (intensity < 0.01f) intensity = 0f;

        // Лёгкая тряска камеры, только когда он уже близко
        if (HorrorConfig.get().cameraShake && intensity > 0.45f) {
            double amp = (intensity - 0.45) * 14.0;
            mc.player.turn((RNG.nextDouble() - 0.5) * amp, (RNG.nextDouble() - 0.5) * amp);
        }
    }

    private static void render(GuiGraphics g, DeltaTracker tickDelta) {
        if (intensity <= 0f || !HorrorConfig.get().visualEffects) return;
        int w = g.guiWidth();
        int h = g.guiHeight();

        // Лёгкая пелена, как будто воздух стал гуще
        int fogAlpha = (int) (intensity * 70);
        g.fill(0, 0, w, h, (fogAlpha << 24) | 0x20282A);

        // Туннельное зрение: затемнение по краям кольцами
        int steps = 22;
        int band = (int) (Math.min(w, h) * 0.32);
        int thick = Math.max(1, band / steps);
        for (int i = 0; i < steps; i++) {
            float k = 1f - i / (float) steps;
            int alpha = (int) (intensity * 190 * k * k);
            if (alpha <= 0) continue;
            int color = alpha << 24;
            int off = i * thick;
            g.fill(off, off, w - off, off + thick, color);                       // сверху
            g.fill(off, h - off - thick, w - off, h - off, color);               // снизу
            g.fill(off, off + thick, off + thick, h - off - thick, color);       // слева
            g.fill(w - off - thick, off + thick, w - off, h - off - thick, color); // справа
        }
    }
    /** Рамка видеокамеры поверх скримера: REC, уголки, таймкод, полосы плёнки */
    public static void drawRec(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        int w = g.guiWidth();
        int h = g.guiHeight();

        // Полосы плёнки
        for (int y = 0; y < h; y += 3) {
            g.fill(0, y, w, y + 1, 0x30000000);
        }

        // Уголки видоискателя
        int c = 0xCCFFFFFF, m = 14, len = 18, t = 2;
        g.fill(m, m, m + len, m + t, c);                 g.fill(m, m, m + t, m + len, c);
        g.fill(w - m - len, m, w - m, m + t, c);         g.fill(w - m - t, m, w - m, m + len, c);
        g.fill(m, h - m - t, m + len, h - m, c);         g.fill(m, h - m - len, m + t, h - m, c);
        g.fill(w - m - len, h - m - t, w - m, h - m, c); g.fill(w - m - t, h - m - len, w - m, h - m, c);

        // Мигающая красная точка и надпись REC
        if ((System.currentTimeMillis() / 400) % 2 == 0) {
            g.fill(m + 8, m + 10, m + 16, m + 18, 0xFFD02020);
        }
        g.drawString(mc.font, "REC", m + 22, m + 10, 0xFFFFFFFF, true);

        // Таймкод
        long s = (System.currentTimeMillis() / 1000) % 3600;
        String ts = String.format("PLAY  %02d:%02d", s / 60, s % 60);
        g.drawString(mc.font, ts, w - m - 80, h - m - 14, 0xFFFFFFFF, true);
    }
}