package com.pixroom.world;

import java.util.List;

/** The public actor contract excludes internal travel timing, counters and interest evidence. */
public final class WorldActor {
    public final String scene,state,activity,activityLabel,bubble,travelPhase,targetScene;
    public final int x,y;
    public final long startedAt,nextDecisionAt;
    public final Long endsAt,pathEndsAt;
    public final Long targetComponentId;
    public final InteractionSpec interaction;
    public final List<WorldState.Cell> path;
    public String form = "WHALE";
    private WorldActor(WorldState.Actor a){
        scene=a.scene;state=a.state;activity=a.activity;activityLabel=a.activityLabel;bubble=a.bubble;
        travelPhase=a.travelPhase;targetScene=a.targetScene;x=a.x;y=a.y;startedAt=a.startedAt;
        nextDecisionAt=a.nextDecisionAt;endsAt=a.endsAt;pathEndsAt=a.pathEndsAt;path=List.copyOf(a.path);
        targetComponentId=a.targetComponentId;interaction=a.interaction;
    }
    public static WorldActor from(WorldState.Actor actor){return new WorldActor(actor);}
}

