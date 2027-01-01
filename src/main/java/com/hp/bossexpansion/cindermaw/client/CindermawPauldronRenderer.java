package com.hp.bossexpansion.cindermaw.client;

import com.geckolib.model.GeoModel;
import com.geckolib.renderer.GeoArmorRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.hp.bossexpansion.BossExpansion;
import com.hp.bossexpansion.cindermaw.item.CindermawPauldronItem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// 熔渊重炮肩甲三维护甲渲染器，直接复用穿戴者原版 HumanoidRenderState（由 GeckoLib 混入 GeoRenderState），避免自定义子类强转崩溃
public final class CindermawPauldronRenderer<R extends HumanoidRenderState & GeoRenderState>
        extends GeoArmorRenderer<CindermawPauldronItem, R> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> LOGGED_STATE_CLASSES = ConcurrentHashMap.newKeySet();

    public CindermawPauldronRenderer() {
        super(new Model());
        this.withRenderLayer(new AutoGlowingGeoLayer<>(this));
    }

    @Override
    public void addRenderData(CindermawPauldronItem animatable, RenderData renderData, R state, float partialTick) {
        LivingEntity wearer = renderData.entity();
        boolean charging = wearer != null && PauldronClientController.isEntityCharging(wearer.getId());
        String stateClassName = state.getClass().getName();
        if (LOGGED_STATE_CLASSES.add(stateClassName)) {
            LOGGER.debug(
                    "[CindermawPauldronRenderer] Captured armor render state: stateClass={}, slot={}, wearer={}, charging={}",
                    stateClassName,
                    renderData.slot(),
                    wearer != null ? wearer.getType().toShortString() : "null",
                    charging
            );
        }
        state.addGeckolibData(CindermawPauldronItem.IS_CHARGING, charging);
    }

    private static final class Model extends GeoModel<CindermawPauldronItem> {
        private static final Identifier MODEL = Identifier.fromNamespaceAndPath(BossExpansion.MOD_ID, "cindermaw_pauldron");
        private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(BossExpansion.MOD_ID, "textures/item/armor/cindermaw_pauldron.png");
        private static final Identifier ANIMATION = Identifier.fromNamespaceAndPath(BossExpansion.MOD_ID, "cindermaw_pauldron");

        @Override
        public Identifier getModelResource(GeoRenderState state) {
            return MODEL;
        }

        @Override
        public Identifier getTextureResource(GeoRenderState state) {
            return TEXTURE;
        }

        @Override
        public Identifier getAnimationResource(CindermawPauldronItem animatable) {
            return ANIMATION;
        }
    }
}
