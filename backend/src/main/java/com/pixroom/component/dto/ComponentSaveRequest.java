package com.pixroom.component.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ComponentSaveRequest(
        @NotBlank(message = "请填写组件名称")
        @Size(max = 20, message = "组件名称最多 20 个字符") String name,
        @NotBlank(message = "请选择组件类别") String category,
        @NotNull(message = "缺少画布宽度") Integer width,
        @NotNull(message = "缺少画布高度") Integer height,
        @NotNull(message = "缺少调色板") List<String> palette,
        @NotNull(message = "缺少像素数据") List<Integer> data,
        Integer anchorX,
        Integer anchorY,
        Integer footprintW,
        Integer footprintH,
        Integer layer,
        List<String> tags,
        String visibility,
        List<ComponentPartData> parts,
        Boolean isTemplate,
        com.pixroom.component.ColorSlots colorSlots
 ) {
    public ComponentSaveRequest(String name,String category,Integer width,Integer height,List<String> palette,List<Integer> data,
      Integer anchorX,Integer anchorY,Integer footprintW,Integer footprintH,Integer layer,List<String> tags,String visibility,List<ComponentPartData> parts){
      this(name,category,width,height,palette,data,anchorX,anchorY,footprintW,footprintH,layer,tags,visibility,parts,null,null);
    }
    public ComponentSaveRequest(String name,String category,Integer width,Integer height,List<String> palette,List<Integer> data,
      Integer anchorX,Integer anchorY,Integer footprintW,Integer footprintH,Integer layer,List<String> tags,String visibility){
      this(name,category,width,height,palette,data,anchorX,anchorY,footprintW,footprintH,layer,tags,visibility,null,null,null);
    }
}
