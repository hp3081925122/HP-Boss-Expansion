package com.hp.bossexpansion.dunescorpion.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * 沙渊巨蝎配置文件定义，支持控制基础属性与技能参数。
 */
public final class DuneScorpionConfig {
    public static ModConfigSpec.DoubleValue MAX_HEALTH;
    public static ModConfigSpec.DoubleValue ATTACK_DAMAGE;
    public static ModConfigSpec.DoubleValue ARMOR;
    public static ModConfigSpec.DoubleValue ARMOR_TOUGHNESS;
    public static ModConfigSpec.DoubleValue MOVEMENT_SPEED;
    public static ModConfigSpec.DoubleValue FOLLOW_RANGE;

    public static ModConfigSpec.DoubleValue KNOCKBACK_SCALE;
    public static ModConfigSpec.DoubleValue TAIL_PIERCE_DAMAGE_MULTIPLIER;
    public static ModConfigSpec.DoubleValue TAIL_PIERCE_RANGE;
    public static ModConfigSpec.IntValue TAIL_PIERCE_POISON_SECONDS;
    public static ModConfigSpec.IntValue TAIL_PIERCE_COOLDOWN_TICKS;

    public static void register(ModConfigSpec.Builder builder) {
        builder.comment("沙渊巨蝎基础属性配置 (仅在实体首次生成时通过NBT标记记录并应用一次，不会覆盖后续指令或KubeJS修改) / Dune Scorpion base attribute settings (applied once on initial spawn via NBT flag)")
                .push("attributes");
        MAX_HEALTH = builder
                .comment("沙渊巨蝎基础最大生命值 / Base max health of Dune Scorpion")
                .defineInRange("maxHealth", 360.0D, 20.0D, 20000.0D);
        ATTACK_DAMAGE = builder
                .comment("沙渊巨蝎基础攻击力 (所有技能伤害均以此基础攻击力乘以对应倍率计算) / Base attack damage of Dune Scorpion (all skill damages scale with this value)")
                .defineInRange("attackDamage", 14.0D, 1.0D, 2000.0D);
        ARMOR = builder
                .comment("沙渊巨蝎基础护甲值 / Base armor of Dune Scorpion")
                .defineInRange("armor", 12.0D, 0.0D, 100.0D);
        ARMOR_TOUGHNESS = builder
                .comment("沙渊巨蝎基础盔甲韧性 / Base armor toughness of Dune Scorpion")
                .defineInRange("armorToughness", 6.0D, 0.0D, 100.0D);
        MOVEMENT_SPEED = builder
                .comment("沙渊巨蝎基础移动速度 / Base movement speed of Dune Scorpion")
                .defineInRange("movementSpeed", 0.26D, 0.05D, 1.0D);
        FOLLOW_RANGE = builder
                .comment("沙渊巨蝎索敌追踪距离 / Follow range of Dune Scorpion")
                .defineInRange("followRange", 52.0D, 16.0D, 128.0D);
        builder.pop();

        builder.comment("沙渊巨蝎战斗与技能配置 / Dune Scorpion combat and skill settings")
                .push("combat");
        KNOCKBACK_SCALE = builder
                .comment("技能击退缩放系数 (实际击退还会受目标击退抗性减免) / Skill knockback scale (also reduced by target knockback resistance)")
                .defineInRange("knockbackScale", 0.60D, 0.0D, 2.0D);
        TAIL_PIERCE_DAMAGE_MULTIPLIER = builder
                .comment("尾针伸长穿刺伤害倍率 (乘以基础攻击力) / Tail Pierce damage multiplier (times base attack damage)")
                .defineInRange("tailPierceDamageMultiplier", 1.45D, 0.1D, 20.0D);
        TAIL_PIERCE_RANGE = builder
                .comment("尾针伸长穿刺最大索敌与突刺距离 (格) / Maximum range of Tail Pierce in blocks")
                .defineInRange("tailPierceRange", 24.0D, 6.0D, 48.0D);
        TAIL_PIERCE_POISON_SECONDS = builder
                .comment("尾针伸长穿刺命中后施加中毒 II 的持续时间 (秒，设为 0 不施加) / Poison II duration in seconds on Tail Pierce hit (0 to disable)")
                .defineInRange("tailPiercePoisonSeconds", 6, 0, 120);
        TAIL_PIERCE_COOLDOWN_TICKS = builder
                .comment("尾针伸长穿刺冷却时间 (刻，20刻=1秒) / Tail Pierce cooldown in ticks")
                .defineInRange("tailPierceCooldownTicks", 60, 10, 6000);
        builder.pop();
    }

    private DuneScorpionConfig() {
    }
}
