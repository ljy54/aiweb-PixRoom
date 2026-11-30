package com.pixroom.pet.vo;

/** 每日首次进入房间的问候；shown=false 表示今天已经问候过。 */
public record PetGreetingVO(String line, boolean shown) {
}
