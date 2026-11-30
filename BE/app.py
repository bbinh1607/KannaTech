"""Kanna's bounded, transactional offline sync API (Python 3.11+)."""
import hashlib
import hmac
import json
import os
import re
import secrets
import sqlite3
import time
from contextlib import contextmanager
from datetime import date
from pathlib import Path
from typing import Annotated, Literal
from uuid import UUID, uuid4

from fastapi import Depends, FastAPI, HTTPException, Request, Response
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator
from starlette.responses import JSONResponse

MAX_BODY = 2 * 1024 * 1024
MAX_PAYLOAD = 512 * 1024
RECORD_PAGE_SIZE = 20
MAX_LONG = 2**63 - 1
Long = Annotated[int, Field(strict=True, ge=0, le=MAX_LONG)]
Positive = Annotated[int, Field(strict=True, gt=0, le=2147483647)]
Nonnegative = Annotated[int, Field(strict=True, ge=0, le=2147483647)]
Signed = Annotated[int, Field(strict=True, ge=-2147483648, le=2147483647)]


class Model(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)


class Credentials(Model):
    email: str = Field(min_length=3, max_length=254)
    password: str = Field(min_length=8, max_length=256)

    @field_validator("email")
    @classmethod
    def email_valid(cls, value):
        value = value.strip().lower()
        if not re.fullmatch(r"[^\s@]+@[^\s@]+\.[^\s@]+", value):
            raise ValueError("Invalid email")
        return value


class Register(Credentials):
    name: str = Field(min_length=1, max_length=100)

    @field_validator("name")
    @classmethod
    def name_valid(cls, value):
        if not value.strip():
            raise ValueError("Name cannot be blank")
        return value.strip()


def iso_date(value):
    if not re.fullmatch(r"\d{4}-\d{2}-\d{2}", value):
        raise ValueError("Expected YYYY-MM-DD")
    date.fromisoformat(value)
    return value


class Completion(Model):
    date: str
    value: Nonnegative
    _date = field_validator("date")(iso_date)


class Log(Model):
    id: str = Field(min_length=1, max_length=128)
    actionTime: Long
    targetDate: str
    delta: Signed
    newValue: Nonnegative
    _date = field_validator("targetDate")(iso_date)


class DayChange(Model):
    movedTo: str | None = None
    reason: str = Field(default="", max_length=240)

    @field_validator("movedTo")
    @classmethod
    def valid_move(cls, value):
        return iso_date(value) if value is not None else None


class HabitGoal(Model):
    value: Nonnegative
    weekly: bool = False
    countSessions: bool = False


class HabitPlan(Model):
    group: str = Field(default="", max_length=60)
    pinned: bool = False
    remindOnlyIfIncomplete: bool = False
    quickStep: Annotated[int, Field(strict=True, ge=1, le=100000)] = 1
    extraReminderTimes: list[str] = Field(default_factory=list, max_length=7)
    days: dict[str, DayChange] = Field(default_factory=dict, max_length=365)
    notes: dict[str, list[Annotated[str, Field(min_length=1, max_length=500)]]] = Field(default_factory=dict, max_length=365)
    goals: dict[str, HabitGoal] = Field(default_factory=dict, max_length=100)

    @model_validator(mode="after")
    def validate_plan(self):
        if len(set(self.extraReminderTimes)) != len(self.extraReminderTimes) or any(
            not re.fullmatch(r"(?:[01]\d|2[0-3]):[0-5]\d", value) for value in self.extraReminderTimes
        ):
            raise ValueError("Extra reminder times must be unique HH:mm values")
        for key in (*self.days, *self.notes, *self.goals):
            iso_date(key)
        targets = [change.movedTo for change in self.days.values() if change.movedTo is not None]
        if len(targets) != len(set(targets)):
            raise ValueError("Moved sessions require unique dates")
        if any(change.movedTo == day for day, change in self.days.items()):
            raise ValueError("A session cannot move to its own date")
        if any(len(notes) > 20 for notes in self.notes.values()):
            raise ValueError("Too many notes on one day")
        for start, goal in self.goals.items():
            if goal.weekly and (goal.value == 0 or date.fromisoformat(start).weekday() != 0):
                raise ValueError("Weekly goals require a positive target and a Monday start")
            if goal.countSessions and (not goal.weekly or goal.value > 7):
                raise ValueError("Weekly session goals allow at most seven days")
        return self


