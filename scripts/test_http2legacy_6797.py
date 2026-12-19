#!/usr/bin/env python3
"""Regression test for XTLS/Xray-core#6797.

Verifies that Xray built with -tags http2legacy keeps concurrent TCP dials
bounded by xmux.maxConnections when TLS handshakes are blackholed after
ClientHello (instead of opening 1 TCP socket per waiting session).
"""

import asyncio
import json
import os
import socket
import struct
import subprocess
import sys
import tempfile
import threading
import time


def free_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def main() -> int:
    if len(sys.argv) != 2:
        print(f"Usage: {sys.argv[0]} <path-to-xray-binary>", file=sys.stderr)
        return 2
    xray_bin = sys.argv[1]
    if not os.path.isfile(xray_bin):
        print(f"ERROR: xray binary not found: {xray_bin}", file=sys.stderr)
        return 2

    blackhole_port = free_port()
    socks_port = free_port()
    sessions = 100
    # Burst finishes in ~0.5s before multiple 500ms XHTTP retry waves stack up.
    # Buggy Go 1.27 http2 wrap opens ~100 parallel TCP sockets; bounded pool opens <= 8.
    max_allowed = 8

    accepted = {"count": 0}
    stop_event = threading.Event()
    bh_ready = threading.Event()

    async def run_blackhole() -> None:
        conns = []

        async def handle(reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
            accepted["count"] += 1
            conns.append(writer)
            try:
                while not stop_event.is_set():
                    data = await asyncio.wait_for(reader.read(4096), timeout=0.5)
                    if not data:
                        break
            except (asyncio.TimeoutError, ConnectionError, OSError):
                pass
            finally:
                try:
                    writer.close()
                except Exception:
                    pass

        server = await asyncio.start_server(handle, "127.0.0.1", blackhole_port, backlog=1024)
        bh_ready.set()
        async with server:
            while not stop_event.is_set():
                await asyncio.sleep(0.2)

    bh_thread = threading.Thread(target=lambda: asyncio.run(run_blackhole()), daemon=True)
    bh_thread.start()
    if not bh_ready.wait(timeout=5):
        print("ERROR: blackhole listener failed to start", file=sys.stderr)
        return 1

    cfg = {
        "log": {"loglevel": "warning"},
        "inbounds": [
            {
                "listen": "127.0.0.1",
                "port": socks_port,
                "protocol": "socks",
                "settings": {"udp": False},
            }
        ],
        "outbounds": [
            {
                "protocol": "vless",
                "settings": {
                    "vnext": [
                        {
                            "address": "127.0.0.1",
                            "port": blackhole_port,
                            "users": [
                                {
                                    "id": "b831381d-6324-4d53-ad4f-8cda48b30811",
                                    "encryption": "none",
                                }
                            ],
                        }
                    ]
                },
                "streamSettings": {
                    "network": "xhttp",
                    "security": "tls",
                    "tlsSettings": {
                        "serverName": "example.com",
                        "fingerprint": "chrome",
                        "alpn": ["h2"],
                    },
                    "xhttpSettings": {
                        "host": "example.com",
                        "path": "/api/v1/stream",
                        "mode": "stream-one",
                        "xmux": {
                            "maxConnections": 2,
                            "maxConcurrency": 0,
                            "cMaxReuseTimes": 0,
                            "hMaxRequestTimes": "600-900",
                            "hMaxReusableSecs": "1800-3000",
                            "hKeepAlivePeriod": 0,
                        },
                    },
                },
            }
        ],
    }

    with tempfile.NamedTemporaryFile("w", suffix=".json", delete=False) as tf:
        json.dump(cfg, tf)
        cfg_path = tf.name

    proc = subprocess.Popen(
        [xray_bin, "run", "-c", cfg_path],
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
    )
    try:
        # Wait for SOCKS5 port
        deadline = time.time() + 10
        while time.time() < deadline:
            try:
                with socket.create_connection(("127.0.0.1", socks_port), timeout=0.5):
                    break
            except OSError:
                time.sleep(0.1)
        else:
            out, _ = proc.communicate(timeout=2)
            print(f"ERROR: xray did not open SOCKS5 port. Output:\n{out}", file=sys.stderr)
            return 1

        def fire_one() -> None:
            try:
                with socket.create_connection(("127.0.0.1", socks_port), timeout=6) as s:
                    s.sendall(b"\x05\x01\x00")
                    s.recv(2)
                    host = b"example.com"
                    s.sendall(b"\x05\x01\x00\x03" + bytes([len(host)]) + host + struct.pack(">H", 80))
                    s.recv(10)
                    s.sendall(b"GET / HTTP/1.1\r\nHost: example.com\r\n\r\n")
                    s.settimeout(6)
                    s.recv(64)
            except OSError:
                pass

        threads = []
        for _ in range(sessions):
            t = threading.Thread(target=fire_one, daemon=True)
            t.start()
            threads.append(t)
            time.sleep(0.005)

        time.sleep(0.6)
        count = accepted["count"]
        print(f"#6797 check: sessions={sessions}, blackhole_tcp_accepted={count}, max_allowed={max_allowed}")
        if count == 0:
            print("FAIL: xray never dialed the blackhole server at all", file=sys.stderr)
            return 1
        if count > max_allowed:
            print(
                f"FAIL: XTLS/Xray-core#6797 reproduced! {count} TCP connections opened (expected <= {max_allowed}). "
                "Verify -tags http2legacy is enabled.",
                file=sys.stderr,
            )
            return 1
        print("PASS: xmux.maxConnections honored under hung TLS handshakes.")
        return 0
    finally:
        stop_event.set()
        proc.terminate()
        try:
            proc.wait(timeout=5)
        except subprocess.TimeoutExpired:
            proc.kill()
        try:
            os.unlink(cfg_path)
        except OSError:
            pass


if __name__ == "__main__":
    raise SystemExit(main())
