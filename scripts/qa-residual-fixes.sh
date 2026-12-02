#!/usr/bin/env bash
# 复核期残留修复专项回归：幂等 4xx 不缓存 / 图册越权先校验后落盘 / 限流桶清理（单测覆盖）
# 用法：bash scripts/qa-residual-fixes.sh [baseUrl]
# 本脚本只新增断言，不修改既有回归脚本。
set -u
unset -f rm rmdir unlink 2>/dev/null || true
BASE="${1:-http://127.0.0.1:8080}"
MYSQL="${MYSQL_BIN:-/e/code/.toolchain/mysql-8.0.28-winx64/bin/mysql.exe}"
TMPDIR_LOCAL=/tmp/clo_residual
# 统一加请求超时，避免偶发挂起
curl() { command curl --max-time 30 "$@"; }
UPLOAD_DIR="${APP_UPLOAD_DIR:-./data/upload}"
mkdir -p "$TMPDIR_LOCAL"

pass=0
fail=0
fails=()
export PYTHONIOENCODING=utf-8
PY=python
TS=$(date +%s)

title() { printf '\n=== %s ===\n' "$1"; }
check() {
  if [ "$2" = "$3" ]; then
    echo "  [PASS] $1 -> $2"
    pass=$((pass + 1))
  else
    echo "  [FAIL] $1 -> got:$2 want:$3"
    fail=$((fail + 1))
    fails+=("$1 | got:$2 want:$3")
  fi
}
note() { echo "  [INFO] $1"; }

sql() { "$MYSQL" -h127.0.0.1 -uroot -proot -N -B -e "USE fashion; $1" 2>/dev/null; }

jget() {
  local expr_file expr_arg
  expr_file=$(mktemp)
  printf '%s' "$1" > "$expr_file"
  expr_arg="$expr_file"
  if command -v cygpath >/dev/null 2>&1; then
    expr_arg=$(cygpath -w "$expr_file")
  fi
  $PY -c 'import json,sys
try:
    e=open(sys.argv[1],encoding="utf-8").read()
    d=json.load(sys.stdin)
    print(eval(e))
except Exception:
    print("PARSE_ERR")' "$expr_arg" 2>/dev/null
  rm -f "$expr_file"
}

req() {
  local m="$1" p="$2" ck="${3:-}" body="${4:-}" extra="${5:-}"
  local data_args=() tmp=""
  if [ -n "$body" ]; then
    tmp=$(mktemp)
    printf '%s' "$body" > "$tmp"
    if command -v cygpath >/dev/null 2>&1; then
      data_args=(--data-binary "@$(cygpath -w "$tmp")")
    else
      data_args=(--data-binary "@$tmp")
    fi
  fi
  if [ -n "$extra" ]; then
    curl -s -X "$m" -b "$ck" -H 'Content-Type: application/json' -H "$extra" "${data_args[@]+"${data_args[@]}"}" "$BASE$p"
  elif [ -n "$ck" ]; then
    curl -s -X "$m" -b "$ck" -H 'Content-Type: application/json' "${data_args[@]+"${data_args[@]}"}" "$BASE$p"
  else
    curl -s -X "$m" -H 'Content-Type: application/json' "${data_args[@]+"${data_args[@]}"}" "$BASE$p"
  fi
  [ -n "$tmp" ] && rm -f "$tmp"
  return 0
}

login() {
  curl -s -c "$1" -X POST "$BASE/api/auth/login" -H 'Content-Type: application/json' \
    -d "{\"username\":\"$2\",\"password\":\"123456\"}"
}

COOKIE_IDEM="/tmp/clo_res_idem_$$.txt"
COOKIE_M2="/tmp/clo_res_m2_$$.txt"
trap 'rm -f "$COOKIE_IDEM" "$COOKIE_M2"' EXIT

PNG_B64='iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=='
printf '%s' "$PNG_B64" | base64 -d > "$TMPDIR_LOCAL/pixel.png"

