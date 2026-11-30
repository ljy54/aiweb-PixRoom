package com.pixroom.world;

import java.util.*;

/** Persisted per-user aggregate. IDs and all counters survive process restarts. */
public class WorldState {
    public int schemaVersion=1;
    public long version=1, sequence=0, lastReconciledAt;
    public boolean decorationsEnabled=true;
    public String weatherOverride="AUTO", phaseOverride="AUTO";
    public Actor actor=new Actor();
    public List<Placement> placements=new ArrayList<>();
    public List<Proposal> proposals=new ArrayList<>();
    public Map<String,Integer> dailyDecorations=new HashMap<>(), dailyProposals=new HashMap<>(), dailyOffline=new HashMap<>();
    public Map<String,Long> cooldowns=new HashMap<>(), collectionEventIds=new HashMap<>();
    public Set<String> readEvidence=new HashSet<>(), starNights=new HashSet<>(), decoratedEvidence=new HashSet<>(), collection=new HashSet<>();
    public long gardenVersion=1, beachVersion=1, awakeUntil;
    public static class Cell {
        public int x,y;
        public Cell(){} public Cell(int x,int y){this.x=x;this.y=y;}
        @Override public boolean equals(Object o){return o instanceof Cell c && c.x==x && c.y==y;}
        @Override public int hashCode(){return Objects.hash(x,y);}
    }
    public static class Actor {
        public InteractionSpec interaction;
        public String scene="HOME", state="IDLE", activity="REST", activityLabel="歇一会儿", bubble;
        public int x=10,y=11;
        public long startedAt,nextDecisionAt;
        public Long endsAt,pathEndsAt,targetComponentId;
        public String targetName,targetTagsJson;
        public List<Cell> path=new ArrayList<>();
        public List<Cell> savedTravelPath=new ArrayList<>();
        public String travelPhase,targetScene;
        public long approachEndsAt,crossEndsAt,activitySequence;
        public List<String> travelRoute=new ArrayList<>();
        public boolean nightQualified;
    }
    public static class Placement {
        public String id,kind,template,name,source;
        public int x,y,width=1,height=1;
        public boolean active=true,takenOver=false;
        public long createdAt;
        public Long sourceEventId;
    }
    public static class Proposal {
        public String id,template,name,scene="GARDEN",status="PENDING",reason,benefit,completedPlacementId;
        public int x,y,width,height,revision=1;
        public long createdAt,availableAt;
    }
    public static class Scene {
        public String code,name;
        public int width=20,height=14;
        public long version=1;
        public Cell entry;
        public boolean[][] walkable;
        public List<Placement> placements=new ArrayList<>();
        public List<Hotspot> hotspots=new ArrayList<>();
        public List<Portal> portals=new ArrayList<>();
    }
    public record Hotspot(String type,String name,int x,int y,
                          @com.fasterxml.jackson.annotation.JsonIgnore Long componentId,
                          @com.fasterxml.jackson.annotation.JsonIgnore String tagsJson, InteractionSpec interaction){
        public Hotspot(String type,String name,int x,int y,Long componentId,String tagsJson){this(type,name,x,y,componentId,tagsJson,InteractionSpec.defaults(type));}
        public Hotspot(String type,String name,int x,int y){this(type,name,x,y,null,null);}
    }
    public record Portal(String target,int x,int y){}
}



