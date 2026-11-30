package com.pixroom.component;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
class ColorSlotsTest {
    private final List<String> palette=List.of("#00000000","#8A5A3B","#E8E0D0");
    private ColorSlots slots(List<Integer> indexes){return new ColorSlots(1,List.of(new ColorSlots.Slot("wood","木色",indexes,"#8A5A3B")),Map.of());}
    @Test void recolorCopiesPalettePreservesTransparencyAndOverridesValues(){
        var original=ColorSlots.validate(slots(List.of(1)),palette);
        assertThat(original.apply(palette,Map.of("wood","#B97A4B"))).containsExactly("#00000000","#B97A4B","#E8E0D0");
        assertThat(palette.get(1)).isEqualTo("#8A5A3B");
    }
    @Test void unknownSlotsAndInvalidColorsRejected(){
        assertThatThrownBy(()->ColorSlots.validateValues(slots(List.of(1)),Map.of("foreign","#FFFFFF"))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->ColorSlots.validateValues(slots(List.of(1)),Map.of("wood","red"))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->ColorSlots.validateValues(null,Map.of("wood","#FFFFFF"))).isInstanceOf(RuntimeException.class);
    }
    @Test void transparencyOverlapBoundsAndLimitsRejected(){
        for(var indexes:List.of(List.of(0),List.of(3),List.of(1,1),List.of(1,2,3,4,5))) assertThatThrownBy(()->ColorSlots.validate(slots(indexes),palette)).isInstanceOf(RuntimeException.class);
        var many=new ArrayList<ColorSlots.Slot>();for(int i=0;i<7;i++)many.add(new ColorSlots.Slot("s"+i,"槽",List.of(1),"#FFFFFF"));
        assertThatThrownBy(()->ColorSlots.validate(new ColorSlots(1,many,Map.of()),palette)).isInstanceOf(RuntimeException.class);
    }
    @Test void defaultsDoNotFlattenOriginalShading(){assertThat(slots(List.of(1,2)).apply(palette,null)).containsExactlyElementsOf(palette);}

    @Test void explicitPartIndexesValidateAgainstTheirOwnPalette() {
        var part = new com.pixroom.component.dto.ComponentPartData("seat","MOVABLE",0,0,1,1,
                List.of("#00000000","#6B4A30","#FFE6A3"),List.of(1),1,"NONE",Map.of(),null);
        var slot = new ColorSlots.Slot("wood","木色",List.of(1),"#8A5A3B",Map.of("seat",List.of(2)));
        var mapped = new ColorSlots(1,List.of(slot),Map.of("wood","#ABCDEF"));
        assertThat(ColorSlots.validate(mapped,palette,List.of(part)).slots().get(0).partPaletteIndexes())
                .containsEntry("seat",List.of(2));
        assertThatThrownBy(() -> ColorSlots.validate(mapped,palette,List.of())).isInstanceOf(RuntimeException.class);
        for (var indexes : List.of(List.of(0),List.of(3),List.of(1,1))) {
            var invalid = new ColorSlots(1,List.of(new ColorSlots.Slot("wood","木色",List.of(1),
                    "#8A5A3B",Map.of("seat",indexes))),Map.of());
            assertThatThrownBy(() -> ColorSlots.validate(invalid,palette,List.of(part))).isInstanceOf(RuntimeException.class);
        }
    }
}
