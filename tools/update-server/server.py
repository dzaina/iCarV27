#!/usr/bin/env python3
"""Локальный сервер обновлений APK + приёма телеметрии с головы iCAR V27."""

from __future__ import annotations

import json
import mimetypes
import os
import re
import socket
import sys
import time
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from catalog import catalog_page
from telemetry_view import telemetry_page

ROOT = Path(__file__).resolve().parent
DATA = ROOT / "data"
RELEASES = DATA / "releases"
TELEMETRY = DATA / "telemetry"
CARDS = DATA / "cards"
MANIFEST = DATA / "app-update.json"
PORT = int(os.environ.get("ICAR_SERVER_PORT", "8765"))
# Адрес, который видит машина. Внутри Docker lan_ip() — это мост 172.x, до него с головы не достучаться.
PUBLIC_HOST = os.environ.get("ICAR_PUBLIC_HOST", "").strip()

for d in (DATA, RELEASES, TELEMETRY, CARDS):
    d.mkdir(parents=True, exist_ok=True)


def lan_ip() -> str:
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except OSError:
        return "127.0.0.1"


def _host_only(value: str) -> str:
    value = value.strip()
    if value.startswith("["):
        return value.split("]", 1)[0].strip("[]")
    return value.split(":", 1)[0]


def _is_container_or_loopback(host: str) -> bool:
    if host in ("", "localhost", "127.0.0.1", "0.0.0.0", "::1"):
        return True
    parts = host.split(".")
    if len(parts) == 4 and all(p.isdigit() for p in parts):
        a, b = int(parts[0]), int(parts[1])
        # Сети Docker bridge: контейнер видит их как «свой» LAN, с машины они недоступны.
        if a == 172 and 16 <= b <= 31:
            return True
    return False


def public_base(request_host: str | None = None) -> str:
    """URL, который нужно вписать в голову. Не адрес контейнера."""
    configured = PUBLIC_HOST
    if configured.startswith(("http://", "https://")):
        return configured.rstrip("/")
    if configured:
        host = configured
    else:
        header = (request_host or "").strip()
        host = _host_only(header) if header and not _is_container_or_loopback(_host_only(header)) else lan_ip()
    if ":" in host and not host.startswith("["):
        return f"http://{host}"
    return f"http://{host}:{PORT}"


def cards_index() -> dict:
    """Размеры карточек. data/cards/<slug>/<режим>.jpg

    slug: olive khaki_white carbon_black metallic_silver porcelain_grey
    porcelain_blue light_camel desert_yellow
    режим: eco comfort sport individual snow mud loose sand uneven wade
    all_terrain offroad_cruise
    """
    out: dict = {}
    if not CARDS.is_dir():
        return out
    for color_dir in sorted(p for p in CARDS.iterdir() if p.is_dir()):
        if not re.fullmatch(r"[a-z0-9_]+", color_dir.name):
            continue
        files = {}
        total = 0
        for image in sorted(color_dir.glob("*.jpg")):
            if not re.fullmatch(r"[a-z0-9_]+", image.stem):
                continue
            size = image.stat().st_size
            files[image.stem] = size
            total += size
        if files:
            out[color_dir.name] = {"bytes": total, "files": files}
    return out


def read_manifest() -> dict:
    if MANIFEST.exists():
        return json.loads(MANIFEST.read_text(encoding="utf-8"))
    return {
        "versionCode": 0,
        "versionName": "none",
        "apkUrl": "",
        "changelog": "Ещё нет загруженного APK",
    }


