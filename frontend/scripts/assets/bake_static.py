"""Static backgrounds for WebGL fallback; excludes actors and user furniture."""
from pathlib import Path
import json
from PIL import Image
ROOT=Path(__file__).resolve().parents[3]
for scene in ['home','garden','beach']:
    folder=ROOT/'frontend/public/scene'/scene
    data=json.loads((folder/'layers.json').read_text(encoding='utf-8'))
    order={entry['name']:entry['z'] for entry in data['layerOrder']}
    for mode in ['day','dusk','night','rain']:
        canvas=Image.new('RGBA',(data['size']['width'],data['size']['height']),'#29394b')
        for layer in sorted(data['layers'],key=lambda l:order.get(l['layer'],0)):
            if layer['layer']=='LIGHTING':continue
            src=layer.get('src')
            if layer['id']=='sky':src=data.get('sky',{}).get('byMode',{}).get(mode) or ('sky-'+mode+'.png')
            path=folder/(src or '')
            if not path.is_file():continue
            im=Image.open(path).convert('RGBA')
            width=layer.get('width',im.width);height=layer.get('height',im.height)
            if width and height:im=im.resize((width,height),Image.Resampling.NEAREST)
            canvas.alpha_composite(im,(round(layer.get('x',0)),round(layer.get('y',0))))
        canvas.save(folder/('static-'+mode+'.png'))
print('Baked 12 static backgrounds without actors or user furniture')