class Payload(Model):
    name: str = Field(min_length=1, max_length=200)
    icon: str = Field(min_length=1, max_length=100)
    color: Annotated[int, Field(strict=True, ge=-(2**63), le=MAX_LONG)]
    goalValue: Nonnegative
    goalUnit: str = Field(max_length=100)
    frequency: Literal["Hàng ngày", "Tùy chỉnh", "Ngày cụ thể"]
    repeatDays: str | None = Field(default=None, max_length=4096)
    reminderTime: str | None = None
    startTime: str | None = None
    endTime: str | None = None
    habitType: Literal["BUILD", "QUIT"]
    createdAt: Long
    pauseFrom: str | None = None
    pauseUntil: str | None = None
    archivedFrom: str | None = None
    plan: HabitPlan | None = None
    completions: list[Completion] = Field(default_factory=list, max_length=4000)
    logs: list[Log] = Field(default_factory=list, max_length=4000)

    @field_validator("name", "icon")
    @classmethod
    def nonblank(cls, value):
        if not value.strip():
            raise ValueError("Cannot be blank")
        return value

    @field_validator("reminderTime", "startTime", "endTime")
    @classmethod
    def clock(cls, value):
        if value is not None and not re.fullmatch(r"(?:[01]\d|2[0-3]):[0-5]\d", value):
            raise ValueError("Expected HH:mm")
        return value

    @model_validator(mode="after")
    def validate_collections(self):
        goals = self.plan.goals.values() if self.plan else ()
        if any(goal.weekly for goal in goals) and self.habitType != "BUILD":
            raise ValueError("Weekly targets are supported for build habits")
        if self.habitType == "BUILD" and (self.goalValue == 0 or any(goal.value == 0 for goal in goals)):
            raise ValueError("Build habits require a positive goal")
        for value in (self.pauseFrom, self.pauseUntil, self.archivedFrom):
            if value is not None:
                iso_date(value)
        if (self.pauseFrom is None) != (self.pauseUntil is None):
            raise ValueError("Both pause dates are required")
        if self.pauseFrom and self.pauseUntil and self.pauseFrom > self.pauseUntil:
            raise ValueError("Invalid pause range")
        if self.repeatDays:
            parts = self.repeatDays.split(",")
            if len(parts) != len(set(parts)):
                raise ValueError("Duplicate repeatDays")
            if self.frequency == "Tùy chỉnh":
                if any(p not in [str(i) for i in range(1, 8)] for p in parts):
                    raise ValueError("repeatDays must contain weekdays 1..7")
            elif self.frequency == "Ngày cụ thể":
                for p in parts:
                    iso_date(p)
            else:
                raise ValueError("Daily habits must omit repeatDays")
        if len({c.date for c in self.completions}) != len(self.completions):
            raise ValueError("Duplicate completion dates")
        if len({x.id for x in self.logs}) != len(self.logs):
            raise ValueError("Duplicate log IDs")
        if len(self.model_dump_json().encode()) > MAX_PAYLOAD:
            raise ValueError("Payload exceeds 512 KiB")
        return self


class Change(Model):
    id: str
    baseVersion: Long
    mutationId: str
    deleted: bool
    payload: Payload | None = None

    @field_validator("id", "mutationId")
    @classmethod
    def uuid_valid(cls, value):
        if len(value) != 36:
            raise ValueError("Expected UUID")
        return str(UUID(value))

    @model_validator(mode="after")
    def tombstone(self):
        if self.deleted != (self.payload is None):
            raise ValueError("Deleted records require null payload; live records require payload")
        return self


class Sync(Model):
    cursor: Long
    changes: list[Change] = Field(max_length=200)


class BodyLimit:
    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http":
            return await self.app(scope, receive, send)
        # Buffer at most the limit, including chunked requests, before JSON parsing.
        body = bytearray()
        while True:
            message = await receive()
            if message["type"] == "http.disconnect":
                return
            body.extend(message.get("body", b""))
            if len(body) > MAX_BODY:
                return await JSONResponse({"detail": "Request exceeds 2 MiB"}, 413)(scope, receive, send)
            if not message.get("more_body", False):
                break
        delivered = False

        async def bounded_receive():
            nonlocal delivered
            if not delivered:
                delivered = True
                return {"type": "http.request", "body": bytes(body), "more_body": False}
            return await receive()

        await self.app(scope, bounded_receive, send)