def write_manifest(version_code: int, version_name: str, apk_name: str, changelog: str) -> None:
    body = {
        "versionCode": version_code,
        "versionName": version_name,
        "apkUrl": f"/releases/{apk_name}",
        "changelog": changelog,
    }
    MANIFEST.write_text(json.dumps(body, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def telemetry_file(name: str) -> Path | None:
    """Только обычный файл внутри каталога телеметрии. Имена с путём отвергаем."""
    safe = Path(name).name
    if not safe or safe != name or safe in (".", ".."):
        return None
    root = TELEMETRY.resolve()
    path = (TELEMETRY / safe).resolve()
    if path.parent != root or not path.is_file():
        return None
    return path


def delete_telemetry(name: str) -> bool:
    path = telemetry_file(name)
    if path is None:
        return False
    path.unlink()
    return True


def delete_all_telemetry() -> int:
    removed = 0
    for path in TELEMETRY.iterdir():
        if path.is_file():
            path.unlink()
            removed += 1
    return removed


def list_telemetry():
    items = []
    for p in sorted(TELEMETRY.glob("*"), key=lambda x: x.stat().st_mtime, reverse=True):
        if not p.is_file():
            continue
        st = p.stat()
        items.append(
            {
                "name": p.name,
                "size": st.st_size,
                "mtime": int(st.st_mtime),
                "url": f"/telemetry/{urllib.parse.quote(p.name)}",
            }
        )
    return items


def html_page(request_host: str | None = None) -> bytes:
    manifest = read_manifest()
    tel = list_telemetry()
    rows = []
    for t in tel[:100]:
        kb = t["size"] / 1024
        when = time.strftime("%Y-%m-%d %H:%M:%S", time.localtime(t["mtime"]))
        safe_name = html_escape(t["name"])
        rows.append(
            f"<tr><td><a href='{t['url']}'>{safe_name}</a></td>"
            f"<td>{kb:.1f} КБ</td><td>{when}</td>"
            "<td><a href='" + t["url"] + "?view=1'>просмотр</a>"
            " · <a href='" + t["url"] + "?raw=1'>json</a></td>"
            "<td><form method='post' action='/api/telemetry/delete' "
            "onsubmit=\"return confirm('Удалить этот файл с сервера?');\">"
            f"<input type='hidden' name='name' value='{safe_name}'/>"
            "<button class='danger small' type='submit'>удалить</button></form></td></tr>"
        )
    table = "\n".join(rows) or "<tr><td colspan=5>Пока пусто — ждём выгрузку с машины</td></tr>"
    total_mb = sum(t["size"] for t in tel) / (1024 * 1024)
    base = html_escape(public_base(request_host))
    page = f"""<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1"/>
<title>iCAR update · telemetry</title>
<style>
  :root {{ color-scheme: dark; --bg:#0b0f14; --card:#141c24; --line:#263342; --text:#f8fafc; --muted:#94a3b8; --acc:#2ee59d; }}
  * {{ box-sizing: border-box; }}
  body {{ margin:0; font:15px/1.45 system-ui,sans-serif; background:var(--bg); color:var(--text); }}
  main {{ max-width: 980px; margin: 0 auto; padding: 28px 20px 60px; }}
  h1 {{ font-size: 28px; margin: 0 0 6px; }}
  h2 {{ font-size: 18px; margin: 28px 0 10px; }}
  .muted {{ color: var(--muted); }}
  .card {{ background: var(--card); border: 1px solid var(--line); border-radius: 14px; padding: 16px 18px; margin-top: 14px; }}
  code, .mono {{ font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }}
  a {{ color: var(--acc); }}
  label {{ display:block; margin: 10px 0 4px; color: var(--muted); font-size: 13px; }}
  input[type=text], input[type=number], textarea, input[type=file] {{
    width: 100%; background:#0e141b; border:1px solid var(--line); color:var(--text);
    border-radius: 10px; padding: 10px 12px;
  }}
  button {{
    margin-top: 12px; background: var(--acc); color:#0b0f14; border:0; border-radius: 999px;
    padding: 10px 16px; font-weight: 700; cursor: pointer;
  }}
  button.danger {{ background:#ef4444; color:#fff; }}
  button.small {{ margin-top:0; padding:6px 12px; font-size:13px; }}
  td form {{ margin:0; }}
  table {{ width:100%; border-collapse: collapse; }}
  th, td {{ text-align:left; padding: 8px 6px; border-bottom: 1px solid var(--line); font-size: 14px; }}
  th {{ color: var(--muted); font-weight: 600; }}
  .pill {{ display:inline-block; background:#1b2530; border-radius:999px; padding:4px 10px; font-size:13px; }}
</style>
</head>
<body>
<main>
  <h1>iCAR сервер</h1>
  <p class="muted">Обновления APK и приём телеметрии в одной локальной сети.</p>
  <div class="card">
    <div>Адрес для машины: <span class="pill mono">{base}</span></div>
    <div class="muted" style="margin-top:8px">В приложении: Настройки → Система → этот URL</div>
  </div>

  <h2>Текущий релиз</h2>
  <div class="card">
    <div><b>{manifest.get('versionName','—')}</b> · code {manifest.get('versionCode',0)}</div>
    <div class="muted">{manifest.get('changelog','')}</div>
    <div style="margin-top:8px">
      {"<a href='" + manifest['apkUrl'] + "'>скачать APK</a>" if manifest.get('apkUrl') else "APK ещё не загружен"}
      · <a href="/app-update.json">app-update.json</a>
    </div>
  </div>

  <h2>Загрузить новую версию</h2>
  <div class="card">
    <form method="post" action="/api/upload-apk" enctype="multipart/form-data">
      <label>APK файл</label>
      <input type="file" name="apk" accept=".apk" required/>
      <label>versionName</label>
      <input type="text" name="versionName" placeholder="1.1.0" required/>
      <label>versionCode (целое, больше предыдущего)</label>
      <input type="number" name="versionCode" min="1" required/>
      <label>changelog</label>
      <textarea name="changelog" rows="3" placeholder="Что нового"></textarea>
      <button type="submit">Опубликовать</button>
    </form>
  </div>

  <h2>Каталог свойств головы</h2>
  <div class="card">
    <div>Это не запись поездки. Статический список свойств, снятый с головы 12 ноября: имена, id и флаги, без живых значений.</div>
    <div style="margin-top:8px"><a href="/catalog?file=extracts/car-properties-interesting.json">Открыть читаемый каталог</a></div>
  </div>

  <h2>Телеметрия с машины</h2>
  <p class="muted">«Просмотр» сразу разбирает файл: последнее значение, диапазон и сигналы, которых в записи не было.</p>
  <div class="card">
    <div style="display:flex; justify-content:space-between; align-items:center; gap:12px; margin-bottom:8px;">
      <span class="muted">{len(tel)} файл(ов) · {total_mb:.2f} МБ</span>
      <form method="post" action="/api/telemetry/delete-all" onsubmit="return confirm('Удалить все файлы телеметрии с сервера?');">
        <button class="danger" type="submit" {"disabled" if not tel else ""}>Удалить все файлы</button>
      </form>
    </div>
    <table>
      <thead><tr><th>файл</th><th>размер</th><th>время</th><th></th><th></th></tr></thead>
      <tbody>
        {table}
      </tbody>
    </table>
  </div>
</main>
</body>
</html>
"""
    return page.encode("utf-8")


class Handler(BaseHTTPRequestHandler):
    server_version = "iCarUpdate/1.0"

    def log_message(self, fmt: str, *args) -> None:
        sys.stderr.write("%s - %s\n" % (self.address_string(), fmt % args))

    def _cors(self) -> None:
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "*")

    def _send(self, code: int, body: bytes, content_type: str) -> None:
        self.send_response(code)
        self._cors()
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _redirect_home(self) -> None:
        self.send_response(303)
        self._cors()
        self.send_header("Location", "/")
        self.end_headers()

    def _json(self, code: int, obj) -> None:
        raw = json.dumps(obj, ensure_ascii=False, indent=2).encode("utf-8")
        self._send(code, raw, "application/json; charset=utf-8")

    def do_OPTIONS(self) -> None:
        self.send_response(204)
        self._cors()
        self.end_headers()

    def do_GET(self) -> None:
        path = urllib.parse.urlparse(self.path).path
        qs = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)

        if path in ("/", "/index.html"):
            self._send(200, html_page(self.headers.get("Host")), "text/html; charset=utf-8")
            return
        if path == "/catalog":
            selected = (qs.get("file") or [""])[0]
            query = (qs.get("q") or [""])[0]
            group = (qs.get("group") or ["Все"])[0]
            self._send(200, catalog_page(selected, query, group), "text/html; charset=utf-8")
            return
        if path == "/app-update.json":
            self._json(200, read_manifest())
            return
        if path == "/api/telemetry":
            self._json(200, {"items": list_telemetry()})
            return
        if path == "/cards/index.json":
            self._json(200, cards_index())
            return
        if path.startswith("/cards/"):
            rel = path[len("/cards/"):]
            parts = rel.split("/")
            if len(parts) != 2 or not re.fullmatch(r"[a-z0-9_]+", parts[0]) or not re.fullmatch(r"[a-z0-9_]+\.jpg", parts[1]):
                self._json(404, {"error": "not found"})
                return
            file = CARDS / parts[0] / parts[1]
            if not file.is_file():
                self._json(404, {"error": "not found"})
                return
            self._send(200, file.read_bytes(), "image/jpeg")
            return
        if path.startswith("/releases/"):
            name = Path(path).name
            file = RELEASES / name
            if not file.exists():
                self._json(404, {"error": "not found"})
                return
            data = file.read_bytes()
            ctype = mimetypes.guess_type(name)[0] or "application/vnd.android.package-archive"
            self._send(200, data, ctype)
            return
        if path.startswith("/telemetry/"):
            name = urllib.parse.unquote(Path(path).name)
            file = TELEMETRY / name
            if not file.exists() or not file.is_file():
                self._json(404, {"error": "not found"})
                return
            if qs.get("view"):
                query = (qs.get("q") or [""])[0]
                group = (qs.get("group") or ["Все"])[0]
                self._send(
                    200,
                    telemetry_page(file, name, query, group, bool(qs.get("changes"))),
                    "text/html; charset=utf-8",
                )
                return
            data = file.read_bytes()
            if qs.get("raw"):
                text = data.decode("utf-8", errors="replace")
                body = (
                    "<p style='padding:16px'><a href='?view=1'>разобранный вид</a></p>"
                    f"<pre style='white-space:pre-wrap;background:#0b0f14;color:#f8fafc;padding:16px'>{html_escape(text[:500_000])}</pre>"
                )
                self._send(200, body.encode("utf-8"), "text/html; charset=utf-8")
            else:
                self._send(200, data, "application/x-ndjson; charset=utf-8")
            return
        self._json(404, {"error": "not found", "path": path})

    def do_POST(self) -> None:
        path = urllib.parse.urlparse(self.path).path
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length) if length else b""

        if path == "/api/upload-apk":
            try:
                fields, files = parse_multipart(self.headers.get("Content-Type", ""), raw)
                apk = files.get("apk")
                if not apk:
                    self._json(400, {"error": "apk required"})
                    return
                version_name = (fields.get("versionName") or ["1.0.0"])[0].strip()
                version_code = int((fields.get("versionCode") or ["1"])[0])
                changelog = (fields.get("changelog") or [""])[0]
                safe = re.sub(r"[^A-Za-z0-9._-]+", "_", version_name)
                apk_name = f"dash-{safe}.apk"
                (RELEASES / apk_name).write_bytes(apk["data"])
                write_manifest(version_code, version_name, apk_name, changelog)
                self.send_response(303)
                self.send_header("Location", "/")
                self.end_headers()
            except Exception as e:
                self._json(500, {"error": str(e)})
            return

        if path == "/api/telemetry/delete":
            fields = form_fields(self.headers.get("Content-Type", ""), raw)
            name = (fields.get("name") or "").strip()
            if not delete_telemetry(name):
                self._json(404, {"ok": False, "error": "файл не найден"})
                return
            self._redirect_home()
            return

        if path == "/api/telemetry/delete-all":
            removed = delete_all_telemetry()
            if "application/json" in self.headers.get("Accept", ""):
                self._json(200, {"ok": True, "removed": removed})
            else:
                self._redirect_home()
            return

        if path in ("/api/telemetry", "/telemetry/upload"):
            try:
                ctype = self.headers.get("Content-Type", "")
                filename = self.headers.get("X-Filename") or f"telemetry-{int(time.time())}.jsonl"
                filename = Path(filename).name
                device = self.headers.get("X-Device", "unknown")
                vin_raw = (self.headers.get("X-Vin") or "").strip().upper()
                vin_slug = re.sub(r"[^A-Z0-9]", "", vin_raw)[:20]
                trip = (self.headers.get("X-Trip-Name") or "").strip()
                trip_slug = re.sub(r"[^\w.\-]+", "_", trip, flags=re.UNICODE).strip("._")[:48]
                if "multipart/form-data" in ctype:
                    fields, files = parse_multipart(ctype, raw)
                    f = files.get("file") or files.get("telemetry")
                    if not f:
                        self._json(400, {"error": "file required"})
                        return
                    filename = Path(f.get("filename") or filename).name
                    data = f["data"]
                else:
                    data = raw
                stamp = time.strftime("%Y%m%d-%H%M%S")
                vin_bit = f"{vin_slug}_" if vin_slug else ""
                mid = f"{trip_slug}_" if trip_slug else ""
                # {stamp}_{VIN}_{device}_{trip_}{original}.jsonl — VIN сразу виден в ls
                out = TELEMETRY / f"{stamp}_{vin_bit}{device}_{mid}{filename}"
                out.write_bytes(data)
                self._json(
                    200,
                    {
                        "ok": True,
                        "saved": out.name,
                        "size": len(data),
                        "vin": vin_slug or None,
                        "url": f"/telemetry/{urllib.parse.quote(out.name)}",
                    },
                )
            except Exception as e:
                self._json(500, {"error": str(e)})
            return

        self._json(404, {"error": "not found"})


