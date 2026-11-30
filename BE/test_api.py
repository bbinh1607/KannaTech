import copy
import hashlib
import sqlite3
from concurrent.futures import ThreadPoolExecutor
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient
from BE.app import MAX_BODY, create_app


@pytest.fixture
def setup(tmp_path, monkeypatch):
    monkeypatch.setenv("KANNA_AUTH_RATE_LIMIT", "100")
    path = tmp_path / "test.sqlite3"
    with TestClient(create_app(path)) as client:
        yield client, path


def register(client, email="a@example.com"):
    result = client.post("/api/v1/auth/register", json={"email": email, "password": "test-password", "name": "Test"})
    assert result.status_code == 200, result.text
    return result.json()


def headers(user):
    return {"Authorization": "Bearer " + user["accessToken"]}


def payload():
    return {"name": "Read", "icon": "book", "color": 4281558681, "goalValue": 1, "goalUnit": "pages", "frequency": "Hàng ngày", "habitType": "BUILD", "createdAt": 1700000000000, "completions": [{"date": "2026-11-16", "value": 2}], "logs": [{"id": "local-log", "actionTime": 1700000000000, "targetDate": "2026-11-16", "delta": 2, "newValue": 2}]}


def change(**kw):
    result = {"id": str(uuid4()), "mutationId": str(uuid4()), "baseVersion": 0, "deleted": False, "payload": payload()}
    result.update(kw)
    return result


def sync(client, user, changes=(), cursor=0):
    return client.post("/api/v1/sync", headers=headers(user), json={"cursor": cursor, "changes": list(changes)})


def test_auth_storage_logout_expiry(setup):
    client, path = setup
    user = register(client)
    assert client.get("/api/v1/health").json() == {"status": "ok"}
    assert client.post("/api/v1/auth/register", json={"email": "A@example.com", "password": "test-password", "name": "Again"}).status_code == 409
    assert client.post("/api/v1/auth/login", json={"email": "a@example.com", "password": "wrong-password"}).status_code == 401
    assert client.post("/api/v1/auth/login", json={"email": "missing@example.com", "password": "test-password"}).status_code == 401
    login = client.post("/api/v1/auth/login", json={"email": "A@example.com", "password": "test-password"}).json()
    assert login["user"] == user["user"]
    assert sync(client, user).status_code == 200
    with sqlite3.connect(path) as db:
        stored = db.execute("SELECT password FROM users").fetchone()[0]
        assert "test-password" not in stored
        assert db.execute("SELECT hash FROM tokens WHERE hash=?", (hashlib.sha256(user["accessToken"].encode()).hexdigest(),)).fetchone()
        db.execute("UPDATE tokens SET expires=0 WHERE hash=?", (hashlib.sha256(user["accessToken"].encode()).hexdigest(),))
    assert sync(client, user).status_code == 401
    assert client.post("/api/v1/auth/logout", headers=headers(login)).status_code == 204
    assert sync(client, login).status_code == 401
    assert client.post("/api/v1/sync", json={"cursor": 0, "changes": []}).status_code == 401


def test_retry_conflict_delete_isolation_restart(setup):
    client, path = setup
    a, b = register(client), register(client, "b@example.com")
    item = change()
    first = sync(client, a, [item]).json()
    assert first["accepted"][0]["version"] == 1
    assert sync(client, a, [item]).json() == first
    assert sync(client, b).json()["records"] == []
    assert sync(client, b, [item]).json()["accepted"][0]["version"] == 1
    stale = change(id=item["id"])
    conflict = sync(client, a, [stale]).json()
    assert conflict["accepted"] == [] and conflict["conflicts"][0]["version"] == 1
    deletion = change(id=item["id"], baseVersion=1, deleted=True, payload=None)
    deleted = sync(client, a, [deletion], cursor=1).json()
    assert deleted["records"] == [{"id": item["id"], "version": 2, "deleted": True, "payload": None}]
    assert sync(client, a, [stale]).json()["conflicts"] == conflict["conflicts"]
    assert sync(client, a, [item]).json()["accepted"] == first["accepted"]
    assert sync(client, b).json()["records"][0]["deleted"] is False
    with TestClient(create_app(path)) as restarted:
        assert sync(restarted, a, [deletion]).json()["accepted"] == deleted["accepted"]
        assert sync(restarted, a).json()["cursor"] == 2
    assert sync(client, a, cursor=3).status_code == 409


