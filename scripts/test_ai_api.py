import json, re, urllib.request

key = None
for line in open('backend/config/application-local.yml', encoding='utf-8'):
    m = re.search(r"api-key:\s*'([^']+)'", line)
    if m:
        key = m.group(1)

def post(stream):
    body = json.dumps({
        "model": "glm-4.7-flash",
        "messages": [{"role": "user", "content": "用一句话介绍你自己"}],
        "stream": stream,
    }).encode('utf-8')
    req = urllib.request.Request(
        'https://open.bigmodel.cn/api/paas/v4/chat/completions',
        data=body,
        headers={'Authorization': 'Bearer ' + key, 'Content-Type': 'application/json; charset=utf-8'},
        method='POST',
    )
    return urllib.request.urlopen(req, timeout=90)

print('=== NON STREAM ===')
with post(False) as resp:
    data = resp.read().decode('utf-8')
    print(data[:1200])

print('=== STREAM ===')
with post(True) as resp:
    count = 0
    collected = []
    for raw in resp:
        line = raw.decode('utf-8', 'replace').strip()
        if not line:
            continue
        count += 1
        if count <= 12:
            print(line[:300])
        if line.startswith('data:') and 'delta' in line:
            try:
                obj = json.loads(line[5:].strip())
                collected.append(obj['choices'][0]['delta'].get('content') or '')
            except Exception:
                pass
    print('chunks', count, 'text', ''.join(collected)[:500])
