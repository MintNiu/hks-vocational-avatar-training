#!/usr/bin/env bash

# P6 现场验收冒烟脚本：只读取环境变量中的配置，不在输出中打印密钥或脚本正文。
set -euo pipefail

BASE_URL="${HKS_BASE_URL:-http://127.0.0.1:8080/api/v1}"
SCENARIO_ID="${HKS_SCENARIO_ID:-1}"
LOCALE="${HKS_LOCALE:-en-US}"

json_field() {
  python3 - "$1" "$2" <<'PY'
import json
import sys

payload = json.loads(sys.argv[1])
if not payload.get("success"):
    raise SystemExit(payload.get("message") or "接口返回失败")
value = payload.get("data")
for part in sys.argv[2].split('.'):
    value = value[part]
print(value)
PY
}

echo "[1/5] 生成数字人讲解资产"
asset_response="$(curl -fsS --max-time 90 -X POST "${BASE_URL}/ecosystem/assets" \
  -H 'Content-Type: application/json' \
  -d "{\"scenarioId\":${SCENARIO_ID},\"name\":\"P6 冒烟验证资产\",\"locale\":\"${LOCALE}\",\"channel\":\"COURSE\",\"deliveryMode\":\"OFFLINE_CENTER\"}")"
asset_id="$(json_field "${asset_response}" id)"
echo "asset_id=${asset_id}"

echo "[2/5] 一键版权确权"
copyright_response="$(curl -fsS --max-time 20 -X PATCH "${BASE_URL}/ecosystem/assets/${asset_id}/copyright")"
copyright_status="$(json_field "${copyright_response}" copyrightStatus)"
test "${copyright_status}" = "REGISTERED"
echo "copyright_status=${copyright_status}"

echo "[3/5] 创建 MCN 分发码"
distribution_response="$(curl -fsS --max-time 20 -X POST "${BASE_URL}/ecosystem/assets/${asset_id}/distribution-links" \
  -H 'Content-Type: application/json' \
  -d '{"creatorName":"P6 演示达人","channel":"MCN","commissionRate":10}')"
distribution_id="$(json_field "${distribution_response}" id)"
echo "distribution_id=${distribution_id}"

echo "[4/5] 登记演示订单并结算"
settlement_response="$(curl -fsS --max-time 20 -X POST "${BASE_URL}/ecosystem/distribution-links/${distribution_id}/settlements" \
  -H 'Content-Type: application/json' \
  -d '{"grossAmount":100}')"
settlement_status="$(json_field "${settlement_response}" status)"
test "${settlement_status}" = "READY"
echo "settlement_status=${settlement_status}"

echo "[5/5] 检查生态概览"
overview_response="$(curl -fsS --max-time 20 "${BASE_URL}/ecosystem/overview")"
asset_count="$(json_field "${overview_response}" contentAssetCount)"
echo "content_asset_count=${asset_count}"
echo "P6 smoke test passed"