def test_mutation_reuse_rolls_back_whole_batch(setup):
    client, _ = setup
    user = register(client)
    item = change()
    sync(client, user, [item])
    reused = copy.deepcopy(item)
    reused["payload"]["name"] = "Different"
    assert sync(client, user, [change(), reused]).status_code == 409
    result = sync(client, user).json()
    assert result["cursor"] == 1 and len(result["records"]) == 1


def test_pagination_and_concurrent_cas(setup):
    client, _ = setup
    user = register(client)
    items = [change() for _ in range(20)]
    assert sync(client, user, items).json()["cursor"] == 20
    upload = sync(client, user, [change() for _ in range(5)]).json()
    assert upload["cursor"] == 20 and upload["hasMore"] is True
    assert len(upload["accepted"]) == 5
    assert all(a["version"] > upload["cursor"] for a in upload["accepted"])
    page = sync(client, user, cursor=20).json()
    assert page["cursor"] == 25 and len(page["records"]) == 5
    assert page["hasMore"] is False
    assert sync(client, user, cursor=25).json()["records"] == []
    edits = [change(id=items[0]["id"], baseVersion=1) for _ in range(2)]
    with ThreadPoolExecutor(2) as executor:
        results = list(executor.map(lambda x: sync(client, user, [x]).json(), edits))
    assert sum(len(r["accepted"]) for r in results) == 1
    assert sum(len(r["conflicts"]) for r in results) == 1


@pytest.mark.parametrize("field,value", [("goalValue", 0), ("goalValue", True), ("frequency", "daily"), ("name", " "), ("habitType", "OTHER"), ("createdAt", -1), ("color", 2**63), ("reminderTime", "25:10"), ("startTime", "9:00"), ("endTime", "12:60"), ("repeatDays", "1,2"), ("unknown", 1), ("name", "x" * 201)])
def test_invalid_payload(setup, field, value):
    client, _ = setup
    user = register(client)
    item = change()
    item["payload"][field] = value
    assert sync(client, user, [item]).status_code == 422
    assert sync(client, user).json()["cursor"] == 0


def test_collection_validation_and_bounds(setup):
    client, _ = setup
    user = register(client)
    for patch in [
        {"completions": [{"date": "2026-02-30", "value": 0}]},
        {"completions": [{"date": "2026-01-01", "value": -1}]},
        {"logs": [{"id": "x", "actionTime": 1, "targetDate": "2026-01-01", "delta": 1, "newValue": -1}]},
        {"completions": payload()["completions"] * 2},
        {"logs": payload()["logs"] * 2},
        {"frequency": "Tùy chỉnh", "repeatDays": "0,8"},
        {"frequency": "Ngày cụ thể", "repeatDays": "2026-02-30"},
        {"logs": [{"id": str(i) + "x" * 120, "actionTime": 1, "targetDate": "2026-01-01", "delta": 0, "newValue": 0} for i in range(3000)]},
    ]:
        item = change()
        item["payload"].update(patch)
        assert sync(client, user, [item]).status_code == 422
    assert sync(client, user, [change() for _ in range(201)]).status_code == 422
    assert sync(client, user, [change(deleted=True)]).status_code == 422
    assert sync(client, user, [change(id="invalid")]).status_code == 422
    assert sync(client, user, cursor=-1).status_code == 422
    assert client.post("/api/v1/sync", content=b"x" * (MAX_BODY + 1), headers=headers(user)).status_code == 413
    for frequency, days in [("Tùy chỉnh", "1,3,7"), ("Ngày cụ thể", "2026-11-16,2026-11-17")]:
        item = change()
        item["payload"].update(frequency=frequency, repeatDays=days)
        assert sync(client, user, [item]).status_code == 200


def test_rate_limit_and_cors(tmp_path, monkeypatch):
    monkeypatch.setenv("KANNA_AUTH_RATE_LIMIT", "2")
    monkeypatch.delenv("KANNA_CORS_ORIGINS", raising=False)
    with TestClient(create_app(tmp_path / "rate.db")) as client:
        for _ in range(2):
            assert client.post("/api/v1/auth/login", json={"email": "none@example.com", "password": "test-password"}).status_code == 401
        response = client.post("/api/v1/auth/register", json={"email": "a@example.com", "password": "test-password", "name": "Test"})
        assert response.status_code == 429 and response.headers["retry-after"] == "60"
        assert "access-control-allow-origin" not in client.get("/api/v1/health", headers={"Origin": "https://example.com"}).headers
    monkeypatch.setenv("KANNA_CORS_ORIGINS", "https://example.com")
    with TestClient(create_app(tmp_path / "cors.db")) as client:
        assert client.get("/api/v1/health", headers={"Origin": "https://example.com"}).headers["access-control-allow-origin"] == "https://example.com"

