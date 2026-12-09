package com.hp.bossexpansion.dunescorpion.client;

import com.hp.bossexpansion.dunescorpion.registry.DuneScorpionRegistry;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * 沙渊巨蝎客户端渲染器注册入口。
 */
public final class DuneScorpionClientEvents {
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(DuneScorpionRegistry.DUNE_SCORPION.get(), DuneScorpionRenderer::new);
    }

    private DuneScorpionClientEvents() {
    }
}
