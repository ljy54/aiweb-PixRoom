package com.pixroom.world;

import java.util.List;

public record WorldTick(WorldSnapshot snapshot, List<WorldOutcome> outcomes) {
    public static WorldTick of(WorldSnapshot snapshot) {
        return new WorldTick(snapshot, List.of());
    }
}
