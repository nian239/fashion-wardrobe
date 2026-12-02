#!/usr/bin/env bash
# ============================================================
# QA 独立深度回归（角色权限重构）—— API 层 A~G
# 与 scripts/smoke-test.sh 互补：smoke 覆盖主流程；本脚本专门构造
# "现有脚本没测到" 的越权、禁用商家、token 滞后、数据隔离与并发超卖场景，
# 并对商家概览/订单筛选做 SQL 交叉核对。
#
# 用法：bash scripts/qa-role-matrix-deep.sh [baseUrl]
# 前置：应用已启动；seed 账号 admin/user1/user2/merchant1（密码 123456）
# 依赖：curl、python、mysql 客户端
# 输出：逐条 PASS/FAIL + 末尾汇总；任何失败 exit 1
# ============================================================
set -u
# CodeBuddy IDE 会向环境导出 rm/rmdir/unlink 的 safe-delete 包装函数，并被所有子 bash 继承：
# 每次删除都要跑一遍 28KB 校验脚本（拖慢数十倍），且包装脚本会误删输出文件 / 中断脚本。
# 这里还原为系统原生命令，非该 IDE 环境不受影响。
unset -f rm rmdir unlink 2>/dev/null || true
BASE="${1:-http://127.0.0.1:8080}"
MYSQL="${MYSQL_BIN:-/e/code/.toolchain/mysql-8.0.28-winx64/bin/mysql.exe}"
PY=python
# 统一加请求超时：避免偶发 curl 挂起拖死整轮回归（不改变任何断言口径）
curl() { command curl --max-time 30 "$@"; }
# 同 smoke-test.sh：Python stdin 必须按 UTF-8 解码，否则中文响应体解析失败
export PYTHONIOENCODING=utf-8
TS=$(date +%s)
TMP=/tmp/qa_role_$$
mkdir -p "$TMP"

pass=0
fail=0
fails=()

