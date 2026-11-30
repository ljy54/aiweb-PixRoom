package com.pixroom.pet.vo;

import java.time.LocalDateTime;
import java.util.Map;

public record PetVO(
        Long id,
        String name,
        String species,
        Map<String, String> palette,
        int level,
        int exp,
        int expToNext,
        int mood,
        int energy,
        int hunger,
        LocalDateTime lastTickAt,
        String form,
        Map<String, String> appearance,
        com.pixroom.pet.PetPersona persona
) {
    public PetVO(Long id, String name, String species, Map<String,String> palette, int level, int exp,
                 int expToNext, int mood, int energy, int hunger, LocalDateTime lastTickAt) {
        this(id,name,species,palette,level,exp,expToNext,mood,energy,hunger,lastTickAt,"WHALE",null,null);
    }
}
