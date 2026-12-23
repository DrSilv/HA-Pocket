"""Bedient Home Assistant wie ein Nutzer: Erweiterung einrichten, Matter verbinden, virtuelle Lampe anlernen und schalten."""
import asyncio
import json
from pathlib import Path
import sys

import aiohttp
from aiohttp import web

BASE = "http://127.0.0.1:8123"
TOKEN = Path("/config/e2e-token")
MATTER = {"enabled": True, "state": "running", "detail": "", "version": "test", "url": "ws://127.0.0.1:5580/ws", "ipv6": True}


async def app_stub() -> web.AppRunner:
    """Antwortet wie die Android-App (nur /status)."""
    async def handle(request):
        return web.json_response({"app_version": "test", "ha_installed": "x", "ha_latest": "x", "matter": MATTER})
    app = web.Application()
    app.router.add_route("*", "/{tail:.*}", handle)
    runner = web.AppRunner(app)
    await runner.setup()
    await web.TCPSite(runner, "127.0.0.1", 8765).start()
    return runner


async def wait(what, func, seconds=120):
    for _ in range(seconds):
        try:
            if r := await func():
                return r
        except (aiohttp.ClientError, OSError):
            pass
        await asyncio.sleep(1)
    raise SystemExit(f"FEHLER: {what} (nach {seconds} s)")


async def login(s) -> str:
    if TOKEN.exists():
        return TOKEN.read_text()

    async def ready():
        async with s.get(f"{BASE}/api/onboarding") as r:
            return r.status == 200
    await wait("Home Assistant startet nicht", ready, 300)
    async with s.post(f"{BASE}/api/onboarding/users", json={
            "client_id": BASE + "/", "name": "t", "username": "t", "password": "test-e2e", "language": "de"}) as r:
        code = (await r.json())["auth_code"]
    async with s.post(f"{BASE}/auth/token", data={"grant_type": "authorization_code", "code": code, "client_id": BASE + "/"}) as r:
        TOKEN.write_text((await r.json())["access_token"])
    return TOKEN.read_text()


async def main(mode):
    runner = await app_stub()
    async with aiohttp.ClientSession() as s:
        head = {"Authorization": f"Bearer {await login(s)}"}
        async with s.ws_connect(f"{BASE}/api/websocket", max_msg_size=0) as ws:
            await ws.receive_json()
            await ws.send_json({"type": "auth", "access_token": head["Authorization"][7:]})
            assert (await ws.receive_json())["type"] == "auth_ok"
            n = 0

            async def call(ok=True, **msg):
                nonlocal n
                n += 1
                await ws.send_json({"id": n, **msg})
                while (r := await ws.receive_json(timeout=240))["id"] != n:
                    pass
                print(msg["type"], "→", "ok" if r["success"] else r["error"])
                if ok and not r["success"]:
                    raise SystemExit("FEHLER")
                return r.get("result")

            if mode == "anlernen":
                async def flow():
                    async with s.post(f"{BASE}/api/config/config_entries/flow", headers=head, json={"handler": "hapocket"}) as r:
                        return (await r.json()) if r.status == 200 else None
                f = await wait("Erweiterung nicht gefunden", flow)
                if f["type"] == "form":
                    async with s.post(f"{BASE}/api/config/config_entries/flow/{f['flow_id']}", headers=head, json={}) as r:
                        f = await r.json()
                assert f["type"] == "create_entry", f

                async def panel():
                    r = await call(ok=False, type="hapocket/matter/get")
                    return r
                st = await wait("Reiter „Matter“ antwortet nicht", panel, 60)
                assert st["ha"] == "none", st
                st = await call(type="hapocket/matter/connect")
                assert st["ha"] == "ours", st
                await call(type="hapocket/matter/connect")   # zweites Mal: ändert nichts
                await call(type="matter/commission_on_network", pin=20202021)

            async def lampe():
                return next((e for e in await call(type="get_states")
                             if e["entity_id"].startswith("light.") and e["state"] in ("on", "off")), None)
            light = (await wait("Lampe erscheint nicht in Home Assistant", lampe, 90))["entity_id"]
            print("Lampe in Home Assistant:", light)
            for want, word in (("on", "LAMPE AN"), ("off", "LAMPE AUS")):
                before = Path("/config/lampe.log").read_text().count(word)
                await call(type="call_service", domain="light", service=f"turn_{want}", target={"entity_id": light})

                async def done():
                    st = await lampe()
                    return st and st["state"] == want and Path("/config/lampe.log").read_text().count(word) > before
                await wait(f"Lampe schaltet nicht ({want})", done, 30)
                print("geschaltet:", word)
    await runner.cleanup()


asyncio.run(main(sys.argv[1]))