title "T. 幂等：4xx 不写入记录，同键修正后可成功重试"
IDEM_USER="qa_idem_${TS}"
IDEM_KEY="qa-idem-4xx-${TS}"
curl -s -X POST "$BASE/api/auth/register" -H 'Content-Type: application/json' \
  -d "{\"username\":\"$IDEM_USER\",\"password\":\"123456\",\"nickname\":\"QAIDEM4XX\"}" >/dev/null
login "$COOKIE_IDEM" "$IDEM_USER" >/dev/null

bad=$(req POST "/api/votes" "$COOKIE_IDEM" '{"title":""}' "Idempotency-Key: $IDEM_KEY")
check "T1 非法请求被业务校验拒绝（非 0 错误码）" "$(echo "$bad" | jget "1 if d['code'] != 0 else 0")" "1"
badsaved=$(sql "SELECT COUNT(*) FROM idempotency_record WHERE idem_key='$IDEM_KEY';")
check "T2 4xx 响应未被写入幂等表" "$badsaved" "0"

VOTE_BODY='{"title":"QA幂等4xx后重试","question":"pick one","options":[{"sourceType":"PRODUCT","sourceId":1,"optionLabel":"A"},{"sourceType":"PRODUCT","sourceId":2,"optionLabel":"B"}]}'
good=$(req POST "/api/votes" "$COOKIE_IDEM" "$VOTE_BODY" "Idempotency-Key: $IDEM_KEY")
check "T3 同键修正参数后重试成功" "$(echo "$good" | jget "d['code']")" "0"
check "T4 重试生成了有效记录 ID" "$(echo "$good" | jget "1 if d['data']['id'] else 0")" "1"
goodsaved=$(sql "SELECT COUNT(*) FROM idempotency_record WHERE idem_key='$IDEM_KEY';")
check "T5 仅成功响应写入幂等表一次" "$goodsaved" "1"

title "U. 图册：越权上传先校验归属，不再先落盘"
M2_USER="qa_m2_${TS}"
curl -s -X POST "$BASE/api/auth/register" -H 'Content-Type: application/json' \
  -d "{\"username\":\"$M2_USER\",\"password\":\"123456\",\"nickname\":\"QAM2\"}" >/dev/null
M2_UID=$(sql "SELECT id FROM user WHERE username='$M2_USER';")
sql "UPDATE user SET role='MERCHANT' WHERE id=$M2_UID;"
sql "INSERT INTO merchant(user_id, merchant_name, status, applied_at, audited_at) VALUES ($M2_UID, 'QA另一商家', 'APPROVED', NOW(), NOW());"
login "$COOKIE_M2" "$M2_USER" >/dev/null

PRODUCT_ID=$(sql "SELECT id FROM product WHERE merchant_id=(SELECT id FROM merchant WHERE user_id=(SELECT id FROM user WHERE username='merchant1')) ORDER BY id LIMIT 1;")
note "目标商品 productId=$PRODUCT_ID"
files_before=$(find "$UPLOAD_DIR" -type f | wc -l | tr -d ' ')
img_before=$(sql "SELECT COUNT(*) FROM product_image WHERE product_id=$PRODUCT_ID;")

badup=$(curl -s -b "$COOKIE_M2" -F "file=@$TMPDIR_LOCAL/pixel.png" "$BASE/api/merchant/products/$PRODUCT_ID/images")
check "U1 非店主 multipart 上传返回 40300" "$(echo "$badup" | jget "d['code']")" "40300"
files_after=$(find "$UPLOAD_DIR" -type f | wc -l | tr -d ' ')
check "U2 越权上传未产生落盘文件" "$files_after" "$files_before"
img_after=$(sql "SELECT COUNT(*) FROM product_image WHERE product_id=$PRODUCT_ID;")
check "U3 越权上传未改变图册条数" "$img_after" "$img_before"

printf '\n=== 结果 ===\n'
printf '通过 %s 项，失败 %s 项，共 %s 项\n' "$pass" "$fail" "$((pass + fail))"
if [ "$fail" -gt 0 ]; then
  echo "---- 失败清单 ----"
  for f in "${fails[@]}"; do echo "  - $f"; done
fi
exit $([ "$fail" -eq 0 ] && echo 0 || echo 1)
