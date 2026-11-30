"""Isolated M4-M6 database and logged servers, reusing local credentials in memory.

python scripts/m46_acceptance_env.py prepare|backend|frontend
No production database mutations; model and scheduler disabled in the e2e profile.
"""
from pathlib import Path
import os, re, subprocess, sys, json, time, uuid, socket, urllib.request, urllib.error
import world_test_db
import yaml
from world_test_db import connection
ROOT=Path(__file__).resolve().parents[1]
DATABASE='pixroom_m46_acceptance_20261106_final'
PORT=8086
FRONT=5176
action=sys.argv[1] if len(sys.argv)>1 else 'prepare'
if action=='run':
    for port in (PORT,FRONT,8087):
        with socket.socket() as probe:
            if probe.connect_ex(('127.0.0.1',port))==0:raise SystemExit(f'Acceptance port {port} is occupied; stop the prior acceptance session first')
    for name in ('pixroom-m46.jar','pixroom-m46-prod.jar'):
        if not (ROOT/'backend/target'/name).is_file():raise SystemExit('Missing backend/target/'+name+'; build the acceptance artifacts first')
    subprocess.run([sys.executable,__file__,'prepare'],check=True)
    children=[];failed=[];results=[]
    try:
        flags=subprocess.CREATE_NO_WINDOW if os.name=='nt' else 0
        for mode in ('backend','frontend','prod'):
            children.append(subprocess.Popen([sys.executable,__file__,mode],cwd=ROOT,creationflags=flags))
        for port in (PORT,FRONT,8087):
            deadline=time.monotonic()+60
            while True:
                try:
                    urllib.request.urlopen(f'http://127.0.0.1:{port}/',timeout=2).close();break
                except urllib.error.HTTPError:break
                except OSError:
                    if time.monotonic()>deadline:raise RuntimeError(f'Server {port} did not become ready; see m46 logs')
                    time.sleep(.25)
        env=os.environ.copy();env['PIXROOM_BASE']=f'http://localhost:{FRONT}'
        reports=ROOT/'frontend/screenshots/m46';reports.mkdir(parents=True,exist_ok=True)
        run_file = reports / ('acceptance-' + time.strftime('%Y%m%d-%H%M%S') + '-' + uuid.uuid4().hex[:6] + '.json')
        commands=[('regression',['tests/run-milestone-regression.mjs']),*[(name,['tests/'+name+'.mjs']) for name in ('pet-form-check','workshop-template-check','humanoid-perform-check','scene-quality-check','scene-benchmark-check','isolated-world-check','prod-check')]]
        if len(sys.argv)>2:
            selected=set(sys.argv[2:])
            known={name for name,_ in commands}
            # Allow a targeted recheck of any existing top-level browser test.
            available={p.stem for p in (ROOT/'frontend/tests').glob('*.mjs')}
            for name in sorted(selected-known):
                if name not in available:raise SystemExit('Unknown acceptance check')
                commands.append((name,['tests/'+name+'.mjs']))
            commands=[entry for entry in commands if entry[0] in selected]
        for name,args in commands:
            started=time.monotonic()
            test_env={**env,'PIXROOM_BASE':'http://localhost:8087'} if name=='prod-check' else env
            try:
                result=subprocess.run(['node',*args],cwd=ROOT/'frontend',env=test_env,capture_output=True,text=True,encoding='utf-8',timeout=720 if name=='regression' else 180)
            except subprocess.TimeoutExpired:
                (reports/(name+'.log')).write_text('FAIL: acceptance subprocess exceeded its time budget',encoding='utf-8')
                print('FAIL '+name+' (timeout)',flush=True);failed.append(name);results.append(dict(name=name,pass_=False,timeout=True));continue
            output=re.sub(r'pixroom_token=[^\s\'\"]+','pixroom_token=[redacted]',result.stdout+'\n'+result.stderr)
            (reports/(name+'.log')).write_text(output,encoding='utf-8')
            print(('PASS ' if result.returncode==0 else 'FAIL ')+name,flush=True)
            results.append(dict(name=name,passed=result.returncode==0,code=result.returncode,seconds=round(time.monotonic()-started,2)))
            run_file.write_text(json.dumps(dict(database=DATABASE,results=results),indent=2),encoding='utf-8')
            if result.returncode:failed.append(name)
        raise SystemExit(1 if failed else 0)
    finally:
        for child in reversed(children):
            if child.poll() is None:
                if os.name=='nt':subprocess.run(['taskkill','/PID',str(child.pid),'/T','/F'],capture_output=True)
                else:child.terminate()
elif action in ('prepare','seed'):
    command,env=connection()
    statement=f'CREATE DATABASE IF NOT EXISTS {DATABASE} DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;' if action=='prepare' else (ROOT/'backend/src/main/resources/db/migration/V21__workshop_templates.sql').read_text(encoding='utf-8')
    result=subprocess.run(command+([DATABASE] if action=='seed' else []),input=statement,text=True,capture_output=True,encoding='utf-8',env=env)
    if result.returncode:raise SystemExit('Isolated database preparation failed: '+result.stderr.strip())
    print('Prepared isolated database '+DATABASE)
