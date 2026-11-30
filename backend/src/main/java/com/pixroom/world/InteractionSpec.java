package com.pixroom.world;
import java.util.List;
public record InteractionSpec(String type,String partKey,Offset approach,Anchor anchor,String facing,
 String actorClip,List<PropClip> propClips,Camera camera,Object duration,List<String> forms,int priority,boolean enabled){
 public record Offset(double dx,double dy){}
 public record Anchor(String part,double dx,double dy){}
 public record PropClip(String part,String clip,boolean bindActor){}
 public record Camera(double zoom,String focus){}
 public static InteractionSpec defaults(String type){
  var a=ActivityType.find(type);if(a==null)return null;
  return new InteractionSpec(type,null,new Offset(0,0),new Anchor(null,0,0),"left",type.toLowerCase(),List.of(),null,"ACTIVITY",List.of("WHALE","HUMANOID"),0,true);
 }
 public long durationMs(){return duration instanceof Number n?n.longValue():ActivityType.valueOf(type).durationMs;}
}
