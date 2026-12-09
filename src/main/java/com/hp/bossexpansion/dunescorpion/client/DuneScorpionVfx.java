package com.hp.bossexpansion.dunescorpion.client;

import com.hp.bossexpansion.dunescorpion.entity.DuneScorpionAttack;
import com.hp.bossexpansion.dunescorpion.entity.DuneScorpionEntity;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.hp.hpslib.camera.HpsCameraShake;
import org.joml.Matrix4f;
import org.slf4j.Logger;

/**
 * 沙渊巨蝎尾部穿刺的克制辅助 3D 特效（蓄力锁定环 + 毒针扎入瞬间翡翠爆裂与镜头震动）。
 * 伸长主体由真实多节 3D 模型尾骨承担，不再用长光柱替代尾身；渲染管线走粒子着色器以兼容 Iris/Oculus/BSL 光影。
 */
public final class DuneScorpionVfx {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation WHITE_TEXTURE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    private static final int COLOR_VENOM_CORE = 0xD8FFF3;
    private static final int COLOR_VENOM_BRIGHT = 0x39E6B2;
    private static final int COLOR_VENOM_DEEP = 0x107E66;
    private static final int COLOR_SAND_GOLD = 0xE7C99B;

    private static int lastLoggedSerial = -1;

    private DuneScorpionVfx() {
    }

