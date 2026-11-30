package com.pixroom.component;
import com.pixroom.component.dto.ComponentPartData;
import com.pixroom.component.entity.ComponentPart;
import com.pixroom.common.exception.ApiException;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class ScenePartsTest {
 ComponentPartData part(String key,int w,int h,String anim){return new ComponentPartData(key,"MOVABLE",0,0,w,h,List.of("#00000000","#FFFFFF"),Collections.nCopies(w*h,1),0,anim,Map.of(),null);}
 @Test void validatesBudgetsAndKeys(){
  assertDoesNotThrow(()->PartValidator.validate(List.of(part("seat",32,32,"OSCILLATE"))));
  assertThrows(ApiException.class,()->PartValidator.validate(java.util.stream.IntStream.range(0,9).mapToObj(i->part("p"+i,1,1,"NONE")).toList()));
  assertThrows(ApiException.class,()->PartValidator.validate(java.util.stream.IntStream.range(0,5).mapToObj(i->part("p"+i,32,32,"NONE")).toList()));
  assertThrows(ApiException.class,()->PartValidator.validate(java.util.stream.IntStream.range(0,5).mapToObj(i->part("p"+i,1,1,"ROTATE")).toList()));
  assertThrows(ApiException.class,()->PartValidator.validate(List.of(part("seat",1,1,"NONE"),part("seat",1,1,"NONE"))));
 }
 @Test void entityMapping(){var p=new ComponentPart();p.setPartKey("seat");p.setComponentId(1L);assertEquals("seat",p.getPartKey());assertEquals(1L,p.getComponentId());}
 @Test void migrationStructureAndConstraints() throws Exception {
  String sql=Files.readString(Path.of("src/main/resources/db/migration/V19__scene_parts_and_interactions.sql"));
  try(var c=DriverManager.getConnection("jdbc:h2:mem:m3;MODE=MySQL;DB_CLOSE_DELAY=-1")){var st=c.createStatement();
   st.execute("CREATE TABLE pixel_component(id BIGINT PRIMARY KEY, author_id BIGINT, name VARCHAR(40), tags_json JSON, width INT, height INT, palette_json JSON, pixels_json JSON)");st.execute("CREATE TABLE room_placement(id BIGINT PRIMARY KEY)");
   // H2 does not support MySQL's multi-column ADD syntax. Execute identical column definitions separately.
   String ddl=sql.substring(0,sql.indexOf("INSERT INTO")).replace("\r", "").replaceAll("(?m)^--.*$", "");
   ddl=ddl.replace(",\n ADD COLUMN", "; ALTER TABLE pixel_component ADD COLUMN").replace(", ADD COLUMN", "; ALTER TABLE pixel_component ADD COLUMN");
   for(String statement:ddl.split(";"))if(!statement.isBlank())st.execute(statement);
   st.execute("INSERT INTO pixel_component(id) VALUES(1)");
   st.execute("INSERT INTO pixel_component_part(component_id,part_key,width,height,palette_json,pixels_json) VALUES(1,'body',1,1,'[]','[]')");
   assertThrows(SQLException.class,()->st.execute("INSERT INTO pixel_component_part(component_id,part_key,width,height,palette_json,pixels_json) VALUES(1,'body',1,1,'[]','[]')"));
   assertThrows(SQLException.class,()->st.execute("INSERT INTO pixel_component_part(component_id,part_key,width,height,palette_json,pixels_json) VALUES(1,'bad',33,1,'[]','[]')"));
   st.execute("INSERT INTO pixel_component(id,author_id,name,width,height,palette_json,pixels_json) VALUES(2,1,'落地灯',16,32,'[]','[]')");
   String seeds=sql.substring(sql.indexOf("INSERT INTO")).replace(" DIV ", " / ");
   for(int repeat=0;repeat<2;repeat++)for(String statement:seeds.split(";"))if(!statement.isBlank())st.execute(statement);
   var count=st.executeQuery("SELECT COUNT(*) FROM pixel_component_part WHERE component_id=2");count.next();assertEquals(2,count.getInt(1));
   count=st.executeQuery("SELECT COUNT(*) FROM interaction_point WHERE component_id=2");count.next();assertEquals(1,count.getInt(1));
   st.execute("DELETE FROM pixel_component WHERE id=2");
   count=st.executeQuery("SELECT component_id FROM interaction_point");count.next();assertNull(count.getObject(1));
   st.execute("DELETE FROM pixel_component WHERE id=1");var r=st.executeQuery("SELECT COUNT(*) FROM pixel_component_part");r.next();assertEquals(0,r.getInt(1));
  }
 }
}
