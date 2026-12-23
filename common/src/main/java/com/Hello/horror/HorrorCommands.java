package com.Hello.horror;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;

public class HorrorCommands {

    public static void init() {
        CommandRegistrationEvent.EVENT.register((dispatcher, registry, selection) -> register(dispatcher));
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> event = Commands.literal("event")
                .then(Commands.literal("stop").executes(c -> eventStop(c.getSource())));
        for (HorrorWorldEvents.Type t : HorrorWorldEvents.Type.values()) {
            event.then(Commands.literal(t.name().toLowerCase())
                    .executes(c -> eventCmd(c.getSource(), t)));
        }

        LiteralArgumentBuilder<CommandSourceStack> amb = Commands.literal("ambience")
                .executes(c -> ambience(c.getSource(), null));
        for (String k : new String[]{"door", "chest", "flicker", "torch"}) {
            amb.then(Commands.literal(k).executes(c -> ambience(c.getSource(), k)));
        }

        dispatcher.register(Commands.literal("horror")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("spawn")
                        .executes(c -> spawn(c.getSource(), 25))
                        .then(Commands.argument("distance", IntegerArgumentType.integer(5, 100))
                                .executes(c -> spawn(c.getSource(),
                                        IntegerArgumentType.getInteger(c, "distance")))))
                .then(Commands.literal("reset").executes(c -> reset(c.getSource())))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("peek").executes(c -> peek(c.getSource())))
                .then(Commands.literal("window").executes(c -> window(c.getSource())))
                .then(Commands.literal("sleep").executes(c -> sleepCmd(c.getSource())))
                .then(Commands.literal("whisper").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    HorrorEvents.whisper(p, c.getSource().getLevel());
                    return 1;
                }))
                .then(Commands.literal("hallucinate").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    HorrorSanity.trigger(c.getSource().getLevel(), p);
                    return 1;
                }))
                .then(Commands.literal("wave").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    boolean ok = HorrorWave.trySpawn(c.getSource().getLevel(), p, true);
                    if (!ok) c.getSource().sendFailure(Component.literal(
                            "Не нашёл открытого места. Повернись к полю или поляне."));
                    return ok ? 1 : 0;
                }))
                .then(amb)
                .then(Commands.literal("sign").executes(c -> signCmd(c.getSource())))
                .then(event)
                .then(Commands.literal("phase")
                        .then(Commands.argument("n", IntegerArgumentType.integer(1, 3))
                                .executes(c -> setPhase(c.getSource(),
                                        IntegerArgumentType.getInteger(c, "n"))))));
    }

    /** Призывает сталкера перед игроком на заданном расстоянии, в режиме наблюдения */
    private static int spawn(CommandSourceStack src, int dist) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        ServerLevel level = src.getLevel();

        Vec3 look = player.getLookAngle();
        double len = Math.sqrt(look.x * look.x + look.z * look.z);
        if (len < 0.01) { len = 1; }
        int x = Mth.floor(player.getX() + look.x / len * dist);
        int z = Mth.floor(player.getZ() + look.z / len * dist);

        BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));

        StalkerEntity stalker = ModEntities.STALKER.get().create(level);
        if (stalker == null) {
            src.sendFailure(Component.literal("Не удалось создать сталкера."));
            return 0;
        }
        stalker.moveTo(x + 0.5, ground.getY(), z + 0.5, player.getYRot() + 180F, 0F);
        stalker.setTarget(player);
        level.addFreshEntity(stalker);

        src.sendSuccess(() -> Component.literal("Сталкер появился в " + dist + " блоках."), false);
        return 1;
    }

    /** Убирает всех сталкеров вокруг, сбрасывает метку «видел» и таймеры возвращения */
    private static int reset(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        ServerLevel level = src.getLevel();

        player.removeTag(StalkerEntity.SEEN_TAG);
        HorrorEvents.resetPlayer(player.getUUID());

        int removed = 0;
        HorrorPhases.reset(player);
        for (StalkerEntity s : level.getEntitiesOfClass(StalkerEntity.class,
                player.getBoundingBox().inflate(256))) {
            s.discard();
            removed++;
        }
        final int count = removed;
        src.sendSuccess(() -> Component.literal("Сброс: убрано сталкеров " + count
                + ", метка «видел» и таймеры очищены."), false);
        return 1;
    }

    /** Показывает, сколько сталкеров рядом и «видел» ли его игрок */
    private static int status(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        int near = src.getLevel().getEntitiesOfClass(StalkerEntity.class,
                player.getBoundingBox().inflate(128)).size();
        boolean seen = player.getTags().contains(StalkerEntity.SEEN_TAG);
        int ph = HorrorPhases.phaseOf(player);
        src.sendSuccess(() -> Component.literal("Сталкеров в радиусе 128: " + near
                + ". Метка «видел»: " + (seen ? "да" : "нет")
                + ". Фаза: " + ph
                + ". Пресет: " + HorrorConfig.get().preset), false);
        return 1;
    }

    private static int setPhase(CommandSourceStack src, int n) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        HorrorPhases.setPhase(player, n);
        src.sendSuccess(() -> Component.literal("Теперь для тебя фаза " + n + "."), false);
        return 1;
    }

    private static int peek(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        boolean ok = HorrorPeek.trySpawn(src.getLevel(), player, true);
        if (ok) {
            src.sendSuccess(() -> Component.literal("Сталкер прячется за укрытием перед тобой."), false);
        } else {
            src.sendFailure(Component.literal("Не нашёл подходящее укрытие. Повернись к лесу или скалам и попробуй ещё раз."));
        }
        return ok ? 1 : 0;
    }

    private static int window(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        boolean ok = HorrorWindow.trySpawn(src.getLevel(), player, true);
        if (ok) {
            src.sendSuccess(() -> Component.literal("Сталкер стоит снаружи и смотрит в твою сторону."), false);
        } else {
            src.sendFailure(Component.literal("Не нашёл место, откуда его видно. Встань у окна, из которого видна открытая местность."));
        }
        return ok ? 1 : 0;
    }

    private static int sleepCmd(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        if (!player.isSleeping()) {
            src.sendFailure(Component.literal("Сначала ляг в кровать (/time set night), потом введи команду из чата в кровати."));
            return 0;
        }
        boolean ok = HorrorSleep.trySpawn(src.getLevel(), player, true);
        if (ok) {
            src.sendSuccess(() -> Component.literal("Он стоит у твоей кровати."), false);
        } else {
            src.sendFailure(Component.literal("Рядом с кроватью нет свободного места."));
        }
        return ok ? 1 : 0;
    }

    private static int eventCmd(CommandSourceStack src, HorrorWorldEvents.Type type) throws CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        HorrorWorldEvents.start(src.getLevel(), player, type);
        src.sendSuccess(() -> Component.literal("Ивент запущен: " + type.name().toLowerCase()
                + " (" + type.seconds + " с)."), false);
        return 1;
    }

    private static int eventStop(CommandSourceStack src) throws CommandSyntaxException {
        HorrorWorldEvents.stop(src.getPlayerOrException().getUUID());
        src.sendSuccess(() -> Component.literal("Ивент остановлен."), false);
        return 1;
    }

    private static int ambience(CommandSourceStack src, String kind) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        boolean ok = HorrorAmbience.run(src.getLevel(), p, kind);
        if (!ok) src.sendFailure(Component.literal(
                "Рядом нет подходящих дверей, сундуков, огней или факелов. Подойди к дому."));
        return ok ? 1 : 0;
    }

    private static int signCmd(CommandSourceStack src) throws CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        boolean ok = HorrorAmbience.placeSign(src.getLevel(), p);
        if (!ok) src.sendFailure(Component.literal("Не нашёл места для таблички. Повернись к открытой местности."));
        return ok ? 1 : 0;
    }
}