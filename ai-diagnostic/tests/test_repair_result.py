"""
A repair counts as done when the tower has answered, not when its command was created.
"""

from unittest.mock import MagicMock

import pytest
import requests

from service import self_healing
from service.self_healing import ActionType, HealingAction, RiskLevel, SelfHealingService

CREATED = {"id": "cmd-1", "status": "PENDING"}
WAITING = {"id": "cmd-1", "status": "IN_PROGRESS"}
WORKED = {"id": "cmd-1", "status": "COMPLETED", "success": True, "output": "fault cleared"}
REFUSED = {"id": "cmd-1", "status": "FAILED", "success": False, "errorMessage": "fault not active"}


class Towers:
    """Stands in for the station service and the monitoring service."""

    def __init__(self):
        self.answers = {}
        self.measurements = []
        self.asked_for_measurements = 0
        self.created = 0
        self.create_status = 201

    def post(self, _url, json, **_):
        self.created += 1
        return _response(self.create_status, {**CREATED, "id": f"cmd-{json['diagnosticSessionId']}"})

    def get(self, url, **_):
        if "/metrics/" in url:
            self.asked_for_measurements += 1
            return _response(200, self.measurements)
        answer = self.answers.get(url.rsplit("/", 1)[1], WAITING)
        if isinstance(answer, Exception):
            raise answer
        return _response(404, {}) if answer is None else _response(200, answer)


class Repairs:
    """The repair service with a clock the test can turn, and the results it reports."""

    def __init__(self, service, reported):
        self.service = service
        self.reported = reported
        self.now = 0.0
        service._clock = lambda: self.now

    def submit(self, name="PRB-1", station="STATION-1", action_type=ActionType.PARAMETER_CHANGE,
               timeout_seconds=300, **parameters):
        self.service.submit_action(HealingAction(
            id=f"heal-{name}", station_id=station, action_type=action_type,
            parameters={"problem_code": "CPU_OVERHEAT", **parameters}, description="cool the unit",
            risk_level=RiskLevel.LOW, source="ai-diagnostic", source_id=name, auto_execute=True,
            timeout_seconds=timeout_seconds, rollback_action={"type": "revert"}))
        self.pass_time(0)

    def pass_time(self, seconds):
        self.now += seconds
        self.service._work_once()

    def count(self, name):
        return self.service.get_stats()[name]


@pytest.fixture
def towers(monkeypatch):
    stand_in = Towers()
    monkeypatch.setattr(self_healing.requests, "post", stand_in.post)
    monkeypatch.setattr(self_healing.requests, "get", stand_in.get)
    return stand_in


@pytest.fixture
def repairs(towers):
    reported = []
    service = SelfHealingService(diagnostic_callback=lambda *result: reported.append(result))
    return Repairs(service, reported)


def test_a_repair_is_not_done_while_the_tower_has_not_answered(repairs):
    repairs.submit()
    repairs.pass_time(60)

    assert repairs.reported == []
    assert (repairs.count("successful"), repairs.count("failed"), repairs.count("executing_count")) == (0, 0, 1)


def test_the_answer_of_the_tower_is_reported_once(repairs, towers):
    repairs.submit()
    towers.answers["cmd-PRB-1"] = WORKED

    repairs.pass_time(1)
    repairs.pass_time(1)

    assert repairs.reported == [("PRB-1", True, "fault cleared")]
    assert (repairs.count("successful"), repairs.count("failed"), repairs.count("executing_count")) == (1, 0, 0)


def test_a_repair_the_tower_refused_counts_as_failed(repairs, towers):
    repairs.submit()
    towers.answers["cmd-PRB-1"] = REFUSED

    repairs.pass_time(1)

    assert repairs.reported == [("PRB-1", False, "fault not active")]
    assert (repairs.count("successful"), repairs.count("failed")) == (0, 1)


@pytest.mark.parametrize("answer, words", [
    ({"status": "FAILED", "returnCode": 3}, "The tower could not carry out the command (code 3)"),
    ({"status": "CANCELLED"}, "The command was cancelled"),
])
def test_a_repair_that_failed_without_words_still_says_what_happened(repairs, towers, answer, words):
    repairs.submit()
    towers.answers["cmd-PRB-1"] = answer

    repairs.pass_time(1)

    assert repairs.reported == [("PRB-1", False, words)]


def test_a_tower_that_never_answers_counts_as_failed_after_the_time_limit(repairs):
    repairs.submit()

    repairs.pass_time(299)
    assert repairs.reported == []

    repairs.pass_time(2)
    assert repairs.reported == [("PRB-1", False, "The tower did not answer within 300 seconds")]
    assert repairs.service.get_execution_history()[0]["status"] == "timeout"
    assert repairs.count("failed") == 1