def test_paginated_upload_retry_and_all_conflicts(setup):
    client, _ = setup
    user = register(client)
    original = [change() for _ in range(20)]
    sync(client, user, original)
    newer = [change() for _ in range(100)]
    uploaded = sync(client, user, newer).json()
    assert uploaded["hasMore"] and uploaded["cursor"] == 20
    # Offline retry acknowledges the original versions, without advancing seq.
    replay = sync(client, user, newer, cursor=uploaded["cursor"]).json()
    assert replay["accepted"] == uploaded["accepted"]
    assert replay["cursor"] == 40 and replay["hasMore"]
    assert len(replay["records"]) == 20
    downloaded = list(replay["records"])
    while replay["hasMore"]:
        replay = sync(client, user, cursor=replay["cursor"]).json()
        downloaded.extend(replay["records"])
    assert replay["cursor"] == 120
    assert len(downloaded) == 100
    assert len({r["id"] for r in downloaded}) == 100
    stale = [change(id=x["id"]) for x in newer]
    conflicts = sync(client, user, stale).json()
    assert conflicts["hasMore"] and len(conflicts["records"]) == 20
    assert len(conflicts["conflicts"]) == 100
    assert {c["id"] for c in conflicts["conflicts"]} == {x["id"] for x in newer}
    assert all(c["version"] > conflicts["cursor"] for c in conflicts["conflicts"])


def test_tombstone_cas_restore_and_absent_conflict(setup):
    client, _ = setup
    user = register(client)
    item = change()
    sync(client, user, [item])
    sync(client, user, [change(id=item["id"], baseVersion=1, deleted=True, payload=None)])
    stale = sync(client, user, [change(id=item["id"], baseVersion=1)]).json()
    assert stale["conflicts"][0]["deleted"] is True
    restored = sync(client, user, [change(id=item["id"], baseVersion=2)]).json()
    assert restored["accepted"][0]["version"] == 3
    assert restored["records"][0]["deleted"] is False
    absent = change(baseVersion=5)
    assert sync(client, user, [absent]).json()["conflicts"] == [{"id": absent["id"], "version": 0, "deleted": True, "payload": None}]


def test_chunked_body_limit(setup):
    client, _ = setup
    user = register(client)
    response = client.post("/api/v1/sync", headers=headers(user), content=iter([b"x" * 1048576, b"x" * 1048577]))
    assert response.status_code == 413

def test_opaque_log_id_and_rewritten_mutation_in_same_batch(setup):
    client, _ = setup
    user = register(client)
    item = change()
    item["payload"]["logs"][0]["id"] = item["id"] + ":42"
    uploaded = sync(client, user, [item])
    assert uploaded.status_code == 200
    assert uploaded.json()["records"][0]["payload"]["logs"][0]["id"] == item["id"] + ":42"

    pending = change()
    rewritten = copy.deepcopy(pending)
    rewritten["payload"]["name"] = "Rewritten offline snapshot"
    rejected = sync(client, user, [pending, rewritten])
    assert rejected.status_code == 409
    snapshot = sync(client, user).json()
    assert snapshot["cursor"] == 1
    assert [r["id"] for r in snapshot["records"]] == [item["id"]]
    # Rollback includes the first occurrence's receipt as well as its record.
    retry = sync(client, user, [pending]).json()
    assert retry["accepted"][0]["version"] == 2

@pytest.mark.parametrize("collection", ["logs", "completions"])
def test_extended_history_collection_limit(setup, collection):
    from datetime import date, timedelta
    client, _ = setup
    user = register(client)
    item = change()
    if collection == "logs":
        entries = [{"id": str(i), "actionTime": i, "targetDate": "2026-11-16", "delta": 1, "newValue": i} for i in range(4001)]
    else:
        entries = [{"date": (date(2020, 1, 1) + timedelta(days=i)).isoformat(), "value": i} for i in range(4001)]
    item["payload"][collection] = entries[:4000]
    response = sync(client, user, [item])
    assert response.status_code == 200, response.text
    assert len(response.json()["records"][0]["payload"][collection]) == 4000
    item = change()
    item["payload"][collection] = entries
    assert sync(client, user, [item]).status_code == 422


