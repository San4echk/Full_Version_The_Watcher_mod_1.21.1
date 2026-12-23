package com.Hello.horror;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.architectury.platform.Platform;

import java.nio.file.Files;
import java.nio.file.Path;

public class HorrorConfig {
    // Пресет: "quiet", "normal", "nightmare" или "custom"
    public String preset = "normal";

    // Выключатели
    public boolean jumpscareImage = true;   // картинка скримера (настройка самого игрока)
    public boolean darknessEffect = true;   // тьма рядом с ним
    public boolean torchSnuffing = true;    // гашение факелов
    public boolean falseEvents = true;      // ложные звуки
    public boolean appearBehind = true;     // появление за спиной
    public boolean freezeForAnyViewer = false; // true: замирает, если на него смотрит любой игрок
    public boolean firstMeeting = true;     // первая встреча: молча смотрит и исчезает
    public boolean reactToLight = true;     // скорость зависит от освещения
    public boolean reactToNoise = true;     // бег и ломание блоков ускоряют наблюдение
    public boolean heartbeat = true;        // сердцебиение рядом с ним
    public boolean silenceOnAppear = true;  // тишина в момент появления
    public boolean phases = true;   // фазы агрессии по дням
    public boolean peeking = true;          // подглядывание из-за укрытий
    public boolean windowWatcher = true;    // наблюдатель в окне
    public boolean animalsReact = true;     // звери замирают, жители прячутся
    public boolean visualEffects = true;    // затемнение и туннельное зрение рядом с ним
    public boolean cameraShake = true;      // лёгкая тряска камеры вблизи
    public boolean sleepScene = true;       // он нависает над кроватью
    public boolean nameWhispers = true;     // редкие обращения по нику в чате
    public boolean hallucinations = true;           // галлюцинации в темноте рядом с ним
    public boolean easterEggs = true;       // пасхалки (можно отключить)
    public boolean worldEvents = true;      // редкие ночные ивенты
    public boolean traces = true;           // следы присутствия (меняют блоки в мире)
    public boolean eventBar = true;        // полоска с названием и временем ивента
    public boolean ambience = true;         // двери, сундуки, мерцание, синий факел
    public boolean signs = true;            // таблички с надписями
    public boolean beaconSafeZone = true;       // маяк отпугивает сталкера
    public boolean sleepDisturb = true;         // со сталкером рядом спать нельзя
    public boolean lantern = true;              // фонарь отпугивает сталкера
    public boolean lanternGlow = true;          // частицы вокруг горящего фонаря
    public boolean streamerMode = false;    // режим для видео и стримов

    public int fakeScareChance = 15;        // % случаев, когда вместо настоящего скримера только тишина
    public int scareCooldownMinutes = 8;    // минимальная пауза между настоящими скримерами
    public int maxScaresPerDay = 3;         // не больше настоящих скримеров за игровые сутки
    public int lanternDrainSeconds = 4;         // сколько секунд на единицу заряда
    public int lanternRadiusFull = 16;          // радиус при заряде 50% и выше
    public int lanternRadiusDim = 9;            // радиус при заряде ниже 50%
    public int safeZoneRadius = 12;             // радиус безопасной зоны маяка
    public int amuletSeconds = 45;              // сколько секунд защищает оберег
    public int amuletCooldownSeconds = 90;      // перезарядка оберега
    public int eventCooldownMinutes = 30;   // средняя пауза между ивентами
    public int hallucinationCooldownSeconds = 75;   // минимальная пауза между ними
    public int sleepChance = 3;             // шанс 1 из N ночей (после того как игрок его видел)
    public int phaseDays = 3;       // сколько дней длится каждая из первых двух фаз
    public int peekWatchSeconds = 10;   // сколько секунд можно смотреть на него до исчезновения
    public int peekMaxSeconds = 25;     // сколько секунд он выглядывает максимум
    public double sleepLingerSeconds = 0.5; // сколько он стоит над тобой после пробуждения

    // Эти три числа работают только при preset = "custom"
    public double spawnMultiplier = 1.0;    // больше = чаще
    public double observeMultiplier = 1.0;  // больше = дольше наблюдает
    public double returnMultiplier = 1.0;   // больше = дольше не возвращается
    public double jumpscareDistance = 2.0;  // с какого расстояния (в блоках) срабатывает скример

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static HorrorConfig instance = new HorrorConfig();

    public static HorrorConfig get() {
        return instance;
    }

    /** Имя, которое сталкер называет: в режиме для стримов не настоящий ник */
    public static String nameFor(net.minecraft.world.entity.player.Player player) {
        return get().streamerMode ? "friend" : player.getGameProfile().getName();
    }

    public static void load() {
        Path file = Platform.getConfigFolder().resolve("horror.json");
        try {
            if (Files.exists(file)) {
                HorrorConfig loaded = GSON.fromJson(Files.readString(file), HorrorConfig.class);
                if (loaded != null) instance = loaded;
            }
            // Перезаписываем, чтобы в файле появились новые поля после обновлений
            Files.writeString(file, GSON.toJson(instance));
        } catch (Exception e) {
            System.err.println("[horror] Не удалось прочитать конфиг, берутся значения по умолчанию: " + e);
        }
    }

    public double spawnMul() {
        return switch (preset.toLowerCase()) {
            case "quiet" -> 0.5;
            case "nightmare" -> 2.0;
            case "custom" -> spawnMultiplier;
            default -> 1.0;
        };
    }

    public double observeMul() {
        return switch (preset.toLowerCase()) {
            case "quiet" -> 1.5;
            case "nightmare" -> 0.5;
            case "custom" -> observeMultiplier;
            default -> 1.0;
        };
    }

    public double returnMul() {
        return switch (preset.toLowerCase()) {
            case "quiet" -> 1.5;
            case "nightmare" -> 0.5;
            case "custom" -> returnMultiplier;
            default -> 1.0;
        };
    }
}