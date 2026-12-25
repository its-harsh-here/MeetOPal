"""Load check: many open sockets, some of them chatting. Never point it at production.

Usage: python3 load.py http://localhost:8080 https://example.test [sockets] [chats] [seconds] [at once]
The server must run with TRUST_EDGE_HEADERS=true, so that the made-up addresses below are used.
Needs: pip install websockets
"""

import asyncio
import json
import sys
import time
import urllib.request
import uuid

import websockets

base, origin = sys.argv[1], sys.argv[2]
sockets, chats, seconds, at_once = (
    int(x) for x in (sys.argv[3:] + ["1000", "100", "20", "50"][len(sys.argv) - 3 :])
)
opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def address(i):
    return f"10.{i // 40 % 250}.{i % 40}.1"


def session(i):
    request = urllib.request.Request(
        base + "/api/session",
        json.dumps({"name": "Amber Bat", "avatar": "bat"}).encode(),
        {"Origin": origin, "Content-Type": "application/json", "CF-Connecting-IP": address(i)},
    )
    with opener.open(request) as response:
        return response.headers["Set-Cookie"].split(";")[0]


async def open_socket(i, cookie):
    socket = await websockets.connect(
        base.replace("http", "ws") + "/ws",
        origin=origin,
        additional_headers={"Cookie": cookie, "CF-Connecting-IP": address(i)},
        proxy=None,
        ping_interval=None,
    )
    assert json.loads(await socket.recv())["type"] == "session.ready"
    return socket


async def until(socket, kind):
    while True:
        event = json.loads(await socket.recv())
        if event["type"] == kind:
            return event["data"]


async def talk(i, socket, acks, arrivals):
    await socket.send(json.dumps({"type": "queue.join", "data": {}}))
    started = time.perf_counter()
    chat = (await until(socket, "chat.matched"))["chatId"]
    matched = time.perf_counter() - started
    pending = {}

    async def read():
        async for raw in socket:
            event = json.loads(raw)
            if event["type"] == "chat.accepted":
                acks.append(time.perf_counter() - pending.pop(event["data"]["clientMessageId"]))
            elif event["type"] == "chat.message":
                arrivals.append(1)

    reader = asyncio.create_task(read())
    await asyncio.sleep((i % 100) / 100)
    for n in range(seconds):
        key = str(uuid.uuid4())
        pending[key] = time.perf_counter()
        data = {"chatId": chat, "clientMessageId": key, "text": f"message {n} " + "x" * 80}
        await socket.send(json.dumps({"type": "chat.send", "data": data}))
        await asyncio.sleep(1)
    await asyncio.sleep(1)
    reader.cancel()
    return matched


def percentile(values, p):
    return round(sorted(values)[int(len(values) * p)] * 1000, 1)


async def main():
    loop = asyncio.get_running_loop()
    start = time.perf_counter()
    cookies = []
    for first in range(0, sockets, at_once):
        batch = range(first, min(first + at_once, sockets))
        cookies += await asyncio.gather(*[loop.run_in_executor(None, session, i) for i in batch])
    opened = []
    for first in range(0, sockets, at_once):
        batch = range(first, min(first + at_once, sockets))
        opened += await asyncio.gather(*[open_socket(i, cookies[i]) for i in batch])
    print(f"{len(opened)} sockets open after {time.perf_counter() - start:.1f} s", flush=True)
    acks, arrivals = [], []
    matched = await asyncio.gather(*[talk(i, opened[i], acks, arrivals) for i in range(chats * 2)])
    sent = chats * 2 * seconds
    print(f"matching: p95 {percentile(matched, 0.95)} ms")
    print(f"sent {sent}, acknowledged {len(acks)}, delivered {len(arrivals)}")
    print(f"acknowledgment: p50 {percentile(acks, 0.5)} ms, p95 {percentile(acks, 0.95)} ms, p99 {percentile(acks, 0.99)} ms", flush=True)
    await asyncio.sleep(4)


asyncio.run(main())
