# SPDX-License-Identifier: GPL-3.0-only
"""Test-only process adapter for an owned HTTP server. Never packaged."""
import os
import runpy
import sys

sys.path.insert(0, os.environ["LEVIA_TEST_ENGINE"])
import levia_engine

original_url = levia_engine.remote_url
origin = os.environ["LEVIA_TEST_ORIGIN"]
assert origin.startswith("http://127.0.0.1:")


def only_fixture(url):
    if url == origin + "/sample.mp4":
        return url
    raise levia_engine.BlockedConnection


levia_engine.remote_url = only_fixture
levia_engine.protect_network = lambda: None
sys.exit(levia_engine.main())
