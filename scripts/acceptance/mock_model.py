#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""共同活动验收用的本地「假模型」服务（OpenAI 兼容流式端点）。

用途：在没有可用真实模型额度时，让整条链路（上传 → 活动 → 三次固定 cue → 结束写库 →
观星故事 → 视觉）在真实 MySQL + 真实后端进程上跑通，并让验收可以断言「每个 cue 只调用一次模型」。

- 端点：POST/GET 任意以 `/chat/completions` 结尾的路径，返回 SSE 流（OpenAI 格式）。
- 依据 system prompt 里的任务特征词识别用途（LISTEN_OPEN/MID/END、READ_END、READ_QA、STAR、SEE），
  并输出严格符合后端校验的 JSON（字段集合必须与后端 `ActivityModels.decode` 完全一致）。
- 控制端点（仅供验收脚本使用，不参与后端调用）：
    GET /__stats    调用计数（按用途、是否带图）与最近 20 条识别记录
    GET /__reset    清零计数与故障注入
    GET /__mode?default=invalid&kind=END:invalid&kind=OPEN:error401
    GET /__down?ms=15000   让下一次请求延迟（验证 40801 超时）

用法：python scripts/acceptance/mock_model.py --port 9999
"""
import argparse
import json
import re
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

LOCK = threading.Lock()
STATE = {"default": "normal", "kinds": {}, "counts": {}, "vision": 0, "total": 0, "log": [], "downMs": 0}


def tts():
    return {"rate": 0.95, "pitch": 1.0, "voiceStyle": "soft"}


def text_of(content):
    if isinstance(content, str):
        return content
    if isinstance(content, list):
        return "".join(part.get("text", "") for part in content if isinstance(part, dict))
    return ""


def has_image(content):
    if isinstance(content, list):
        return any(isinstance(part, dict) and part.get("type") == "image_url" for part in content)
    return False


def classify(system, user):
    """按后端实际 prompt 特征词识别用途；顺序很关键（先具体、后通用）。"""
    if "你正在和用户观星" in system or ("观星" in system and "星座" in system):
        return "STAR"
    if "根据图片写 comment" in system:
        return "SEE"
    if "你和用户读完一章" in system:
        return "READ_END"
    if "你正在陪用户阅读" in system:
        return "READ_QA"
    if "开场反应" in system:
        return "OPEN"
    if "45%" in system:
        return "MID"
    if "这次一起听歌即将结束" in system:
        return "END"
    if "回到小屋" in system or "生成一个真实的自主生活计划" in system or "只返回一个 JSON 对象" in system:
        return "PLANNER"
    if "只输出 JSON：" in system or "只输出 JSON:" in system:
        return "REFLECTION"
    return "CHAT"


def answer_for(kind, system, user, mode):
    """返回 (内容文本, 是否 JSON 对象文本)。"""
    if mode == "invalid":
        return "这不是 JSON", False
    if kind == "STAR":
        match = re.search(r'"constellation"\s*:\s*"([^"]+)"', user)
        name = match.group(1) if match else "仙后座"
        return json.dumps({"constellation": name, "story": "她把%s的星点连成一条慢慢游动的小鱼。" % name,
                           "tts": tts()}, ensure_ascii=False), True
    if kind == "SEE":
        return json.dumps({"comment": "窗边的暖光和你的小摆件都在，她看得很认真。", "tts": tts()},
                          ensure_ascii=False), True
    if kind == "READ_END":
        return json.dumps({"reflection": "这一章读到她安静下来，书页翻动声比音乐还轻。",
                           "memoryTitle": "一起读完这一章", "memoryText": "她记住了你读到的最后一段。",
                           "tts": tts()}, ensure_ascii=False), True
    if kind == "READ_QA":
        return "这一段写的是主角在窗边等一封遲到的信，所以她的心情是安静的期待。", False
    if kind == "OPEN":
        return json.dumps({"speech": "这首歌一响，她就把耳朵竖起来了。", "tts": tts(), "emotion": "happy"},
                          ensure_ascii=False), True
    if kind == "MID":
        return json.dumps({"speech": "到这里她轻轻晃起了脚。", "tts": tts(), "emotion": "calm"},
                          ensure_ascii=False), True
    if kind == "END":
        return json.dumps({"speech": "一起听完这首歌，她有点舍不得。", "emotion": "calm",
                           "reflection": "今天一起听完《测试歌》，她记住了你在的时候房间的声音。",
                           "memoryTitle": "一起听完一首歌", "memoryText": "她说下次还想再听一遍。",
                           "tts": tts()}, ensure_ascii=False), True
    if kind == "REFLECTION":
        return json.dumps({"summary": "今天一起听了歌，也读了几页书。", "interest": "",
                           "shareText": "今天和你待在一起很开心。", "eventIds": []}, ensure_ascii=False), True
    if kind == "PLANNER":
        return json.dumps({"thought": "想再去看看窗边", "kind": "IDLE", "plan": None}, ensure_ascii=False), True
    return "（假模型）她点了点头。", False


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        return

    def send_json(self, payload, status=200):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        parsed = urlparse(self.path)
        query = parse_qs(parsed.query)
        if parsed.path == "/__stats":
            with LOCK:
                self.send_json({"counts": STATE["counts"], "vision": STATE["vision"],
                                "total": STATE["total"], "log": STATE["log"][-20:],
                                "mode": {"default": STATE["default"], "kinds": STATE["kinds"]}})
            return
        if parsed.path == "/__reset":
            with LOCK:
                STATE.update({"default": "normal", "kinds": {}, "counts": {}, "vision": 0, "total": 0, "log": []})
            self.send_json({"ok": True})
            return
        if parsed.path == "/__mode":
            with LOCK:
                if "clear" in query:
                    STATE["kinds"] = {}
                    STATE["default"] = "normal"
                if "default" in query:
                    STATE["default"] = query["default"][0]
                for value in query.get("kind", []):
                    kind, _, mode = value.partition(":")
                    if kind and mode:
                        if mode == "clear":
                            STATE["kinds"].pop(kind, None)
                        else:
                            STATE["kinds"][kind] = mode
            self.send_json({"ok": True, "mode": {"default": STATE["default"], "kinds": STATE["kinds"]}})
            return
        if parsed.path == "/__down":
            with LOCK:
                STATE["downMs"] = int(query.get("ms", ["15000"])[0])
            self.send_json({"ok": True})
            return
        self.send_json({"ok": True})

    def do_POST(self):
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length) if length else b"{}"
        try:
            payload = json.loads(raw.decode("utf-8"))
        except Exception:
            payload = {}
        messages = payload.get("messages") or []
        system = "\n".join(text_of(message.get("content")) for message in messages if message.get("role") == "system")
        user = ""
        image = False
        for message in messages:
            if message.get("role") == "user":
                user = text_of(message.get("content"))
                image = has_image(message.get("content"))
        kind = classify(system, user)
        with LOCK:
            mode = STATE["kinds"].get(kind, STATE["default"])
            STATE["counts"][kind] = STATE["counts"].get(kind, 0) + 1
            STATE["total"] += 1
            if image:
                STATE["vision"] += 1
            STATE["log"].append({"kind": kind, "image": image, "model": payload.get("model"),
                                 "mode": mode, "systemHead": system[:120]})
            down_ms = STATE.get("downMs", 0)
            if down_ms:
                STATE["downMs"] = 0
        if down_ms:
            time.sleep(down_ms / 1000.0)
        if mode == "error401":
            self.send_json({"error": {"message": "mock unauthorized", "code": "1000"}}, status=401)
            return
        if mode == "error429":
            self.send_json({"error": {"message": "mock rate limited", "code": "1302"}}, status=429)
            return
        content, is_json = answer_for(kind, system, user, mode)
        model = payload.get("model") or "mock-model"
        if payload.get("stream") is False:
            self.send_json({"id": "chatcmpl-mock", "object": "chat.completion", "created": int(time.time()),
                            "model": model, "choices": [{"index": 0, "message": {"role": "assistant",
                            "content": content}, "finish_reason": "stop"}],
                            "usage": {"prompt_tokens": 12, "completion_tokens": 24, "total_tokens": 36}})
            return
        chunks = [content[i:i + 24] for i in range(0, len(content), 24)] or [""]
        base = {"id": "chatcmpl-mock", "object": "chat.completion.chunk", "created": int(time.time()), "model": model}
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream; charset=utf-8")
        self.send_header("Cache-Control", "no-cache")
        self.send_header("Transfer-Encoding", "chunked")
        self.end_headers()

        def emit(data):
            body = ("data: " + json.dumps(data, ensure_ascii=False) + "\n\n").encode("utf-8")
            self.wfile.write(("%X\r\n" % len(body)).encode("ascii") + body + b"\r\n")
            self.wfile.flush()

        first = dict(base, choices=[{"index": 0, "delta": {"role": "assistant"}, "finish_reason": None}])
        emit(first)
        for chunk in chunks:
            emit(dict(base, choices=[{"index": 0, "delta": {"content": chunk}, "finish_reason": None}]))
        emit(dict(base, choices=[{"index": 0, "delta": {}, "finish_reason": "stop"}],
                  usage={"prompt_tokens": 12, "completion_tokens": 24, "total_tokens": 36}))
        done = b"data: [DONE]\n\n"
        self.wfile.write(("%X\r\n" % len(done)).encode("ascii") + done + b"\r\n")
        self.wfile.write(b"0\r\n\r\n")
        self.wfile.flush()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--port", type=int, default=9999)
    args = parser.parse_args()
    server = ThreadingHTTPServer(("127.0.0.1", args.port), Handler)
    print("mock model listening on http://127.0.0.1:%d/v4/chat/completions" % args.port, flush=True)
    server.serve_forever()


if __name__ == "__main__":
    main()