    public static void renderWorldEffects(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }

        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof DuneScorpionEntity scorpion) || !scorpion.isAlive()) {
                continue;
            }
            if (scorpion.getAttack() != DuneScorpionAttack.TAIL_PIERCE) {
                continue;
            }
            int serial = scorpion.getAttackSerial();
            if (serial != lastLoggedSerial) {
                lastLoggedSerial = serial;
                Vec3 tgt = scorpion.getPierceTargetPos();
                LOGGER.debug("DuneScorpionVfx started rendering TAIL_PIERCE serial={} entityId={} target=({}, {}, {})",
                        serial, scorpion.getId(), String.format("%.2f", tgt.x), String.format("%.2f", tgt.y), String.format("%.2f", tgt.z));
            }
            if (scorpion.consumeClientImpactPulse()) {
                HpsCameraShake.shakeAt(scorpion.getPierceTargetPos(), 36.0D, 0.55F);
                LOGGER.debug("DuneScorpionVfx triggered camera shake for TAIL_PIERCE impact serial={} entityId={}", serial, scorpion.getId());
            }
            renderTailPierceVfx(scorpion, partialTick, poseStack, buffers, camPos);
        }
    }

    private static void renderTailPierceVfx(
            DuneScorpionEntity scorpion,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            Vec3 camPos
    ) {
        float age = scorpion.getClientAttackAge(partialTick);
        if (age <= 0.01F || age >= 27.0F) {
            return;
        }

        Vec3 origin = scorpion.getTailLaunchOrigin(partialTick);
        Vec3 target = scorpion.getPierceTargetPos();
        Vec3 delta = target.subtract(origin);
        double dist = delta.length();
        if (dist < 0.3D) {
            return;
        }
        Vec3 dir = delta.scale(1.0D / dist);

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        Matrix4f mat = poseStack.last().pose();

        // 第一趟：半透明锁定外环与沙金冲击环
        VertexConsumer translucent = buffers.getBuffer(ParticleVfxTypes.TRANSLUCENT);
        renderTranslucentPass(translucent, mat, age, target, dir);
        buffers.endBatch(ParticleVfxTypes.TRANSLUCENT);

        // 第二趟：加法发光锁定细环、毒尖爆裂亮环与翡翠晶芒
        VertexConsumer additive = buffers.getBuffer(ParticleVfxTypes.ADDITIVE);
        renderAdditivePass(additive, mat, age, origin, target, dir);
        buffers.endBatch(ParticleVfxTypes.ADDITIVE);

        poseStack.popPose();
    }

    private static void renderTranslucentPass(
            VertexConsumer translucent,
            Matrix4f mat,
            float age,
            Vec3 target,
            Vec3 dir
    ) {
        // 蓄力期目标处收束预警环
        if (age < 12.5F) {
            float charge = Mth.clamp(age / 10.5F, 0.0F, 1.0F);
            float fade = age > 10.5F ? Mth.clamp(1.0F - (age - 10.5F) / 2.0F, 0.0F, 1.0F) : 1.0F;
            double outerR = Mth.lerp(charge, 2.35D, 0.85D);
            drawOrientedRing(translucent, mat, target, dir, outerR * 0.70D, outerR, 18, age * 0.18F,
                    packArgb(COLOR_VENOM_DEEP, 0.42F * fade),
                    packArgb(COLOR_VENOM_BRIGHT, 0.65F * fade));
        }

        // 毒针扎入点水平扩散沙金毒波环
        if (age >= 14.0F && age <= 26.0F) {
            float k = Mth.clamp((age - 14.0F) / 12.0F, 0.0F, 1.0F);
            float easeOut = 1.0F - (1.0F - k) * (1.0F - k);
            float fade = 1.0F - k;
            double r2 = 0.40D + easeOut * 3.40D;
            drawOrientedRing(translucent, mat, target, new Vec3(0.0D, 1.0D, 0.0D), r2 * 0.74D, r2, 20, -k * 1.1F,
                    packArgb(COLOR_SAND_GOLD, 0.42F * fade),
                    packArgb(COLOR_VENOM_BRIGHT, 0.52F * fade));
        }
    }

    private static void renderAdditivePass(
            VertexConsumer additive,
            Matrix4f mat,
            float age,
            Vec3 origin,
            Vec3 target,
            Vec3 dir
    ) {
        // 蓄力期极细准星环与尾基蓄能环（不遮挡真实尾骨）
        if (age < 12.5F) {
            float charge = Mth.clamp(age / 10.5F, 0.0F, 1.0F);
            float fade = age > 10.5F ? Mth.clamp(1.0F - (age - 10.5F) / 2.0F, 0.0F, 1.0F) : 1.0F;
            float pulse = 0.80F + 0.20F * Mth.sin(age * 1.45F);

            double outerR = Mth.lerp(charge, 2.35D, 0.85D);
            drawOrientedRing(additive, mat, target, dir, outerR * 0.90D, outerR * 1.02D, 18, -age * 0.28F,
                    packArgb(COLOR_VENOM_BRIGHT, 0.58F * fade * pulse),
                    packArgb(COLOR_VENOM_CORE, 0.78F * fade * pulse));

            double chargeR = Mth.lerp(charge, 1.85D, 0.50D);
            drawOrientedRing(additive, mat, origin, dir, chargeR * 0.72D, chargeR, 14, age * 0.35F,
                    packArgb(COLOR_VENOM_BRIGHT, 0.50F * fade),
                    packArgb(COLOR_VENOM_CORE, 0.75F * fade));
        }

        // 突刺瞬间仅在毒针尖端周围附着一圈短促破风音爆环（绝不覆盖实体尾节）
        if (age >= 12.0F && age <= 17.0F) {
            float extend = DuneScorpionEntity.computeTailExtendFactor(age);
            float shockFade = 1.0F - Mth.clamp((age - 12.0F) / 5.0F, 0.0F, 1.0F);
            Vec3 tipPos = origin.lerp(target, Mth.clamp(extend, 0.25F, 1.0F));
            Vec3 ringCenter = tipPos.subtract(dir.scale(1.15D));
            double r = 0.75D + (1.0F - shockFade) * 1.25D;
            drawOrientedRing(additive, mat, ringCenter, dir, r * 0.72D, r, 16, age * 0.4F,
                    packArgb(COLOR_VENOM_BRIGHT, 0.65F * shockFade),
                    packArgb(COLOR_VENOM_CORE, 0.20F * shockFade));
        }

        // 命中落点爆裂亮环与四道放射翡翠晶芒
        if (age >= 14.0F && age <= 26.0F) {
            float k = Mth.clamp((age - 14.0F) / 12.0F, 0.0F, 1.0F);
            float easeOut = 1.0F - (1.0F - k) * (1.0F - k);
            float fade = 1.0F - k;

            double r1 = 0.45D + easeOut * 2.95D;
            drawOrientedRing(additive, mat, target, dir, r1 * 0.70D, r1, 20, k * 1.4F,
                    packArgb(COLOR_VENOM_BRIGHT, 0.78F * fade),
                    packArgb(COLOR_VENOM_CORE, 0.15F * fade));

            if (k < 0.60F) {
                float spikeFade = 1.0F - k / 0.60F;
                Vec3 uAxis = perpendicular(dir);
                Vec3 vAxis = dir.cross(uAxis).normalize();
                double spikeLen = 1.00D + easeOut * 2.35D;
                for (int i = 0; i < 4; i++) {
                    double ang = i * (Math.PI * 0.5D) + 0.4D;
                    Vec3 radial = uAxis.scale(Math.cos(ang)).add(vAxis.scale(Math.sin(ang)));
                    Vec3 spikeDir = radial.scale(0.82D).subtract(dir.scale(0.57D)).normalize();
                    Vec3 spikeTip = target.add(spikeDir.scale(spikeLen));
                    drawBeamTube(additive, mat, target, spikeTip, 0.18D * spikeFade, 0.025D, 5,
                            packArgb(COLOR_VENOM_CORE, 0.85F * spikeFade),
                            packArgb(COLOR_VENOM_BRIGHT, 0.22F * spikeFade));
                }
            }
        }
    }

    private static void drawBeamTube(
            VertexConsumer vc,
            Matrix4f mat,
            Vec3 from,
            Vec3 to,
            double startRadius,
            double endRadius,
            int segments,
            int startArgb,
            int endArgb
    ) {
        Vec3 axis = to.subtract(from);
        if (axis.lengthSqr() < 1.0E-6D || segments < 3) {
            return;
        }
        Vec3 dir = axis.normalize();
        Vec3 u = perpendicular(dir);
        Vec3 v = dir.cross(u).normalize();
        double step = Math.PI * 2.0D / segments;

        for (int i = 0; i < segments; i++) {
            double a0 = i * step;
            double a1 = (i + 1) * step;
            Vec3 n0 = u.scale(Math.cos(a0)).add(v.scale(Math.sin(a0)));
            Vec3 n1 = u.scale(Math.cos(a1)).add(v.scale(Math.sin(a1)));

            Vec3 s0 = from.add(n0.scale(startRadius));
            Vec3 s1 = from.add(n1.scale(startRadius));
            Vec3 e1 = to.add(n1.scale(endRadius));
            Vec3 e0 = to.add(n0.scale(endRadius));

            emitQuad(vc, mat, s0, s1, e1, e0, startArgb, endArgb);
        }
    }

    private static void drawOrientedRing(
            VertexConsumer vc,
            Matrix4f mat,
            Vec3 center,
            Vec3 normal,
            double innerRadius,
            double outerRadius,
            int segments,
            float angleOffset,
            int innerArgb,
            int outerArgb
    ) {
        if (segments < 3 || outerRadius <= innerRadius + 1.0E-5D) {
            return;
        }
        Vec3 n = normal.lengthSqr() < 1.0E-6D ? new Vec3(0.0D, 1.0D, 0.0D) : normal.normalize();
        Vec3 u = perpendicular(n);
        Vec3 v = n.cross(u).normalize();
        double step = Math.PI * 2.0D / segments;

        for (int i = 0; i < segments; i++) {
            double a0 = angleOffset + i * step;
            double a1 = angleOffset + (i + 1) * step;
            Vec3 d0 = u.scale(Math.cos(a0)).add(v.scale(Math.sin(a0)));
            Vec3 d1 = u.scale(Math.cos(a1)).add(v.scale(Math.sin(a1)));

            Vec3 o0 = center.add(d0.scale(outerRadius));
            Vec3 o1 = center.add(d1.scale(outerRadius));
            Vec3 i1 = center.add(d1.scale(innerRadius));
            Vec3 i0 = center.add(d0.scale(innerRadius));

            emitQuad(vc, mat, o0, o1, i1, i0, outerArgb, innerArgb);
        }
    }

    private static void emitQuad(
            VertexConsumer vc,
            Matrix4f mat,
            Vec3 a,
            Vec3 b,
            Vec3 c,
            Vec3 d,
            int topArgb,
            int botArgb
    ) {
        putParticleVertex(vc, mat, a, 0.0F, 0.0F, topArgb);
        putParticleVertex(vc, mat, b, 1.0F, 0.0F, topArgb);
        putParticleVertex(vc, mat, c, 1.0F, 1.0F, botArgb);
        putParticleVertex(vc, mat, d, 0.0F, 1.0F, botArgb);
    }

    private static void putParticleVertex(VertexConsumer vc, Matrix4f mat, Vec3 p, float u, float v, int argb) {
        vc.addVertex(mat, (float) p.x, (float) p.y, (float) p.z)
                .setUv(u, v)
                .setColor(argb)
                .setLight(LightTexture.FULL_BRIGHT);
    }

    private static Vec3 perpendicular(Vec3 dir) {
        Vec3 ref = Math.abs(dir.y) < 0.92D ? new Vec3(0.0D, 1.0D, 0.0D) : new Vec3(1.0D, 0.0D, 0.0D);
        return dir.cross(ref).normalize();
    }

    private static int packArgb(int rgb, float alpha) {
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    /**
     * 基于粒子着色器与 PARTICLES_TARGET 的光影安全 RenderType，避免在 Iris/Oculus/BSL 下丢失顶点色。
     */
    private static final class ParticleVfxTypes extends RenderType {
        private static final ShaderStateShard PARTICLE_SHADER = new ShaderStateShard(GameRenderer::getParticleShader);

        private static final RenderType ADDITIVE = create(
                "dune_scorpion_particle_additive",
                DefaultVertexFormat.PARTICLE,
                VertexFormat.Mode.QUADS,
                TRANSIENT_BUFFER_SIZE,
                false,
                true,
                CompositeState.builder()
                        .setShaderState(PARTICLE_SHADER)
                        .setTextureState(new TextureStateShard(WHITE_TEXTURE, false, false))
                        .setTransparencyState(LIGHTNING_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setLightmapState(LIGHTMAP)
                        .setWriteMaskState(COLOR_WRITE)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setOutputState(PARTICLES_TARGET)
                        .createCompositeState(false)
        );

        private static final RenderType TRANSLUCENT = create(
                "dune_scorpion_particle_translucent",
                DefaultVertexFormat.PARTICLE,
                VertexFormat.Mode.QUADS,
                TRANSIENT_BUFFER_SIZE,
                false,
                true,
                CompositeState.builder()
                        .setShaderState(PARTICLE_SHADER)
                        .setTextureState(new TextureStateShard(WHITE_TEXTURE, false, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setLightmapState(LIGHTMAP)
                        .setWriteMaskState(COLOR_WRITE)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setOutputState(PARTICLES_TARGET)
                        .createCompositeState(false)
        );

        private ParticleVfxTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                                 boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState) {
            super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
        }
    }
}
