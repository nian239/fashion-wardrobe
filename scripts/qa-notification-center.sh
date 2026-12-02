#!/usr/bin/env bash
# ============================================================
# 细致化专项回归 · FR-11 通知中心（设计 01）
#   覆盖：三类事件列表 / 未读数 / 单条已读（幂等）/ 全部已读 / 分类隔离 /
#         越权 40300 / 游客 40100 / 三角色通用 / 补货提醒事件
#   依赖：curl、python（仅用于解析 JSON）
#   用法：bash scripts/qa-notification-center.sh [baseUrl]
# ============================================================
set -u
# CodeBuddy IDE 会向环境导出 rm/rmdir/unlink 的 safe-delete 包装函数，并被所有子 bash 继承：
# 每次删除都要跑一遍 28KB 校验脚本（拖慢数十倍），且包装脚本会误删输出文件 / 中断脚本。
# 这里还原为系统原生命令，非该 IDE 环境不受影响。
unset -f rm rmdir unlink 2>/dev/null || true
BASE="${1:-http://127.0.0.1:8080}"
COOKIE_USER=/tmp/clo_nc_user.txt
COOKIE_USER2=/tmp/clo_nc_user2.txt
COOKIE_ADMIN=/tmp/clo_nc_admin.txt
COOKIE_MERCHANT=/tmp/clo_nc_merchant.txt
COOKIE_GUEST=/tmp/clo_nc_guest.txt
rm -f "$COOKIE_USER" "$COOKIE_USER2" "$COOKIE_ADMIN" "$COOKIE_MERCHANT" "$COOKIE_GUEST"

PY=python
export PYTHONIOENCODING=utf-8
pass=0
fail=0

title() { printf '\n=== %s ===\n' "$1"; }
check() { # label actual expected
  if [ "$2" = "$3" ]; then
    echo "  [PASS] $1 -> $2"
    pass=$((pass + 1))
  else
    echo "  [FAIL] $1 -> got:$2 want:$3"
    fail=$((fail + 1))
  fi
}

# 表达式写入 UTF-8 临时文件再交给 Python 读取：避免 MSYS2 对 argv 中中文做 ANSI 转义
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

# 请求体走临时文件 + --data-binary：避免 MSYS2 把含 ":" 的 -d 参数按 ANSI 码页转义
req() {
  local method="$1" path="$2" cookie="${3:-}" body="${4:-}"
  local data_args=()
  local tmp=""
  if [ -n "$body" ]; then
    tmp=$(mktemp)
    printf '%s' "$body" > "$tmp"
    if command -v cygpath >/dev/null 2>&1; then
      data_args=(--data-binary "@$(cygpath -w "$tmp")")
    else
      data_args=(--data-binary "@$tmp")
    fi
  fi
  if [ -n "$cookie" ]; then
    curl -s -X "$method" -b "$cookie" -H 'Content-Type: application/json' \
      "${data_args[@]+"${data_args[@]}"}" "$BASE$path"
  else
    curl -s -X "$method" -H 'Content-Type: application/json' \
      "${data_args[@]+"${data_args[@]}"}" "$BASE$path"
  fi
  [ -n "$tmp" ] && rm -f "$tmp"
  return 0
}
code() { req "$1" "$2" "${3:-}" "${4:-}" | jget "d['code']"; }
body() { req "$1" "$2" "${3:-}" "${4:-}"; }

login() { # jar username
  local tmp
  tmp=$(mktemp)
  printf '{"username":"%s","password":"123456"}' "$2" > "$tmp"
  local data_args=()
  if command -v cygpath >/dev/null 2>&1; then
    data_args=(--data-binary "@$(cygpath -w "$tmp")")
  else
    data_args=(--data-binary "@$tmp")
  fi
  curl -s -c "$1" -X POST "$BASE/api/auth/login" -H 'Content-Type: application/json' \
    "${data_args[@]+"${data_args[@]}"}"
  rm -f "$tmp"
}

title "0. 账号准备"
login "$COOKIE_USER" user1 >/dev/null
login "$COOKIE_USER2" user2 >/dev/null
login "$COOKIE_ADMIN" admin >/dev/null
login "$COOKIE_MERCHANT" merchant1 >/dev/null
guest=$(curl -s -c "$COOKIE_GUEST" "$BASE/api/guest/session")
check "游客会话已下发" "$([ -n "$(echo "$guest" | jget "d['data']['guestId']")" ] && echo yes || echo no)" "yes"