def form_fields(content_type: str, body: bytes) -> dict:
    if "multipart/form-data" in content_type:
        fields, _ = parse_multipart(content_type, body)
        return {key: values[0] if values else "" for key, values in fields.items()}
    parsed = urllib.parse.parse_qs(body.decode("utf-8", errors="replace"), keep_blank_values=True)
    return {key: values[0] if values else "" for key, values in parsed.items()}


def html_escape(s: str) -> str:
    return (
        s.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace('"', "&quot;")
    )


def parse_multipart(content_type: str, body: bytes):
    """Минимальный multipart parser без внешних зависимостей."""
    m = re.search(r"boundary=(.+)", content_type)
    if not m:
        raise ValueError("no boundary")
    boundary = m.group(1).strip().strip('"').encode()
    fields = {}
    files = {}
    parts = body.split(b"--" + boundary)
    for part in parts:
        if not part or part in (b"--\r\n", b"--"):
            continue
        if part.startswith(b"\r\n"):
            part = part[2:]
        if part.endswith(b"\r\n"):
            part = part[:-2]
        if part.endswith(b"--"):
            part = part[:-2]
        header_blob, _, data = part.partition(b"\r\n\r\n")
        if data.endswith(b"\r\n"):
            data = data[:-2]
        headers = header_blob.decode("utf-8", errors="replace")
        name_m = re.search(r'name="([^"]+)"', headers)
        if not name_m:
            continue
        name = name_m.group(1)
        filename_m = re.search(r'filename="([^"]*)"', headers)
        if filename_m:
            files[name] = {"filename": filename_m.group(1), "data": data}
        else:
            fields.setdefault(name, []).append(data.decode("utf-8", errors="replace"))
    return fields, files


def main() -> None:
    base = public_base()
    httpd = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    print(f"iCAR server {base}")
    print(f"  UI            {base}/")
    print(f"  app-update    {base}/app-update.json")
    print(f"  telemetry POST {base}/api/telemetry")
    print(f"data dir: {DATA}")
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        print("\nstop")


if __name__ == "__main__":
    main()
