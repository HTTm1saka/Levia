# SPDX-License-Identifier: GPL-3.0-only
"""Test-only process adapter for an owned HTTP server. Never packaged."""
import os
import runpy
import sys

sys.path.insert(0, os.environ["RAVEN_TEST_ENGINE"])
import raven_engine

original_url = raven_engine.remote_url
origin = os.environ["RAVEN_TEST_ORIGIN"]
assert origin.startswith("http://127.0.0.1:")


def only_fixture(url):
    if url == origin + "/sample.mp4":
        return url
    raise raven_engine.BlockedConnection


raven_engine.remote_url = only_fixture
raven_engine.protect_network = lambda: None
sys.exit(raven_engine.main())
