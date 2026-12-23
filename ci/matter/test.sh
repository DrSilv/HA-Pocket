#!/usr/bin/env bash
# Matter ohne echtes Gerät prüfen: offizielles Home-Assistant-Image (arm64, dasselbe wie in der App), Matter-Server wie in
# Matter.kt installiert und gestartet, unsere Erweiterung, eine nachgestellte App-Schnittstelle und eine virtuelle Lampe.
set -euo pipefail
cd "$(dirname "$0")/../.."
V=$(sed -n 's/.*const val VERSION = "\(.*\)".*/\1/p' app/src/main/java/de/drsilv/hapocket/Matter.kt)
M=/opt/matter/$V
X() { docker exec "$@"; }
server() {
  # --enable-test-net-dcl nur hier: die virtuelle Lampe hat kein echtes Hersteller-Zertifikat
  X -d ha sh -c "node $M/node_modules/matter-server/dist/esm/bin.js --storage-path /config/matter-server --port 5580 \
    --listen-address 127.0.0.1 --log-level info --enable-test-net-dcl $* >> /config/server.log 2>&1"
  for _ in $(seq 60); do (echo > /dev/tcp/127.0.0.1/5580) 2>/dev/null && return; sleep 1; done
  echo "Matter-Server antwortet nicht"; X ha cat /config/server.log; return 1
}
trap 'echo "--- Server"; docker exec ha tail -60 /config/server.log; echo "--- Lampe"; docker exec ha tail -20 /config/lampe.log; echo "--- HA"; docker logs --tail 40 ha 2>&1' ERR

IFACE=$(ip -o -6 addr show scope link | awk '$2 !~ /docker|veth|br-/ {print $2; exit}')
echo "Schnittstelle mit IPv6: ${IFACE:-keine}"
mkdir -p /tmp/cfg/custom_components
cp -r app/src/main/assets/hapocket /tmp/cfg/custom_components/
printf 'default_config:\n' > /tmp/cfg/configuration.yaml
echo 0123456789abcdef0123456789abcdef > /tmp/cfg/.hapocket_token
docker run -d --name ha --network host -v /tmp/cfg:/config ghcr.io/home-assistant/home-assistant:stable >/dev/null

echo "== Installieren (wie in Matter.kt)"
X ha apk add --no-cache --wait 300 nodejs npm | tail -1
X ha env NODE_OPTIONS=--dns-result-order=ipv4first timeout 2400 npm install --prefix "$M" --omit=dev --ignore-scripts \
  --no-audit --no-fund --engine-strict --progress=false --fetch-timeout=60000 --maxsockets=4 "matter-server@$V" | tail -2
X ha node "$M/node_modules/matter-server/dist/esm/bin.js" --version
X ha du -sh "$M"

echo "== Starten"
server --primary-interface "$IFACE"
X ha sh -c "netstat -ltn | grep 5580"
X ha sh -c "netstat -ltn | grep 5580 | grep -qv 127.0.0.1" && { echo "Matter-Server lauscht im Netz!"; false; }
docker cp ci/matter/lampe.mjs "ha:$M/lampe.mjs"
X -d -e MATTER_STORAGE_PATH=/tmp/lampe ha sh -c "node $M/lampe.mjs > /config/lampe.log 2>&1"
docker cp ci/matter/e2e.py ha:/tmp/e2e.py

echo "== Einrichten, anlernen, schalten"
X ha python3 /tmp/e2e.py anlernen
echo "== Matter-Server neu starten, Gerät muss bleiben"
X ha pkill -TERM -f matter-server/dist/esm/bin.js
for _ in $(seq 30); do X ha pgrep -f matter-server/dist/esm/bin.js >/dev/null || break; sleep 1; done
server --primary-interface "$IFACE"
X ha python3 /tmp/e2e.py schalten
echo "== Arbeitsspeicher"
X ha sh -c 'grep VmRSS /proc/$(pgrep -f matter-server/dist/esm/bin.js | head -1)/status'
echo "ALLES OK"
