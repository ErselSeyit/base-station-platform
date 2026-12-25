"""
Repairs through the HTTP API: a safe one goes to the tower by itself, a risky one waits for a person.
"""

import json
import time

import pytest

flask = pytest.importorskip("flask")

from service import healing_integration, self_healing
from service.backends import RuleBasedBackend
from service.http_adapter import HTTPAdapter


@pytest.fixture
def sent(monkeypatch):
    """The commands that would go to the tower, with a repair service of its own for each test."""
    commands = []

    def record(_self, action, command_type, command_params):
        commands.append((action.parameters["problem_code"], command_type))
        return True, "cmd-1"

    service = self_healing.SelfHealingService
    monkeypatch.setattr(service, "_create_device_command", record)
    monkeypatch.setattr(service, "_get_device_command", lambda _self, _repair: {"status": "COMPLETED"})
    monkeypatch.setattr(healing_integration, "_get_monitoring_callback", lambda: None)
    monkeypatch.setattr(self_healing, "_healing_service", None)
    yield commands
    if self_healing._healing_service:
        self_healing._healing_service.stop()


@pytest.fixture
def client(monkeypatch):
    monkeypatch.setenv("DIAGNOSTIC_REQUIRE_AUTH", "false")
    monkeypatch.delenv("DIAGNOSTIC_SECRET", raising=False)
    adapter = HTTPAdapter(on_problem=RuleBasedBackend().diagnose)
    adapter.app = flask.Flask(__name__)
    adapter._register_routes()
    return adapter.app.test_client()


def test_safe_repair_runs_by_itself(client, sent):
    repair = client.post("/diagnose", json=_problem("CPU_OVERHEAT")).get_json()["healing"]

    assert repair["risk_level"] == "low"
    assert _until(lambda: sent == [("CPU_OVERHEAT", "SET_PARAMETER")])


def test_risky_repair_waits_until_it_is_approved(client, sent):
    repair = client.post("/diagnose", json=_problem("TX_IMBALANCE_HIGH")).get_json()["healing"]

    assert repair["status"] == "pending_approval"
    assert not _until(lambda: sent, seconds=2.5)
    assert repair["action_id"] in json.dumps(client.get("/healing/pending").get_json()["actions"])

    approval = client.post(f"/healing/actions/{repair['action_id']}/approve", json={"approved_by": "operator"})

    assert approval.status_code == 200
    assert _until(lambda: sent == [("TX_IMBALANCE_HIGH", "SET_PARAMETER")])


def _problem(code):
    return {
        "id": f"PRB-{code}", "timestamp": "2026-01-01T00:00:00", "station_id": "STATION-1",
        "category": "hardware", "severity": "critical", "code": code, "message": "x", "metrics": {},
    }


def _until(condition, seconds=5.0):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if condition():
            return True
        time.sleep(0.05)
    return False