def test_a_command_that_could_not_be_created_fails_at_once(repairs, towers):
    towers.create_status = 503

    repairs.submit()

    assert [(name, worked) for name, worked, _ in repairs.reported] == [("PRB-1", False)]


@pytest.mark.parametrize("action_type", [
    ActionType.LOAD_BALANCE, ActionType.POWER_CYCLE, ActionType.FAILOVER,
    ActionType.TRAFFIC_REDIRECT, ActionType.ALARM_SUPPRESS,
])
def test_an_action_that_sends_nothing_to_the_tower_never_counts_as_done(repairs, towers, action_type):
    repairs.submit(action_type=action_type)

    assert towers.created == 0
    assert [(name, worked) for name, worked, _ in repairs.reported] == [("PRB-1", False)]
    assert (repairs.count("successful"), repairs.count("failed"), repairs.count("rolled_back")) == (0, 1, 0)


def test_no_answer_from_the_station_service_is_not_an_answer_of_the_tower(repairs, towers):
    repairs.submit()
    towers.answers["cmd-PRB-1"] = requests.ConnectionError("station service is away")
    repairs.pass_time(1)
    assert repairs.reported == []

    towers.answers["cmd-PRB-1"] = WORKED
    repairs.pass_time(1)
    assert repairs.reported == [("PRB-1", True, "fault cleared")]


def test_a_command_the_station_service_does_not_know_ends_at_the_time_limit(repairs, towers):
    repairs.submit()
    towers.answers["cmd-PRB-1"] = None

    repairs.pass_time(301)

    assert repairs.service.get_execution_history()[0]["status"] == "timeout"


def test_an_error_in_one_repair_does_not_stop_the_others(repairs, towers):
    repairs.submit("PRB-1", "STATION-1", timeout_seconds="soon")
    repairs.submit("PRB-2", "STATION-2")
    towers.answers["cmd-PRB-2"] = WORKED

    repairs.pass_time(1)

    assert [(name, worked) for name, worked, _ in repairs.reported] == [("PRB-1", False), ("PRB-2", True)]


def test_a_tower_gets_at_most_five_repairs_at_a_time(repairs, towers):
    for number in range(7):
        repairs.submit(f"PRB-{number}")
    assert towers.created == 5

    towers.answers["cmd-PRB-0"] = WORKED
    repairs.pass_time(1)
    repairs.pass_time(1)
    assert towers.created == 6


def test_a_tower_that_keeps_silent_does_not_hold_up_the_others(repairs, towers):
    repairs.submit("PRB-1", "STATION-1")
    repairs.submit("PRB-2", "STATION-2")
    towers.answers["cmd-PRB-2"] = WORKED

    repairs.pass_time(1)

    assert repairs.reported == [("PRB-2", True, "fault cleared")]


class TestMeasurementAfterTheRepair:
    """The tower says it worked: one measurement interval later its value must be normal again."""

    LIMITS = {"metric_type": "CPU_USAGE", "threshold": 90.0, "higher_is_worse": True}

    @pytest.fixture(autouse=True)
    def answered(self, repairs, towers, monkeypatch):
        monkeypatch.setattr(SelfHealingService, "_VERIFY_DELAY", 45)
        repairs.submit(**self.LIMITS)
        towers.answers["cmd-PRB-1"] = WORKED
        repairs.pass_time(1)

    def test_an_old_measurement_is_not_used(self, repairs, towers):
        repairs.pass_time(44)

        assert towers.asked_for_measurements == 0
        assert repairs.reported == []

    def test_a_normal_value_confirms_the_repair(self, repairs, towers):
        towers.measurements = [_measured("10:01:00", 40.0), _measured("10:00:00", 97.0)]
        repairs.pass_time(45)

        assert repairs.reported == [("PRB-1", True, "fault cleared")]

    def test_a_value_that_is_still_bad_means_the_repair_did_not_work(self, repairs, towers):
        towers.measurements = [_measured("10:00:00", 40.0), _measured("10:01:00", 97.0)]
        repairs.pass_time(45)

        assert [(name, worked) for name, worked, _ in repairs.reported] == [("PRB-1", False)]
        assert "still abnormal" in repairs.reported[0][2]

    def test_other_repairs_go_on_meanwhile(self, repairs, towers):
        towers.answers["cmd-PRB-2"] = REFUSED
        repairs.submit("PRB-2", "STATION-2")
        repairs.pass_time(1)

        assert repairs.reported == [("PRB-2", False, "fault not active")]


def _measured(time_of_day, value):
    return {"timestamp": f"2026-01-01T{time_of_day}", "value": value}


def _response(status, body):
    return MagicMock(status_code=status, ok=status < 400, text=str(body), json=lambda: body)
