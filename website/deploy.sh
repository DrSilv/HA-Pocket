#!/usr/bin/env bash
# HA-Pocket Webseite auf dem VPS einrichten (ha-pocket.de)
# Aufruf auf dem VPS im entpackten Ordner:  sudo bash deploy.sh
set -euo pipefail
DOMAIN="ha-pocket.de"
WWW="www.$DOMAIN"
ROOT="/var/www/ha-pocket"
SRC="$(cd "$(dirname "$0")" && pwd)"
[ -d "$SRC/public" ] && SRC="$SRC/public"
# Rechtstexte (Impressum, Datenschutz) liegen nur auf dem Server, nicht im Repo – beim Update behalten
LEGAL="impressum.html datenschutz.html en/privacy.html"

say(){ printf '\n\033[1;36m▶ %s\033[0m\n' "$*"; }
[ "$(id -u)" -eq 0 ] || { echo "Bitte mit sudo starten."; exit 1; }

say "Dateien nach $ROOT kopieren"
mkdir -p "$ROOT"
KEEP="$(mktemp -d)"
for f in $LEGAL; do [ -f "$ROOT/$f" ] && { mkdir -p "$KEEP/$(dirname "$f")"; cp -a "$ROOT/$f" "$KEEP/$f"; }; done
[ -d "$ROOT/assets" ] && cp -a "$ROOT" "${ROOT}.bak-$(date +%Y%m%d-%H%M%S)"
find "$ROOT" -mindepth 1 -delete
cp -a "$SRC"/. "$ROOT"/
cp -an "$KEEP"/. "$ROOT"/ 2>/dev/null || true; rm -rf "$KEEP"
rm -f "$ROOT/deploy.sh"
for f in $LEGAL; do [ -f "$ROOT/$f" ] || echo "⚠  $f fehlt auf dem Server – bitte einmal anlegen."; done
chown -R root:root "$ROOT"; find "$ROOT" -type d -exec chmod 755 {} +; find "$ROOT" -type f -exec chmod 644 {} +

IP4="$(curl -4 -fsS https://ifconfig.co 2>/dev/null || true)"
DNS4="$(getent ahostsv4 "$DOMAIN" 2>/dev/null | awk 'NR==1{print $1}' || true)"
say "DNS-Check: VPS-IP=${IP4:-?}  ${DOMAIN} zeigt auf=${DNS4:-(noch nichts)}"
if [ -n "$IP4" ] && [ "$IP4" != "$DNS4" ]; then
  echo "⚠  Die Domain zeigt noch nicht auf diesen Server."
  echo "   Beim Domain-Anbieter einen A-Eintrag setzen: @ und www → $IP4"
  echo "   Die Dateien liegen schon bereit – HTTPS klappt, sobald der DNS-Eintrag da ist (Skript dann einfach nochmal starten)."
fi

if command -v caddy >/dev/null 2>&1 || ! (command -v nginx >/dev/null 2>&1 || command -v apache2 >/dev/null 2>&1); then
  if ! command -v caddy >/dev/null 2>&1; then
    if ss -ltn '( sport = :80 or sport = :443 )' | grep -q LISTEN; then
      echo "⚠  Port 80/443 ist schon belegt, aber weder Caddy noch nginx gefunden:"; ss -ltnp '( sport = :80 or sport = :443 )'; exit 1
    fi
    say "Caddy installieren (Webserver mit automatischem HTTPS)"
    apt-get update -qq && apt-get install -y -qq caddy
  fi
  CF=/etc/caddy/Caddyfile
  say "Caddy einrichten ($CF)"
  touch "$CF"
  sed -i '/# >>> ha-pocket/,/# <<< ha-pocket/d' "$CF"
  cat >> "$CF" <<EOF
# >>> ha-pocket
$DOMAIN {
	root * $ROOT
	encode zstd gzip
	file_server
	header {
		Strict-Transport-Security "max-age=31536000"
		X-Content-Type-Options nosniff
		Referrer-Policy strict-origin-when-cross-origin
		Permissions-Policy "camera=(), microphone=(), geolocation=()"
		Content-Security-Policy "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; frame-ancestors 'none'"
	}
	@static path /assets/*
	header @static Cache-Control "public, max-age=604800"
}
$WWW {
	redir https://$DOMAIN{uri} permanent
}
# <<< ha-pocket
EOF
  caddy validate --config "$CF" --adapter caddyfile >/dev/null
  systemctl enable --now caddy >/dev/null 2>&1 || true
  systemctl reload caddy
else
  say "nginx gefunden – Seite dort einrichten"
  command -v certbot >/dev/null 2>&1 || apt-get install -y -qq certbot python3-certbot-nginx
  cat > /etc/nginx/sites-available/ha-pocket <<EOF
server {
    listen 80; listen [::]:80;
    server_name $DOMAIN $WWW;
    root $ROOT; index index.html;
    access_log off;
    add_header X-Content-Type-Options nosniff always;
    add_header Referrer-Policy strict-origin-when-cross-origin always;
    location /assets/ { expires 7d; }
    location / { try_files \$uri \$uri/ =404; }
}
EOF
  ln -sf /etc/nginx/sites-available/ha-pocket /etc/nginx/sites-enabled/ha-pocket
  nginx -t && systemctl reload nginx
  certbot --nginx -n --agree-tos --register-unsafely-without-email --redirect -d "$DOMAIN" -d "$WWW" || echo "⚠  HTTPS noch nicht möglich (DNS?) – später: sudo certbot --nginx -d $DOMAIN -d $WWW"
fi

if command -v ufw >/dev/null 2>&1 && ufw status | grep -q "Status: active"; then
  say "Firewall: Ports 80/443 freigeben"; ufw allow 80/tcp >/dev/null; ufw allow 443/tcp >/dev/null
fi

say "Fertig! → https://$DOMAIN"
