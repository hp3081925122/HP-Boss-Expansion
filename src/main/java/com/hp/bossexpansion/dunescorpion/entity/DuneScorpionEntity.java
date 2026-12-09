package com.hp.bossexpansion.dunescorpion.entity;

import com.hp.bossexpansion.api.CricketBoss;
import com.hp.bossexpansion.config.BossExpansionConfig;
import com.hp.bossexpansion.dunescorpion.config.DuneScorpionConfig;
import com.hp.bossexpansion.event.BossCombatEvents;
import com.mojang.logging.LogUtils;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.slf4j.Logger;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/**
 * 沙渊巨蝎 Boss 实体，首期实现尾部伸长穿刺索敌目标技能与完整骨骼动画联动。
 */
public final class DuneScorpionEntity extends Monster implements GeoEntity, CricketBoss {
    public static final String BAR_KEY = "bossbar.hp_boss_expansion.dune_scorpion";
    // 模型整体渲染缩放倍率（放大一倍，所有尾矛起点、原生臂展与伸长像素换算均与此联动）
    public static final float MODEL_SCALE = 2.0F;
    // 从 tail_3 枢轴 (z=39) 到毒针最尖端 (z=105) 经 MODEL_SCALE 缩放后的世界原生直线长度（格）
    public static final double TAIL_NATIVE_REACH_BLOCKS = (66.0D / 16.0D) * MODEL_SCALE;

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NBT_CONFIG_APPLIED = "ConfigAttributesApplied";