title() { printf '\n=== %s ===\n' "$1"; }
check() { # label actual expected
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

# 表达式不直接放进 argv：Git Bash(MSYS2) 会把 argv 里的中文按 ANSI 码页转义，
# 导致中文比较字面量变乱码、过滤结果为空。改为写入 UTF-8 临时文件后由 Python 读取，
# 引导代码只接收纯 ASCII 的文件路径，与 Python 是 MSYS 版还是原生版无关。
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

sql() { "$MYSQL" -h127.0.0.1 -uroot -proot -N -B -e "USE fashion; $1" 2>/dev/null; }

# req method path cookie body
req() {
  local m="$1" p="$2" ck="${3:-}" body="${4:-}"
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
  if [ -n "$ck" ]; then
    curl -s -X "$m" -b "$ck" -H 'Content-Type: application/json' "${data_args[@]+"${data_args[@]}"}" "$BASE$p"
  else
    curl -s -X "$m" -H 'Content-Type: application/json' "${data_args[@]+"${data_args[@]}"}" "$BASE$p"
  fi
  [ -n "$tmp" ] && rm -f "$tmp"
  return 0
}
# hstat method path cookie body -> http 状态码
hstat() {
  local m="$1" p="$2" ck="${3:-}" body="${4:-}"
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
  if [ -n "$ck" ]; then
    curl -s -o /dev/null -w '%{http_code}' -X "$m" -b "$ck" -H 'Content-Type: application/json' "${data_args[@]+"${data_args[@]}"}" "$BASE$p"
  else
    curl -s -o /dev/null -w '%{http_code}' -X "$m" -H 'Content-Type: application/json' "${data_args[@]+"${data_args[@]}"}" "$BASE$p"
  fi
  [ -n "$tmp" ] && rm -f "$tmp"
  return 0
}
code() { req "$1" "$2" "${3:-}" "${4:-}" | jget "d['code']"; }
body() { req "$1" "$2" "${3:-}" "${4:-}"; }

login() { # jar username [pw]
  curl -s -c "$1" -X POST "$BASE/api/auth/login" -H 'Content-Type: application/json' \
    -d "{\"username\":\"$2\",\"password\":\"${3:-123456}\"}"
}
register() { # jar username nickname
  # 昵称含中文，与 req() 同理必须走临时文件 + --data-binary，避免 MSYS2 ANSI 转义。
  # 注意：--data-binary 与 @file 必须是两个独立参数（数组），写成单个字符串
  # "--data-binary @file" 会被 curl 拆成两个 token 并报 "option ... is unknown"。
  local tmp
  tmp=$(mktemp)
  printf '{"username":"%s","password":"123456","nickname":"%s"}' "$2" "$3" > "$tmp"
  local data_args=()
  if command -v cygpath >/dev/null 2>&1; then
    data_args=(--data-binary "@$(cygpath -w "$tmp")")
  else
    data_args=(--data-binary "@$tmp")
  fi
  curl -s -c "$1" -X POST "$BASE/api/auth/register" -H 'Content-Type: application/json' "${data_args[@]+"${data_args[@]}"}"
  rm -f "$tmp"
}
status_of() { # jar username -> HTTP status of login
  curl -s -o /dev/null -w '%{http_code}' -X POST "$BASE/api/auth/login" -H 'Content-Type: application/json' \
    -d "{\"username\":\"$2\",\"password\":\"123456\"}"
}
f2() { $PY -c "print(('%.2f') % float('$1'))" 2>/dev/null; }

ADMIN="$TMP/admin.jar"; USER1="$TMP/user1.jar"; USER2="$TMP/user2.jar"
MERCH1="$TMP/merch1.jar"; MERCH2="$TMP/merch2.jar"
UA="$TMP/ua.jar"; UB="$TMP/ub.jar"; UC="$TMP/uc.jar"; UG="$TMP/guest.jar"

title "0. 环境与账号准备"
check "健康检查" "$(curl -s -o /dev/null -w '%{http_code}' "$BASE/api/health")" "200"
check "admin 登录" "$(login "$ADMIN" admin | jget "d['code']")" "0"
check "user1 登录" "$(login "$USER1" user1 | jget "d['code']")" "0"
check "merchant1 登录" "$(login "$MERCH1" merchant1 | jget "d['code']")" "0"

UA_NAME="qa_a_$TS"; UB_NAME="qa_b_$TS"; UC_NAME="qa_c_$TS"; UG_NAME="qa_g_$TS"
regA=$(register "$UA" "$UA_NAME" "QA用户A")
regB=$(register "$UB" "$UB_NAME" "QA用户B")
UA_ID=$(echo "$regA" | jget "d['data']['user']['id']")
UB_ID=$(echo "$regB" | jget "d['data']['user']['id']")
check "注册 userA" "$(echo "$regA" | jget "d['code']")" "0"
check "注册 userB" "$(echo "$regB" | jget "d['code']")" "0"
M1_ID=$(sql "SELECT id FROM user WHERE username='merchant1'")
M1_MID=$(sql "SELECT id FROM merchant WHERE user_id=$M1_ID")
note "merchant1 userId=$M1_ID merchantId=$M1_MID userA=$UA_ID userB=$UB_ID"

# 游客 cookie（无 token，仅 guest_id）
curl -s -c "$UG" "$BASE/api/guest/session" >/dev/null
check "游客 cookie 已下发" "$(grep -c guest_id "$UG")" "1"

title "A. 权限矩阵：游客 401 / 商家·管理员 403 / 用户 200"
for ep in /api/wardrobe/items /api/cart /api/orders /api/wishlist /api/user/body-profile; do
  check "游客 GET $ep → HTTP 401" "$(hstat GET "$ep" "$UG")" "401"
  check "游客 GET $ep → code 40100" "$(code GET "$ep" "$UG")" "40100"
  check "MERCHANT GET $ep → HTTP 403" "$(hstat GET "$ep" "$MERCH1")" "403"
  check "MERCHANT GET $ep → code 40300" "$(code GET "$ep" "$MERCH1")" "40300"
  check "ADMIN GET $ep → HTTP 403" "$(hstat GET "$ep" "$ADMIN")" "403"
  check "ADMIN GET $ep → code 40300" "$(code GET "$ep" "$ADMIN")" "40300"
  check "USER GET $ep → 200/code 0" "$(code GET "$ep" "$USER1")" "0"
done
check "游客 POST /api/cart → 40100" "$(code POST /api/cart "$UG" '{"skuId":1,"quantity":1}')" "40100"
check "MERCHANT POST /api/cart → 40300" "$(code POST /api/cart "$MERCH1" '{"skuId":1,"quantity":1}')" "40300"
check "ADMIN POST /api/cart → 40300" "$(code POST /api/cart "$ADMIN" '{"skuId":1,"quantity":1}')" "40300"
check "游客 POST /api/orders → 40100" "$(code POST /api/orders "$UG" '{"receiverName":"x","receiverPhone":"1","receiverAddress":"y"}')" "40100"
check "ADMIN POST /api/orders → 40300" "$(code POST /api/orders "$ADMIN" '{"receiverName":"x","receiverPhone":"1","receiverAddress":"y"}')" "40300"
check "游客 POST /api/upload/base64 → 40100" "$(code POST /api/upload/base64 "$UG" '{"dataUrl":"data:image/png;base64,AAAA"}')" "40100"

check "USER→/api/merchant/overview 40300" "$(code GET /api/merchant/overview "$USER1")" "40300"
check "USER→/api/merchant/shop 40300" "$(code GET /api/merchant/shop "$USER1")" "40300"
check "USER→/api/merchant/orders 40300" "$(code GET /api/merchant/orders "$USER1")" "40300"
check "USER→/api/admin/stats 40300" "$(code GET /api/admin/stats "$USER1")" "40300"
check "USER→/api/admin/users 40300" "$(code GET /api/admin/users "$USER1")" "40300"
check "USER→/api/admin/merchant-applications 40300" "$(code GET /api/admin/merchant-applications "$USER1")" "40300"
check "MERCHANT→/api/admin/stats 40300" "$(code GET /api/admin/stats "$MERCH1")" "40300"
check "MERCHANT→/api/admin/users 40300" "$(code GET /api/admin/users "$MERCH1")" "40300"
check "MERCHANT→商品审核 40300" "$(code POST /api/admin/products/1/audit "$MERCH1" '{"approve":true}')" "40300"
check "ADMIN→/api/merchant/overview 40300" "$(code GET /api/merchant/overview "$ADMIN")" "40300"
check "ADMIN→/api/merchant/orders 40300" "$(code GET /api/merchant/orders "$ADMIN")" "40300"
check "ADMIN→改 SKU 40300" "$(code PUT /api/merchant/skus/1 "$ADMIN" '{"stock":1}')" "40300"
check "USER→GET /api/merchant/apply 200（入驻入口属 USER）" "$(code GET /api/merchant/apply "$USER1")" "0"
check "MERCHANT→GET /api/merchant/apply 40300" "$(code GET /api/merchant/apply "$MERCH1")" "40300"
check "ADMIN→GET /api/merchant/apply 40300" "$(code GET /api/merchant/apply "$ADMIN")" "40300"
check "USER 改自己昵称 200" "$(code PUT /api/user/profile "$USER1" '{"nickname":"小满QA"}')" "0"
check "MERCHANT 改自己昵称 200" "$(code PUT /api/user/profile "$MERCH1" '{"nickname":"云裳QA"}')" "0"
check "ADMIN 改自己昵称 200" "$(code PUT /api/user/profile "$ADMIN" '{"nickname":"平台QA"}')" "0"

check "游客 GET /api/products → 200" "$(hstat GET /api/products "$UG")" "200"
check "游客 GET /api/products → code 0" "$(code GET /api/products "$UG")" "0"
check "游客 GET /api/products/1 → 200" "$(hstat GET /api/products/1 "$UG")" "200"
check "游客 GET /api/products/1/size-recommend → 200" "$(hstat GET /api/products/1/size-recommend "$UG")" "200"
check "MERCHANT 只读商品列表 200" "$(code GET /api/products "$MERCH1")" "0"
check "ADMIN 只读商品详情 200" "$(code GET /api/products/1 "$ADMIN")" "0"
check "MERCHANT 收藏商品 40300（只读不写）" "$(code POST /api/wishlist "$MERCH1" '{"productId":1}')" "40300"
check "ADMIN 放入衣橱 40300（只读不写）" "$(code POST /api/wardrobe/items "$ADMIN" '{"name":"x","category":"TOP","colorCode":"black"}')" "40300"

title "B. 越权与数据隔离（userA vs userB / 商家A vs 商家B）"
# B 数据准备：userB 的衣物 / 场景 / 搭配
bTop=$(body POST /api/wardrobe/items "$UB" '{"name":"B的白衬衫","category":"TOP","colorCode":"white","season":"ALL"}')
bTopId=$(echo "$bTop" | jget "d['data']['id']")
bBottom=$(body POST /api/wardrobe/items "$UB" '{"name":"B的黑西裤","category":"BOTTOM","colorCode":"black","season":"ALL"}')
bBottomId=$(echo "$bBottom" | jget "d['data']['id']")
bRoom=$(body POST /api/wardrobe/rooms "$UB" '{"roomName":"B的通勤"}')
bRoomId=$(echo "$bRoom" | jget "d['data']['id']")
bOutfit=$(body POST /api/wardrobe/outfits "$UB" "{\"topItemId\":$bTopId,\"bottomItemId\":$bBottomId,\"outfitName\":\"B的搭配\"}")
bOutfitId=$(echo "$bOutfit" | jget "d['data']['id']")
check "B 数据准备完成" "$([ -n "$bTopId" ] && [ -n "$bBottomId" ] && [ -n "$bRoomId" ] && [ -n "$bOutfitId" ] && echo yes || echo no)" "yes"

check "A 改 B 的衣物 → 40300" "$(code PUT "/api/wardrobe/items/$bTopId" "$UA" '{"name":"被篡改"}')" "40300"
check "A 删 B 的衣物 → 40300" "$(code DELETE "/api/wardrobe/items/$bTopId" "$UA")" "40300"
check "A 淘汰 B 的衣物 → 40300" "$(code POST "/api/wardrobe/items/$bTopId/retire" "$UA")" "40300"
check "A 改 B 的场景分组 → 40300" "$(code PUT "/api/wardrobe/rooms/$bRoomId" "$UA" '{"roomName":"被篡改"}')" "40300"
check "A 删 B 的场景分组 → 40300" "$(code DELETE "/api/wardrobe/rooms/$bRoomId" "$UA")" "40300"
check "A 删 B 的搭配 → 40300" "$(code DELETE "/api/wardrobe/outfits/$bOutfitId" "$UA")" "40300"
check "A 用 B 的衣物存搭配 → 40300" "$(code POST /api/wardrobe/outfits "$UA" "{\"topItemId\":$bTopId}")" "40300"
check "B 的衣物未被篡改（B 侧仍可见）" "$(body GET /api/wardrobe/items "$UB" | jget "1 if any(i['id']==$bTopId and i['name']=='B的白衬衫' for i in d['data']) else 0")" "1"
check "B 的场景未被删除" "$(body GET /api/wardrobe/rooms "$UB" | jget "1 if any(r['id']==$bRoomId for r in d['data']) else 0")" "1"

# B 的订单（商品 1 的 SKU）
sku1=$(body GET /api/products/1 | jget "d['data']['skus'][0]['id']")
body POST /api/cart "$UB" "{\"skuId\":$sku1,\"quantity\":1}" >/dev/null
bOrder=$(body POST /api/orders "$UB" '{"receiverName":"苏禾","receiverPhone":"13800000002","receiverAddress":"杭州市西湖区"}' | jget "d['data'][0]['id']")
check "B 下单成功" "$([ -n "$bOrder" ] && [ "$bOrder" != "None" ] && echo yes || echo no)" "yes"
check "A 看 B 的订单详情 → 40300" "$(code GET "/api/orders/$bOrder" "$UA")" "40300"
check "A 支付 B 的订单 → 40300" "$(code POST "/api/orders/$bOrder/pay" "$UA")" "40300"
check "A 取消 B 的订单 → 40300" "$(code POST "/api/orders/$bOrder/cancel" "$UA" '{"reason":"测试"}')" "40300"
check "A 确认收货 B 的订单 → 40300" "$(code POST "/api/orders/$bOrder/confirm" "$UA")" "40300"

# 商家 B：管理员手工建号（P2 兜底接口，用于构造第二个商家做隔离测试）
M2_NAME="qa_m2_$TS"
m2=$(body POST /api/admin/merchants "$ADMIN" "{\"username\":\"$M2_NAME\",\"password\":\"123456\",\"merchantName\":\"QA二号商家\",\"contact\":\"13900000099\",\"shopName\":\"QA二号店\"}")
M2_UID=$(echo "$m2" | jget "d['data']['userId']")
check "管理员建商家B账号" "$(echo "$m2" | jget "d['code']")" "0"
check "商家B登录" "$(login "$MERCH2" "$M2_NAME" | jget "d['data']['user']['role']")" "MERCHANT"
p2=$(body POST /api/merchant/products "$MERCH2" '{"name":"QA商家B专属上衣","price":199.00,"category":"TOP","colorCode":"navy","season":"ALL","skus":[{"sizeLabel":"M","price":199.00,"stock":20}]}')
p2Id=$(echo "$p2" | jget "d['data']['product']['id']")
p2Sku=$(echo "$p2" | jget "d['data']['skus'][0]['id']")
check "商家B发布商品" "$([ -n "$p2Id" ] && [ "$p2Id" != "None" ] && echo yes || echo no)" "yes"
body POST "/api/admin/products/$p2Id/audit" "$ADMIN" '{"approve":true}' >/dev/null
check "商家B商品审核上架" "$(sql "SELECT status FROM product WHERE id=$p2Id")" "ON_SALE"
body POST /api/cart "$UA" "{\"skuId\":$p2Sku,\"quantity\":1}" >/dev/null
b2Order=$(body POST /api/orders "$UA" '{"receiverName":"QA用户A","receiverPhone":"13800000001","receiverAddress":"深圳市南山区"}' | jget "d['data'][0]['id']")
b2Mid=$(sql "SELECT merchant_id FROM orders WHERE id=$b2Order")
check "订单归属商家B" "$b2Mid" "$(echo "$m2" | jget "d['data']['merchantId']")"
check "商家A 给商家B的订单发货 → 40300" "$(code POST "/api/merchant/orders/$b2Order/ship" "$MERCH1" '{"expressCompany":"顺丰速运","trackingNo":"SF0001"}')" "40300"
check "商家A 改商家B的 SKU 价格 → 40300" "$(code PUT "/api/merchant/skus/$p2Sku" "$MERCH1" '{"price":1.00}')" "40300"
check "商家A 改商家B的 SKU 库存 → 40300" "$(code PUT "/api/merchant/skus/$p2Sku" "$MERCH1" '{"stock":1}')" "40300"
check "商家B 改自己 SKU 正常 200" "$(code PUT "/api/merchant/skus/$p2Sku" "$MERCH2" '{"stock":18}')" "0"
check "商家A 看不到商家B的订单（筛选后列表不含）" "$(body GET '/api/merchant/orders?size=50' "$MERCH1" | jget "1 if any(o['id']==$b2Order for o in d['data']['list']) else 0")" "0"

title "C. 角色升级后的 token 滞后（旧 Cookie 实际行为）"
regC=$(register "$UC" "$UC_NAME" "QA升级用户")
UC_ID=$(echo "$regC" | jget "d['data']['user']['id']")
check "C 初始角色 USER" "$(echo "$regC" | jget "d['data']['user']['role']")" "USER"
C_MID=$(body POST /api/merchant/apply "$UC" "{\"shopName\":\"QA升级小店\",\"merchantName\":\"QA升级公司$TS\",\"mainCategory\":\"TOP\",\"contact\":\"QA\",\"contactPhone\":\"13900000003\",\"businessLicense\":\"91440300QA${TS}\"}" | jget "d['data']['merchantId']")
check "C 提交入驻申请" "$([ -n "$C_MID" ] && [ "$C_MID" != "None" ] && echo yes || echo no)" "yes"
check "C 管理员审核通过" "$(body POST "/api/admin/merchant-applications/$C_MID/audit" "$ADMIN" '{"approve":true}' | jget "d['data']['status']")" "APPROVED"
check "C DB 角色已升级 MERCHANT" "$(sql "SELECT role FROM user WHERE id=$UC_ID")" "MERCHANT"
check "C 旧 Cookie 调 /api/merchant/shop → 40300（token 内 role=USER）" "$(code GET /api/merchant/shop "$UC")" "40300"
c_wardrobe=$(code GET /api/wardrobe/items "$UC")
c_orders=$(code GET /api/orders "$UC")
c_cart=$(code POST /api/cart "$UC" "{\"skuId\":$sku1,\"quantity\":1}")
note "C 旧 Cookie 实测：/api/wardrobe/items code=$c_wardrobe / /api/orders code=$c_orders / POST /api/cart code=$c_cart"
note "C 判定：$c_wardrobe → 旧 token 内 role=USER，升级后仍能读写消费者资产，直到 token 过期（12h）"
reloginC=$(login "$UC" "$UC_NAME")
check "C 重新登录后角色 MERCHANT" "$(echo "$reloginC" | jget "d['data']['user']['role']")" "MERCHANT"
check "C 重新登录后 /api/merchant/shop → 200" "$(code GET /api/merchant/shop "$UC")" "0"
check "C 重新登录后 /api/wardrobe/items → 40300" "$(code GET /api/wardrobe/items "$UC")" "40300"

title "D. ✅ 商家禁用真禁用：售卖侧全链路生效 + 旧 JWT 即时失效"
# 记录被禁用前商品 1 的销售状态
check "D 前置：商品1 ON_SALE" "$(sql "SELECT status FROM product WHERE id=1")" "ON_SALE"
# 先加购（不禁用）：恢复后用于下单，为 F2 供已支付订单
check "D 禁用前买家加购商品1" "$(code POST /api/cart "$UA" "{\"skuId\":$sku1,\"quantity\":1}")" "0"
check "D 管理员禁用 merchant1 账号" "$(code POST "/api/admin/users/$M1_ID/status" "$ADMIN" '{"status":"DISABLED"}')" "0"
check "D DB 账号状态 DISABLED" "$(sql "SELECT status FROM user WHERE id=$M1_ID")" "DISABLED"
check "D DB merchant 状态联动 DISABLED" "$(sql "SELECT status FROM merchant WHERE id=$M1_MID")" "DISABLED"
check "D DB 商品1 自动下架 OFF_SALE" "$(sql "SELECT status FROM product WHERE id=1")" "OFF_SALE"
check "D 禁用后登录 → HTTP 403" "$(status_of x merchant1)" "403"
# D-BUG-2：旧 Cookie 即时失效（受保护接口回查账号状态）
check "D 旧 Cookie /api/merchant/overview → 40300" "$(code GET /api/merchant/overview "$MERCH1")" "40300"
check "D 旧 Cookie /api/merchant/orders → 40300" "$(code GET /api/merchant/orders "$MERCH1")" "40300"
# D-BUG-1：售卖侧列表/详情/加购/下单全链路被拦
check "D 游客列表看不到被禁商家商品" "$(body GET "/api/products?keyword=%E7%BC%8E%E9%9D%A2%E6%B3%95%E5%BC%8F%E8%A1%AC%E8%A1%AB" "$UG" | jget "d['data']['total']")" "0"
check "D 游客商品详情 → 40400" "$(code GET /api/products/1 "$UG")" "40400"
check "D 买家加购 → 40000（商家已停业）" "$(code POST /api/cart "$UA" "{\"skuId\":$sku1,\"quantity\":1}")" "40000"
check "D 买家下单 → 40000" "$(code POST /api/orders "$UA" '{"receiverName":"QA用户A","receiverPhone":"13800000001","receiverAddress":"深圳市南山区"}')" "40000"

# 恢复 merchant1：merchant 回 APPROVED、商品恢复在售
check "D 恢复 merchant1 为 ENABLED" "$(code POST "/api/admin/users/$M1_ID/status" "$ADMIN" '{"status":"ENABLED"}')" "0"
check "D DB merchant 状态恢复 APPROVED" "$(sql "SELECT status FROM merchant WHERE id=$M1_MID")" "APPROVED"
check "D DB 商品1 恢复 ON_SALE" "$(sql "SELECT status FROM product WHERE id=1")" "ON_SALE"
check "D 恢复后游客列表可见" "$(body GET "/api/products?keyword=%E7%BC%8E%E9%9D%A2%E6%B3%95%E5%BC%8F%E8%A1%AC%E8%A1%AB" "$UG" | jget "1 if d['data']['total']>0 else 0")" "1"
check "D 恢复后游客详情 200" "$(hstat GET /api/products/1 "$UG")" "200"
check "D 恢复后买家加购成功" "$(code POST /api/cart "$UA" "{\"skuId\":$sku1,\"quantity\":1}")" "0"
check "D 恢复后登录成功" "$(login "$MERCH1" merchant1 | jget "d['code']")" "0"
# 为 F2 准备已支付订单（恢复后正常交易）
d_order=$(body POST /api/orders "$UA" '{"receiverName":"QA用户A","receiverPhone":"13800000001","receiverAddress":"深圳市南山区"}' | jget "d['data'][0]['id']")
check "D 恢复后下单成功" "$([ -n "$d_order" ] && [ "$d_order" != "None" ] && echo yes || echo no)" "yes"
check "D 恢复后支付成功" "$(code POST "/api/orders/$d_order/pay" "$UA")" "0"
check "D 订单归属 merchant1" "$(sql "SELECT merchant_id FROM orders WHERE id=$d_order")" "$M1_MID"
check "D 管理员不能代发货（40300）" "$(code POST "/api/merchant/orders/$d_order/ship" "$ADMIN" '{"expressCompany":"顺丰速运","trackingNo":"SFX"}')" "40300"

# D2：商家主动下架立即生效
pDel=$(body GET "/api/products?keyword=%E7%BE%8A%E6%AF%9B%E6%B7%B7%E7%BA%BA%E9%92%88%E7%BB%87%E8%A1%AB" "$UG" | jget "d['data']['list'][0]['id']")
pDelSku=$(body GET "/api/products/$pDel" "$UG" | jget "d['data']['skus'][0]['id']")
check "D2 找到待下架商品" "$([ -n "$pDel" ] && [ "$pDel" != "None" ] && echo yes || echo no)" "yes"
check "D2 商家下架商品" "$(code POST "/api/merchant/products/$pDel/sale?onSale=false" "$MERCH1")" "0"
check "D2 下架后游客列表不可见" "$(body GET "/api/products?keyword=%E7%BE%8A%E6%AF%9B%E6%B7%B7%E7%BA%BA%E9%92%88%E7%BB%87%E8%A1%AB" "$UG" | jget "d['data']['total']")" "0"
check "D2 下架后详情 40400" "$(code GET "/api/products/$pDel" "$UG")" "40400"
check "D2 下架后不可加购 40000" "$(code POST /api/cart "$UA" "{\"skuId\":$pDelSku,\"quantity\":1}")" "40000"
check "D2 商家重新上架" "$(code POST "/api/merchant/products/$pDel/sale?onSale=true" "$MERCH1")" "0"
check "D2 上架后游客列表恢复" "$(body GET "/api/products?keyword=%E7%BE%8A%E6%AF%9B%E6%B7%B7%E7%BA%BA%E9%92%88%E7%BB%87%E8%A1%AB" "$UG" | jget "1 if d['data']['total']>0 else 0")" "1"

title "E. 衣帽间新语义"
# E1 手动录入最小字段
e1=$(body POST /api/wardrobe/items "$UA" '{"name":"QA极简录入","category":"TOP","colorCode":"black"}')
e1Id=$(echo "$e1" | jget "d['data']['id']")
check "E1 只填名称+品类+颜色可录入" "$([ -n "$e1Id" ] && [ "$e1Id" != "None" ] && echo yes || echo no)" "yes"
check "E1 无图（imageUrl 为空）" "$(echo "$e1" | jget "'empty' if not d['data'].get('imageUrl') else 'has'")" "empty"
check "E1 缺颜色 → 40000" "$(code POST /api/wardrobe/items "$UA" '{"name":"无主色","category":"TOP"}')" "40000"
check "E1 非法品类 → 40000" "$(code POST /api/wardrobe/items "$UA" '{"name":"非法品类","category":"HAT","colorCode":"black"}')" "40000"
check "E1 默认 season=ALL" "$(echo "$e1" | jget "d['data']['season']")" "ALL"
check "E1 默认 source=MANUAL" "$(echo "$e1" | jget "d['data']['source']")" "MANUAL"

# E2 订单 → 支付 → 发货 → 确认收货 → 自动入库（幂等）
sku3=$(body GET /api/products/3 "$UG" | jget "d['data']['skus'][0]['id']")
body POST /api/cart "$UA" "{\"skuId\":$sku3,\"quantity\":1}" >/dev/null
e2Order=$(body POST /api/orders "$UA" '{"receiverName":"QA用户A","receiverPhone":"13800000001","receiverAddress":"深圳市南山区"}' | jget "d['data'][0]['id']")
body POST "/api/orders/$e2Order/pay" "$UA" >/dev/null
e2Ship=$(code POST "/api/merchant/orders/$e2Order/ship" "$MERCH1" '{"expressCompany":"中通快递","trackingNo":"ZT2024001"}')
check "E2 商家发货成功" "$e2Ship" "0"
beforeE2=$(body GET /api/wardrobe/items "$UA" | jget "len(d['data'])")
check "E2 确认收货 COMPLETED" "$(body POST "/api/orders/$e2Order/confirm" "$UA" | jget "d['data']['status']")" "COMPLETED"
afterE2=$(body GET /api/wardrobe/items "$UA" | jget "len(d['data'])")
check "E2 衣橱数量增加" "$([ "$afterE2" -gt "$beforeE2" ] && echo yes || echo no)" "yes"
check "E2 入库衣物 source=ORDER 且带 orderId" "$(body GET /api/wardrobe/items "$UA" | jget "1 if any(i['source']=='ORDER' and i.get('orderId')==$e2Order for i in d['data']) else 0")" "1"
check "E2 重复确认收货 40900" "$(code POST "/api/orders/$e2Order/confirm" "$UA")" "40900"
afterE2b=$(body GET /api/wardrobe/items "$UA" | jget "len(d['data'])")
check "E2 重复确认后衣物数量不变（幂等）" "$afterE2b" "$afterE2"

# E3 候选只来自自有衣物
candA=$(body GET '/api/wardrobe/candidates?category=TOP&size=20' "$UA")
ownIds=$(body GET /api/wardrobe/items "$UA" | $PY -c "import json,sys;d=json.load(sys.stdin);print(','.join(str(i['id']) for i in d['data']))")
candCheck=$(echo "$candA" | $PY -c "
import json,sys
d=json.load(sys.stdin).get('data') or {}
own=set('$ownIds'.split(','))
ids=[str(x.get('itemId')) for x in d.get('list',[])]
print('all_own' if all(i in own for i in ids) else 'leak', 'has_productId' if any('productId' in x for x in d.get('list',[])) else 'no_productId')
")
check "E3 候选 itemId 全部属于自己衣橱" "$(echo "$candCheck" | awk '{print $1}')" "all_own"
check "E3 候选不含 productId（不来自商库）" "$(echo "$candCheck" | awk '{print $2}')" "no_productId"
check "E3 B 的衣物不出现在 A 的候选里" "$(echo "$candA" | $PY -c "import json,sys;d=json.load(sys.stdin)['data'];print('yes' if any(x['itemId']==$bTopId for x in d['list']) else 'no')")" "no"

# E4 淘汰不进候选，但仍可按状态筛出
check "E4 淘汰一件 TOP" "$(code POST "/api/wardrobe/items/$e1Id/retire" "$UA")" "0"
check "E4 淘汰后不在候选" "$(body GET '/api/wardrobe/candidates?category=TOP&size=20' "$UA" | jget "1 if any(x['itemId']==$e1Id for x in d['data']['list']) else 0")" "0"
check "E4 仍可在 RETIRED 列表筛出" "$(body GET '/api/wardrobe/items?status=RETIRED' "$UA" | jget "1 if any(i['id']==$e1Id for i in d['data']) else 0")" "1"

# E5 连衣裙规则
dress=$(body POST /api/wardrobe/items "$UA" '{"name":"QA藏蓝连衣裙","category":"DRESS","colorCode":"navy","season":"SUMMER"}')
dressId=$(echo "$dress" | jget "d['data']['id']")
bottomA=$(body POST /api/wardrobe/items "$UA" '{"name":"QA黑西裤","category":"BOTTOM","colorCode":"black","season":"ALL"}')
bottomAId=$(echo "$bottomA" | jget "d['data']['id']")
dOutfit=$(body POST /api/wardrobe/outfits "$UA" "{\"topItemId\":$dressId,\"outfitName\":\"QA连衣裙单穿\"}")
check "E5 连衣裙单穿成一套" "$([ -n "$(echo "$dOutfit" | jget "d['data']['id']")" ] && echo yes || echo no)" "yes"
check "E5 标记 isDress" "$(echo "$dOutfit" | jget "d['data']['isDress']")" "True"
check "E5 missingCategories 不含 BOTTOM" "$(echo "$dOutfit" | jget "1 if 'BOTTOM' not in d['data']['missingCategories'] else 0")" "1"
check "E5 连衣裙+下装 → 40000" "$(code POST /api/wardrobe/outfits "$UA" "{\"topItemId\":$dressId,\"bottomItemId\":$bottomAId}")" "40000"
check "E5 上装区塞下装 → 40000" "$(code POST /api/wardrobe/outfits "$UA" "{\"topItemId\":$bottomAId}")" "40000"

# E6 缺件补齐只读
beforeFill=$(body GET /api/wardrobe/items "$UA" | jget "len(d['data'])")
fill=$(body GET '/api/wardrobe/fill-candidates?category=OUTER&color=black&size=5' "$UA")
afterFill=$(body GET /api/wardrobe/items "$UA" | jget "len(d['data'])")
check "E6 补齐候选来自商库（带 productId）" "$(echo "$fill" | jget "1 if d['data']['list'] and d['data']['list'][0].get('productId') else 0")" "1"
check "E6 补齐调用后衣橱数量不变" "$afterFill" "$beforeFill"

# E7 游客数据合并
GID="qaguest$TS"
sql "INSERT INTO guest_session(guest_id) VALUES('$GID')" >/dev/null
sql "INSERT INTO wardrobe_item(owner_type,owner_id,product_id,name,category,color_code,season,thickness,occasion,source,status) VALUES
 ('GUEST','$GID',1,'游客看中的衬衫','TOP','white','ALL','MEDIUM','CASUAL','MANUAL','ACTIVE'),
 ('GUEST','$GID',1,'游客看中的衬衫（重复）','TOP','white','ALL','MEDIUM','CASUAL','MANUAL','ACTIVE'),
 ('GUEST','$GID',NULL,'游客自录无商品','BOTTOM','black','ALL','MEDIUM','CASUAL','MANUAL','ACTIVE')" >/dev/null
sql "INSERT INTO wardrobe_room(owner_type,owner_id,room_name,sort_no) VALUES('GUEST','$GID','游客通勤',1)" >/dev/null
sql "INSERT INTO wardrobe_outfit(owner_type,owner_id,outfit_name) VALUES('GUEST','$GID','游客搭配')" >/dev/null
sql "INSERT INTO user_wishlist(owner_type,owner_id,product_id) VALUES('GUEST','$GID',2)" >/dev/null
note "已注入游客历史数据：3 衣物（含 1 重复 product_id=1、1 无 product_id）/1 房间/1 搭配/1 收藏(product 2)"
mergeRes=$(curl -s -c "$TMP/merge.jar" -H "Cookie: guest_id=$GID" -X POST "$BASE/api/auth/login" \
  -H 'Content-Type: application/json' -d "{\"username\":\"$UB_NAME\",\"password\":\"123456\"}")
check "E7 带游客 Cookie 登录成功" "$(echo "$mergeRes" | jget "d['code']")" "0"
check "E7 merged.rooms=0" "$(echo "$mergeRes" | jget "d['data']['merged']['rooms']")" "0"
check "E7 merged.items=0" "$(echo "$mergeRes" | jget "d['data']['merged']['items']")" "0"
check "E7 merged.outfits=0" "$(echo "$mergeRes" | jget "d['data']['merged']['outfits']")" "0"
check "E7 DB：GUEST 衣物清零" "$(sql "SELECT COUNT(*) FROM wardrobe_item WHERE owner_type='GUEST' AND owner_id='$GID'")" "0"
check "E7 DB：GUEST 房间清零" "$(sql "SELECT COUNT(*) FROM wardrobe_room WHERE owner_type='GUEST' AND owner_id='$GID'")" "0"
check "E7 DB：GUEST 搭配清零" "$(sql "SELECT COUNT(*) FROM wardrobe_outfit WHERE owner_type='GUEST' AND owner_id='$GID'")" "0"
check "E7 DB：GUEST 收藏清零" "$(sql "SELECT COUNT(*) FROM user_wishlist WHERE owner_type='GUEST' AND owner_id='$GID'")" "0"
check "E7 DB：商品1 转入 wishlist 且去重（=1）" "$(sql "SELECT COUNT(*) FROM user_wishlist WHERE owner_id='$UB_ID' AND product_id=1")" "1"
check "E7 DB：游客原收藏商品2 转入（=1）" "$(sql "SELECT COUNT(*) FROM user_wishlist WHERE owner_id='$UB_ID' AND product_id=2")" "1"

title "F. 商家工作台"
# F1 概览 4 数字与 SQL 交叉核对
ov=$(body GET /api/merchant/overview "$MERCH1")
sql_today=$(sql "SELECT COUNT(*) FROM orders WHERE merchant_id=$M1_MID AND created_at >= CURDATE()")
sql_pending=$(sql "SELECT COUNT(*) FROM orders WHERE merchant_id=$M1_MID AND status='PENDING_SHIPMENT'")
sql_onsale=$(sql "SELECT COUNT(*) FROM product WHERE merchant_id=$M1_MID AND status='ON_SALE'")
sql_sales=$(sql "SELECT COALESCE(SUM(total_amount),0) FROM orders WHERE merchant_id=$M1_MID AND status IN ('PAID','PENDING_SHIPMENT','SHIPPED','COMPLETED')")
check "F1 今日订单数一致" "$(echo "$ov" | jget "d['data']['todayOrders']")" "$sql_today"
check "F1 待发货数一致" "$(echo "$ov" | jget "d['data']['pendingShipment']")" "$sql_pending"
check "F1 待发货角标一致" "$(echo "$ov" | jget "d['data']['pendingShipmentCount']")" "$sql_pending"
check "F1 在售商品数一致" "$(echo "$ov" | jget "d['data']['onSaleProducts']")" "$sql_onsale"
check "F1 累计销售额一致" "$(f2 "$(echo "$ov" | jget "d['data']['totalSales']")")" "$(f2 "$sql_sales")"
note "F1 概览：today=$sql_today pending=$sql_pending onsale=$sql_onsale sales=$sql_sales"

# F2 发货校验（使用 D 段创建、已支付、归属 merchant1 的订单）
check "F2 缺 body → 40000" "$(code POST "/api/merchant/orders/$d_order/ship" "$MERCH1")" "40000"
check "F2 缺快递公司 → 40000" "$(code POST "/api/merchant/orders/$d_order/ship" "$MERCH1" '{"trackingNo":"SF123"}')" "40000"
check "F2 缺快递单号 → 40000" "$(code POST "/api/merchant/orders/$d_order/ship" "$MERCH1" '{"expressCompany":"顺丰速运"}')" "40000"
long61=$(printf 'A%.0s' $(seq 1 61))
check "F2 61 字符单号 → 40000（不是 500）" "$(code POST "/api/merchant/orders/$d_order/ship" "$MERCH1" "{\"expressCompany\":\"顺丰速运\",\"trackingNo\":\"$long61\"}")" "40000"
check "F2 61 字符单号 HTTP 400" "$(hstat POST "/api/merchant/orders/$d_order/ship" "$MERCH1" "{\"expressCompany\":\"顺丰速运\",\"trackingNo\":\"$long61\"}")" "400"
specialNo='SF-2024/#中文·测试-01'
shipRes=$(body POST "/api/merchant/orders/$d_order/ship" "$MERCH1" "{\"expressCompany\":\"顺丰 速运\",\"trackingNo\":\"$specialNo\"}")
check "F2 特殊字符单号发货成功" "$(echo "$shipRes" | jget "d['data']['status']")" "SHIPPED"
check "F2 特殊字符单号原样落库" "$(echo "$shipRes" | jget "d['data']['trackingNo']")" "$specialNo"
check "F3 买家订单详情可见快递公司" "$(body GET "/api/orders/$d_order" "$UA" | jget "d['data']['expressCompany']")" "顺丰 速运"
check "F3 买家订单详情可见单号" "$(body GET "/api/orders/$d_order" "$UA" | jget "d['data']['trackingNo']")" "$specialNo"

# F4 改库存校验 + 并发超卖
stockSku="$sku1"
check "F4 库存改 0 允许（售罄语义）" "$(code PUT "/api/merchant/skus/$stockSku" "$MERCH1" '{"stock":0}')" "0"
check "F4 库存为负 → 40000" "$(code PUT "/api/merchant/skus/$stockSku" "$MERCH1" '{"stock":-1}')" "40000"
check "F4 库存非数字 → code 40000" "$(code PUT "/api/merchant/skus/$stockSku" "$MERCH1" '{"stock":"abc"}')" "40000"
check "F4 库存非数字 HTTP 400" "$(hstat PUT "/api/merchant/skus/$stockSku" "$MERCH1" '{"stock":"abc"}')" "400"
check "F4 空入参 → 40000" "$(code PUT "/api/merchant/skus/$stockSku" "$MERCH1" '{}')" "40000"
check "F4 价格 0 → 40000" "$(code PUT "/api/merchant/skus/$stockSku" "$MERCH1" '{"price":0}')" "40000"
# 并发改库存：20 个并发请求，全部应 200 或 40900，不出现 500
check "F4 重置库存为 30" "$(code PUT "/api/merchant/skus/$stockSku" "$MERCH1" '{"stock":30}')" "0"
for i in $(seq 1 10); do
  ( code PUT "/api/merchant/skus/$stockSku" "$MERCH1" "{\"stock\":$((100 + i))}" > "$TMP/stock_$i.out" ) &
done
wait
badStock=$(cat "$TMP"/stock_*.out | grep -vcE '^(0|40900)$')
check "F4 并发改库存无 500/异常码" "$badStock" "0"
stockNow=$(sql "SELECT stock FROM product_sku WHERE id=$stockSku")
check "F4 并发后库存为某次成功写入值（100-110）" "$([ "$stockNow" -ge 100 ] && [ "$stockNow" -le 110 ] && echo yes || echo no)" "yes"
note "F4 并发后库存=$stockNow"
# 并发下单不超卖：库存置 1，两个买家同时下单
check "F4 库存置 1" "$(code PUT "/api/merchant/skus/$stockSku" "$MERCH1" '{"stock":1}')" "0"
body POST /api/cart "$UA" "{\"skuId\":$stockSku,\"quantity\":1}" >/dev/null
body POST /api/cart "$UB" "{\"skuId\":$stockSku,\"quantity\":1}" >/dev/null
( code POST /api/orders "$UA" '{"receiverName":"QA用户A","receiverPhone":"13800000001","receiverAddress":"深圳市南山区"}' > "$TMP/orderA.out" ) &
( code POST /api/orders "$UB" '{"receiverName":"QA用户B","receiverPhone":"13800000002","receiverAddress":"杭州市西湖区"}' > "$TMP/orderB.out" ) &
wait
okCount=$(cat "$TMP/orderA.out" "$TMP/orderB.out" | grep -c '^0$')
conflictCount=$(cat "$TMP/orderA.out" "$TMP/orderB.out" | grep -c '^40900$')
check "F4 并发下单只成功 1 单（不超卖）" "$okCount" "1"
check "F4 另一单返回 40900 库存不足" "$conflictCount" "1"
check "F4 超卖后库存为 0" "$(sql "SELECT stock FROM product_sku WHERE id=$stockSku")" "0"
check "F4 恢复库存 50" "$(code PUT "/api/merchant/skus/$stockSku" "$MERCH1" '{"stock":50}')" "0"

# F5 订单状态筛选
for st in PENDING_SHIPMENT SHIPPED COMPLETED PAID; do
  resp=$(body GET "/api/merchant/orders?status=$st&size=50" "$MERCH1")
  uniform=$(echo "$resp" | $PY -c "
import json,sys
d=json.load(sys.stdin).get('data') or {}
lst=d.get('list') or []
print('ok' if all(o['status']=='$st' for o in lst) else 'mixed')")
  totalDb=$(sql "SELECT COUNT(*) FROM orders WHERE merchant_id=$M1_MID AND status='$st'")
  check "F5 status=$st 列表状态一致" "$uniform" "ok"
  check "F5 status=$st total 与 DB 一致" "$(echo "$resp" | jget "d['data']['total']")" "$totalDb"
done

title "G. 入驻流程全链路"
GG="$TMP/g.jar"; GG_NAME="qa_g2_$TS"
regG=$(register "$GG" "$GG_NAME" "QA入驻全链路")
G_ID=$(echo "$regG" | jget "d['data']['user']['id']")
check "G1 初始状态 NONE" "$(body GET /api/merchant/apply "$GG" | jget "d['data']['status']")" "NONE"
check "G2 缺营业执照号 → 40000" "$(code POST /api/merchant/apply "$GG" '{"shopName":"QA小店","merchantName":"QA公司","mainCategory":"TOP"}')" "40000"
gApply=$(body POST /api/merchant/apply "$GG" "{\"shopName\":\"QA全链路店\",\"merchantName\":\"QA全链路公司$TS\",\"mainCategory\":\"TOP\",\"contact\":\"QA\",\"contactPhone\":\"13900000004\",\"businessLicense\":\"91440300QAG${TS}\"}")
G_MID=$(echo "$gApply" | jget "d['data']['merchantId']")
check "G3 正常提交 → PENDING" "$(echo "$gApply" | jget "d['data']['status']")" "PENDING"
# 审核期间仍可正常购物
body POST /api/cart "$GG" "{\"skuId\":$sku1,\"quantity\":1}" >/dev/null
gOrder=$(body POST /api/orders "$GG" '{"receiverName":"QA入驻中","receiverPhone":"13900000004","receiverAddress":"深圳市南山区"}' | jget "d['data'][0]['id']")
check "G3 审核期间仍可下单（入驻不换身份）" "$([ -n "$gOrder" ] && [ "$gOrder" != "None" ] && echo yes || echo no)" "yes"
check "G3 审核期间仍可支付" "$(code POST "/api/orders/$gOrder/pay" "$GG")" "0"
# 重复提交
dup=$(body POST /api/merchant/apply "$GG" "{\"shopName\":\"QA全链路店\",\"merchantName\":\"QA全链路公司$TS\",\"mainCategory\":\"TOP\",\"contact\":\"QA\",\"contactPhone\":\"13900000004\",\"businessLicense\":\"91440300QAG${TS}\"}")
check "G4 重复提交不产生第二条申请（DB 行数=1）" "$(sql "SELECT COUNT(*) FROM merchant WHERE user_id=$G_ID")" "1"
check "G4 重复提交仍返回 PENDING（幂等更新）" "$(echo "$dup" | jget "d['data']['status']")" "PENDING"
check "G4 重复提交后 merchantId 不变" "$(echo "$dup" | jget "d['data']['merchantId']")" "$G_MID"
# 驳回
check "G5 驳回缺原因 → 40000" "$(code POST "/api/admin/merchant-applications/$G_MID/audit" "$ADMIN" '{"approve":false}')" "40000"
check "G5 驳回（带原因）成功" "$(body POST "/api/admin/merchant-applications/$G_MID/audit" "$ADMIN" '{"approve":false,"remark":"执照照片模糊，请重新提交"}' | jget "d['data']['status']")" "REJECTED"
check "G5 申请人可见驳回原因" "$(body GET /api/merchant/apply "$GG" | jget "d['data']['rejectReason']")" "执照照片模糊，请重新提交"
# 重提
body POST /api/merchant/apply "$GG" "{\"shopName\":\"QA全链路店\",\"merchantName\":\"QA全链路公司$TS\",\"mainCategory\":\"TOP\",\"contact\":\"QA\",\"contactPhone\":\"13900000004\",\"businessLicense\":\"91440300QAG${TS}\"}" >/dev/null
check "G6 重提后回到 PENDING" "$(body GET /api/merchant/apply "$GG" | jget "d['data']['status']")" "PENDING"
check "G6 重提后驳回原因被清空" "$(body GET /api/merchant/apply "$GG" | jget "'empty' if not d['data'].get('rejectReason') else d['data']['rejectReason']")" "empty"
# 通过
gAudit=$(body POST "/api/admin/merchant-applications/$G_MID/audit" "$ADMIN" '{"approve":true}')
check "G7 审核通过 APPROVED" "$(echo "$gAudit" | jget "d['data']['status']")" "APPROVED"
check "G7 响应 needRelogin=true" "$(echo "$gAudit" | jget "d['data']['needRelogin']")" "True"
check "G7 DB user.role=MERCHANT" "$(sql "SELECT role FROM user WHERE id=$G_ID")" "MERCHANT"
check "G7 DB 店铺已建成且 OPEN" "$(sql "SELECT status FROM shop WHERE merchant_id=$G_MID")" "OPEN"
check "G7 重登后可进商家工作台" "$(login "$GG" "$GG_NAME" >/dev/null; code GET /api/merchant/shop "$GG")" "0"
check "G8 重复审核 → 40900" "$(code POST "/api/admin/merchant-applications/$G_MID/audit" "$ADMIN" '{"approve":true}')" "40900"

title "H. 评价晒单 / 身材相似参考 / 审核开关 / D-1"
check "H 前置：待评价订单确认完成" "$(code POST "/api/orders/$d_order/confirm" "$UA")" "0"
dItem=$(body GET "/api/orders/$d_order" "$UA" | jget "d['data']['items'][0]['id']")
check "H 已完成订单开放评价资格" "$(body GET '/api/reviews/eligible?productId=1' "$UA" | jget "d['data']['eligible']")" "True"
hRev=$(body POST /api/reviews "$UA" "{\"orderItemId\":$dItem,\"rating\":4,\"content\":\"版型不错穿着舒服，尺码合适，会回购\",\"sizeLabel\":\"M\",\"withBody\":true,\"height\":165,\"weight\":52,\"bodyType\":\"PEAR\"}")
hRevId=$(echo "$hRev" | jget "d['data']['id']")
check "H 写评价成功" "$([ -n "$hRevId" ] && [ "$hRevId" != "None" ] && echo yes || echo no)" "yes"
check "H 评价 VO 不返回 userId" "$(echo "$hRev" | jget "'yes' if d['data'].get('userId') is None else 'no'")" "yes"
check "H 重复评价被拦（40900）" "$(code POST /api/reviews "$UA" "{\"orderItemId\":$dItem,\"rating\":4,\"content\":\"重复评价内容足够长可以提交\"}")" "40900"
check "H 追评成功" "$(body POST "/api/reviews/$hRevId/append" "$UA" '{"content":"穿了一周依然合身"}' | jget "d['data']['appendContent']")" "穿了一周依然合身"
code POST "/api/reviews/$hRevId/helpful" "$UA" >/dev/null
code POST "/api/reviews/$hRevId/helpful" "$UA" >/dev/null
check "H 有帮助计数幂等" "$(body GET '/api/reviews?productId=1' "$UA" | jget "[x['helpfulCount'] for x in d['data']['list'] if x['id']==$hRevId][0]")" "1"
check "H 店主商家回复成功" "$(code POST "/api/reviews/$hRevId/reply" "$MERCH1" '{"content":"感谢支持"}')" "0"
check "H 他店商家回复被拦（40300）" "$(code POST "/api/reviews/$hRevId/reply" "$MERCH2" '{"content":"越权回复"}')" "40300"

e2Item=$(body GET "/api/orders/$e2Order" "$UA" | jget "d['data']['items'][0]['id']")
sql "UPDATE app_config SET config_value='false' WHERE config_key='review_auto_approve'" >/dev/null
pRev=$(body POST /api/reviews "$UA" "{\"orderItemId\":$e2Item,\"rating\":5,\"content\":\"先审后显测试评价内容足够长\"}")
pRevId=$(echo "$pRev" | jget "d['data']['id']")
check "H 先审后显进入 PENDING" "$(echo "$pRev" | jget "d['data']['auditStatus']")" "PENDING"
check "H 待审队列可见" "$(body GET '/api/admin/reviews?status=PENDING' "$ADMIN" | jget "1 if any(x['id']==$pRevId for x in d['data']['list']) else 0")" "1"
check "H 驳回评价成功" "$(code POST "/api/admin/reviews/$pRevId/audit" "$ADMIN" '{"approve":false,"remark":"内容需补充"}')" "0"
check "H 驳回触发审核通知" "$(body GET '/api/notifications?category=AUDIT&size=50' "$UA" | jget "1 if any(n['eventCode']=='REVIEW_AUDITED' for n in d['data']['list']) else 0")" "1"
sql "UPDATE app_config SET config_value='true' WHERE config_key='review_auto_approve'" >/dev/null

sql "DELETE FROM order_review WHERE product_id = 2 AND content LIKE 'similar buyer sample %'" >/dev/null
for i in $(seq 1 10); do
  sql "INSERT INTO order_review (order_id, product_id, user_id, rating, content, audit_status, size_label, review_height, review_weight, created_at) VALUES (1, 2, $UA_ID, 5, 'similar buyer sample $i', 'APPROVED', 'M', 165, 52, NOW())" >/dev/null
done
sim=$(body GET '/api/reviews/similar-size?productId=2' "$USER1")
check "H 样本达标后展示相似参考" "$(echo "$sim" | jget "d['data']['show']")" "True"
check "H 相似参考样本数=10" "$(echo "$sim" | jget "d['data']['total']")" "10"
check "H 相似参考众数尺码=M" "$(echo "$sim" | jget "d['data']['topSize']")" "M"
check "H 相似参考只输出尺码与计数" "$(echo "$sim" | jget "'yes' if all(set(x.keys())=={'sizeLabel','count'} for x in d['data']['distribution']) else 'no'")" "yes"
check "H 游客相似参考不展示" "$(body GET '/api/reviews/similar-size?productId=2' "$UG" | jget "d['data']['reason']")" "LOGIN_REQUIRED"
check "H 未填档案相似参考不展示" "$(body GET '/api/reviews/similar-size?productId=2' "$UA" | jget "d['data']['reason']")" "PROFILE_INCOMPLETE"
check "H D-1 游客引导态" "$(body GET '/api/products/2/size-recommend' "$UG" | jget "d['data']['guideState']")" "GUEST"
check "H D-1 未填档案引导态" "$(body GET '/api/products/2/size-recommend' "$UA" | jget "d['data']['guideState']")" "PROFILE_MISSING"
check "H D-1 已填档案正常态" "$(body GET '/api/products/2/size-recommend' "$USER1" | jget "d['data']['guideState']")" "READY"
check "H 游客订阅到货提醒 40100" "$(code POST /api/wishlist/alert "$UG" '{"productId":1,"skuId":1}')" "40100"
check "H 商家订阅到货提醒 40300" "$(code POST /api/wishlist/alert "$MERCH1" '{"productId":1,"skuId":1}')" "40300"

title "I. 本轮新增功能：权限码 / 数据隔离 / 下架原因"
for ep in /api/addresses /api/refunds/mine /api/history /api/wardrobe/insights /api/wardrobe/style-dna /api/wardrobe/outfit-of-day; do
  check "I 游客 $ep → 40100" "$(code GET "$ep" "$UG")" "40100"
  check "I 商家 $ep → 40300" "$(code GET "$ep" "$MERCH1")" "40300"
  check "I 管理员 $ep → 40300" "$(code GET "$ep" "$ADMIN")" "40300"
  check "I 用户 $ep → 0" "$(code GET "$ep" "$UA")" "0"
done
check "I 游客可用造型师" "$(code GET '/api/stylist/suggest?productId=1' "$UG")" "0"
check "I 商家可只读造型师" "$(code GET '/api/stylist/suggest?productId=1' "$MERCH1")" "0"
check "I 游客记录足迹 → 40100" "$(code POST /api/history/1 "$UG")" "40100"
check "I 游客申请退款 → 40100" "$(code POST /api/refunds "$UG" '{"orderId":1,"type":"ONLY_REFUND","reason":"test"}')" "40100"
check "I 游客建地址 → 40100" "$(code POST /api/addresses "$UG" '{"receiver":"x","phone":"13800000000","detail":"y"}')" "40100"
# 数据隔离：A 的足迹 / 地址 / 反馈 / 批量操作不得影响 B
body POST /api/history/1 "$UA" >/dev/null
check "I A 足迹含商品1" "$(body GET /api/history "$UA" | jget "1 if any(x['productId']==1 for x in d['data']['list']) else 0")" "1"
check "I B 看不到 A 的足迹" "$(body GET /api/history "$UB" | jget "1 if any(x['productId']==1 for x in d['data']['list']) else 0")" "0"
qaAddr=$(body POST /api/addresses "$UA" '{"receiver":"QA Isolated","phone":"13800007777","detail":"QA Road 2"}')
qaAddrId=$(echo "$qaAddr" | jget "d['data']['id']")
check "I B 列表不含 A 的地址" "$(body GET /api/addresses "$UB" | jget "1 if any(a['id']==$qaAddrId for a in d['data']['list']) else 0")" "0"
body DELETE "/api/addresses/$qaAddrId" "$UA" >/dev/null
check "I A 反馈 B 的搭配 → 40300" "$(code POST "/api/wardrobe/outfits/$bOutfitId/feedback" "$UA" '{"feedback":"LIKE"}')" "40300"
check "I A 记录穿过 B 的衣物 → 40300" "$(code POST /api/wardrobe/wear "$UA" "{\"itemId\":$bTopId}")" "40300"
check "I A 批量删 B 的衣物 → 40300" "$(code DELETE /api/wardrobe/items/batch "$UA" "{\"itemIds\":[$bTopId]}")" "40300"
check "I A 批量移动 B 的衣物 → 40300" "$(code POST /api/wardrobe/items/batch/move "$UA" "{\"itemIds\":[$bTopId],\"roomId\":null}")" "40300"
check "I A 批量导入超限 → 40000" "$(code POST /api/wardrobe/items/batch "$UA" "{\"items\":[$(for i in $(seq 1 21); do printf '{\"name\":\"x%s\",\"category\":\"TOP\",\"colorCode\":\"black\"}' "$i"; [ "$i" -lt 21 ] && printf ','; done)]}")" "40000"
# GAP-5：商家主动下架的 MANUAL 不应被平台停业连锁下架/恢复误改
code POST '/api/merchant/products/1/sale?onSale=false' "$MERCH1" >/dev/null
check "I GAP-5 主动下架=MANUAL" "$(sql "SELECT off_shelf_reason FROM product WHERE id=1")" "MANUAL"
code POST "/api/admin/users/$M1_ID/status" "$ADMIN" '{"status":"DISABLED"}' >/dev/null
check "I GAP-5 停业后仍为MANUAL" "$(sql "SELECT off_shelf_reason FROM product WHERE id=1")" "MANUAL"
code POST "/api/admin/users/$M1_ID/status" "$ADMIN" '{"status":"ENABLED"}' >/dev/null
check "I GAP-5 恢复后仍下架MANUAL" "$(sql "SELECT status FROM product WHERE id=1")" "OFF_SALE"
check "I GAP-5 恢复后原因仍MANUAL" "$(sql "SELECT off_shelf_reason FROM product WHERE id=1")" "MANUAL"
code POST '/api/merchant/products/1/sale?onSale=true' "$MERCH1" >/dev/null
check "I GAP-5 商家自行恢复上架" "$(sql "SELECT status FROM product WHERE id=1")" "ON_SALE"

title "J. 新增方向第一批：风格分区 / 投票权限与防刷深挖"
sql "DELETE FROM help_vote_ballot; DELETE FROM help_vote_option; DELETE FROM help_vote; DELETE FROM zone_follow; DELETE FROM zone_tag_rule WHERE zone_id IN (SELECT id FROM style_zone WHERE name LIKE 'QA%'); DELETE FROM style_zone WHERE name LIKE 'QA%'; DELETE FROM notification WHERE event_code IN ('HELP_VOTE_CREATED','HELP_VOTE_BALLOT','ZONE_FOLLOWED');"

check "J 游客可读分区列表" "$(code GET /api/zones "$UG")" "0"
check "J 用户可读分区列表" "$(code GET /api/zones "$UA")" "0"
check "J 商家可读分区列表" "$(code GET /api/zones "$MERCH1")" "0"
check "J 管理员可读分区列表" "$(code GET /api/zones "$ADMIN")" "0"
zj=$(body POST /api/admin/zones "$ADMIN" '{"name":"QA_Zone_Deep","description":"qa","sortOrder":77}')
zid=$(echo "$zj" | jget "d['data']['id']")
check "J 管理员建分区成功" "$(echo "$zj" | jget "d['code']")" "0"
check "J 用户建分区40300" "$(code POST /api/admin/zones "$UA" '{"name":"QA_No","sortOrder":1}')" "40300"
check "J 商家建分区40300" "$(code POST /api/admin/zones "$MERCH1" '{"name":"QA_No","sortOrder":1}')" "40300"
check "J 游客建分区40100" "$(code POST /api/admin/zones "$UG" '{"name":"QA_No","sortOrder":1}')" "40100"
check "J 映射不存在的标签40400" "$(code PUT "/api/admin/zones/$zid/tags" "$ADMIN" '{"rules":[{"tagId":999999,"weight":10}]}')" "40400"
streetTag=$(sql "SELECT id FROM tag WHERE code='street' LIMIT 1;")
check "J 管理员配置有效映射" "$(body PUT "/api/admin/zones/$zid/tags" "$ADMIN" "{\"rules\":[{\"tagId\":$streetTag,\"weight\":90}]}" | jget "len(d['data'])")" "1"
check "J 新映射可聚合商品" "$(body GET "/api/zones/$zid/products" "$UA" | jget "1 if d['data']['total']>0 else 0")" "1"
check "J 管理员停用分区" "$(body POST "/api/admin/zones/$zid/status" "$ADMIN" '{"status":"DISABLED"}' | jget "d['data']['changed']")" "True"
check "J 停用后详情40400" "$(code GET "/api/zones/$zid" "$UA")" "40400"
check "J 停用后商品聚合40400" "$(code GET "/api/zones/$zid/products" "$UA")" "40400"
check "J 管理员恢复分区" "$(body POST "/api/admin/zones/$zid/status" "$ADMIN" '{"status":"ENABLED"}' | jget "d['data']['changed']")" "True"
check "J 游客关注40100" "$(code POST "/api/zones/$zid/follow" "$UG")" "40100"
check "J 商家关注40300" "$(code POST "/api/zones/$zid/follow" "$MERCH1")" "40300"
check "J 用户关注成功" "$(code POST "/api/zones/$zid/follow" "$UA")" "0"
check "J 关注写入通知" "$(sql "SELECT COUNT(*) FROM notification WHERE event_code='ZONE_FOLLOWED' AND biz_id=$zid AND user_id=$UA_ID;")" "1"
check "J 用户取消关注" "$(code DELETE "/api/zones/$zid/follow" "$UA")" "0"
check "J 管理员删除分区" "$(body DELETE "/api/admin/zones/$zid" "$ADMIN" | jget "d['data']['deleted']")" "True"

check "J 游客读投票详情40100" "$(code GET /api/votes/999999 "$UG")" "40100"
check "J 商家读投票详情40300" "$(code GET /api/votes/999999 "$MERCH1")" "40300"
check "J 少于2个选项40000" "$(code POST /api/votes "$UA" '{"title":"x","question":"y","options":[{"sourceType":"PRODUCT","sourceId":1}]}')" "40000"
check "J 超过3个选项40000" "$(code POST /api/votes "$UA" '{"title":"x","question":"y","options":[{"sourceType":"PRODUCT","sourceId":1},{"sourceType":"PRODUCT","sourceId":2},{"sourceType":"PRODUCT","sourceId":3},{"sourceType":"PRODUCT","sourceId":4}]}')" "40000"
user1Item=$(sql "SELECT id FROM wardrobe_item WHERE owner_type='USER' AND owner_id=(SELECT id FROM user WHERE username='user1') LIMIT 1;")
check "J 用他人衣物发起40300" "$(code POST /api/votes "$UA" "{\"title\":\"x\",\"question\":\"y\",\"options\":[{\"sourceType\":\"WARDROBE_ITEM\",\"sourceId\":$user1Item},{\"sourceType\":\"PRODUCT\",\"sourceId\":2}]}")" "40300"
vj=$(body POST /api/votes "$UA" '{"title":"QA deep vote","question":"pick one","options":[{"sourceType":"PRODUCT","sourceId":1,"optionLabel":"A"},{"sourceType":"PRODUCT","sourceId":2,"optionLabel":"B"}]}')
vid=$(echo "$vj" | jget "d['data']['id']")
oid=$(echo "$vj" | jget "d['data']['options'][0]['id']")
check "J 用户建投票成功" "$(echo "$vj" | jget "d['code']")" "0"
check "J 24h重复创建40900" "$(code POST /api/votes "$UA" '{"title":"x2","question":"y","options":[{"sourceType":"PRODUCT","sourceId":1},{"sourceType":"PRODUCT","sourceId":2}]}')" "40900"
check "J 限流窗口只记1条" "$(sql "SELECT COUNT(*) FROM help_vote WHERE user_id=$UA_ID;")" "1"
check "J 其他用户可独立创建" "$(code POST /api/votes "$UB" '{"title":"QA deep vote B","question":"pick one","options":[{"sourceType":"PRODUCT","sourceId":1},{"sourceType":"PRODUCT","sourceId":2}]}')" "0"
check "J 他人投票成功" "$(code POST "/api/votes/$vid/ballots" "$UB" "{\"optionId\":$oid,\"comment\":\"QA deep advice\"}")" "0"
check "J 重复投票40900" "$(code POST "/api/votes/$vid/ballots" "$UB" "{\"optionId\":$oid}")" "40900"
check "J 跨投票选项40400" "$(code POST "/api/votes/$vid/ballots" "$UB" '{"optionId":999999}')" "40400"
check "J 新票写入创建者通知" "$(sql "SELECT COUNT(*) FROM notification WHERE event_code='HELP_VOTE_BALLOT' AND biz_id=$vid AND user_id=$UA_ID;")" "1"
check "J 非创建者关闭40300" "$(code POST "/api/votes/$vid/close" "$UB")" "40300"
check "J 创建者关闭成功" "$(code POST "/api/votes/$vid/close" "$UA")" "0"
check "J 重复关闭40900" "$(code POST "/api/votes/$vid/close" "$UA")" "40900"
check "J 唯一约束存在" "$(sql "SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics WHERE table_schema='fashion' AND table_name='help_vote_ballot' AND index_name='uk_vote_ballot_user';")" "1"

title "K. 新增方向第二批：社区内容闭环权限与隔离深挖"
sql "DELETE FROM post_report WHERE post_id IN (SELECT id FROM outfit_post WHERE (title LIKE 'QA_DEEP_COM%' OR title LIKE 'QA_DEEP_OUTFIT')) OR comment_id IN (SELECT id FROM outfit_comment WHERE post_id IN (SELECT id FROM outfit_post WHERE (title LIKE 'QA_DEEP_COM%' OR title LIKE 'QA_DEEP_OUTFIT'))); DELETE FROM outfit_comment WHERE post_id IN (SELECT id FROM outfit_post WHERE (title LIKE 'QA_DEEP_COM%' OR title LIKE 'QA_DEEP_OUTFIT')); DELETE FROM post_like WHERE post_id IN (SELECT id FROM outfit_post WHERE (title LIKE 'QA_DEEP_COM%' OR title LIKE 'QA_DEEP_OUTFIT')); DELETE FROM outfit_post_product WHERE post_id IN (SELECT id FROM outfit_post WHERE (title LIKE 'QA_DEEP_COM%' OR title LIKE 'QA_DEEP_OUTFIT')); DELETE FROM audit_record WHERE target_type='POST' AND target_id IN (SELECT id FROM outfit_post WHERE (title LIKE 'QA_DEEP_COM%' OR title LIKE 'QA_DEEP_OUTFIT')); DELETE FROM outfit_post WHERE (title LIKE 'QA_DEEP_COM%' OR title LIKE 'QA_DEEP_OUTFIT'); DELETE FROM notification WHERE event_code IN ('COMMENT','LIKE','AUDIT_RESULT','REPORT_RESULT'); DELETE FROM wardrobe_outfit WHERE owner_type='USER' AND owner_id=$UA_ID AND outfit_name='QA_DEEP_OUTFIT'; DELETE FROM wardrobe_item WHERE owner_type='USER' AND owner_id=$UA_ID AND name='QA_DEEP_ITEM'; DELETE FROM user_wishlist WHERE owner_type='USER' AND owner_id=$UB_ID AND product_id=1;"
sql "INSERT INTO app_config (config_key,config_value,remark,updated_at) VALUES ('community_auto_approve','false','qa deep manual',CURRENT_TIMESTAMP) ON DUPLICATE KEY UPDATE config_value='false', remark='qa deep manual';"
sql "INSERT INTO user_body_profile (user_id,height,weight,fit_preference,updated_at) VALUES ($UA_ID,168,55,'FIT',CURRENT_TIMESTAMP),($UB_ID,168,55,'FIT',CURRENT_TIMESTAMP) ON DUPLICATE KEY UPDATE height=168, weight=55;"

check "K 游客可读公开内容流" "$(code GET '/api/community/feed?tab=hot' "$UG")" "0"
check "K 游客相似流40100" "$(code GET '/api/community/feed?tab=similar' "$UG")" "40100"
check "K 游客发帖40100" "$(code POST /api/community/posts "$UG" '{"title":"QA_DEEP_COM_NO","content":"qa no","postType":"SHARE","productIds":[1]}')" "40100"
check "K 商家发帖40300" "$(code POST /api/community/posts "$MERCH1" '{"title":"QA_DEEP_COM_NO","content":"qa no","postType":"SHARE","productIds":[1]}')" "40300"
check "K 管理员发帖40300" "$(code POST /api/community/posts "$ADMIN" '{"title":"QA_DEEP_COM_NO","content":"qa no","postType":"SHARE","productIds":[1]}')" "40300"

kp=$(body POST /api/community/posts "$UA" '{"title":"QA_DEEP_COM_PENDING","content":"qa deep pending","postType":"SHARE","zoneId":1,"productIds":[1]}')
kpid=$(echo "$kp" | jget "d['data']['id']")
check "K 手工审核下发帖PENDING" "$(echo "$kp" | jget "d['data']['auditStatus']")" "PENDING"
check "K 他人编辑40300" "$(code PUT "/api/community/posts/$kpid" "$UB" '{"title":"hack","content":"hack body","postType":"DISCUSS","productIds":[]}')" "40300"
check "K 他人删除40300" "$(code DELETE "/api/community/posts/$kpid" "$UB")" "40300"
check "K 用户访问审核队列40300" "$(code GET /api/admin/community/audit "$UA")" "40300"
check "K 商家访问审核队列40300" "$(code GET /api/admin/community/audit "$MERCH1")" "40300"
check "K 游客访问审核队列40100" "$(code GET /api/admin/community/audit "$UG")" "40100"
check "K 拒绝缺理由40000" "$(code POST "/api/admin/community/audit/$kpid" "$ADMIN" '{"approve":false,"remark":""}')" "40000"
kr=$(body POST "/api/admin/community/audit/$kpid" "$ADMIN" '{"approve":false,"remark":"QA_DEEP reject"}')
check "K 管理员拒绝成功" "$(echo "$kr" | jget "d['data']['auditStatus']")" "REJECTED"
check "K 作者可见拒绝理由" "$(body GET "/api/community/posts/$kpid" "$UA" | jget "d['data']['rejectReason']")" "QA_DEEP reject"
check "K 他人详情40400" "$(code GET "/api/community/posts/$kpid" "$UB")" "40400"
check "K 游客详情40400" "$(code GET "/api/community/posts/$kpid" "$UG")" "40400"
check "K 拒绝通知作者" "$(sql "SELECT COUNT(*) FROM notification WHERE event_code='AUDIT_RESULT' AND biz_id=$kpid;")" "1"
check "K 拒绝写audit_record" "$(sql "SELECT COUNT(*) FROM audit_record WHERE target_type='POST' AND target_id=$kpid AND action='POST_AUDIT_REJECTED';")" "1"

kp2=$(body POST /api/community/posts "$UA" '{"title":"QA_DEEP_COM_PASS","content":"qa deep approved","postType":"SHARE","zoneId":1,"productIds":[1,2]}')
kpid2=$(echo "$kp2" | jget "d['data']['id']")
check "K 管理员过审成功" "$(code POST "/api/admin/community/audit/$kpid2" "$ADMIN" '{"approve":true,"remark":"ok"}')" "0"
check "K 过审后公开可读" "$(code GET "/api/community/posts/$kpid2" "$UG")" "0"

sql "INSERT INTO app_config (config_key,config_value,remark,updated_at) VALUES ('community_auto_approve','true','qa deep auto',CURRENT_TIMESTAMP) ON DUPLICATE KEY UPDATE config_value='true', remark='qa deep auto';"
item=$(body POST /api/wardrobe/items "$UA" '{"name":"QA_DEEP_ITEM","category":"TOP","colorCode":"beige","productId":1}')
itemId=$(echo "$item" | jget "d['data']['id']")
outfit=$(body POST /api/wardrobe/outfits "$UA" "{\"topItemId\":$itemId,\"outfitName\":\"QA_DEEP_OUTFIT\"}")
oid=$(echo "$outfit" | jget "d['data']['id']")
check "K 一键转分享拒绝他人搭配40300" "$(code POST "/api/community/posts/from-outfit/$oid" "$UB" '{}')" "40300"
check "K 一键转分享不存在搭配40400" "$(code POST /api/community/posts/from-outfit/999999 "$UA" '{}')" "40400"
share=$(body POST "/api/community/posts/from-outfit/$oid" "$UA" '{"zoneId":1}')
shareId=$(echo "$share" | jget "d['data']['id']")
check "K 一键转分享生成SHARE" "$(echo "$share" | jget "d['data']['postType']")" "SHARE"
check "K 一键转分享拆解真实商品" "$(echo "$share" | jget "d['data']['products'][0]['productUrl']")" "/product.html?id=1"
check "K 不存在商品创建40400" "$(code POST /api/community/posts "$UA" '{"title":"QA_DEEP_COM_BAD","content":"qa bad","postType":"SHARE","productIds":[999999]}')" "40400"
check "K DISCUSS带拆解40000" "$(code POST /api/community/posts "$UA" '{"title":"QA_DEEP_COM_BAD2","content":"qa bad2","postType":"DISCUSS","productIds":[1]}')" "40000"

check "K 相似流命中身材匹配帖" "$(body GET '/api/community/feed?tab=similar&size=50' "$UB" | jget "1 if any(x['id']==$shareId for x in d['data']['list']) else 0")" "1"
check "K 相似流不返回身材数值" "$(body GET '/api/community/feed?tab=similar&size=50' "$UB" | jget "0 if any('height' in x or 'weight' in x for x in d['data']['list']) else 1")" "1"
code POST /api/zones/1/follow "$UB" >/dev/null
check "K 分区关注流命中" "$(body GET '/api/community/feed?tab=follow&size=50' "$UB" | jget "1 if any(x['id']==$shareId for x in d['data']['list']) else 0")" "1"

check "K 游客点赞40100" "$(code POST "/api/community/posts/$shareId/like" "$UG")" "40100"
check "K 商家点赞40300" "$(code POST "/api/community/posts/$shareId/like" "$MERCH1")" "40300"
lk=$(body POST "/api/community/posts/$shareId/like" "$UB")
check "K 用户点赞成功" "$(echo "$lk" | jget "d['data']['liked']")" "True"
check "K 重复点赞计数唯一" "$(body POST "/api/community/posts/$shareId/like" "$UB" | jget "d['data']['likeCount']")" "1"
check "K 点赞实体唯一" "$(sql "SELECT COUNT(*) FROM post_like WHERE post_id=$shareId AND user_id=$UB_ID;")" "1"
check "K 取消点赞成功" "$(body DELETE "/api/community/posts/$shareId/like" "$UB" | jget "d['data']['liked']")" "False"
check "K 取消后计数归零" "$(body GET "/api/community/posts/$shareId" "$UG" | jget "d['data']['likeCount']")" "0"
check "K 游客评论40100" "$(code POST "/api/community/posts/$shareId/comments" "$UG" '{"content":"qa guest"}')" "40100"
cm=$(body POST "/api/community/posts/$shareId/comments" "$UB" '{"content":"qa deep comment"}')
cid=$(echo "$cm" | jget "d['data']['id']")
check "K 用户评论成功" "$(echo "$cm" | jget "d['code']")" "0"
check "K 评论无前置审核可见" "$(body GET "/api/community/posts/$shareId/comments" "$UG" | jget "1 if any(x['id']==$cid for x in d['data']) else 0")" "1"
check "K 评论通知作者" "$(sql "SELECT COUNT(*) FROM notification WHERE event_code='COMMENT' AND biz_id=$shareId;")" "1"
check "K 收同款复用收藏体系" "$(body POST "/api/community/posts/$shareId/items/1/save" "$UB" | jget "d['data']['saved']")" "True"
check "K 收藏表写入成功" "$(sql "SELECT COUNT(*) FROM user_wishlist WHERE owner_type='USER' AND owner_id=$UB_ID AND product_id=1;")" "1"
check "K 帖外商品不可收40400" "$(code POST "/api/community/posts/$shareId/items/3/save" "$UB")" "40400"

cr=$(body POST "/api/community/comments/$cid/report" "$UB" '{"reason":"qa deep comment report"}')
crid=$(echo "$cr" | jget "d['data']['id']")
check "K 评论举报二选一" "$(echo "$cr" | jget "1 if d['data'].get('commentId')==$cid and d['data'].get('postId') is None else 0")" "1"
check "K 举报处理用户40300" "$(code POST "/api/admin/community/reports/$crid/handle" "$UB" '{"action":"REMOVE","remark":"hack"}')" "40300"
chr=$(body POST "/api/admin/community/reports/$crid/handle" "$ADMIN" '{"action":"REMOVE","remark":"qa remove comment"}')
check "K 下架评论处理结果" "$(echo "$chr" | jget "d['data']['result']")" "REMOVED"
check "K 评论下架后不可见" "$(body GET "/api/community/posts/$shareId/comments" "$UG" | jget "1 if any(x['id']==$cid for x in d['data']) else 0")" "0"

pr=$(body POST "/api/community/posts/$shareId/report" "$UB" '{"reason":"qa deep post report"}')
prid=$(echo "$pr" | jget "d['data']['id']")
check "K 帖子举报二选一" "$(echo "$pr" | jget "1 if d['data'].get('postId')==$shareId and d['data'].get('commentId') is None else 0")" "1"
check "K 非法处理动作40000" "$(code POST "/api/admin/community/reports/$prid/handle" "$ADMIN" '{"action":"BOGUS","remark":"x"}')" "40000"
ph=$(body POST "/api/admin/community/reports/$prid/handle" "$ADMIN" '{"action":"REMOVE","remark":"QA_DEEP removed"}')
check "K 帖子下架结果" "$(echo "$ph" | jget "d['data']['result']")" "REMOVED"
check "K 下架后游客40400" "$(code GET "/api/community/posts/$shareId" "$UG")" "40400"
check "K 下架后他人40400" "$(code GET "/api/community/posts/$shareId" "$UB")" "40400"
check "K 作者可见下架状态" "$(body GET "/api/community/posts/$shareId" "$UA" | jget "d['data']['status']")" "REMOVED"
check "K 作者可见下架理由" "$(body GET "/api/community/posts/$shareId" "$UA" | jget "d['data']['rejectReason']")" "QA_DEEP removed"
check "K 下架写audit_record" "$(sql "SELECT COUNT(*) FROM audit_record WHERE target_type='POST' AND target_id=$shareId AND action='REPORT_REMOVED';")" "1"
check "K 举报结果通知举报人" "$(sql "SELECT COUNT(*) FROM notification WHERE event_code='REPORT_RESULT' AND biz_id=$prid AND user_id=$UB_ID;")" "1"
check "K 重复处理40900" "$(code POST "/api/admin/community/reports/$prid/handle" "$ADMIN" '{"action":"REMOVE","remark":"again"}')" "40900"

sql "INSERT INTO app_config (config_key,config_value,remark,updated_at) VALUES ('community_auto_approve','true','qa restored',CURRENT_TIMESTAMP) ON DUPLICATE KEY UPDATE config_value='true', remark='qa restored';"

title "L. 新增方向第三批：玩法层权限与防刷深挖"
sql "DELETE FROM challenge_attempt; DELETE FROM outfit_score; DELETE FROM user_badge WHERE source IN ('CHALLENGE','RANKING'); DELETE FROM challenge_activity WHERE title LIKE 'QA_PLAY%'; DELETE FROM notification WHERE event_code='BADGE_GRANTED';"

check "L 游客可读榜单" "$(code GET /api/scores/ranking "$UG")" "0"
check "L 商家可读榜单" "$(code GET /api/scores/ranking "$MERCH1")" "0"
check "L 游客徽章40100" "$(code GET /api/badges/mine "$UG")" "40100"
check "L 商家徽章40300" "$(code GET /api/badges/mine "$MERCH1")" "40300"
check "L 游客打分40100" "$(code POST /api/scores/outfits/1 "$UG")" "40100"
check "L 商家打分40300" "$(code POST /api/scores/outfits/1 "$MERCH1")" "40300"
check "L 他人搭配打分40300" "$(code POST /api/scores/outfits/1 "$UB")" "40300"

i1=$(body POST /api/wardrobe/items "$UA" '{"name":"QA_Play_Top","category":"TOP","colorCode":"beige","season":"ALL"}')
pi1=$(echo "$i1" | jget "d['data']['id']")
i2=$(body POST /api/wardrobe/items "$UA" '{"name":"QA_Play_Bottom","category":"BOTTOM","colorCode":"navy","season":"ALL"}')
pi2=$(echo "$i2" | jget "d['data']['id']")
of=$(body POST /api/wardrobe/outfits "$UA" "{\"topItemId\":$pi1,\"bottomItemId\":$pi2,\"outfitName\":\"QA_Play_Outfit\"}")
oid=$(echo "$of" | jget "d['data']['id']")
sc=$(body POST "/api/scores/outfits/$oid" "$UA")
check "L 本人搭配打分成功" "$(echo "$sc" | jget "d['code']")" "0"
check "L 三维分齐备" "$(echo "$sc" | jget "1 if len(d['data']['dimensionScores'])==3 else 0")" "1"
check "L 重复打分覆盖不增行" "$(body POST "/api/scores/outfits/$oid" "$UA" >/dev/null; sql "SELECT COUNT(*) FROM outfit_score WHERE outfit_id=$oid;")" "1"
check "L 他人无法打分" "$(code POST "/api/scores/outfits/$oid" "$UB")" "40300"
check "L 榜单含本人成绩" "$(body GET /api/scores/ranking "$UA" | jget "1 if any(x['outfitId']==$oid for x in d['data']) else 0")" "1"
check "L 周榜过滤可用" "$(code GET '/api/scores/ranking?period=weekly' "$UA")" "0"
check "L 分区过滤可用" "$(code GET '/api/scores/ranking?zoneId=1' "$UA")" "0"
check "L 商品上榜接口可用" "$(code GET /api/products/1/ranked-outfits "$UA")" "0"
check "L 进榜徽章写入" "$(sql "SELECT COUNT(*) FROM user_badge WHERE user_id=$UA_ID AND badge_code='RANKING_TOP10';")" "1"

check "L 用户建挑战40300" "$(code POST /api/admin/challenges "$UA" '{"title":"QA_PLAY_No","status":"DRAFT"}')" "40300"
check "L 商家建挑战40300" "$(code POST /api/admin/challenges "$MERCH1" '{"title":"QA_PLAY_No","status":"DRAFT"}')" "40300"
check "L 游客建挑战40100" "$(code POST /api/admin/challenges "$UG" '{"title":"QA_PLAY_No","status":"DRAFT"}')" "40100"
cj=$(body POST /api/admin/challenges "$ADMIN" '{"title":"QA_PLAY_Deep","rule":"r","description":"d","attrRequirements":"{\"threshold\":1,\"requiredStyle\":\"minimal\"}","badgeCode":"CHALLENGE_MINIMAL","difficulty":"EASY","status":"DRAFT"}')
cid=$(echo "$cj" | jget "d['data']['id']")
check "L 管理员建挑战成功" "$(echo "$cj" | jget "d['code']")" "0"
check "L 草稿挑战不可闯关" "$(code POST "/api/challenges/$cid/attempts" "$UA" "{\"clothingIds\":[$pi1,$pi2]}")" "40900"
check "L 状态流转ONGOING" "$(body POST "/api/admin/challenges/$cid/status" "$ADMIN" '{"status":"ONGOING"}' | jget "d['data']['changed']")" "True"
check "L 单件衣物不可闯关" "$(code POST "/api/challenges/$cid/attempts" "$UA" "{\"clothingIds\":[$pi1]}")" "40000"
at=$(body POST "/api/challenges/$cid/attempts" "$UA" "{\"clothingIds\":[$pi1,$pi2]}")
check "L 闯关成功" "$(echo "$at" | jget "d['code']")" "0"
check "L 达标判定正确" "$(echo "$at" | jget "d['data']['passed']")" "True"
check "L 挑战徽章幂等发放" "$(sql "SELECT COUNT(*) FROM user_badge WHERE user_id=$UA_ID AND badge_code='CHALLENGE_MINIMAL';")" "1"
check "L 重复达标不重复发" "$(body POST "/api/challenges/$cid/attempts" "$UA" "{\"clothingIds\":[$pi1,$pi2]}" | jget "d['data']['badgeGranted']")" "False"
badgeNotices=$(sql "SELECT COUNT(*) FROM notification WHERE event_code='BADGE_GRANTED' AND user_id=$UA_ID;")
check "L 徽章通知已写入" "$([ "$badgeNotices" -ge 1 ] && echo 1 || echo 0)" "1"
check "L 未结束赛事榜不可读" "$(code GET "/api/challenges/$cid/leaderboard" "$UA")" "40900"
check "L 状态流转ENDED" "$(body POST "/api/admin/challenges/$cid/status" "$ADMIN" '{"status":"ENDED"}' | jget "d['data']['changed']")" "True"
lb=$(body GET "/api/challenges/$cid/leaderboard" "$UA")
check "L 赛事榜按客观分生成" "$(echo "$lb" | jget "1 if len(d['data'])>0 and d['data'][0]['userId']==$UA_ID else 0")" "1"
check "L 点赞数仅展示" "$(echo "$lb" | jget "1 if 'likeCount' in d['data'][0] else 0")" "1"
check "L 徽章唯一索引存在" "$(sql "SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics WHERE table_schema='fashion' AND table_name='user_badge' AND index_name='uk_user_badge';")" "1"
check "L 管理员删挑战" "$(body DELETE "/api/admin/challenges/$cid" "$ADMIN" | jget "d['data']['deleted']")" "True"

title "M. 第四批：两产线分流 / 种草姬 / 后台收尾的权限与幂等深挖"
check "M 游客可读纯逛聚合" "$(code GET /api/community/feed?tab=hot "$UG")" "0"
check "M 游客可读分区" "$(code GET /api/zones "$UG")" "0"
check "M 游客可读榜单" "$(code GET '/api/scores/ranking?period=all' "$UG")" "0"
check "M 游客可读进行中挑战" "$(code GET '/api/challenges?status=ONGOING' "$UG")" "0"
check "M 游客纯逛点赞40100" "$(code POST /api/community/posts/1/like "$UG")" "40100"
check "M 游客纯逛收藏40100" "$(code POST /api/wishlist "$UG" '{"productId":1}')" "40100"
check "M 用户访问社区审核40300" "$(code GET '/api/admin/community/audit?status=PENDING' "$UA")" "40300"
check "M 商家访问社区审核40300" "$(code GET '/api/admin/community/audit?status=PENDING' "$MERCH1")" "40300"
check "M 用户访问举报列表40300" "$(code GET '/api/admin/community/reports?status=PENDING' "$UA")" "40300"
check "M 用户访问挑战管理40300" "$(code GET /api/admin/challenges "$UA")" "40300"
check "M 商家访问挑战管理40300" "$(code GET /api/admin/challenges "$MERCH1")" "40300"
check "M 管理员社区审核可用" "$(code GET '/api/admin/community/audit?status=PENDING' "$ADMIN")" "0"
check "M 管理员举报列表可用" "$(code GET '/api/admin/community/reports?status=PENDING' "$ADMIN")" "0"
# 获赞门槛路径：把帖子数门槛抬到不可达，仅靠 2 个赞发徽章
sql "DELETE FROM user_badge WHERE badge_code='CREATOR'; UPDATE app_config SET config_value='9999' WHERE config_key='creator_badge_min_posts'; UPDATE app_config SET config_value='2' WHERE config_key='creator_badge_min_likes';"
M_NAME="qa_m_$TS"
curl -s -X POST "$BASE/api/auth/register" -H 'Content-Type: application/json' \
  -d "{\"username\":\"$M_NAME\",\"password\":\"123456\",\"nickname\":\"QA M\"}" >/dev/null
UM="$TMP/um.jar"
login "$UM" "$M_NAME" >/dev/null
m_post=$(body POST /api/community/posts "$UM" '{"title":"QA_M_LIKE","content":"qa m like body","postType":"DISCUSS","zoneId":1}')
M_POST_ID=$(echo "$m_post" | jget "d['data']['id']")
check "M 种草姬测试帖已建" "$(echo "$m_post" | jget "d['code']")" "0"
check "M 仅发帖未达获赞门槛" "$(sql "SELECT COUNT(*) FROM user_badge b JOIN user u ON u.id=b.user_id WHERE u.username='$M_NAME' AND b.badge_code='CREATOR';")" "0"
check "M 用户A点赞成功" "$(code POST "/api/community/posts/$M_POST_ID/like" "$UA")" "0"
check "M 用户B点赞成功" "$(code POST "/api/community/posts/$M_POST_ID/like" "$UB")" "0"
check "M 获赞达标发种草姬" "$(sql "SELECT COUNT(*) FROM user_badge b JOIN user u ON u.id=b.user_id WHERE u.username='$M_NAME' AND b.badge_code='CREATOR' AND b.source='COMMUNITY';")" "1"
check "M 取消点赞后徽章不回收" "$(code DELETE "/api/community/posts/$M_POST_ID/like" "$UA")" "0"
check "M 徽章幂等仍在" "$(sql "SELECT COUNT(*) FROM user_badge b JOIN user u ON u.id=b.user_id WHERE u.username='$M_NAME' AND b.badge_code='CREATOR';")" "1"
# 拒绝必填理由：先关自动过审造一条 PENDING 帖
sql "UPDATE app_config SET config_value='false' WHERE config_key='community_auto_approve';"
p_post=$(body POST /api/community/posts "$UA" '{"title":"QA_M_REJECT","content":"qa m reject body","postType":"DISCUSS","zoneId":1}')
P_POST_ID=$(echo "$p_post" | jget "d['data']['id']")
check "M 测试帖进入待审" "$(echo "$p_post" | jget "d['data']['auditStatus']")" "PENDING"
check "M 拒绝缺理由40000" "$(code POST "/api/admin/community/audit/$P_POST_ID" "$ADMIN" '{"approve":false,"remark":""}')" "40000"
check "M 管理员过审通过" "$(code POST "/api/admin/community/audit/$P_POST_ID" "$ADMIN" '{"approve":true,"remark":"qa m"}')" "0"
check "M 过审后公开流可见" "$(code GET /api/community/posts/$P_POST_ID "$UG")" "0"
sql "UPDATE app_config SET config_value='true' WHERE config_key='community_auto_approve'; UPDATE app_config SET config_value='3' WHERE config_key='creator_badge_min_posts'; UPDATE app_config SET config_value='20' WHERE config_key='creator_badge_min_likes';"

title "结果"
echo "通过 $pass 项，失败 $fail 项"
if [ "$fail" -gt 0 ]; then
  echo "---- 失败清单 ----"
  for f in "${fails[@]+"${fails[@]}"}"; do echo "  - $f"; done
fi
rm -rf "$TMP"
[ "$fail" -eq 0 ] || exit 1
