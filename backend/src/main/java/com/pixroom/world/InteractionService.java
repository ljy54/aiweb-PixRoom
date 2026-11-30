package com.pixroom.world;
import com.pixroom.component.entity.InteractionPoint;
import com.pixroom.component.mapper.InteractionPointMapper;
import com.pixroom.common.exception.ApiException;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Service;
import java.util.*;
@Service
public class InteractionService {
 private final InteractionPointMapper mapper;
 public InteractionService(InteractionPointMapper mapper){this.mapper=mapper;}
 public List<InteractionPoint> points(long componentId){return mapper.selectList(Wrappers.<InteractionPoint>lambdaQuery().eq(InteractionPoint::getComponentId,componentId));}
 public InteractionSpec resolve(Long componentId,String template,String scene,String type){
  return resolve(mapper.selectList(Wrappers.<InteractionPoint>lambdaQuery().eq(InteractionPoint::getType,type)),componentId,template,scene,type);
 }
 public static InteractionSpec resolve(List<InteractionPoint> rows,Long componentId,String template,String scene,String type){
  if(ActivityType.find(type)==null)return null;
  var row=rows.stream().filter(p->type.equals(p.getType())).filter(p->rank(p,componentId,template,scene)>0)
   .max(Comparator.<InteractionPoint>comparingInt(p->rank(p,componentId,template,scene)).thenComparingInt(p->p.getPriority()==null?0:p.getPriority()).thenComparingLong(p->p.getId()==null?0:p.getId())).orElse(null);
  if(row==null)return InteractionSpec.defaults(type);
  var clips=row.getPropClip()==null?List.<InteractionSpec.PropClip>of():List.of(new InteractionSpec.PropClip(row.getPartKey(),row.getPropClip(),type.equals("SIT_SWING")));
  return new InteractionSpec(type,row.getPartKey(),new InteractionSpec.Offset(n(row.getApproachDx()),n(row.getApproachDy())),new InteractionSpec.Anchor(row.getPartKey(),n(row.getAnchorDx()),n(row.getAnchorDy())),row.getFacing()==null?"left":row.getFacing(),row.getActorClip(),clips,null,row.getDurationMs()==null?"ACTIVITY":row.getDurationMs(),List.of("WHALE","HUMANOID"),row.getPriority()==null?0:row.getPriority(),Integer.valueOf(1).equals(row.getEnabled()));
 }
 private static double n(Double n){return n==null?0:n;}
 private static int rank(InteractionPoint p,Long id,String template,String scene){
  if(p.getComponentId()!=null)return p.getComponentId().equals(id)?3:0;
  if(p.getTemplateCode()!=null)return p.getTemplateCode().equals(template)?2:0;
  return p.getSceneCode()!=null&&p.getSceneCode().equals(scene)?1:0;
 }
 public static void validate(InteractionSpec spec,String scene){
  if(spec==null||!spec.enabled()||ActivityType.find(spec.type())==null||!ActivityType.valueOf(spec.type()).scenes.contains(scene))throw ApiException.badRequest("当前交互不可用");
  if(spec.durationMs()<100||spec.durationMs()>300000)throw ApiException.badRequest("交互时长无效");
 }
}
