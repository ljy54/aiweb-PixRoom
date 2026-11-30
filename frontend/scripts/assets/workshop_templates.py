"""Generate missing official workshop templates from original pixel primitives."""
from pathlib import Path
from PIL import Image,ImageDraw
import json
ROOT=Path(__file__).resolve().parents[3]
palette=['#00000000','#6B4A30','#D9A76C','#8FC3E6','#F8F5EE','#F2C14E','#31406F','#C77D8D']
names=['秋千','吊灯','窗帘','壁炉','唱片机','宠物床']
sql=[]
out=ROOT/'frontend/public/workshop';out.mkdir(parents=True,exist_ok=True)
for name in names:
    im=Image.new('P',(32,32));draw=ImageDraw.Draw(im)
    if name=='秋千':
        draw.line((3,29,8,3,24,3,29,29),fill=1,width=2);draw.line((8,4,24,4),fill=2,width=2)
        draw.line((11,6,11,21),fill=4);draw.line((21,6,21,21),fill=4);draw.rectangle((8,21,24,24),fill=2);draw.line((8,24,24,24),fill=1)
    elif name=='吊灯':
        draw.line((16,0,16,10),fill=1,width=2);draw.polygon([(8,10),(24,10),(28,21),(4,21)],fill=6);draw.rectangle((5,20,27,23),fill=2);draw.rectangle((13,23,19,26),fill=5)
    elif name=='窗帘':
        draw.rectangle((2,3,30,5),fill=1);draw.rectangle((4,6,12,30),fill=3);draw.rectangle((20,6,28,30),fill=3)
        for x in [5,9,21,25]:draw.line((x,6,x,30),fill=4)
        draw.line((4,20,12,20),fill=2,width=2);draw.line((20,20,28,20),fill=2,width=2)
    elif name=='壁炉':
        draw.rectangle((3,8,29,30),fill=1);draw.rectangle((1,5,31,9),fill=2);draw.rectangle((8,15,24,29),fill=6)
        draw.polygon([(11,28),(10,23),(15,16),(17,22),(21,18),(23,26),(20,28)],fill=7);draw.polygon([(13,28),(15,23),(18,26),(20,23),(20,28)],fill=5)
        for y in [12,19,26]:draw.line((3,y,7,y),fill=2);draw.line((25,y,29,y),fill=2)
    elif name=='唱片机':
        draw.rectangle((3,12,29,28),fill=1);draw.rectangle((4,12,28,16),fill=2);draw.ellipse((7,7,23,17),fill=6);draw.ellipse((13,10,17,14),fill=4);draw.line((26,9,24,15,18,15),fill=4,width=2);draw.rectangle((5,28,8,31),fill=1);draw.rectangle((24,28,27,31),fill=1)
    else:
        draw.ellipse((2,11,30,30),fill=1);draw.ellipse((4,10,28,26),fill=3);draw.ellipse((7,13,25,23),fill=4);draw.rectangle((8,26,24,28),fill=2)
    data=list(im.getdata())
    rgba=Image.new('RGBA',(32,32));rgba.putdata([(0,0,0,0) if i==0 else tuple(bytes.fromhex(palette[i][1:]))+(255,) for i in data]);rgba.save(out/(name+'.png'))
    slots={'version':1,'slots':[{'key':'wood','label':'木色','paletteIndexes':[1,2],'defaultColor':palette[1]},{'key':'cloth','label':'布料','paletteIndexes':[3,4],'defaultColor':palette[3]},{'key':'accent','label':'点缀','paletteIndexes':[5,7],'defaultColor':palette[5]}],'values':{}}
    q=lambda obj:"'"+json.dumps(obj,ensure_ascii=False,separators=(',',':')).replace("'","''")+"'"
    sql.append("INSERT INTO pixel_component(author_id,name,category,width,height,palette_json,pixels_json,anchor_x,anchor_y,footprint_w,footprint_h,layer,tags_json,visibility,status,usage_count,kind,is_template,color_slots_json,created_at,updated_at)\n SELECT id,'像素"+name+"模板','FURNITURE',32,32,"+q(palette)+','+q(data)+",16,31,2,2,3,'[\"官方\",\"模板\"]','PUBLIC','ACTIVE',0,'SOLID',1,"+q(slots)+",NOW(),NOW() FROM app_user WHERE id=1 AND NOT EXISTS(SELECT 1 FROM pixel_component WHERE author_id=1 AND name LIKE '%"+name+"%');")
path=ROOT/'backend/src/main/resources/db/migration/V21__workshop_templates.sql'
text=path.read_text(encoding='utf-8').split('-- Generated missing official templates')[0].rstrip()
path.write_text(text+'\n\n-- Generated missing official templates (workshop_templates.py; deterministic)\n'+'\n\n'.join(sql)+'\n',encoding='utf-8')
print('Generated six original pixel templates and idempotent V21 fallback seeds')
