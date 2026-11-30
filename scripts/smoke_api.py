#!/usr/bin/env python3
"""PixRoom API 冒烟测试，使用 Python 标准库保留会话 Cookie。

仅对隔离验收库运行，本脚本会注册用户、上传文件、写社区内容。
本地开发：python scripts/smoke_api.py
单 JAR：python scripts/smoke_api.py --base-url http://127.0.0.1:18080
"""
import argparse
import http.cookiejar
import json
import random
import struct
import time
import urllib.error
import urllib.request
import zlib


class Client:
    def __init__(self, base_url, origin):
        self.base_url = base_url
        self.origin = origin
        self.jar = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))

    def request(self, method, path, body=None, headers=None):
        data = None
        hdrs = {"Origin": self.origin, "Accept": "application/json"}
        if headers:
            hdrs.update(headers)
        if body is not None:
            if isinstance(body, (dict, list)):
                data = json.dumps(body).encode("utf-8")
                hdrs["Content-Type"] = "application/json"
            else:
                data = body
        req = urllib.request.Request(self.base_url + path, data=data, headers=hdrs, method=method)
        try:
            with self.opener.open(req, timeout=30) as resp:
                raw = resp.read()
                return resp.status, json.loads(raw) if raw else None
        except urllib.error.HTTPError as e:
            raw = e.read()
            try:
                payload = json.loads(raw)
            except Exception:
                payload = {"raw": raw.decode("utf-8", "replace")}
            return e.code, payload

    def upload_png(self):
        # 生成一张 64x64 的纯色 PNG（无第三方依赖）
        width, height = 64, 64
        rows = b""
        for y in range(height):
            row = b"\x00" + bytes([40, 52, 68] * width)
            rows += row
        def chunk(tag, data):
            return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
        png = b"\x89PNG\r\n\x1a\n"
        png += chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
        png += chunk(b"IDAT", zlib.compress(rows))
        png += chunk(b"IEND", b"")
        boundary = "----pixroom" + str(random.randint(1000, 9999))
        body = (
            ("--" + boundary + "\r\n").encode()
            + b'Content-Disposition: form-data; name="kind"\r\n\r\nPOST\r\n'
            + ("--" + boundary + "\r\n").encode()
            + b'Content-Disposition: form-data; name="file"; filename="shot.png"\r\n'
            + b"Content-Type: image/png\r\n\r\n"
            + png
            + ("\r\n--" + boundary + "--\r\n").encode()
        )
        return self.request("POST", "/api/media", body, {"Content-Type": "multipart/form-data; boundary=" + boundary})


passed = []
failed = []


def check(name, condition, detail=""):
    if condition:
        passed.append(name)
        print("PASS", name)
    else:
        failed.append(name)
        print("FAIL", name, detail)


