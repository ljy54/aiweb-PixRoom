package com.pixroom.pet.vo;

import java.time.LocalDateTime;

public record PetActionVO(PetVO pet, String message, LocalDateTime cooldownUntil) {
}
