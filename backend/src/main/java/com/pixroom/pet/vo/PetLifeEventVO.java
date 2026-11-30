package com.pixroom.pet.vo;

import com.pixroom.pet.entity.PetLifeEvent;

import java.time.LocalDateTime;

public record PetLifeEventVO(Long id, String scene, String eventType, String origin,
                             String title, String detail, Long componentId,
                             LocalDateTime occurredAt) {

    public static PetLifeEventVO from(PetLifeEvent event) {
        return new PetLifeEventVO(event.getId(), event.getScene(), event.getEventType(),
                event.getOrigin(), event.getTitle(), event.getDetail(),
                event.getComponentId(), event.getOccurredAt());
    }
}
