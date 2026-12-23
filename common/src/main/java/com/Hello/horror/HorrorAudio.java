package com.Hello.horror;

import dev.architectury.event.events.client.ClientTickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundSource;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Клиентские звуковые эффекты: сердцебиение и тишина при появлении сталкера */
public class HorrorAudio {
    private static final Set<Integer> KNOWN = new HashSet<>();
    private static int heartbeatCooldown = 0;
    private static int silenceTicks = 0;
    private static int silenceCooldown = 0;
    private static int joinTicks = 0;

    public static void init() {
        ClientTickEvent.CLIENT_POST.register(HorrorAudio::tick);
    }

    private static void tick(Minecraft mc) {
        // Вышли из мира: сбрасываем состояние и возвращаем громкость
        if (mc.player == null || mc.level == null) {
            KNOWN.clear();
            joinTicks = 0;
            heartbeatCooldown = 0;
            silenceCooldown = 0;
            if (silenceTicks > 0) {
                silenceTicks = 0;
                restoreVolume(mc);
            }
            return;
        }
        joinTicks++;
        HorrorConfig cfg = HorrorConfig.get();

        if (silenceTicks > 0 && --silenceTicks == 0) {
            restoreVolume(mc);
        }
        if (silenceCooldown > 0) {
            silenceCooldown--;
        }

        List<StalkerEntity> near = mc.level.getEntitiesOfClass(
                StalkerEntity.class, mc.player.getBoundingBox().inflate(64));

        // Появился ли кто-то новый поблизости
        Set<Integer> current = new HashSet<>();
        boolean fresh = false;
        double nearest = Double.MAX_VALUE;
        for (StalkerEntity s : near) {
            current.add(s.getId());
            if (!KNOWN.contains(s.getId())) fresh = true;
            nearest = Math.min(nearest, Math.sqrt(s.distanceToSqr(mc.player)));
        }
        KNOWN.clear();
        KNOWN.addAll(current);

        boolean spectating = mc.player.isCreative() || mc.player.isSpectator();

        // Тишина в момент появления (не сразу после входа в мир)
        if (fresh && joinTicks > 100 && cfg.silenceOnAppear && !spectating
                && silenceCooldown == 0 && silenceTicks == 0) {
            silenceTicks = 50;               // 2.5 секунды
            silenceCooldown = 20 * 60;       // не чаще раза в минуту (для теста можно поставить 20 * 5)
            mc.getSoundManager().updateSourceVolume(SoundSource.MASTER, 0.0F);
        }

        // Сердцебиение: чем ближе, тем громче и чаще
        if (!cfg.heartbeat || spectating || silenceTicks > 0) return;
        double range = 32.0;
        if (nearest > range) return;
        if (heartbeatCooldown > 0) {
            heartbeatCooldown--;
            return;
        }
        double t = nearest / range; // 0 вплотную, 1 на краю
        float volume = (float) (0.35 + 0.65 * (1.0 - t));
        float pitch = (float) (0.9 + 0.3 * (1.0 - t));
        mc.getSoundManager().play(
                SimpleSoundInstance.forUI(ModSounds.STALKER_HEARTBEAT.get(), pitch, volume));
        heartbeatCooldown = (int) (22 + t * 40); // от 22 до 62 тиков между ударами
    }

    private static void restoreVolume(Minecraft mc) {
        mc.getSoundManager().updateSourceVolume(
                SoundSource.MASTER, mc.options.getSoundSourceVolume(SoundSource.MASTER));
    }
}