def test_payload_byte_boundary():
    import json
    from BE.app import MAX_PAYLOAD, Payload
    from pydantic import ValidationError

    item = Payload.model_validate(payload()).model_dump()
    item["logs"] = []
    encoded = lambda value: json.dumps(value, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    remaining = MAX_PAYLOAD - len(encoded(item))
    while True:
        entry = {"id": str(len(item["logs"])).zfill(4) + "x" * 124, "actionTime": 1, "targetDate": "2026-11-16", "delta": 0, "newValue": 0}
        cost = len(encoded(entry)) + bool(item["logs"])
        if cost > remaining:
            break
        item["logs"].append(entry)
        remaining -= cost
    # Replace a full ID with two short IDs to leave room for exact byte padding.
    entry = item["logs"].pop()
    remaining += len(encoded(entry)) + 1
    for i in range(2):
        entry = dict(entry, id="boundary-" + str(i))
        item["logs"].append(entry)
        remaining -= len(encoded(entry)) + 1
    assert remaining >= 0
    for entry in reversed(item["logs"]):
        extra = min(remaining, 128 - len(entry["id"]))
        entry["id"] += "z" * extra
        remaining -= extra
        if remaining == 0:
            break
    assert remaining == 0
    assert len(Payload.model_validate(item).model_dump_json().encode()) == MAX_PAYLOAD
    item["name"] += "x"
    with pytest.raises(ValidationError, match="512 KiB"):
        Payload.model_validate(item)

@pytest.mark.parametrize("unit", ["", "trang sách", "  user entered unit  "])
def test_goal_unit_round_trip_unchanged(setup, unit):
    client, _ = setup
    user = register(client)
    item = change()
    item["payload"]["goalUnit"] = unit
    uploaded = sync(client, user, [item])
    assert uploaded.status_code == 200, uploaded.text
    assert uploaded.json()["records"][0]["payload"]["goalUnit"] == unit
    downloaded = sync(client, user).json()
    assert downloaded["records"][0]["payload"]["goalUnit"] == unit


def test_quit_zero_and_schedule_status_round_trip(setup):
    client, _ = setup
    user = register(client)
    quit_payload = payload() | {
        "habitType": "QUIT",
        "goalValue": 0,
        "pauseFrom": "2026-11-17",
        "pauseUntil": "2026-11-20",
        "archivedFrom": "2026-12-01",
        "completions": [{"date": "2026-11-16", "value": 0}],
    }
    item = change(payload=quit_payload)
    response = sync(client, user, [item])
    assert response.status_code == 200
    returned = response.json()["records"][0]["payload"]
    assert all(returned[key] == value for key, value in quit_payload.items())
    assert sync(client, user, [item]).json() == response.json()

    assert sync(client, user, [change(payload=quit_payload | {"habitType": "BUILD"})]).status_code == 422
    assert sync(client, user, [change(payload=quit_payload | {"pauseUntil": "2026-11-16"})]).status_code == 422


def test_sync_round_trips_plan_and_rejects_invalid_weekly_start(setup):
    client, _ = setup
    user = register(client)
    plan = {
        "group": "Study",
        "pinned": True,
        "days": {"2026-11-18": {"movedTo": "2026-11-19"}},
        "notes": {"2026-11-19": ["Read at lunch"]},
        "goals": {"2026-11-16": {"value": 3, "weekly": True, "countSessions": True}},
    }
    mutation = change(payload=payload() | {"plan": plan})
    result = sync(client, user, [mutation])
    assert result.status_code == 200, result.text
    returned = result.json()["records"][0]["payload"]["plan"]
    assert returned["notes"] == plan["notes"]
    assert returned["goals"] == plan["goals"]
    assert returned["days"]["2026-11-18"]["movedTo"] == "2026-11-19"
    assert sync(client, user, [mutation]).json() == result.json()
    invalid = plan | {"goals": {"2026-11-17": {"value": 3, "weekly": True}}}
    assert sync(client, user, [change(payload=payload() | {"plan": invalid})]).status_code == 422


def test_sync_preserves_quick_step_and_additional_reminder_times(setup):
    client, _ = setup
    user = register(client)
    preferences = {"quickStep": 250, "extraReminderTimes": ["09:00", "13:00", "16:00"], "remindOnlyIfIncomplete": True}
    item = change(payload=payload() | {"plan": preferences})
    result = sync(client, user, [item])
    assert result.status_code == 200
    returned = result.json()["records"][0]["payload"]["plan"]
    assert all(returned[key] == value for key, value in preferences.items())
    bad = preferences | {"extraReminderTimes": ["09:00", "09:00"]}
    assert sync(client, user, [change(payload=payload() | {"plan": bad})]).status_code == 422
