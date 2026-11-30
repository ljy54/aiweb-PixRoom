package com.pixroom.world;
import com.pixroom.component.entity.InteractionPoint;
import com.pixroom.common.exception.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class InteractionServiceTest {
 InteractionPoint point(Long id,String template,String scene,int priority,boolean enabled){var p=new InteractionPoint();p.setId(1L);p.setComponentId(id);p.setTemplateCode(template);p.setSceneCode(scene);p.setType("SEAT");p.setPriority(priority);p.setEnabled(enabled?1:0);p.setDurationMs(1234L);return p;}
 @Test void resolvesSpecificityBeforePriority(){var instance=point(5L,null,null,0,true);var template=point(null,"chair",null,99,true);var scene=point(null,null,"HOME",100,true);assertEquals(0,InteractionService.resolve(List.of(instance,template,scene),5L,"chair","HOME","SEAT").priority());assertEquals(99,InteractionService.resolve(List.of(template,scene),5L,"chair","HOME","SEAT").priority());assertEquals(100,InteractionService.resolve(List.of(scene),5L,"chair","HOME","SEAT").priority());}
 @Test void disabledOverrideDoesNotFallThrough(){var s=InteractionService.resolve(List.of(point(5L,null,null,1,false)),5L,null,"HOME","SEAT");assertFalse(s.enabled());assertThrows(ApiException.class,()->InteractionService.validate(s,"HOME"));}
 @Test void fallbackAndInvalidTypes(){assertEquals("ACTIVITY",InteractionService.resolve(List.of(),null,null,"HOME","REST").duration());assertNull(InteractionService.resolve(List.of(),null,null,"HOME","BAD"));assertThrows(ApiException.class,()->InteractionService.validate(InteractionSpec.defaults("SIT_SWING"),"BEACH"));}
 @Test void exposesOnlyPublicSpecFields()throws Exception{var s=InteractionService.resolve(List.of(point(5L,null,null,1,true)),5L,null,"HOME","SEAT");assertEquals(1234,s.durationMs());var json=new ObjectMapper().writeValueAsString(new WorldState.Hotspot("SEAT","seat",1,2,5L,"private",s));assertTrue(json.contains("interaction"));assertFalse(json.contains("private"));assertFalse(json.contains("componentId"));}
}
