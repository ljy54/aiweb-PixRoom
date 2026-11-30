package com.pixroom.room.vo;

public record PlacementVO(Long id, Long componentId, int x, int y, int layer, int rotation, int zIndex, java.util.Map<String,String> paletteOverride) {
    public PlacementVO(Long id,Long componentId,int x,int y,int layer,int rotation,int zIndex) { this(id,componentId,x,y,layer,rotation,zIndex,null); }
}
