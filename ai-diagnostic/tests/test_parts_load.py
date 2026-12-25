"""
Every optional part must load when the service starts the way its image starts it.

The parts are imported inside try/except, so a broken import does not stop the service.
It only switches that part off, and nothing but a flag shows it.
"""

import json
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

# `python service/diagnostic_service.py` puts the script's folder first on the path.
_START_LIKE_THE_IMAGE = """
import json, runpy, sys
sys.path[0] = "service"
runpy.run_path("service/diagnostic_service.py", run_name="started_like_the_image")
from service import optional_services
print(json.dumps({k: v for k, v in vars(optional_services).items() if k.endswith("_AVAILABLE")}))
"""


def test_every_part_loads_when_started_like_the_image():
    started = subprocess.run(
        [sys.executable, "-c", _START_LIKE_THE_IMAGE],
        cwd=ROOT, env={**os.environ, "PYTHONPATH": str(ROOT)},
        capture_output=True, text=True, timeout=60, check=True,
    )
    parts = json.loads(started.stdout.splitlines()[-1])

    # The WebSocket library is not in requirements.txt, so that part is off on purpose.
    assert sorted(name for name, on in parts.items() if not on) == ["WEBSOCKET_AVAILABLE"]
