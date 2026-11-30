package com.pixroom.world;
import com.pixroom.pet.vo.PetLifeEventVO;
import java.util.List;
public record WorldSnapshot(long serverTime,long version,WorldActor actor,List<WorldState.Scene> scenes,
                            List<WorldState.Proposal> proposals,boolean decorationsEnabled,
                            List<PetLifeEventVO> events,String offlineNote,List<String> collection,
                            WorldEnvironment environment) {}
