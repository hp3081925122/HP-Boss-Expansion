package com.hp.bossexpansion.zephyrarch.worldgen;

import com.hp.bossexpansion.BossExpansion;
import com.hp.bossexpansion.zephyrarch.registry.ZephyrarchRegistry;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;

import java.util.Optional;

public final class ZephyrCourtStructure extends Structure {
    public static final MapCodec<ZephyrCourtStructure> CODEC =
            JigsawStructure.CODEC.xmap(ZephyrCourtStructure::new, court -> court.layout);
    private static final String PATH = BossExpansion.MOD_ID + ":zephyr_court/";
    private static final int SECTION = 8;
    private final JigsawStructure layout;

    private ZephyrCourtStructure(JigsawStructure layout) {
        super(layout.getModifiedStructureSettings());
        this.layout = layout;
    }

    @Override
    public StructureType<?> type() {
        return ZephyrarchRegistry.ZEPHYR_COURT.get();
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        return layout.findGenerationPoint(context).map(stub -> new GenerationStub(stub.position(), output -> {
            var pieces = stub.getPiecesBuilder().build().pieces();
            // 保留原拼图池的塔身作为定位模板，按旋转后的连接点取样，避免跨区块分段取高。
            for (var piece : pieces) {
                if (!(piece instanceof PoolElementStructurePiece tower)) continue;
                var rotation = tower.getRotation();
                var joints = tower.getElement().getShuffledJigsawBlocks(context.structureTemplateManager(),
                        tower.getPosition(), rotation, context.random());
                for (var joint : joints) {
                    if (joint.nbt() == null || !(PATH + "foot").equals(joint.nbt().getString("name"))) continue;
                    var anchor = joint.pos();
                    var landing = surface(context, anchor.offset(new BlockPos(0, 0, 1).rotate(rotation)));
                    if (landing == null) return;
                    int lift = Math.max(0, landing.y() + SECTION - anchor.getY());
                    if (pieces.stream().anyMatch(p -> p.getBoundingBox().maxY() + lift >= context.heightAccessor().getMaxBuildHeight())) return;
                    for (var part : pieces) {
                        if (part == tower) continue;
                        if (lift > 0) part.move(0, lift, 0);
                        output.addPiece(part);
                    }
                    // 所有塔段均为七格宽，连接点位于模板的第三列偏移、第二行偏移处。
                    var origin = anchor.above(lift).offset(new BlockPos(-3, 0, -2).rotate(rotation));
                    int remaining = origin.getY() - landing.y();
                    int index = 0;
                    while (remaining >= SECTION) {
                        add(context, output, rotation, origin.below(SECTION - 1), index++ % 2 == 0 ? "lit_section" : "section");
                        origin = origin.below(SECTION);
                        remaining -= SECTION;
                    }
                    for (int i = 0; i < remaining; i++) add(context, output, rotation, origin.below(i), "short_section");
                    add(context, output, rotation, origin.below(remaining), landing.water() ? "dock" : "foundation");
                    return;
                }
            }
            // 允许数据包移除登塔接口后继续使用原拼图布局。
            pieces.forEach(output::addPiece);
        }));
    }

    private record Landing(int y, boolean water) {}

    private static Landing surface(GenerationContext context, BlockPos pos) {
        var generator = context.chunkGenerator();
        var level = context.heightAccessor();
        var solid = Heightmap.Types.MOTION_BLOCKING_NO_LEAVES.isOpaque();
        // 超平坦的水层可能被移到装饰阶段，直接读取预设层才能得到正确的水位。
        if (generator instanceof FlatLevelSource flat) {
            int y = level.getMinBuildHeight();
            Landing top = null;
            for (var layer : flat.settings().getLayersInfo()) {
                y += layer.getHeight();
                var state = layer.getBlockState();
                if (layer.getHeight() > 0 && solid.test(state)) {
                    boolean water = state.getFluidState().is(FluidTags.WATER);
                    top = new Landing(water ? y : y - 1, water);
                }
            }
            return top;
        }
        var column = generator.getBaseColumn(pos.getX(), pos.getZ(), level, context.randomState());
        for (int y = level.getMaxBuildHeight() - 1; y >= level.getMinBuildHeight(); y--) {
            var state = column.getBlock(y);
            if (!solid.test(state)) continue;
            boolean water = state.getFluidState().is(FluidTags.WATER);
            return new Landing(water ? y + 1 : y, water);
        }
        return null;
    }

    private static void add(GenerationContext context, StructurePiecesBuilder output, Rotation rotation, BlockPos origin, String name) {
        var manager = context.structureTemplateManager();
        var element = StructurePoolElement.single(PATH + name).apply(StructureTemplatePool.Projection.RIGID);
        output.addPiece(new PoolElementStructurePiece(manager, element, origin, element.getGroundLevelDelta(),
                rotation, element.getBoundingBox(manager, origin, rotation), LiquidSettings.IGNORE_WATERLOGGING));
    }
}