def main(base_url, origin):
    suffix = str(int(time.time()))[-6:] + str(random.randint(10, 99))
    client_a = Client(base_url, origin)
    client_b = Client(base_url, origin)
    admin = Client(base_url, origin)

    status, body = client_a.request("GET", "/api/health")
    check("health", status == 200 and body["data"]["status"] == "UP", str(body))

    status, body = client_a.request("GET", "/api/room")
    check("unauthorized room", status == 401 and body["code"] == 40101, str(body))

    status, body = client_a.request("POST", "/api/auth/register",
                                    {"username": "ua" + suffix, "nickname": "测试用户A", "password": "test12345"})
    check("register A", status == 200 and body["code"] == 0, str(body))

    # 一次性测试账号：注册后立即暂停自主生活，避免服务端长期为测试账号调用模型。
    status, body = client_a.request("PUT", "/api/pet/autonomy-settings", {"enabled": False})
    check("pause autonomy A", status == 200 and body["data"]["settings"]["enabled"] is False, str(body))

    status, body = client_a.request("GET", "/api/auth/me")
    check("me", status == 200 and body["data"]["username"] == "ua" + suffix, str(body))

    status, body = client_a.request("GET", "/api/pet")
    pet = body["data"]
    check("pet", status == 200 and pet["name"] == "小鲸", str(body))

    status, body = client_a.request("POST", "/api/pet/actions", {"action": "FEED"})
    check("feed pet", status == 200 and body["data"]["pet"]["hunger"] < pet["hunger"], str(body))
    status, body = client_a.request("POST", "/api/pet/actions", {"action": "FEED"})
    check("feed cooldown", status == 429 and body["code"] == 42901, str(body))

    status, body = client_a.request("GET", "/api/room")
    room = body["data"]
    check("room", status == 200 and (room["width"], room["height"]) == (24, 16) and room["version"] == 1, str(body))
    starter_components = {25, *range(101, 111)}
    check("starter layout", len(room["placements"]) == 16
          and {p["componentId"] for p in room["placements"]} == starter_components)
    status, body = client_a.request("GET", "/api/me/components/inventory")
    check("starter inventory", status == 200 and {c["id"] for c in body["data"]} == starter_components)
    status, body = client_a.request("GET", "/api/pet/diary")
    check("new account diary is empty", status == 200 and body["data"] == [])

    # 16x16 组件：一个小台灯
    palette = ["#00000000", "#171a21", "#f2c14e", "#f4f1e8", "#f2836b"]
    data = [0] * 256
    for y in range(6, 13):
        for x in range(5, 11):
            data[y * 16 + x] = 2
    for y in range(13, 16):
        for x in range(7, 9):
            data[y * 16 + x] = 1
    for x in range(4, 12):
        data[13 * 16 + x] = 4
    status, body = client_a.request("POST", "/api/components", {
        "name": "测试夜灯", "category": "FURNITURE", "width": 16, "height": 16,
        "palette": palette, "data": data, "anchorX": 8, "anchorY": 15,
        "footprintW": 1, "footprintH": 2, "layer": 3, "tags": ["测试", "夜灯"], "visibility": "PUBLIC",
    })
    component = body.get("data") or {}
    check("create component", status == 200 and component.get("status") == "DRAFT", str(body))

    status, body = client_a.request("POST", "/api/components/%s/publish" % component.get("id"))
    check("publish component", status == 200 and body["data"]["status"] == "ACTIVE", str(body))

    status, body = client_a.request("PUT", "/api/room/placements", {
        "version": room["version"],
        "placements": [{"componentId": component["id"], "x": 4, "y": 10, "layer": 3, "rotation": 0, "zIndex": 0}],
    })
    check("save layout", status == 200 and body["data"]["version"] == 2 and len(body["data"]["placements"]) == 1, str(body))

    status, body = client_a.request("GET", "/api/room")
    saved = body.get("data") or {}
    check("reload layout", status == 200 and saved.get("version") == 2 and any(
        (item["componentId"], item["x"], item["y"]) == (component["id"], 4, 10)
        for item in saved.get("placements", [])), str(body))

    status, body = client_a.request("PUT", "/api/room/placements", {
        "version": 1, "placements": [],
    })
    check("version conflict", status == 409 and body["code"] == 40901, str(body))

    status, body = client_a.request("PUT", "/api/room/placements", {
        "version": 2,
        "placements": [{"componentId": component["id"], "x": room["width"], "y": 10, "layer": 3, "rotation": 0, "zIndex": 0}],
    })
    check("out of bounds", status == 400 and body["code"] == 40001, str(body))

    status, body = client_a.request("GET", "/api/me/components/inventory")
    check("inventory", status == 200 and any(c["id"] == component["id"] for c in body["data"]), str(body))

    status, body = client_a.upload_png()
    media = body.get("data") or {}
    check("upload media", status == 200 and media.get("url", "").startswith("/media/"), str(body))

    status, body = client_a.request("POST", "/api/posts", {
        "type": "MOMENT", "title": "测试瞬间", "caption": "自动化冒烟测试生成的瞬间",
        "roomId": room["id"], "mediaId": media.get("id"), "petId": pet["id"],
    })
    post = body.get("data") or {}
    check("create post", status == 200 and post.get("id"), str(body))

    status, body = client_a.request("GET", "/api/me/posts?type=MOMENT")
    check("my posts", status == 200 and any(p["id"] == post.get("id") for p in body["data"]["records"]), str(body))

    status, body = client_a.request("POST", "/api/pet/diary", {
        "title": "测试日记", "content": "今天把房间布置好了", "mood": "HAPPY",
        "postId": post.get("id"), "mediaId": media.get("id"),
    })
    diary = body.get("data") or {}
    check("create diary", status == 200 and diary.get("postTitle") == "测试瞬间" and diary.get("coverUrl"), str(body))
    status, body = client_a.request("GET", "/api/pet/diary")
    check("list diary", status == 200 and any(d["id"] == diary.get("id") for d in body["data"]), str(body))
    status, body = client_a.request("DELETE", "/api/pet/diary/%s" % diary.get("id"))
    check("delete diary", status == 200, str(body))

    status, body = client_a.request("PUT", "/api/ai/setting", {
        "provider": "CUSTOM", "baseUrl": "https://example.com", "completionsPath": "/v1/chat/completions",
        "model": "test-model", "apiKey": "",
    })
    check("ai setting requires key", status == 400 and body["code"] == 40001, str(body))

    status, body = client_a.request("PUT", "/api/ai/setting", {
        "provider": "CUSTOM", "baseUrl": "https://example.com", "completionsPath": "/v1/chat/completions",
        "model": "test-model", "apiKey": "sk-test-12345678",
    })
    setting = body.get("data") or {}
    check("save ai setting", status == 200 and setting.get("maskedKey") == "****5678"
          and setting.get("configured") is True and "sk-test" not in str(body), str(body))
    status, body = client_a.request("GET", "/api/ai/status")
    check("ai status user source", status == 200 and body["data"]["source"] == "USER", str(body))
    status, body = client_a.request("GET", "/api/ai/setting")
    check("ai setting masked", status == 200 and body["data"]["maskedKey"] == "****5678", str(body))
    status, body = client_a.request("DELETE", "/api/ai/setting")
    check("clear ai setting", status == 200, str(body))
    status, body = client_a.request("GET", "/api/ai/setting")
    check("ai setting cleared", status == 200 and body["data"]["configured"] is False, str(body))

    status, body = client_a.request("GET", "/api/feed")
    check("feed contains post", status == 200 and any(p["id"] == post.get("id") for p in body["data"]["items"]), str(body))

    status, body = client_a.request("POST", "/api/posts/%s/like" % post.get("id"))
    check("like own post", status == 200, str(body))
    status, body = client_a.request("POST", "/api/posts/%s/like" % post.get("id"))
    check("like idempotent", status == 200, str(body))
    status, body = client_a.request("POST", "/api/posts/%s/comments" % post.get("id"), {"content": "第一条评论"})
    check("comment", status == 200 and body["data"]["content"] == "第一条评论", str(body))
    status, body = client_a.request("POST", "/api/posts/%s/collect" % post.get("id"))
    check("collect", status == 200, str(body))

    # 用户 B：注册、点赞、举报
    status, body = client_b.request("POST", "/api/auth/register",
                                    {"username": "ub" + suffix, "nickname": "测试用户B", "password": "test12345"})
    check("register B", status == 200, str(body))

    status, body = client_b.request("PUT", "/api/pet/autonomy-settings", {"enabled": False})
    check("pause autonomy B", status == 200 and body["data"]["settings"]["enabled"] is False, str(body))
    status, body = client_b.request("POST", "/api/posts/%s/like" % post.get("id"))
    check("B like", status == 200, str(body))
    status, body = client_b.request("POST", "/api/reports", {
        "targetType": "POST", "targetId": post.get("id"), "reason": "SPAM", "detail": "自动化测试举报",
    })
    check("report", status == 200, str(body))
    status, body = client_b.request("GET", "/api/admin/reports")
    check("non-admin forbidden", status == 403, str(body))

    # 管理员
    status, body = admin.request("POST", "/api/auth/login", {"username": "admin", "password": "admin123"})
    check("seeded admin login", status == 200, str(body))
    if status == 200:
        status, body = admin.request("GET", "/api/admin/reports")
        reports = body.get("data", {}).get("records", [])
        check("admin reports", status == 200 and len(reports) > 0, str(body))
        if reports:
            report_id = reports[0]["id"]
            status, body = admin.request("POST", "/api/admin/reports/%s/resolve" % report_id, {"action": "RESOLVED"})
            check("resolve report", status == 200 and body["data"]["status"] == "RESOLVED", str(body))
        status, body = admin.request("POST", "/api/admin/posts/%s/hide" % post.get("id"))
        check("hide post", status == 200, str(body))
        status, body = client_b.request("GET", "/api/posts/%s" % post.get("id"))
        check("hidden post not visible", status == 404, str(body))
        status, body = admin.request("POST", "/api/admin/posts/%s/restore" % post.get("id"))
        check("restore post", status == 200, str(body))

    status, body = client_a.request("GET", "/api/ai/status")
    check("ai status", status == 200 and "mode" in body["data"], str(body))

    print()
    print("通过 %d 项，失败 %d 项" % (len(passed), len(failed)))
    if failed:
        print("失败项：", ", ".join(failed))
        raise SystemExit(1)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", help="后端地址，默认 http://127.0.0.1:8080")
    parser.add_argument("--origin", help="浏览器来源，默认使用显式 --base-url 或开发地址 http://127.0.0.1:5173")
    args = parser.parse_args()
    base_url = (args.base_url or "http://127.0.0.1:8080").rstrip("/")
    origin = (args.origin or (base_url if args.base_url else "http://127.0.0.1:5173")).rstrip("/")
    main(base_url, origin)