    private static final EntityDataAccessor<Integer> DATA_ATTACK = SynchedEntityData.defineId(DuneScorpionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ATTACK_SERIAL = SynchedEntityData.defineId(DuneScorpionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_RAPID_COMBAT = SynchedEntityData.defineId(DuneScorpionEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Vector3f> DATA_PIERCE_TARGET = SynchedEntityData.defineId(DuneScorpionEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> DATA_PIERCE_STAGE = SynchedEntityData.defineId(DuneScorpionEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_PIERCE_STRUCK = SynchedEntityData.defineId(DuneScorpionEntity.class, EntityDataSerializers.BOOLEAN);

    private static final RawAnimation ANIM_IDLE = RawAnimation.begin().thenLoop("animation.dune_scorpion.idle");
    private static final RawAnimation ANIM_WALK = RawAnimation.begin().thenLoop("animation.dune_scorpion.walk");
    private static final RawAnimation ANIM_TAIL_PIERCE = RawAnimation.begin().thenPlay("animation.dune_scorpion.tail_pierce");

    private final ServerBossEvent bossEvent = new ServerBossEvent(
            Component.translatable(BAR_KEY, getDisplayName()),
            BossEvent.BossBarColor.GREEN,
            BossEvent.BossBarOverlay.NOTCHED_10
    );
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private boolean configAttributesApplied;
    private int attackTick;
    private double attackStepAccumulator;
    private int tailPierceCooldown = 20;
    private float lockedYaw;
    private Vec3 lockedPierceTarget = Vec3.ZERO;
    private final Set<Integer> pierceHitIds = new HashSet<>();

    private int clientAnimSerial = -1;
    private int clientImpactSerial = -1;
    private float clientAttackAge;

    public DuneScorpionEntity(EntityType<? extends DuneScorpionEntity> type, Level level) {
        super(type, level);
        this.xpReward = 360;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 360.0D)
                .add(Attributes.ATTACK_DAMAGE, 14.0D)
                .add(Attributes.ARMOR, 12.0D)
                .add(Attributes.ARMOR_TOUGHNESS, 6.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.26D)
                .add(Attributes.FOLLOW_RANGE, 52.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.90D)
                .add(Attributes.STEP_HEIGHT, 2.0D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_ATTACK, DuneScorpionAttack.NONE.id);
        builder.define(DATA_ATTACK_SERIAL, 0);
        builder.define(DATA_RAPID_COMBAT, false);
        builder.define(DATA_PIERCE_TARGET, new Vector3f());
        builder.define(DATA_PIERCE_STAGE, 0);
        builder.define(DATA_PIERCE_STRUCK, false);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new ScorpionCombatGoal(this));
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.72D));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 18.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false,
                candidate -> CricketBoss.isValidCricketTarget(this, candidate)));
    }

    public DuneScorpionAttack getAttack() {
        return DuneScorpionAttack.byId(this.entityData.get(DATA_ATTACK));
    }

    public int getAttackSerial() {
        return this.entityData.get(DATA_ATTACK_SERIAL);
    }

    public boolean isRapidCombat() {
        return this.entityData.get(DATA_RAPID_COMBAT);
    }

    public Vec3 getPierceTargetPos() {
        Vector3f v = this.entityData.get(DATA_PIERCE_TARGET);
        return new Vec3(v.x, v.y, v.z);
    }

    public int getPierceStage() {
        return this.entityData.get(DATA_PIERCE_STAGE);
    }

    public boolean isPierceStruck() {
        return this.entityData.get(DATA_PIERCE_STRUCK);
    }

    public float getActionSpeedMultiplier() {
        return isRapidCombat() ? (float) BossExpansionConfig.NO_PLAYER_ACTION_SPEED.get().doubleValue() : 1.0F;
    }

    public float getClientAttackAge(float partialTick) {
        if (getAttack() == DuneScorpionAttack.NONE) {
            return 0.0F;
        }
        return this.clientAttackAge + partialTick * getActionSpeedMultiplier();
    }

    /**
     * 消费本次突刺命中冲击事件，确保客户端单次技能仅触发一次镜头震动。
     */
    public boolean consumeClientImpactPulse() {
        int serial = getAttackSerial();
        if (isPierceStruck() && this.clientImpactSerial != serial) {
            this.clientImpactSerial = serial;
            return true;
        }
        return false;
    }

    /**
     * 获取突刺态下 tail_3 枢轴的精确世界坐标（未缩放模型局部位于后方 1.11 格、高度 2.02 格，按 MODEL_SCALE 等比放大），供服务端判定与客户端伸尾共用。
     */
    public Vec3 getTailLaunchOrigin() {
        return getTailLaunchOrigin(1.0F);
    }

    /**
     * 按渲染插值获取 tail_3 枢轴的世界坐标，避免客户端移动转向时产生帧间跳动。
     */
    public Vec3 getTailLaunchOrigin(float partialTick) {
        double ex = Mth.lerp(partialTick, this.xo, this.getX());
        double ey = Mth.lerp(partialTick, this.yo, this.getY());
        double ez = Mth.lerp(partialTick, this.zo, this.getZ());
        float bodyYaw = Mth.rotLerp(partialTick, this.yBodyRotO, this.yBodyRot);
        float rad = bodyYaw * Mth.DEG_TO_RAD;
        double forwardX = -Math.sin(rad);
        double forwardZ = Math.cos(rad);
        double backOffset = 1.11D * MODEL_SCALE;
        double heightOffset = 2.02D * MODEL_SCALE;
        return new Vec3(
                ex - forwardX * backOffset,
                ey + heightOffset,
                ez - forwardZ * backOffset
        );
    }

    /**
     * 计算尾矛瞄准权重：Tick 11-13 甩直并对准目标，13-29 保持瞄准，29-34 随回卷释放。
     */
    public static float computeTailAimFactor(float attackAgeTicks) {
        if (attackAgeTicks < 11.0F || attackAgeTicks >= 34.0F) {
            return 0.0F;
        }
        if (attackAgeTicks < 13.0F) {
            return (attackAgeTicks - 11.0F) / 2.0F;
        }
        if (attackAgeTicks <= 29.0F) {
            return 1.0F;
        }
        return 1.0F - (attackAgeTicks - 29.0F) / 5.0F;
    }

    /**
     * 计算尾节直线伸长权重：Tick 12.5-15.0 极速弹射扎入目标，15.0-24.0 定格，24.0-29.0 沿直线高速缩回原长后才回卷。
     */
    public static float computeTailExtendFactor(float attackAgeTicks) {
        if (attackAgeTicks < 12.5F || attackAgeTicks >= 29.0F) {
            return 0.0F;
        }
        if (attackAgeTicks < 15.0F) {
            float t = (attackAgeTicks - 12.5F) / 2.5F;
            return 1.0F - (1.0F - t) * (1.0F - t);
        }
        if (attackAgeTicks <= 24.0F) {
            return 1.0F;
        }
        float t = (attackAgeTicks - 24.0F) / 5.0F;
        return 1.0F - t * t;
    }

    /**
     * 计算当前渲染帧需要额外伸长的尾骨像素长度（模型局部像素单位，世界每格对应 16 / MODEL_SCALE 像素），确保毒针尖端精准抵达锁定目标。
     */
    public float getClientTailExtensionPx(float partialTick) {
        if (getAttack() != DuneScorpionAttack.TAIL_PIERCE) {
            return 0.0F;
        }
        float extend = computeTailExtendFactor(getClientAttackAge(partialTick));
        if (extend <= 0.001F) {
            return 0.0F;
        }
        double dist = getTailLaunchOrigin(partialTick).distanceTo(getPierceTargetPos());
        double extraBlocks = Math.max(0.0D, dist - TAIL_NATIVE_REACH_BLOCKS);
        return (float) (extraBlocks * (16.0D / MODEL_SCALE) * extend);
    }

    /**
     * 仅在首次生成时写入一次配置文件基础属性，避免覆盖外部指令或 KubeJS 修改。
     */
    private void applyConfigAttributesOnce() {
        if (this.configAttributesApplied) {
            return;
        }
        setBaseAttribute(Attributes.MAX_HEALTH, DuneScorpionConfig.MAX_HEALTH.get());
        setBaseAttribute(Attributes.ATTACK_DAMAGE, DuneScorpionConfig.ATTACK_DAMAGE.get());
        setBaseAttribute(Attributes.ARMOR, DuneScorpionConfig.ARMOR.get());
        setBaseAttribute(Attributes.ARMOR_TOUGHNESS, DuneScorpionConfig.ARMOR_TOUGHNESS.get());
        setBaseAttribute(Attributes.MOVEMENT_SPEED, DuneScorpionConfig.MOVEMENT_SPEED.get());
        setBaseAttribute(Attributes.FOLLOW_RANGE, DuneScorpionConfig.FOLLOW_RANGE.get());
        this.setHealth(this.getMaxHealth());
        this.configAttributesApplied = true;
    }

    private void setBaseAttribute(Holder<Attribute> attr, double val) {
        AttributeInstance inst = this.getAttribute(attr);
        if (inst != null) {
            inst.setBaseValue(val);
        }
    }

    @Override
    public void tick() {
        super.tick();

        if (this.level().isClientSide) {
            tickClientTimer();
            return;
        }

        ServerLevel serverLevel = (ServerLevel) this.level();
        applyConfigAttributesOnce();

        LivingEntity curTarget = this.getTarget();
        if (curTarget != null && !canAffectVictim(curTarget)) {
            super.setTarget(null);
        }

        if (this.tickCount % 10 == 0) {
            boolean shouldRapid = BossExpansionConfig.CRICKET_MODE_ENABLED.get() && !CricketBoss.hasNearbySurvivalPlayer(this);
            if (shouldRapid != isRapidCombat()) {
                this.entityData.set(DATA_RAPID_COMBAT, shouldRapid);
            }
        }

        if (this.tailPierceCooldown > 0 && getAttack() == DuneScorpionAttack.NONE) {
            this.tailPierceCooldown--;
        }

        if (getAttack() != DuneScorpionAttack.NONE) {
            tickActiveAttack(serverLevel);
        }

        this.bossEvent.setProgress(Mth.clamp(this.getHealth() / Math.max(1.0F, this.getMaxHealth()), 0.0F, 1.0F));
    }

    private void tickClientTimer() {
        DuneScorpionAttack current = getAttack();
        int serial = getAttackSerial();
        if (current == DuneScorpionAttack.NONE) {
            this.clientAttackAge = 0.0F;
            return;
        }
        if (serial != this.clientAnimSerial) {
            this.clientAttackAge = 0.0F;
        }
        this.clientAttackAge += getActionSpeedMultiplier();
    }

    public void startTailPierce(LivingEntity target) {
        if (this.level().isClientSide || target == null || !target.isAlive()) {
            return;
        }
        this.getNavigation().stop();
        this.attackTick = 0;
        this.attackStepAccumulator = 0.0D;
        this.pierceHitIds.clear();
        facePointInstant(target.position());
        this.lockedYaw = this.yBodyRot;
        this.lockedPierceTarget = computeAimPoint(target);

        this.entityData.set(DATA_ATTACK, DuneScorpionAttack.TAIL_PIERCE.id);
        this.entityData.set(DATA_ATTACK_SERIAL, getAttackSerial() + 1);
        this.entityData.set(DATA_PIERCE_STAGE, 1);
        this.entityData.set(DATA_PIERCE_STRUCK, false);
        syncPierceTarget(this.lockedPierceTarget);

        playBossSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.4F, 0.72F);
        playBossSound(SoundEvents.SPIDER_AMBIENT, 1.3F, 0.52F);
        LOGGER.debug("DuneScorpion [id={}] started TAIL_PIERCE toward target={} pos=({}, {}, {}) dist={}",
                this.getId(), target.getName().getString(),
                String.format("%.2f", this.lockedPierceTarget.x),
                String.format("%.2f", this.lockedPierceTarget.y),
                String.format("%.2f", this.lockedPierceTarget.z),
                String.format("%.2f", getTailLaunchOrigin().distanceTo(this.lockedPierceTarget)));
    }

    private void tickActiveAttack(ServerLevel level) {
        DuneScorpionAttack current = getAttack();
        if (current == DuneScorpionAttack.NONE) {
            return;
        }
        double speed = getActionSpeedMultiplier();
        this.attackStepAccumulator += speed;
        int steps = Math.max(1, (int) Math.floor(this.attackStepAccumulator));
        this.attackStepAccumulator -= steps;

        for (int i = 0; i < steps; i++) {
            this.attackTick++;
            if (current == DuneScorpionAttack.TAIL_PIERCE) {
                tickTailPierceStep(level, this.getTarget());
            }
            if (this.attackTick >= current.durationTicks) {
                finishCurrentAttack();
                return;
            }
        }
    }

    private void tickTailPierceStep(ServerLevel level, LivingEntity target) {
        int t = this.attackTick;
        this.getNavigation().stop();
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);

        if (t <= 9) {
            // 蓄力前半段实时跟踪索敌目标，预留末端 2 刻锁定窗口供玩家极限规避
            if (target != null && target.isAlive()) {
                facePointSmooth(target.position(), 22.0F);
                this.lockedYaw = this.yBodyRot;
                this.lockedPierceTarget = computeAimPoint(target);
                syncPierceTarget(this.lockedPierceTarget);
            }
            if (t == 6) {
                playBossSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.35F, 1.35F);
            }
        } else if (t == 10) {
            // 锁定最终三维落点，触发高音锁定警示
            if (target != null && target.isAlive()) {
                facePointSmooth(target.position(), 28.0F);
                this.lockedYaw = this.yBodyRot;
                this.lockedPierceTarget = computeAimPoint(target);
                syncPierceTarget(this.lockedPierceTarget);
            }
            playBossSound(SoundEvents.GUARDIAN_ATTACK, 1.0F, 1.45F);
        } else if (t == 12) {
            // 极速伸尾甩出，锁定朝向进入穿刺阶段
            lockBodyYaw(this.lockedYaw);
            this.entityData.set(DATA_PIERCE_STAGE, 2);
            playBossSound(SoundEvents.TRIDENT_THROW.value(), 1.6F, 0.78F);
            playBossSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 0.65F);
        } else if (t == 13 || t == 14 || t == 15) {
            lockBodyYaw(this.lockedYaw);
            Vec3 origin = getTailLaunchOrigin();
            Vec3 end = this.lockedPierceTarget;
            double reachRatio = t == 13 ? 0.60D : 1.0D;
            Vec3 currentTip = origin.lerp(end, reachRatio);
            performTailPierceDamage(level, origin, currentTip, t >= 14);
            if (t == 14) {
                this.entityData.set(DATA_PIERCE_STRUCK, true);
                playBossSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.65F, 0.72F);
                playBossSound(SoundEvents.TRIDENT_HIT, 1.55F, 0.75F);
                level.sendParticles(
                        new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SANDSTONE.defaultBlockState()),
                        end.x, end.y, end.z, 18, 0.55D, 0.55D, 0.55D, 0.15D
                );
            }
        } else if (t <= 24) {
            // 扎入目标点短暂定格与震颤
            lockBodyYaw(this.lockedYaw);
        } else {
            // 弹性缩回高拱姿态
            lockBodyYaw(this.lockedYaw);
            if (t == 25) {
                this.entityData.set(DATA_PIERCE_STAGE, 3);
                playBossSound(SoundEvents.SPIDER_STEP, 1.2F, 0.65F);
            }
        }
    }

    /**
     * 沿尾基到当前伸长尖端的线段以及落点执行穿刺伤害、中毒与受击退抗性影响的克制击退。
     */
    private void performTailPierceDamage(ServerLevel level, Vec3 origin, Vec3 currentTip, boolean includeImpactBurst) {
        double damageMult = DuneScorpionConfig.TAIL_PIERCE_DAMAGE_MULTIPLIER.get();
        double minX = Math.min(origin.x, currentTip.x) - 3.2D;
        double minY = Math.min(origin.y, currentTip.y) - 3.2D;
        double minZ = Math.min(origin.z, currentTip.z) - 3.2D;
        double maxX = Math.max(origin.x, currentTip.x) + 3.2D;
        double maxY = Math.max(origin.y, currentTip.y) + 3.2D;
        double maxZ = Math.max(origin.z, currentTip.z) + 3.2D;
        AABB queryBox = new AABB(minX, minY, minZ, maxX, maxY, maxZ);

        Vec3 strikeDir = currentTip.subtract(origin);
        Vec3 horizontalDir = new Vec3(strikeDir.x, 0.0D, strikeDir.z);
        if (horizontalDir.lengthSqr() < 1.0E-5D) {
            horizontalDir = Vec3.directionFromRotation(0.0F, this.lockedYaw);
        } else {
            horizontalDir = horizontalDir.normalize();
        }

        int poisonSec = DuneScorpionConfig.TAIL_PIERCE_POISON_SECONDS.get();
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, queryBox, this::canAffectVictim)) {
            if (this.pierceHitIds.contains(victim.getId())) {
                continue;
            }
            Vec3 victimCenter = victim.position().add(0.0D, victim.getBbHeight() * 0.5D, 0.0D);
            double lineDist = distanceToSegment(victimCenter, origin, currentTip);
            double tipDist = victimCenter.distanceTo(currentTip);
            double bodyPad = victim.getBbWidth() * 0.5D;
            boolean hitCorridor = lineDist <= 1.55D + bodyPad;
            boolean hitBurst = includeImpactBurst && tipDist <= 2.45D + bodyPad;
            if (!hitCorridor && !hitBurst) {
                continue;
            }

            this.pierceHitIds.add(victim.getId());
            float damage = (float) Math.max(1.0D, this.getAttributeValue(Attributes.ATTACK_DAMAGE) * damageMult);
            if (victim.hurt(this.damageSources().mobAttack(this), damage)) {
                applyResistedKnockback(victim, horizontalDir, 0.42D, 0.16D);
                if (poisonSec > 0) {
                    victim.addEffect(new MobEffectInstance(MobEffects.POISON, poisonSec * 20, 1));
                }
                BossCombatEvents.applyAntiHealIfEligible(this, victim);
            }
        }
    }

    /**
     * 克制击退并严格按目标击退抗性减免位移，避免把目标打飞过远。
     */
    private void applyResistedKnockback(LivingEntity victim, Vec3 horizontalDir, double basePush, double baseLift) {
        double kbScale = DuneScorpionConfig.KNOCKBACK_SCALE.get();
        double resist = Mth.clamp(victim.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0D, 1.0D);
        double factor = (1.0D - resist) * kbScale;
        if (factor <= 0.01D) {
            return;
        }
        Vec3 cur = victim.getDeltaMovement();
        victim.setDeltaMovement(
                cur.x * 0.5D + horizontalDir.x * basePush * factor,
                Math.min(0.42D, Math.max(cur.y, baseLift * factor)),
                cur.z * 0.5D + horizontalDir.z * basePush * factor
        );
        victim.hurtMarked = true;
    }

    private Vec3 computeAimPoint(LivingEntity target) {
        Vec3 origin = getTailLaunchOrigin();
        Vec3 desired = target.position().add(0.0D, Mth.clamp(target.getBbHeight() * 0.55D, 0.5D, 1.6D), 0.0D);
        Vec3 delta = desired.subtract(origin);
        double maxRange = DuneScorpionConfig.TAIL_PIERCE_RANGE.get();
        double dist = delta.length();
        if (dist < 4.5D) {
            Vec3 fwd = Vec3.directionFromRotation(0.0F, this.yBodyRot);
            desired = origin.add(fwd.x * 6.5D, -2.4D, fwd.z * 6.5D);
        } else if (dist > maxRange) {
            desired = origin.add(delta.scale(maxRange / dist));
        }

        // 射线检测阻挡方块，防止尾针隔着厚实山体虚空穿墙
        HitResult clip = this.level().clip(new ClipContext(origin, desired, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (clip.getType() == HitResult.Type.BLOCK) {
            Vec3 hitLoc = clip.getLocation();
            if (hitLoc.distanceToSqr(origin) > 9.0D) {
                return hitLoc;
            }
        }
        return desired;
    }

    private void syncPierceTarget(Vec3 pos) {
        this.entityData.set(DATA_PIERCE_TARGET, new Vector3f((float) pos.x, (float) pos.y, (float) pos.z));
    }

    private void finishCurrentAttack() {
        this.entityData.set(DATA_ATTACK, DuneScorpionAttack.NONE.id);
        this.entityData.set(DATA_PIERCE_STAGE, 0);
        this.entityData.set(DATA_PIERCE_STRUCK, false);
        this.attackTick = 0;
        this.attackStepAccumulator = 0.0D;
        this.pierceHitIds.clear();

        int baseCd = DuneScorpionConfig.TAIL_PIERCE_COOLDOWN_TICKS.get();
        if (isRapidCombat()) {
            baseCd = Math.max(12, (int) Math.round(baseCd * BossExpansionConfig.NO_PLAYER_COOLDOWN_SCALE.get()));
        }
        this.tailPierceCooldown = baseCd;
    }

    private void facePointInstant(Vec3 pos) {
        double dx = pos.x - this.getX();
        double dz = pos.z - this.getZ();
        if (dx * dx + dz * dz < 1.0E-5D) {
            return;
        }
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
        setBodyYawSmooth(yaw);
    }

    private void facePointSmooth(Vec3 pos, float maxTurnDeg) {
        double dx = pos.x - this.getX();
        double dz = pos.z - this.getZ();
        if (dx * dx + dz * dz < 1.0E-5D) {
            return;
        }
        float targetYaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
        float nextYaw = Mth.approachDegrees(this.yBodyRot, targetYaw, maxTurnDeg);
        setBodyYawSmooth(nextYaw);
    }

    /**
     * 更新当前朝向但保留上一刻 yRotO/yBodyRotO/yHeadRotO，确保客户端平滑插值、避免头部与躯干抽搐抖动。
     */
    private void setBodyYawSmooth(float yaw) {
        this.setYRot(yaw);
        this.yBodyRot = yaw;
        this.yHeadRot = yaw;
    }

    private void lockBodyYaw(float yaw) {
        this.setYRot(yaw);
        this.yBodyRot = yaw;
        this.yHeadRot = yaw;
    }

    private boolean canAffectVictim(LivingEntity candidate) {
        if (candidate == null || candidate == this || !candidate.isAlive() || candidate instanceof ArmorStand) {
            return false;
        }
        if (candidate instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        if (candidate.getType() == this.getType()) {
            return false;
        }
        return !this.isAlliedTo(candidate) && candidate.attackable();
    }

    private void playBossSound(SoundEvent sound, float volume, float pitch) {
        this.level().playSound(null, this.getX(), this.getY() + 3.0D, this.getZ(), sound, SoundSource.HOSTILE, volume, pitch);
    }

    private static double horizontalDist(Vec3 a, Vec3 b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static double distanceToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double lenSq = ab.lengthSqr();
        if (lenSq < 1.0E-5D) {
            return p.distanceTo(a);
        }
        double t = Mth.clamp(p.subtract(a).dot(ab) / lenSq, 0.0D, 1.0D);
        return p.distanceTo(a.add(ab.scale(t)));
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        this.bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        this.bossEvent.removePlayer(player);
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean(NBT_CONFIG_APPLIED, this.configAttributesApplied);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.configAttributesApplied = tag.getBoolean(NBT_CONFIG_APPLIED);
        if (this.hasCustomName()) {
            this.bossEvent.setName(this.getDisplayName());
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "locomotion", 4, state -> {
            if (getAttack() != DuneScorpionAttack.NONE) {
                return PlayState.STOP;
            }
            if (state.isMoving()) {
                return state.setAndContinue(ANIM_WALK);
            }
            return state.setAndContinue(ANIM_IDLE);
        }));

        controllers.add(new AnimationController<>(this, "action", 2, state -> {
            int serial = getAttackSerial();
            DuneScorpionAttack current = getAttack();
            if (current == DuneScorpionAttack.NONE) {
                state.getController().forceAnimationReset();
                return PlayState.STOP;
            }
            if (serial != this.clientAnimSerial) {
                this.clientAnimSerial = serial;
                state.getController().forceAnimationReset();
            }
            if (current == DuneScorpionAttack.TAIL_PIERCE) {
                return state.setAndContinue(ANIM_TAIL_PIERCE);
            }
            return PlayState.STOP;
        }).setAnimationSpeedHandler(entity -> (double) entity.getActionSpeedMultiplier()));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    /**
     * 沙渊巨蝎战斗 AI：保持面向索敌目标，并在射程与冷却就绪时释放尾部伸长穿刺。
     */
    private static final class ScorpionCombatGoal extends Goal {
        private final DuneScorpionEntity scorpion;

        ScorpionCombatGoal(DuneScorpionEntity scorpion) {
            this.scorpion = scorpion;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = this.scorpion.getTarget();
            return target != null && target.isAlive();
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity target = this.scorpion.getTarget();
            return (target != null && target.isAlive()) || this.scorpion.getAttack() != DuneScorpionAttack.NONE;
        }

        @Override
        public void stop() {
            this.scorpion.getNavigation().stop();
        }

        @Override
        public void tick() {
            LivingEntity target = this.scorpion.getTarget();
            if (target == null || !target.isAlive()) {
                return;
            }
            if (this.scorpion.getAttack() != DuneScorpionAttack.NONE) {
                return;
            }

            this.scorpion.getLookControl().setLookAt(target, 30.0F, 30.0F);
            double dist = horizontalDist(this.scorpion.position(), target.position());
            double maxRange = DuneScorpionConfig.TAIL_PIERCE_RANGE.get();

            if (this.scorpion.tailPierceCooldown <= 0 && dist <= maxRange && this.scorpion.hasLineOfSight(target)) {
                this.scorpion.startTailPierce(target);
                return;
            }

            if (dist > 8.5D) {
                this.scorpion.getNavigation().moveTo(target, 1.05D);
            } else {
                this.scorpion.getNavigation().stop();
                this.scorpion.facePointSmooth(target.position(), 12.0F);
            }
        }
    }
}