elif action in ('backend','prod'):
    if action=='prod':PORT=8087;FRONT=8087
    config=yaml.safe_load((ROOT/'backend/config/application-local.yml').read_text(encoding='utf-8')) or {}
    source=config.get('spring',{}).get('datasource',{})
    url=os.environ.get('DB_URL',source.get('url','jdbc:mysql://127.0.0.1:3306/pixroom'))
    match=re.match(r'(jdbc:mysql://[^/]+/)[^?]+(.*)',url)
    if not match:raise SystemExit('Unsupported local JDBC URL')
    env=os.environ.copy();env['DB_URL']=match[1]+DATABASE+match[2]
    env['DB_USERNAME']=os.environ.get('DB_USERNAME',str(source.get('username','root')))
    env['DB_PASSWORD']=os.environ.get('DB_PASSWORD',str(source.get('password','')))
    # Command-line property source overrides local configuration without revealing credentials.
    selected_jar=os.environ.get('PIXROOM_ACCEPTANCE_JAR')
    if selected_jar and not re.fullmatch(r'[A-Za-z0-9_.-]+\.jar',selected_jar):raise SystemExit('Acceptance JAR must be a filename within backend/target')
    artifact=ROOT/'backend/target'/(selected_jar or ('pixroom-m46-prod.jar' if action=='prod' else 'pixroom-m46.jar'))
    if not artifact.is_file():raise SystemExit('Build backend with -Dpixroom.final-name=pixroom-m46 package first')
    args=[r'C:\Program Files\Java\jdk-23\bin\java.exe','-Dfile.encoding=UTF-8','-Duser.timezone=Asia/Shanghai','-jar',str(artifact),
          '--spring.profiles.active=e2e','--app.e2e.registration-limit=10000',f'--server.port={PORT}',f'--spring.datasource.url={env["DB_URL"]}',
          '--app.origin=http://localhost:'+str(FRONT),'--ai.enabled=false','--app.life.scheduler-enabled=false',
          '--app.storage-root='+str(ROOT/'backend/data/m46-uploads')]
    log_path=ROOT/('backend/m46-prod.log' if action=='prod' else 'backend/m46-backend.log')
    print(f'Starting isolated backend :{PORT}; logs: {log_path.relative_to(ROOT)}',flush=True)
    with log_path.open('w',encoding='utf-8') as log:
        raise SystemExit(subprocess.call(args,cwd=ROOT,env=env,stdout=log,stderr=subprocess.STDOUT))
elif action=='frontend':
    env=os.environ.copy();env['PIXROOM_API_TARGET']=f'http://127.0.0.1:{PORT}'
    print(f'Starting isolated frontend :{FRONT}; logs: frontend/m46-frontend.log',flush=True)
    with (ROOT/'frontend/m46-frontend.log').open('w',encoding='utf-8') as log:
        raise SystemExit(subprocess.call(['node',str(ROOT/'frontend/node_modules/vite/bin/vite.js'),'--host','127.0.0.1','--port',str(FRONT),'--strictPort'],cwd=ROOT/'frontend',env=env,stdout=log,stderr=subprocess.STDOUT))
elif action in ('ready','finish'):
    world_test_db.DATABASE=DATABASE
    world_test_db.fixture(sys.argv[2] if len(sys.argv)>2 else '',action)
elif action=='decoration':
    username=sys.argv[2] if len(sys.argv)>2 else ''
    if not re.fullmatch(r'worldcheck_[A-Za-z0-9_]{1,36}',username):raise SystemExit('Only worldcheck_ test accounts can receive fixtures')
    world_test_db.DATABASE=DATABASE
    row=world_test_db.sql('SELECT w.user_id,w.state_json FROM private_world w JOIN app_user u ON u.id=w.user_id WHERE u.username='+world_test_db.quoted(username)+';')
    if not row:raise SystemExit('Initialize this test world first')
    user_id,payload=row.split('\t',1);state=json.loads(payload)
    # UI undo/restore fixture; deliberately not presented as an autonomous-planner test.
    state['placements'].append(dict(id=str(uuid.uuid4()),kind='DECORATION',template='pebbles',name='鹅卵石',source='PET',x=17,y=7,width=1,height=1,active=True,takenOver=False,createdAt=int(time.time()*1000)))
    state['version']+=1
    world_test_db.sql('UPDATE private_world SET version='+str(state['version'])+',state_json='+world_test_db.quoted(json.dumps(state,ensure_ascii=False,separators=(',',':')))+' WHERE user_id='+str(int(user_id))+';')
    print('Decoration UI fixture applied to isolated test account: '+username)
else:raise SystemExit('Expected run, prepare, backend, frontend, prod, ready, finish or decoration')
