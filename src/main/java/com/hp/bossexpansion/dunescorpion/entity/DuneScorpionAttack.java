package com.hp.bossexpansion.dunescorpion.entity;

/**
 * 沙渊巨蝎技能动作枚举。
 */
public enum DuneScorpionAttack {
    NONE(0, 0, null),
    TAIL_PIERCE(1, 42, "animation.dune_scorpion.tail_pierce");

    public final int id;
    public final int durationTicks;
    public final String animation;

    DuneScorpionAttack(int id, int durationTicks, String animation) {
        this.id = id;
        this.durationTicks = durationTicks;
        this.animation = animation;
    }

    public static DuneScorpionAttack byId(int id) {
        for (DuneScorpionAttack attack : values()) {
            if (attack.id == id) {
                return attack;
            }
        }
        return NONE;
    }
}
