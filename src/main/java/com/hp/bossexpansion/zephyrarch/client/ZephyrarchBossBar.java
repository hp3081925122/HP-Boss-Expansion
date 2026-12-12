package com.hp.bossexpansion.zephyrarch.client;

import com.hp.bossexpansion.BossExpansion;
import com.hp.bossexpansion.zephyrarch.entity.ZephyrarchEntity;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.hp.hpslib.render.bossbar.BossBarGaugeTracker;
import org.hp.hpslib.render.bossbar.HpsBossBar;
import org.hp.hpslib.render.bossbar.HpsBossBarCanvas;

// 罡风君主自定义 Boss 血条：委托 HPSlib 统一分发、残影追踪与跨版本绘制。
@Mod.EventBusSubscriber(modid = BossExpansion.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ZephyrarchBossBar {
    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath(BossExpansion.MOD_ID, "textures/gui/zephyrarch_bossbar.png");
    private static final int TW = 256;
    private static final int TH = 96;
    private static final int W = 210;
    private static final int H = 28;
    private static final int WIN_X = 14;
    private static final int WIN_Y = 11;
    private static final int WIN_W = 182;
    private static final int WIN_H = 5;
    private static final int TILE = 128;

    private ZephyrarchBossBar() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        HpsBossBar.registerByTranslationKey(ZephyrarchEntity.BAR_KEY, ZephyrarchBossBar::render);
    }

    private static boolean render(HpsBossBar.Context ctx) {
        LerpingBossEvent boss = ctx.bossEvent();
        ctx.setIncrement(H + 11);

        HpsBossBarCanvas canvas = ctx.canvas();
        float time = ctx.renderTimeTicks();
        boolean phase2 = boss.getColor() == BossEvent.BossBarColor.PURPLE;
        BossBarGaugeTracker.Sample sample = ctx.sampleSharedGauge(phase2 ? 2 : 1);

        int x = canvas.guiWidth() / 2 - W / 2;
        int y = ctx.y() + 3;
        int wx = x + WIN_X;
        int wy = y + WIN_Y;
        int fw = Math.round(WIN_W * sample.progress());
        int cw = Math.round(WIN_W * sample.ghostProgress());

        canvas.beginBlend();

        canvas.blit(TEX, wx, wy, 0.0F, 58.0F, WIN_W, WIN_H, TW, TH);

        if (cw > fw) {
            float k = sample.holdingGhost() ? 1.0F : 0.76F;
            canvas.fill(wx + fw, wy, wx + cw, wy + 1, argb(k, 255, 242, 214));
            canvas.fill(wx + fw, wy + 1, wx + cw, wy + 2, argb(k, 246, 154, 76));
            canvas.fill(wx + fw, wy + 2, wx + cw, wy + 4, argb(k, 224, 108, 50));
            canvas.fill(wx + fw, wy + 4, wx + cw, wy + WIN_H, argb(k, 152, 58, 28));
        }

        int scrollOff = phase2 ? (int) (time * 0.85F) % TILE : (int) (time * 0.45F) % TILE;
        int barV = phase2 ? 72 : 65;
        canvas.tileHorizontal(TEX, wx, wy, barV, fw, WIN_H, TILE, scrollOff, TW, TH);

        if (sample.hurtFlash() > 0.0F && fw > 0) {
            canvas.fill(wx, wy, wx + fw, wy + WIN_H, argb(0.55F * sample.hurtFlash(), 236, 254, 255));
        }
        if (sample.phaseFlash() > 0.0F && fw > 0) {
            canvas.fill(wx, wy, wx + fw, wy + WIN_H, argb(0.68F * sample.phaseFlash(), 255, 246, 184));
        }

        if (fw > 0 && fw < WIN_W) {
            int frame = ((int) (time / (phase2 ? 2.0F : 3.5F))) & 1;
            int edgeU = phase2 ? (frame == 0 ? 152 : 160) : (frame == 0 ? 136 : 144);
            canvas.blit(TEX, wx + fw - 2, wy - 2, edgeU, 64.0F, 5, 9, TW, TH);
        }

        int overlayV = phase2 ? 28 : 0;
        canvas.blit(TEX, x, y, 0.0F, overlayV, W, H, TW, TH);

        canvas.endBlend();

        int textColor = phase2 ? 0xFFFFECA6 : 0xFFD6F6FF;
        canvas.drawCenteredText(boss.getName(), canvas.guiWidth() / 2, ctx.y() - 6, textColor, true);
        return true;
    }

    private static int argb(float a, int r, int g, int b) {
        return (Math.round(Mth.clamp(a, 0.0F, 1.0F) * 255.0F) << 24) | (r << 16) | (g << 8) | b;
    }
}
