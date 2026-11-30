package com.pixroom.component;
import com.pixroom.component.dto.ComponentPartData;
import com.pixroom.common.exception.ApiException;
import java.util.*;
public final class PartValidator {
 private PartValidator() {}
 public static void validate(List<ComponentPartData> parts) {
  if(parts==null)return;
  if(parts.size()>8)throw ApiException.badRequest("最多 8 个部件");
  int pixels=0,animated=0; Set<String> keys=new HashSet<>();
  for(var p:parts){
   if(p==null||p.partKey()==null||!p.partKey().matches("[a-zA-Z0-9_-]{1,40}")||!keys.add(p.partKey()))throw ApiException.badRequest("部件标识无效或重复");
   if(p.width()<1||p.height()<1||p.width()>32||p.height()>32)throw ApiException.badRequest("部件尺寸需为 1–32");
   if(p.role()==null||!Set.of("STATIC","MOVABLE","SLOT").contains(p.role()))throw ApiException.badRequest("部件角色无效");
   if(p.animType()==null||!Set.of("NONE","OSCILLATE","ROTATE","FRAME","SWAY","PARTICLE").contains(p.animType()))throw ApiException.badRequest("部件动画无效");
   if(!p.animType().equals("NONE"))animated++;
   pixels+=p.width()*p.height();
   if(Math.abs((long)p.offsetX())>64||Math.abs((long)p.offsetY())>64)throw ApiException.badRequest("部件偏移超出范围");
   if(p.palette()==null||p.palette().size()<2||p.palette().size()>16||p.palette().stream().anyMatch(c->c==null||!c.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")))throw ApiException.badRequest("部件调色板无效");
   if(!p.palette().get(0).matches("#[0-9a-fA-F]{6}00"))throw ApiException.badRequest("部件首色必须透明");
   if(p.data()==null||p.data().size()!=p.width()*p.height()||p.data().stream().anyMatch(i->i==null||i<0||i>=p.palette().size()))throw ApiException.badRequest("部件像素数据无效");
   if(p.anim()!=null&&p.anim().size()>16)throw ApiException.badRequest("动画配置过大");
  }
  if(pixels>4096||animated>4)throw ApiException.badRequest("部件总像素最多 4096，动画部件最多 4 个");
 }
}
