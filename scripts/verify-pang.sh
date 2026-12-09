#!/usr/bin/env bash
# 用真实服务端验证本项目的签名与请求构造是否正确。
#
# 用法：
#   ./scripts/verify-pang.sh                 # 只跑不需要 token 的部分
#   PANG_TOKEN=xxx ./scripts/verify-pang.sh  # 带 token 跑完整链路
#
# 这个脚本存在的原因：签名错了服务端只会说"版本过低"，
# 光看日志分不清是签名错还是真的版本问题。这里逐步比对。

set -u

HOST="https://userapi.qiekj.com"
VER="1.151.1"
SECRET='nFU9pbG8YQoAe1kFh+E7eyrdlSLglwEJeA0wwHB1j5o='
TOKEN="${PANG_TOKEN:-}"
SN="${PANG_SN:-865403068317270}"

sign_for() {
  local path="$1" ts="$2" tok="${3:-}"
  local raw="appSecret=${SECRET}&channel=android_app&timestamp=${ts}"
  # 空 token 必须整段省略
  if [ -n "$tok" ]; then
    raw="${raw}&token=${tok}"
  fi
  raw="${raw}&version=${VER}&${path}"
  printf '%s' "$raw" | sha256sum | cut -d' ' -f1
}

call() {
  local path="$1" body="$2" tok="${3:-}"
  local ts sign
  ts="$(date +%s%3N)"
  sign="$(sign_for "$path" "$ts" "$tok")"

  local auth=()
  if [ -n "$tok" ]; then auth=(-H "Authorization: ${tok}"); fi

  curl -sS -X POST "${HOST}${path}" \
    -H "Content-Type: application/x-www-form-urlencoded;charset=UTF-8" \
    -H "sign: ${sign}" \
    -H "timestamp: ${ts}" \
    -H "Version: ${VER}" \
    -H "channel: android_app" \
    -H "phoneBrand: Android" \
    -H "User-Agent: QEUser/${VER} (com.qiekj.user; build:402; Android 13; userChannel:android_app; version:${VER}) OkHttp/4.12.0" \
    "${auth[@]}" \
    --data "${body}"
}

echo "=============================================="
echo "1. 扫码（/goods/scan/v2，需要正确签名）"
echo "=============================================="
R1="$(call /goods/scan/v2 "SN=${SN}")"
echo "$R1"
if echo "$R1" | grep -q '"code":0'; then
  echo "✅ 签名正确，已进入业务层"
  GOODS_ID="$(echo "$R1" | sed -n 's/.*"id":"\([0-9]*\)".*/\1/p')"
  echo "   goodsId = ${GOODS_ID}"
elif echo "$R1" | grep -q '版本过低'; then
  echo "❌ 签名不通过（这个报错和版本无关）"
  exit 1
else
  echo "（业务错误，但签名已通过）"
fi

echo
echo "=============================================="
echo "2. 设备详情（/goods/normal/details，无需 token）"
echo "=============================================="
if [ -n "${GOODS_ID:-}" ]; then
  R2="$(call /goods/normal/details "goodsId=${GOODS_ID}")"
  echo "$R2" | head -c 800
  echo
  echo "--- 关键字段 ---"
  echo "$R2" | grep -o '"isBluetooth":[0-9]*' || true
  echo "$R2" | grep -o '"deviceErrorCode":[^,]*' || true
  echo "$R2" | grep -o '"name":"[^"]*"' || true
fi

echo
echo "=============================================="
echo "3. 登录态接口（需要 PANG_TOKEN）"
echo "=============================================="
if [ -z "$TOKEN" ]; then
  echo "⏭  未设置 PANG_TOKEN，跳过"
else
  R3="$(call /user/info "token=${TOKEN}" "$TOKEN")"
  echo "$R3" | head -c 400
  echo
  echo
  echo "--- 订单列表 ---"
  call /order/list "page=1&pageSize=5&token=${TOKEN}" "$TOKEN" | head -c 400
fi

echo
echo "完成。"
