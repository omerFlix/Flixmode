#!/usr/bin/env python3
"""Post the latest Flixmode GitHub release and build files to Telegram."""
import io
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request
import zipfile

REPO = "omerFlix/Flixmode"
CHANNEL = "@Flixmode"
API = "https://api.github.com"


def request(url, token=None, data=None, headers=None, method=None):
    h = {"User-Agent": "Flixmode-Release-Bot", "Accept": "application/vnd.github+json"}
    if token:
        h["Authorization"] = f"Bearer {token}"
    if headers:
        h.update(headers)
    req = urllib.request.Request(url, data=data, headers=h, method=method)
    with urllib.request.urlopen(req, timeout=180) as response:
        return response.read(), response.headers


def github_json(path, token):
    raw, _ = request(API + path, token)
    return json.loads(raw.decode("utf-8"))


def telegram_call(token, method, fields=None, file_field=None):
    boundary = "----FlixmodeTelegramBoundary"
    body = bytearray()

    def add_field(name, value):
        body.extend(f"--{boundary}\r\n".encode())
        body.extend(f'Content-Disposition: form-data; name="{name}"\r\n\r\n'.encode())
        body.extend(str(value).encode("utf-8"))
        body.extend(b"\r\n")

    for key, value in (fields or {}).items():
        add_field(key, value)

    if file_field:
        name, filename, content = file_field
        body.extend(f"--{boundary}\r\n".encode())
        body.extend(
            f'Content-Disposition: form-data; name="{name}"; filename="{filename}"\r\n'.encode()
        )
        body.extend(b"Content-Type: application/octet-stream\r\n\r\n")
        body.extend(content)
        body.extend(b"\r\n")

    body.extend(f"--{boundary}--\r\n".encode())
    req = urllib.request.Request(
        f"https://api.telegram.org/bot{token}/{method}",
        data=bytes(body),
        headers={"Content-Type": f"multipart/form-data; boundary={boundary}"},
    )
    try:
        with urllib.request.urlopen(req, timeout=240) as response:
            result = json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", "replace")
        raise RuntimeError(f"Telegram {method} failed ({exc.code}): {detail}") from exc
    if not result.get("ok"):
        raise RuntimeError(f"Telegram {method} failed: {result}")
    return result


def send_text(token, text):
    # Telegram message limit is 4096 characters; keep margin for entities.
    chunks = []
    while len(text) > 3900:
        cut = text.rfind("\n", 0, 3900)
        if cut < 1000:
            cut = 3900
        chunks.append(text[:cut])
        text = text[cut:].lstrip()
    if text:
        chunks.append(text)
    for chunk in chunks:
        telegram_call(token, "sendMessage", {
            "chat_id": CHANNEL,
            "text": chunk,
            "disable_web_page_preview": "true",
        })


def main():
    bot_token = os.environ.get("TELEGRAM_BOT_TOKEN", "").strip()
    github_token = os.environ.get("GITHUB_TOKEN", "").strip()
    if not bot_token:
        raise RuntimeError("TELEGRAM_BOT_TOKEN GitHub secret is missing.")
    if not github_token:
        raise RuntimeError("GITHUB_TOKEN is missing.")

    release = github_json(f"/repos/{REPO}/releases/latest", github_token)
    tag = release["tag_name"]
    title = release.get("name") or tag
    notes = (release.get("body") or "").strip()
    release_url = release["html_url"]
    assets = release.get("assets", [])

    header = f"🎧 FLIXMODE {title}\n\nYeni sürüm yayınlandı!"
    if notes:
        header += f"\n\n📝 Yenilikler ve değişiklikler:\n{notes}"
    else:
        header += "\n\n📝 Bu sürüm için ayrıca yayın notu eklenmedi."
    header += f"\n\n📦 GitHub Release: {release_url}"
    send_text(bot_token, header)

    sent = 0
    for asset in assets:
        filename = asset["name"]
        if not filename.lower().endswith((".apk", ".ipa")):
            continue
        raw, _ = request(asset["browser_download_url"])
        try:
            telegram_call(
                bot_token, "sendDocument",
                {"chat_id": CHANNEL, "caption": f"{'🍎 Flixmode iOS' if filename.lower().endswith('.ipa') else '📱 Flixmode Android'} · {tag}\n{filename}"},
                ("document", filename, raw),
            )
            sent += 1
        except Exception as exc:
            print(f"Could not upload {filename}: {exc}", file=sys.stderr)
            send_text(bot_token, f"📥 {filename} (Telegram yüklemesi başarısız):\n{asset['browser_download_url']}")

    # If the release has no IPA asset, attach the newest available iOS beta artifact. It is
    # explicitly labelled as a prototype, not a ready-to-install App Store IPA.
    artifacts = github_json(f"/repos/{REPO}/actions/artifacts?per_page=100", github_token).get("artifacts", [])
    ipa_artifacts = [
        a for a in artifacts
        if a.get("name") == "Flixmode-iOS-Beta-unsigned-IPA" and not a.get("expired")
    ]
    release_has_ipa = any(a["name"].lower().endswith(".ipa") for a in assets)
    if not release_has_ipa and ipa_artifacts:
        artifact = sorted(ipa_artifacts, key=lambda a: a.get("created_at", ""), reverse=True)[0]
        zip_bytes, _ = request(
            artifact["archive_download_url"],
            github_token,
            headers={"Accept": "application/vnd.github+json"},
        )
        with zipfile.ZipFile(io.BytesIO(zip_bytes)) as archive:
            ipa_names = [n for n in archive.namelist() if n.lower().endswith(".ipa")]
            if ipa_names:
                ipa_name = ipa_names[0]
                ipa_bytes = archive.read(ipa_name)
                filename = "Flixmode-iOS-Beta-unsigned.ipa"
                try:
                    telegram_call(
                        bot_token, "sendDocument",
                        {"chat_id": CHANNEL,
                         "caption": "🍎 Flixmode iOS Beta · İMZASIZ PROTOTİP\nKurulum için geçerli Apple imzası/provisioning gerekir."},
                        ("document", filename, ipa_bytes),
                    )
                    sent += 1
                except Exception as exc:
                    print(f"Could not upload IPA: {exc}", file=sys.stderr)
                    send_text(bot_token, "🍎 iOS IPA Telegram'a yüklenemedi. İmzasız beta artefaktı GitHub Actions'ta bulunuyor.")
            else:
                send_text(bot_token, "🍎 iOS beta artefaktında IPA dosyası bulunamadı.")
    elif not release_has_ipa:
        send_text(bot_token, "🍎 Bu yayın için erişilebilir iOS IPA artefaktı bulunamadı.")

    send_text(bot_token, f"✅ Flixmode {tag} duyurusu tamamlandı. Telegram'a yüklenen dosya: {sent}")


if __name__ == "__main__":
    main()
