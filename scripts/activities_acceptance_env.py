#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""共同活动验收环境（M1–M4）：隔离数据库 + 假模型 + 真实后端 + 真实前端 + 两套验收脚本。

一键：
    python scripts/activities_acceptance_env.py run

它会：
  1. 建全新隔离库 `pixroom_activities_acceptance`（Flyway 自动迁移到最新）；
  2. 起本地假模型（scripts/acceptance/mock_model.py，端口 9999）；
  3. 起真实后端 JAR（e2e profile + ai.enabled=true + 指向假模型，端口 8088）；
  4. 起真实前端 vite dev（PIXROOM_API_TARGET=8088，端口 5178）；
  5. 生成验收素材 → 跑 `frontend/tests/activity-api-check.mjs` 与 `frontend/tests/activity-check.mjs`；
  6. 收起所有子进程，把两份日志写到 `frontend/screenshots/activity/`。

其它动作：`stop`（清端口）、`db-only`（只迁移数据库）、`api` / `ui`（复用已启动的栈单独重跑）。

前提：本地 `backend/config/application-local.yml` 里有 MySQL 凭据（脚本不会打印/复制密码）、
`backend/target/pixroom.jar` 已构建（`mvn -f backend/pom.xml -DskipTests package`）。
"""
import json
import os
import re
import shutil
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DATABASE = "pixroom_activities_acceptance"
MOCK_PORT = 9999
BACKEND_PORT = 8088
FRONT_PORT = 5178
ASSETS = ROOT / ".test-tmp/acceptance-assets"
LOGS = ROOT / "frontend/screenshots/activity"
PYTHON = sys.executable
MYSQL = shutil.which("mysql") or r"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
JAVA = r"C:\Program Files\Java\jdk-23\bin\java.exe"
JAVA = JAVA if Path(JAVA).is_file() else "java"


def local_datasource() -> dict:
    import yaml
    config = yaml.safe_load((ROOT / "backend/config/application-local.yml").read_text(encoding="utf-8")) or {}
    source = config.get("spring", {}).get("datasource", {})
    return {
        "url": os.environ.get("DB_URL", source.get("url", "jdbc:mysql://127.0.0.1:3306/pixroom")),
        "username": os.environ.get("DB_USERNAME", str(source.get("username", "root"))),
        "password": os.environ.get("DB_PASSWORD", str(source.get("password", ""))),
    }


def mysql_command(database: str, statement: str) -> subprocess.CompletedProcess:
    source = local_datasource()
    match = re.match(r"jdbc:mysql://([^/:?]+)(?::(\d+))?/", source["url"])
    if not match:
        raise SystemExit("Unsupported JDBC URL in local config")
    env = os.environ.copy()
    env["MYSQL_PWD"] = source["password"]
    command = [MYSQL, "--host=" + match.group(1), "--port=" + (match.group(2) or "3306"),
               "--user=" + source["username"], "--default-character-set=utf8mb4", "--batch"]
    return subprocess.run(command + [database], input=statement, text=True,
                          capture_output=True, encoding="utf-8", env=env)


def prepare_database() -> None:
    result = mysql_command("", f"DROP DATABASE IF EXISTS {DATABASE}; CREATE DATABASE {DATABASE} "
                               "DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;")
    if result.returncode:
        raise SystemExit("创建隔离数据库失败：" + result.stderr.strip())
    print("已重建隔离数据库 " + DATABASE, flush=True)


def port_busy(port: int) -> bool:
    with socket.socket() as probe:
        return probe.connect_ex(("127.0.0.1", port)) == 0


def wait_http(url: str, timeout: float = 90) -> None:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            urllib.request.urlopen(url, timeout=2).close()
            return
        except urllib.error.HTTPError:
            return
        except OSError:
            time.sleep(0.3)
    raise SystemExit("服务未就绪：" + url)


def kill_port(port: int) -> None:
    if os.name != "nt":
        return
    output = subprocess.run(["netstat", "-ano"], capture_output=True, text=True).stdout
    for line in output.splitlines():
        if f":{port} " in line and "LISTENING" in line:
            pid = line.split()[-1]
            subprocess.run(["taskkill", "/PID", pid, "/T", "/F"], capture_output=True)


def start_backend(log) -> subprocess.Popen:
    source = local_datasource()
    url = re.sub(r"/[^/?]+\?", "/" + DATABASE + "?", source["url"]) if "?" in source["url"] else source["url"]
    if DATABASE not in url:
        url = re.sub(r"/([^/?]+)(\?|$)", "/" + DATABASE + r"\2", source["url"])
    environment = os.environ.copy()
    environment.update({"DB_USERNAME": source["username"], "DB_PASSWORD": source["password"]})
    jar = ROOT / "backend/target/pixroom.jar"
    if not jar.is_file():
        raise SystemExit("缺少 backend/target/pixroom.jar，请先 mvn -f backend/pom.xml -DskipTests package")
    args = [JAVA, "-Dfile.encoding=UTF-8", "-Duser.timezone=Asia/Shanghai", "-jar", str(jar),
            "--spring.profiles.active=e2e", "--app.e2e.registration-limit=1000",
            "--server.address=127.0.0.1", f"--server.port={BACKEND_PORT}",
            "--spring.datasource.url=" + url,
            "--app.jwt-secret=acceptance-secret-acceptance-secret-1234",
            "--ai.enabled=true", f"--ai.base-url=http://127.0.0.1:{MOCK_PORT}",
            "--ai.completions-path=/v4/chat/completions", "--ai.api-key=acceptance-key",
            "--ai.model=glm-4v-mock", "--ai.tts.enabled=false",
            "--app.storage-root=" + str(ROOT / "backend/data/activities-acceptance-uploads")]
    return subprocess.Popen(args, cwd=ROOT, env=environment, stdout=log, stderr=subprocess.STDOUT,
                            creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0)


def start_frontend(log) -> subprocess.Popen:
    environment = os.environ.copy()
    environment["PIXROOM_API_TARGET"] = f"http://127.0.0.1:{BACKEND_PORT}"
    return subprocess.Popen(["node", str(ROOT / "frontend/node_modules/vite/bin/vite.js"),
                             "--host", "127.0.0.1", "--port", str(FRONT_PORT), "--strictPort"],
                            cwd=ROOT / "frontend", env=environment, stdout=log, stderr=subprocess.STDOUT,
                            creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0)


def start_mock(log) -> subprocess.Popen:
    return subprocess.Popen([PYTHON, str(ROOT / "scripts/acceptance/mock_model.py"), "--port", str(MOCK_PORT)],
                            cwd=ROOT, stdout=log, stderr=subprocess.STDOUT,
                            creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0)


def make_assets() -> None:
    result = subprocess.run([PYTHON, str(ROOT / "scripts/acceptance/make_assets.py"), str(ASSETS)],
                            cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
    if result.returncode:
        raise SystemExit("生成验收素材失败：" + result.stderr.strip())


def run_script(name: str, target: str, environment: dict) -> bool:
    started = time.monotonic()
    result = subprocess.run(["node", str(ROOT / "frontend/tests" / target)], cwd=ROOT / "frontend",
                            env=environment, capture_output=True, text=True, encoding="utf-8", timeout=600)
    output = result.stdout + "\n" + result.stderr
    (LOGS / (name + ".log")).write_text(output, encoding="utf-8")
    print(("PASS " if result.returncode == 0 else "FAIL ") + name +
          " (" + str(round(time.monotonic() - started, 1)) + "s)", flush=True)
    if result.returncode:
        print(re.sub(r"\n{2,}", "\n", output).strip().splitlines()[-20:], flush=True)
    return result.returncode == 0


def stop_all() -> None:
    for port in (MOCK_PORT, BACKEND_PORT, FRONT_PORT):
        kill_port(port)
    print("已释放验收端口 " + ", ".join(map(str, (MOCK_PORT, BACKEND_PORT, FRONT_PORT))), flush=True)


def main() -> int:
    action = sys.argv[1] if len(sys.argv) > 1 else "run"
    LOGS.mkdir(parents=True, exist_ok=True)
    if action == "stop":
        stop_all()
        return 0
    if action in ("run", "db-only"):
        for port in (MOCK_PORT, BACKEND_PORT, FRONT_PORT):
            if port_busy(port):
                raise SystemExit(f"验收端口 {port} 已被占用；先执行 python scripts/activities_acceptance_env.py stop")
    if action == "db-only":
        prepare_database()
        return 0
    if action in ("api", "ui"):
        make_assets()
        environment = os.environ.copy()
        environment.update({"PIXROOM_API": f"http://127.0.0.1:{BACKEND_PORT}", "PIXROOM_BASE": f"http://localhost:{FRONT_PORT}",
                            "PIXROOM_MOCK": f"http://127.0.0.1:{MOCK_PORT}", "PIXROOM_ASSETS": str(ASSETS)})
        target = "activity-api-check.mjs" if action == "api" else "activity-check.mjs"
        return 0 if run_script(action, target, environment) else 1
    if action != "run":
        raise SystemExit("Expected run / stop / db-only / api / ui")

    prepare_database()
    make_assets()
    children = []
    results = []
    try:
        with (LOGS / "mock.log").open("w", encoding="utf-8") as mock_log:
            children.append(("mock", start_mock(mock_log)))
        wait_http(f"http://127.0.0.1:{MOCK_PORT}/__stats")
        with (LOGS / "backend.log").open("w", encoding="utf-8") as backend_log:
            children.append(("backend", start_backend(backend_log)))
        wait_http(f"http://127.0.0.1:{BACKEND_PORT}/api/health")
        with (LOGS / "frontend.log").open("w", encoding="utf-8") as frontend_log:
            children.append(("frontend", start_frontend(frontend_log)))
        wait_http(f"http://127.0.0.1:{FRONT_PORT}/")
        environment = os.environ.copy()
        environment.update({"PIXROOM_API": f"http://127.0.0.1:{BACKEND_PORT}", "PIXROOM_BASE": f"http://localhost:{FRONT_PORT}",
                            "PIXROOM_MOCK": f"http://127.0.0.1:{MOCK_PORT}", "PIXROOM_ASSETS": str(ASSETS)})
        results.append(("activity-api-check", run_script("activity-api-check", "activity-api-check.mjs", environment)))
        results.append(("activity-ui-check", run_script("activity-check", "activity-check.mjs", environment)))
        summary = {"database": DATABASE, "results": [{"name": name, "passed": ok} for name, ok in results]}
        (LOGS / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
        failed = [name for name, ok in results if not ok]
        print("ACCEPTANCE: " + ("ALL PASS" if not failed else "FAILED " + ", ".join(failed)), flush=True)
        return 1 if failed else 0
    finally:
        for name, child in children:
            if child.poll() is None:
                if os.name == "nt":
                    subprocess.run(["taskkill", "/PID", str(child.pid), "/T", "/F"], capture_output=True)
                else:
                    child.terminate()
        stop_all()


if __name__ == "__main__":
    sys.exit(main())
