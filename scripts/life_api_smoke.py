#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""小鲸自主生活 API 冒烟。

只读检查（默认）：登录后读取 life-state，确认真实位置、连接状态与设置字段存在。
可选动作（会真实改变 demo 账号状态，请谨慎）：
  --request "回家看看新摆的灯"   用户明确请求（进入同一规划通道）
  --cancel                    取消当前/PENDING/RUNNING 计划
  --pause / --resume          暂停/恢复自主生活

用法：python scripts/life_api_smoke.py [--base http://127.0.0.1:8080] [--user demo] [--password pixroom123]
"""
import argparse
import json
import sys
import urllib.request
import http.cookiejar


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument('--base', default='http://127.0.0.1:8080')
    parser.add_argument('--user', default='demo')
    parser.add_argument('--password', default='pixroom123')
    parser.add_argument('--request', dest='request_text')
    parser.add_argument('--cancel', action='store_true')
    parser.add_argument('--pause', action='store_true')
    parser.add_argument('--resume', action='store_true')
    args = parser.parse_args()

    jar = http.cookiejar.CookieJar()
    opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))

    def call(method, path, body=None):
        data = None if body is None else json.dumps(body).encode('utf-8')
        request = urllib.request.Request(args.base + path, data=data, method=method)
        if data is not None:
            request.add_header('Content-Type', 'application/json')
        with opener.open(request, timeout=30) as response:
            payload = json.loads(response.read().decode('utf-8'))
        if payload.get('code') != 0:
            raise RuntimeError('%s %s -> %s' % (method, path, payload))
        return payload['data']

    call('POST', '/api/auth/login', {'username': args.user, 'password': args.password})
    state = call('GET', '/api/pet/life-state')
    assert state.get('actor') is not None, 'world/actor missing'
    assert 'settings' in state, 'settings missing'
    assert state['mode'] in ('AI', 'OFFLINE', 'PAUSED'), state.get('mode')
    print('life-state ok: mode=%s scene=%s state=%s plan=%s thought=%s' % (
        state['mode'], state['actor']['scene'], state['actor']['state'],
        (state.get('plan') or {}).get('status'), bool(state.get('thought'))))

    if args.request_text:
        state = call('POST', '/api/pet/life/request', {'request': args.request_text})
        print('request queued=%s connection=%s' % (state['requestQueued'], state['connection']['state']))
    if args.cancel:
        plan = state.get('plan')
        if plan and plan['status'] in ('PENDING', 'RUNNING'):
            state = call('POST', '/api/pet/plans/%d/cancel' % plan['id'])
            print('plan cancelled: %s' % (state.get('plan') or {}).get('status'))
        else:
            print('no active plan to cancel')
    if args.pause:
        state = call('PUT', '/api/pet/autonomy-settings', {'enabled': False})
        assert state['mode'] == 'PAUSED', state['mode']
        print('autonomy paused')
    if args.resume:
        state = call('PUT', '/api/pet/autonomy-settings', {'enabled': True})
        assert state['mode'] in ('AI', 'OFFLINE'), state['mode']
        print('autonomy resumed: mode=%s' % state['mode'])
    return 0


if __name__ == '__main__':
    sys.exit(main())
