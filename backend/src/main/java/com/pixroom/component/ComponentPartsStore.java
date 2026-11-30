package com.pixroom.component;
import com.pixroom.component.dto.ComponentPartData;
import com.pixroom.component.entity.*;
import com.pixroom.component.mapper.*;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.stereotype.Service;
import java.util.*;
@Service
public class ComponentPartsStore {
 private final ComponentPartMapper parts; private final InteractionPointMapper interactions; private final ObjectMapper json;
 public ComponentPartsStore(ComponentPartMapper parts,InteractionPointMapper interactions,ObjectMapper json){this.parts=parts;this.interactions=interactions;this.json=json;}
 public List<ComponentPartData> read(long id){return parts.selectList(Wrappers.<ComponentPart>lambdaQuery().eq(ComponentPart::getComponentId,id).orderByAsc(ComponentPart::getZ)).stream().map(p->{try{return new ComponentPartData(p.getPartKey(),p.getRole(),p.getOffsetX(),p.getOffsetY(),p.getWidth(),p.getHeight(),json.readValue(p.getPaletteJson(),new TypeReference<>(){}),json.readValue(p.getPixelsJson(),new TypeReference<>(){}),p.getZ(),p.getAnimType(),p.getAnimJson()==null?Map.of():json.readValue(p.getAnimJson(),new TypeReference<>(){}),p.getColorSlot());}catch(Exception e){throw new IllegalStateException("Invalid stored part: "+p.getId(),e);}}).toList();}
 public List<InteractionPoint> interactions(long id){return interactions.selectList(Wrappers.<InteractionPoint>lambdaQuery().eq(InteractionPoint::getComponentId,id));}
 public void save(long id,List<ComponentPartData> values){
  if(values==null)return; PartValidator.validate(values);
  parts.delete(Wrappers.<ComponentPart>lambdaQuery().eq(ComponentPart::getComponentId,id));
  for(var v:values){var p=new ComponentPart();p.setComponentId(id);p.setPartKey(v.partKey());p.setRole(v.role());p.setOffsetX(v.offsetX());p.setOffsetY(v.offsetY());p.setWidth(v.width());p.setHeight(v.height());p.setZ(v.z());p.setAnimType(v.animType());p.setColorSlot(v.colorSlot());
   try{p.setPaletteJson(json.writeValueAsString(v.palette()));p.setPixelsJson(json.writeValueAsString(v.data()));p.setAnimJson(json.writeValueAsString(v.anim()));}catch(Exception e){throw new IllegalArgumentException(e);}parts.insert(p);
  }
 }
 public void copy(long from,long to){save(to,read(from));for(var i:interactions(from)){i.setId(null);i.setComponentId(to);interactions.insert(i);}}
}
