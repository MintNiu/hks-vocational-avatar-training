#!/usr/bin/env bash
set -euo pipefail

# TTS 冒烟验证只访问本地后端，MiniMax API 密钥由后端环境变量持有。
BASE_URL="${HKS_BASE_URL:-http://127.0.0.1:8080}"
VOICE_ID="${HKS_TTS_VOICE_ID:-Chinese (Mandarin)_Warm_Girl}"
TEXT="${HKS_TTS_TEXT:-你好，欢迎来到职业数字人 AI 实训平台。}"

voices_json="$(curl -fsS "${BASE_URL}/api/v1/tts/voices")"
python3 - "$voices_json" "$VOICE_ID" <<'PY'
import json
import sys

payload = json.loads(sys.argv[1])
voice_id = sys.argv[2]
voices = payload.get("data", {}).get("items", [])
if not any(item.get("voiceId") == voice_id for item in voices):
    raise SystemExit(f"未找到音色：{voice_id}")
print(f"voice_catalog=ok count={len(voices)} selected={voice_id}")
PY

audio_file="$(mktemp /tmp/hks-tts-smoke.XXXXXX.mp3)"
header_file="$(mktemp /tmp/hks-tts-smoke.XXXXXX.headers)"
trap 'rm -f "$audio_file" "$header_file"' EXIT

curl -fsS \
  -D "$header_file" \
  -H 'Content-Type: application/json' \
  -X POST "${BASE_URL}/api/v1/tts/synthesize" \
  --data-binary "$(python3 -c 'import json,sys; print(json.dumps({"text":sys.argv[1],"locale":"zh-CN","voiceId":sys.argv[2]}, ensure_ascii=False))' "$TEXT" "$VOICE_ID")" \
  -o "$audio_file"

python3 - "$audio_file" "$header_file" <<'PY'
import pathlib
import sys

audio = pathlib.Path(sys.argv[1]).read_bytes()
headers = pathlib.Path(sys.argv[2]).read_text(errors="replace").lower()
if not audio.startswith(b"ID3"):
    raise SystemExit("返回内容不是 MP3")
if "content-type: audio/mpeg" not in headers:
    raise SystemExit("响应 Content-Type 不是 audio/mpeg")
print(f"synthesis=ok bytes={len(audio)} format=mp3")
PY
