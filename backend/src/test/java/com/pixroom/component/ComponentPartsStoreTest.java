package com.pixroom.component;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pixroom.component.dto.ComponentPartData;
import com.pixroom.component.entity.*;
import com.pixroom.component.mapper.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class ComponentPartsStoreTest {
 @Test void saveReadAndRemixPreservePartData(){
  var mapper=mock(ComponentPartMapper.class);var interactions=mock(InteractionPointMapper.class);
  var store=new ComponentPartsStore(mapper,interactions,new ObjectMapper());
  var rows=new ArrayList<ComponentPart>();
  when(mapper.insert(any(ComponentPart.class))).thenAnswer(a->{rows.add(a.getArgument(0));return 1;});
  when(mapper.selectList(any())).thenAnswer(a->new ArrayList<>(rows));
  when(interactions.selectList(any())).thenReturn(List.of());
  var value=new ComponentPartData("seat","MOVABLE",2,3,2,2,List.of("#00000000","#FFFFFF"),List.of(0,1,1,0),4,"OSCILLATE",Map.of("periodMs",1800),null);
  store.save(7,List.of(value));assertEquals(List.of(value),store.read(7));assertEquals(7,rows.get(0).getComponentId());
  store.copy(7,8);assertEquals(8,rows.get(1).getComponentId());
  verify(mapper,times(2)).delete(any(com.baomidou.mybatisplus.core.conditions.Wrapper.class));
 }
 @Test void missingPartsInLegacyRequestDoesNotEraseParts(){var mapper=mock(ComponentPartMapper.class);var store=new ComponentPartsStore(mapper,mock(InteractionPointMapper.class),new ObjectMapper());store.save(1,null);verifyNoInteractions(mapper);}
}
