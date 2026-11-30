package com.pixroom.pet.vo;

/** 宠物与主人的关系快照，用于提示词（不直接展示原始内部值）。 */
public record PetRelationshipVO(
        int affinity,
        int trust,
        int missing,
        int boredom,
        int curiosity,
        long hoursSinceSeen,
        int chatCount
) {
}