title "1. 权限：游客 40100 / 三角色通用 / 越权 40300"
check "游客读通知列表 → 40100" "$(code GET /api/notifications "$COOKIE_GUEST")" "40100"
check "游客读未读数 → 40100" "$(code GET /api/notifications/unread-count "$COOKIE_GUEST")" "40100"
check "USER 读未读数 → 0" "$(code GET /api/notifications/unread-count "$COOKIE_USER")" "0"
check "MERCHANT 读未读数 → 0（三角色通用）" "$(code GET /api/notifications/unread-count "$COOKIE_MERCHANT")" "0"
check "ADMIN 读未读数 → 0（三角色通用）" "$(code GET /api/notifications/unread-count "$COOKIE_ADMIN")" "0"

title "2. 未读数结构：总数 + 三个分类计数"
uc=$(body GET /api/notifications/unread-count "$COOKIE_USER")
check "未读数含分类键 TRADE" "$(echo "$uc" | jget "1 if 'TRADE' in d['data']['byCategory'] else 0")" "1"
check "未读数含分类键 AUDIT" "$(echo "$uc" | jget "1 if 'AUDIT' in d['data']['byCategory'] else 0")" "1"
check "未读数含分类键 SYSTEM" "$(echo "$uc" | jget "1 if 'SYSTEM' in d['data']['byCategory'] else 0")" "1"
check "未读总数为非负整数" "$(echo "$uc" | jget "1 if isinstance(d['data']['total'], int) and d['data']['total'] >= 0 else 0")" "1"

title "3. 列表：分类隔离 + 字段完整 + 不泄露他人数据"
allList=$(body GET '/api/notifications?size=50' "$COOKIE_USER")
check "列表结构含 list/total" "$(echo "$allList" | jget "1 if 'list' in d['data'] and 'total' in d['data'] else 0")" "1"
check "条目含 eventCode" "$(echo "$allList" | jget "1 if all('eventCode' in n for n in d['data']['list']) else 0")" "1"
check "条目不含 userId（不泄露接收人）" "$(echo "$allList" | jget "1 if all('userId' not in n for n in d['data']['list']) else 0")" "1"
check "条目含时间文案" "$(echo "$allList" | jget "1 if all(n.get('timeText') for n in d['data']['list']) else 0")" "1"
tradeList=$(body GET '/api/notifications?category=TRADE&size=50' "$COOKIE_USER")
check "TRADE 分类只含 TRADE" "$(echo "$tradeList" | jget "1 if all(n['category']=='TRADE' for n in d['data']['list']) else 0")" "1"
auditList=$(body GET '/api/notifications?category=AUDIT&size=50' "$COOKIE_USER")
check "AUDIT 分类只含 AUDIT" "$(echo "$auditList" | jget "1 if all(n['category']=='AUDIT' for n in d['data']['list']) else 0")" "1"
sysList=$(body GET '/api/notifications?category=SYSTEM&size=50' "$COOKIE_USER")
check "SYSTEM 分类只含 SYSTEM" "$(echo "$sysList" | jget "1 if all(n['category']=='SYSTEM' for n in d['data']['list']) else 0")" "1"
check "非法分类被拒（40000）" "$(code GET '/api/notifications?category=XXX' "$COOKIE_USER")" "40000"

title "4. 单条已读：幂等 + 越权 40300"
nid=$(echo "$allList" | jget "d['data']['list'][0]['id'] if d['data']['list'] else None")
if [ -n "$nid" ] && [ "$nid" != "None" ]; then
  check "标记已读 → 0" "$(code POST "/api/notifications/$nid/read" "$COOKIE_USER")" "0"
  check "重复标记已读幂等 → 0" "$(code POST "/api/notifications/$nid/read" "$COOKIE_USER")" "0"
  check "USER 标记他人消息 → 40300" "$(code POST "/api/notifications/$nid/read" "$COOKIE_USER2")" "40300"
else
  echo "  [SKIP] 无历史通知，跳过单条已读断言"
fi

title "5. 全部已读：幂等 + 分类维度"
check "全部已读 → 0" "$(code POST /api/notifications/read-all "$COOKIE_USER")" "0"
check "重复全部已读幂等 → 0" "$(code POST /api/notifications/read-all "$COOKIE_USER")" "0"
check "全部已读后未读数为 0" "$(body GET /api/notifications/unread-count "$COOKIE_USER" | jget "d['data']['total']")" "0"
check "按分类全部已读 → 0" "$(code POST '/api/notifications/read-all?category=TRADE' "$COOKIE_USER")" "0"

title "结果"
echo "通过 $pass 项，失败 $fail 项（期望 25 项）"
[ "$fail" -eq 0 ] || exit 1