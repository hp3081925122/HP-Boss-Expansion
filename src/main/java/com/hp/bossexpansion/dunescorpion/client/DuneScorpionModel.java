package com.hp.bossexpansion.dunescorpion.client;

import com.hp.bossexpansion.BossExpansion;
import com.hp.bossexpansion.dunescorpion.entity.DuneScorpionAttack;
import com.hp.bossexpansion.dunescorpion.entity.DuneScorpionEntity;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * 沙渊巨蝎 GeckoLib 模型：
 * 1. 头部转向采用直接赋值而非逐帧自加，根除头部乱转；
 * 2. 尾部穿刺期间精准对准目标三维坐标（偏航+俯仰）并将尾囊与毒针沿尾轴推送至目标位置，配合渲染器克隆实体尾节无缝填满伸长段。
 */
public final class DuneScorpionModel extends GeoModel<DuneScorpionEntity> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath(BossExpansion.MOD_ID, "geo/dune_scorpion.geo.json");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(BossExpansion.MOD_ID, "textures/entity/dune_scorpion.png");
    private static final ResourceLocation ANIMATION = ResourceLocation.fromNamespaceAndPath(BossExpansion.MOD_ID, "animations/dune_scorpion.animation.json");

    private int lastDebugSerial = -1;

    @Override
    public ResourceLocation getModelResource(DuneScorpionEntity animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(DuneScorpionEntity animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(DuneScorpionEntity animatable) {
        return ANIMATION;
    }

    @Override
    public void setCustomAnimations(DuneScorpionEntity animatable, long instanceId, AnimationState<DuneScorpionEntity> state) {
        super.setCustomAnimations(animatable, instanceId, state);

        // 每帧先归零动态位移，防止跨状态残留上一次突刺的伸缩偏移
        getBone("tail_bulb").ifPresent(bulb -> bulb.setPosZ(0.0F));

        if (animatable.isDeadOrDying()) {
            return;
        }

        if (animatable.getAttack() == DuneScorpionAttack.TAIL_PIERCE) {
            getBone("head").ifPresent(head -> {
                head.setRotY(0.0F);
                head.setRotZ(0.0F);
            });
            applyDynamicTailPierce(animatable, state.getPartialTick());
            return;
        }

        EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
        if (data == null) {
            return;
        }
        getBone("head").ifPresent(head -> {
            // 直接覆盖设置头部偏航与俯仰，严禁在 head.getRotY() 上累加导致原地狂转
            float clampedPitch = Mth.clamp(data.headPitch(), -14.0F, 16.0F) * Mth.DEG_TO_RAD;
            float clampedYaw = Mth.clamp(data.netHeadYaw(), -26.0F, 26.0F) * Mth.DEG_TO_RAD;
            head.setRotX(clampedPitch);
            head.setRotY(clampedYaw);
            head.setRotZ(0.0F);
        });
    }

    /**
     * 按服务端同步的三维锁定落点，精确解算尾矛偏航、俯仰与实体延伸像素长度：
     * - tail_1 负责微调水平偏航，确保直指目标中心；
     * - tail_3 负责叠加俯仰角（GeckoLib 中 +rotX 为仰刺、-rotX 为俯刺）；
     * - tail_bulb 沿局部 +Z 推送 extraPx 像素直达目标，中间长度由渲染器无缝补齐原装 3D 尾节。
     */
    private void applyDynamicTailPierce(DuneScorpionEntity entity, float partialTick) {
        float age = entity.getClientAttackAge(partialTick);
        float aimFactor = DuneScorpionEntity.computeTailAimFactor(age);
        float extend = DuneScorpionEntity.computeTailExtendFactor(age);
        if (aimFactor <= 0.001F && extend <= 0.001F) {
            return;
        }

        Vec3 origin = entity.getTailLaunchOrigin(partialTick);
        Vec3 targetPos = entity.getPierceTargetPos();
        Vec3 delta = targetPos.subtract(origin);
        double totalDist = delta.length();
        if (totalDist < 0.25D) {
            return;
        }

        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        float bodyRad = bodyYaw * Mth.DEG_TO_RAD;
        double fwdX = -Math.sin(bodyRad);
        double fwdZ = Math.cos(bodyRad);
        double rightX = -Math.cos(bodyRad);
        double rightZ = -Math.sin(bodyRad);

        double localFwd = delta.x * fwdX + delta.z * fwdZ;
        double localRight = delta.x * rightX + delta.z * rightZ;
        double horizDist = Math.max(0.25D, Math.sqrt(delta.x * delta.x + delta.z * delta.z));

        // 水平偏航偏差：将尾基微转向目标（限幅防止反折穿模）
        float yawDeltaRad = (float) Mth.clamp(-Math.atan2(localRight, Math.max(0.25D, localFwd)), -0.60D, 0.60D);
        // 俯仰角：经 180° 翻转后的 tail_3，+rotX 向上仰刺、-rotX 向下俯刺
        float pitchRad = (float) Mth.clamp(Math.atan2(delta.y, horizDist), -0.82D, 0.78D);

        getBone("tail_1").ifPresent(tail1 -> tail1.setRotY(tail1.getRotY() + yawDeltaRad * aimFactor));
        getBone("tail_3").ifPresent(tail3 -> tail3.setRotX(tail3.getRotX() + pitchRad * aimFactor));

        // 将翡翠毒囊与黑曜石弯刃沿直刺轴线精准推送至目标落点
        float extraPx = entity.getClientTailExtensionPx(partialTick);
        getBone("tail_bulb").ifPresent(bulb -> bulb.setPosZ(extraPx));

        int serial = entity.getAttackSerial();
        if (extend >= 0.98F && serial != this.lastDebugSerial) {
            this.lastDebugSerial = serial;
            LOGGER.debug("DuneScorpionModel TAIL_PIERCE peak serial={} dist={} pitchDeg={} yawDeltaDeg={} extraPx={}",
                    serial,
                    String.format("%.2f", totalDist),
                    String.format("%.1f", pitchRad * Mth.RAD_TO_DEG),
                    String.format("%.1f", yawDeltaRad * Mth.RAD_TO_DEG),
                    String.format("%.1f", extraPx));
        }
    }
}
