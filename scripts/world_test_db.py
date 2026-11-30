"""Optional local MySQL fixtures, restricted to the isolated world-check database and test users.

Uses the existing ignored application-local.yml without printing or copying credentials.
Requires PyYAML and the installed MySQL client. Never targets the configured application database.
"""
import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import time
import yaml

ROOT = Path(__file__).resolve().parents[1]
DATABASE = "pixroom_world_check_20261104"


def connection():
    config = yaml.safe_load((ROOT / "backend/config/application-local.yml").read_text(encoding="utf-8")) or {}
    source = config.get("spring", {}).get("datasource", {})
    url = os.environ.get("DB_URL", source.get("url", "jdbc:mysql://127.0.0.1:3306/pixroom"))
    match = re.match(r"jdbc:mysql://([^/:?]+)(?::(\d+))?/", url)
    if not match:
        raise SystemExit("Unsupported local JDBC URL; no database was changed")
    password = os.environ.get("DB_PASSWORD", str(source.get("password", "")))
    username = os.environ.get("DB_USERNAME", str(source.get("username", "root")))
    mysql = shutil.which("mysql") or r"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
    env = os.environ.copy()
    env["MYSQL_PWD"] = password
    return [mysql, "--host=" + match[1], "--port=" + (match[2] or "3306"), "--user=" + username,
            "--default-character-set=utf8mb4", "--batch", "--raw", "--skip-column-names"], env


def sql(statement, database=True):
    command, env = connection()
    result = subprocess.run(command + ([DATABASE] if database else []), input=statement,
                            capture_output=True, encoding="utf-8", env=env)
    if result.returncode:
        raise SystemExit("MySQL fixture failed: " + result.stderr.strip())
    return result.stdout.strip()


def quoted(value):
    return "'" + value.replace("\\", "\\\\").replace("'", "''") + "'"


def fixture(username, action):
    if not re.fullmatch(r"worldcheck_[A-Za-z0-9_]{1,36}", username):
        raise SystemExit("Only worldcheck_ test accounts can receive fixtures")
    row = sql("SELECT w.user_id,w.state_json FROM private_world w JOIN app_user u ON u.id=w.user_id "
              "WHERE u.username=" + quoted(username) + ";")
    if not row:
        raise SystemExit("Initialize this test account's world through the API first")
    user_id, payload = row.split("\t", 1)
    state = json.loads(payload)
    now = int(time.time() * 1000)
    actor = state["actor"]
    if action == "ready":
        actor.update(scene="GARDEN", x=10, y=11, state="IDLE", activity="REST", activityLabel="歇一会儿",
                     path=[], savedTravelPath=[], travelRoute=[], targetScene=None, travelPhase=None,
                     startedAt=now, endsAt=None, pathEndsAt=None, nextDecisionAt=now+60000)
        state["awakeUntil"] = now + 86400000
        state["readEvidence"] = ["fixture-read-1", "fixture-read-2", "fixture-read-3"]
        state["starNights"] = ["2026-10-30", "2026-10-31", "2026-11-01"]
        state["dailyProposals"] = {}
        state["cooldowns"] = {}
        state["lastReconciledAt"] = now
    elif action == "finish":
        if actor["state"] != "ACTING":
            raise SystemExit("Start a real API activity before completing its test clock")
        actor.update(startedAt=now-120000, endsAt=now-1, pathEndsAt=now-60000)
        state["lastReconciledAt"] = now-1000
    else:
        raise SystemExit("Unknown fixture")
    state["version"] += 1
    sql("UPDATE private_world SET version=" + str(state["version"]) + ",state_json="
        + quoted(json.dumps(state, ensure_ascii=False, separators=(",", ":")))
        + " WHERE user_id=" + str(int(user_id)) + ";")
    print("Fixture applied to isolated test account: " + username + " (" + action + ")")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=["prepare", "ready", "finish"])
    parser.add_argument("username", nargs="?")
    args = parser.parse_args()
    if args.action == "prepare":
        sql("CREATE DATABASE IF NOT EXISTS " + DATABASE
            + " DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;", database=False)
        print("Prepared isolated database: " + DATABASE)
    else:
        fixture(args.username or "", args.action)