def create_app(db_path=None):
    path = str(db_path or os.getenv("KANNA_DB_PATH", str(Path(__file__).parent / "data" / "kanna.sqlite3")))
    Path(path).resolve().parent.mkdir(parents=True, exist_ok=True)
    ttl = int(os.getenv("KANNA_TOKEN_TTL_SECONDS", "2592000"))
    auth_limit = int(os.getenv("KANNA_AUTH_RATE_LIMIT", "20"))
    if ttl <= 0 or auth_limit <= 0:
        raise ValueError("Token TTL and auth rate limit must be positive")

    @contextmanager
    def transaction():
        conn = sqlite3.connect(path, timeout=30, isolation_level=None)
        conn.row_factory = sqlite3.Row
        conn.execute("PRAGMA foreign_keys=ON")
        try:
            conn.execute("BEGIN IMMEDIATE")
            yield conn
            conn.commit()
        except BaseException:
            conn.rollback()
            raise
        finally:
            conn.close()

    with transaction() as db:
        db.executescript("""
        CREATE TABLE IF NOT EXISTS users(id TEXT PRIMARY KEY,email TEXT UNIQUE NOT NULL,name TEXT NOT NULL,password TEXT NOT NULL,seq INTEGER NOT NULL DEFAULT 0);
        CREATE TABLE IF NOT EXISTS tokens(hash TEXT PRIMARY KEY,user_id TEXT NOT NULL REFERENCES users(id),expires INTEGER NOT NULL);
        CREATE TABLE IF NOT EXISTS records(user_id TEXT NOT NULL REFERENCES users(id),id TEXT NOT NULL,version INTEGER NOT NULL,deleted INTEGER NOT NULL,payload TEXT,PRIMARY KEY(user_id,id));
        CREATE INDEX IF NOT EXISTS record_versions ON records(user_id,version);
        CREATE TABLE IF NOT EXISTS mutations(user_id TEXT NOT NULL REFERENCES users(id),id TEXT NOT NULL,fingerprint TEXT NOT NULL,result TEXT NOT NULL,PRIMARY KEY(user_id,id));
        CREATE TABLE IF NOT EXISTS auth_limits(ip TEXT PRIMARY KEY,window INTEGER NOT NULL,count INTEGER NOT NULL);
        """)

    app = FastAPI(title="Kanna sync", version="1.0.0")
    app.add_middleware(BodyLimit)
    origins = [x.strip() for x in os.getenv("KANNA_CORS_ORIGINS", "").split(",") if x.strip()]
    if origins:
        app.add_middleware(CORSMiddleware, allow_origins=origins, allow_methods=["GET", "POST"], allow_headers=["Authorization", "Content-Type"])

    def rate_limit(request: Request):
        ip = request.client.host if request.client else "unknown"
        now = int(time.time())
        with transaction() as db:
            db.execute("DELETE FROM auth_limits WHERE window <= ?", (now - 60,))
            row = db.execute("SELECT count FROM auth_limits WHERE ip=?", (ip,)).fetchone()
            blocked = row is not None and row[0] >= auth_limit
            if not blocked:
                db.execute("INSERT INTO auth_limits VALUES(?,?,1) ON CONFLICT(ip) DO UPDATE SET count=count+1", (ip, now))
        if blocked:
            raise HTTPException(429, "Too many authentication attempts", headers={"Retry-After": "60"})

    def authenticate(request: Request):
        header = request.headers.get("Authorization", "")
        parts = header.split()
        if len(parts) != 2 or parts[0].lower() != "bearer" or len(parts[1]) > 256:
            raise HTTPException(401, "Invalid or expired token", headers={"WWW-Authenticate": "Bearer"})
        digest = hashlib.sha256(parts[1].encode()).hexdigest()
        with transaction() as db:
            row = db.execute("SELECT user_id FROM tokens WHERE hash=? AND expires>?", (digest, int(time.time()))).fetchone()
        if not row:
            raise HTTPException(401, "Invalid or expired token", headers={"WWW-Authenticate": "Bearer"})
        return row[0], digest

    def password_hash(password, salt):
        return hashlib.pbkdf2_hmac("sha256", password.encode(), salt, 600000).hex()

    def issue(db, user):
        token = secrets.token_urlsafe(32)
        db.execute("DELETE FROM tokens WHERE expires<=?", (int(time.time()),))
        db.execute("INSERT INTO tokens VALUES(?,?,?)", (hashlib.sha256(token.encode()).hexdigest(), user["id"], int(time.time()) + ttl))
        return {"user": {k: user[k] for k in ("id", "email", "name")}, "accessToken": token}

    @app.get("/api/v1/health")
    def health():
        with transaction() as db:
            db.execute("SELECT 1").fetchone()
        return {"status": "ok"}

    @app.post("/api/v1/auth/register", dependencies=[Depends(rate_limit)])
    def register(body: Register):
        salt = secrets.token_bytes(16)
        hashed = salt.hex() + ":" + password_hash(body.password, salt)
        with transaction() as db:
            try:
                user = {"id": str(uuid4()), "email": body.email, "name": body.name}
                db.execute("INSERT INTO users(id,email,name,password) VALUES(?,?,?,?)", (*user.values(), hashed))
            except sqlite3.IntegrityError:
                raise HTTPException(409, "Email already registered")
            return issue(db, user)

    @app.post("/api/v1/auth/login", dependencies=[Depends(rate_limit)])
    def login(body: Credentials):
        # Do expensive password hashing outside the SQLite write lock.
        with transaction() as db:
            user = db.execute("SELECT * FROM users WHERE email=?", (body.email,)).fetchone()
        salt, expected = user["password"].split(":") if user else ("00" * 16, "00" * 32)
        valid = hmac.compare_digest(password_hash(body.password, bytes.fromhex(salt)), expected)
        if not user or not valid:
            raise HTTPException(401, "Invalid email or password")
        with transaction() as db:
            return issue(db, user)

    @app.post("/api/v1/auth/logout", status_code=204)
    def logout(auth=Depends(authenticate)):
        with transaction() as db:
            db.execute("DELETE FROM tokens WHERE hash=?", (auth[1],))
        return Response(status_code=204)

    def record(row):
        return {"id": row["id"], "version": row["version"], "deleted": bool(row["deleted"]), "payload": json.loads(row["payload"]) if row["payload"] else None}

    @app.post("/api/v1/sync")
    def sync(body: Sync, auth=Depends(authenticate)):
        user_id = auth[0]
        with transaction() as db:
            seq = db.execute("SELECT seq FROM users WHERE id=?", (user_id,)).fetchone()[0]
            if body.cursor > seq:
                raise HTTPException(409, "Cursor is ahead of server; restart download from 0")
            accepted, conflicts = [], []
            for change in body.changes:
                normalized = change.model_dump()
                if normalized["payload"] is not None:
                    for key in ("pauseFrom", "pauseUntil", "archivedFrom", "plan"):
                        if normalized["payload"][key] is None:
                            del normalized["payload"][key]
                    plan = normalized["payload"].get("plan")
                    if plan is not None:
                        if not plan["remindOnlyIfIncomplete"]:
                            del plan["remindOnlyIfIncomplete"]
                        if plan["quickStep"] == 1:
                            del plan["quickStep"]
                        if not plan["extraReminderTimes"]:
                            del plan["extraReminderTimes"]
                serialized = json.dumps(normalized, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
                fingerprint = hashlib.sha256(serialized.encode()).hexdigest()
                previous = db.execute("SELECT * FROM mutations WHERE user_id=? AND id=?", (user_id, change.mutationId)).fetchone()
                if previous:
                    if previous["fingerprint"] != fingerprint:
                        raise HTTPException(409, "mutationId reused with a different change")
                    result = json.loads(previous["result"])
                else:
                    current = db.execute("SELECT * FROM records WHERE user_id=? AND id=?", (user_id, change.id)).fetchone()
                    if change.baseVersion != (current["version"] if current else 0):
                        result = {"conflict": record(current) if current else {"id": change.id, "version": 0, "deleted": True, "payload": None}}
                    else:
                        if seq == MAX_LONG:
                            raise HTTPException(409, "Version sequence exhausted")
                        seq += 1
                        payload = change.payload.model_dump_json() if change.payload else None
                        db.execute("INSERT INTO records VALUES(?,?,?,?,?) ON CONFLICT(user_id,id) DO UPDATE SET version=excluded.version,deleted=excluded.deleted,payload=excluded.payload", (user_id, change.id, seq, int(change.deleted), payload))
                        result = {"accepted": {"id": change.id, "mutationId": change.mutationId, "version": seq}}
                    db.execute("INSERT INTO mutations VALUES(?,?,?,?)", (user_id, change.mutationId, fingerprint, json.dumps(result)))
                if "accepted" in result:
                    accepted.append(result["accepted"])
                else:
                    conflicts.append(result["conflict"])
            db.execute("UPDATE users SET seq=? WHERE id=?", (seq, user_id))
            rows = db.execute("SELECT * FROM records WHERE user_id=? AND version>? AND version<=? ORDER BY version LIMIT ?", (user_id, body.cursor, seq, RECORD_PAGE_SIZE + 1)).fetchall()
            page = rows[:RECORD_PAGE_SIZE]
            cursor = page[-1]["version"] if len(rows) > RECORD_PAGE_SIZE else seq
            return {"cursor": cursor, "hasMore": len(rows) > RECORD_PAGE_SIZE, "records": [record(r) for r in page], "accepted": accepted, "conflicts": conflicts}

    return app


app = create_app()
