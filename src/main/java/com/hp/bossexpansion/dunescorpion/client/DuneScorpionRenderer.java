package com.hp.bossexpansion.dunescorpion.client;

import com.hp.bossexpansion.dunescorpion.entity.DuneScorpionEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * 沙渊巨蝎实体渲染器：
 * 1. 使用 entityCutoutNoCull 完美呈现 0 厚度镂空牙齿、弯镰口器与毒刃；
 * 2. 启用 AutoGlowingGeoLayer 点亮发光遮罩；
 * 3. 尾部穿刺伸长时，在 tail_6 之后沿局部 +Z 动态克隆原装 3D 砂岩尾节（含立体脊刺与发光遮罩脉纹）无缝衔接至翡翠毒囊。
 */
public final class DuneScorpionRenderer extends GeoEntityRenderer<DuneScorpionEntity> {
    // tail_6 长度 12px，步进 9.5px 保留 2.5px 咬合重叠，保证伸长过程零缝隙
    private static final float EXTEND_SEGMENT_STEP_PX = 9.5F;

    private float renderPartialTick;

    public DuneScorpionRenderer(EntityRendererProvider.Context context) {
        super(context, new DuneScorpionModel());
        this.withScale(DuneScorpionEntity.MODEL_SCALE);
        this.shadowRadius = 3.2F;
        this.addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }

    @Override
    public void preRender(PoseStack poseStack, DuneScorpionEntity animatable, BakedGeoModel model,
                          MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                          float partialTick, int packedLight, int packedOverlay, int colour) {
        this.renderPartialTick = partialTick;
        super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, colour);
    }

    @Override
    public void renderCubesOfBone(PoseStack poseStack, GeoBone bone, VertexConsumer buffer,
                                  int packedLight, int packedOverlay, int colour) {
        super.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, colour);

        if (this.animatable == null || !"tail_6".equals(bone.getName())) {
            return;
        }
        float extraPx = this.animatable.getClientTailExtensionPx(this.renderPartialTick);
        if (extraPx <= 0.5F) {
            return;
        }

        // 沿 tail_6 局部 +Z（指向目标的精确射线）逐节克隆真实 3D 砂岩尾节，主贴图与发光遮罩层均自动生效
        int segmentCount = Mth.ceil(extraPx / EXTEND_SEGMENT_STEP_PX);
        for (int i = 1; i <= segmentCount; i++) {
            float zPx = Math.min(i * EXTEND_SEGMENT_STEP_PX, extraPx);
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0F, zPx / 16.0F);
            super.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, colour);
            poseStack.popPose();
        }
    }

    @Override
    public RenderType getRenderType(DuneScorpionEntity animatable, ResourceLocation texture, MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public boolean shouldRender(DuneScorpionEntity entity, Frustum frustum, double x, double y, double z) {
        // 放宽视锥裁剪范围，防止两倍体型长距离伸尾穿刺时在屏幕边缘被裁剪
        return entity.shouldRender(x, y, z) && frustum.isVisible(entity.getBoundingBox().inflate(48.0D));
    }
}
