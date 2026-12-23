package com.Hello.horror;

import dev.architectury.event.events.client.ClientGuiEvent;
import dev.architectury.registry.client.level.entity.EntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public class HorrorClient {
    private static final int FRAMES = 12;   // сколько кадров у тебя в папке
    private static final int FPS = 24;       // 12 кадров / 8 в секунду = 1.5 секунды
    private static final int TEX_W = 1024;  // размер кадра: поменяй, если у тебя другой
    private static final int TEX_H = 576;
    private static final ResourceLocation[] FRAME_TEX = new ResourceLocation[FRAMES];
    private static long scareStart = -1;

    public static void init() {
        HorrorVisuals.init();
        for (int i = 0; i < FRAMES; i++) {
            FRAME_TEX[i] = ResourceLocation.fromNamespaceAndPath(
                    HorrorMod.MOD_ID, "textures/gui/jumpscare/frame_" + i + ".png");
        }
        HorrorAudio.init();
        EntityRendererRegistry.register(ModEntities.STALKER, StalkerRenderer::new);

        ClientGuiEvent.RENDER_HUD.register((graphics, tickDelta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (!HorrorConfig.get().jumpscareImage) return;
            if (mc.player == null || mc.level == null) return;

            boolean screaming = !mc.level
                    .getEntitiesOfClass(StalkerEntity.class, mc.player.getBoundingBox().inflate(8),
                            StalkerEntity::isScreaming)
                    .isEmpty();
            if (!screaming) {
                scareStart = -1;
                return;
            }
            if (scareStart < 0) scareStart = System.currentTimeMillis();
            int frame = (int) Math.min(FRAMES - 1, (System.currentTimeMillis() - scareStart) * FPS / 1000);

            int w = graphics.guiWidth();
            int h = graphics.guiHeight();
            graphics.blit(FRAME_TEX[frame], 0, 0, w, h, 0.0F, 0.0F, TEX_W, TEX_H, TEX_W, TEX_H);
            if (HorrorConfig.get().easterEggs) HorrorVisuals.drawRec(graphics);
        });
    }

    static class StalkerRenderer extends GeoEntityRenderer<StalkerEntity> {
        StalkerRenderer(EntityRendererProvider.Context ctx) {
            super(ctx, new DefaultedEntityGeoModel<>(
                    ResourceLocation.fromNamespaceAndPath(HorrorMod.MOD_ID, "stalker")));
            addRenderLayer(new AutoGlowingGeoLayer<>(this));
        }
    }
}