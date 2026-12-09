package com.hp.bossexpansion.dunescorpion.registry;

import com.hp.bossexpansion.BossExpansion;
import com.hp.bossexpansion.dunescorpion.entity.DuneScorpionEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 沙渊巨蝎实体与物品注册表。
 */
public final class DuneScorpionRegistry {
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, BossExpansion.MOD_ID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, BossExpansion.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<DuneScorpionEntity>> DUNE_SCORPION = ENTITIES.register("dune_scorpion",
            () -> EntityType.Builder.of(DuneScorpionEntity::new, MobCategory.MONSTER)
                    .sized(4.6F, 3.6F)
                    .fireImmune()
                    .clientTrackingRange(12)
                    .updateInterval(2)
                    .build(BossExpansion.MOD_ID + ":dune_scorpion"));

    public static final DeferredHolder<Item, Item> DUNE_SCORPION_SPAWN_EGG = ITEMS.register("dune_scorpion_spawn_egg",
            () -> new DeferredSpawnEggItem(DUNE_SCORPION, 0xD8B483, 0x35D6A9, new Item.Properties()));

    private DuneScorpionRegistry() {
    }
}
