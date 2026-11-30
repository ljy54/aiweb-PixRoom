package com.pixroom.component.vo;

import java.time.LocalDateTime;
import java.util.List;

public record ComponentVO(
        Long id,
        String name,
        String category,
        int width,
        int height,
        PixelDataVO pixel,
        AuthorVO author,
        int anchorX,
        int anchorY,
        int footprintW,
        int footprintH,
        int layer,
        List<String> tags,
        String visibility,
        String status,
        int usageCount,
        Long remixOf,
        LocalDateTime createdAt,
        List<com.pixroom.component.dto.ComponentPartData> parts,
        List<com.pixroom.component.entity.InteractionPoint> interactions,
        boolean isTemplate,
        com.pixroom.component.ColorSlots colorSlots,
        PixelDataVO basePixel
) {
 public ComponentVO(Long id,String name,String category,int width,int height,PixelDataVO pixel,AuthorVO author,
        int anchorX,int anchorY,int footprintW,int footprintH,int layer,List<String> tags,String visibility,String status,
        int usageCount,Long remixOf,LocalDateTime createdAt,List<com.pixroom.component.dto.ComponentPartData> parts,
        List<com.pixroom.component.entity.InteractionPoint> interactions) {
        this(id,name,category,width,height,pixel,author,anchorX,anchorY,footprintW,footprintH,layer,tags,visibility,status,usageCount,remixOf,createdAt,parts,interactions,false,null,pixel);
 }
 public ComponentVO(Long id,
        String name,
        String category,
        int width,
        int height,
        PixelDataVO pixel,
        AuthorVO author,
        int anchorX,
        int anchorY,
        int footprintW,
        int footprintH,
        int layer,
        List<String> tags,
        String visibility,
        String status,
        int usageCount,
        Long remixOf,
        LocalDateTime createdAt) { this(id,name,category,width,height,pixel,author,anchorX,anchorY,footprintW,footprintH,layer,tags,visibility,status,usageCount,remixOf,createdAt,List.of(),List.of(),false,null,pixel); }
}
