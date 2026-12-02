# 女性服饰电商与智能穿搭衣帽间系统

> 面向女性用户的服饰购物与穿搭衣帽间平台。核心是两件事：**用「身材档案 + 结构化尺码表」把尺码选对**，**用「免登录、按风格分房间、滑卡式搭配」把喜欢的衣服变成可玩的搭配素材**。

技术约束全部满足：零第三方付费 API、零 API Key；图片本地存储；搭配预览为前端 Canvas 二维拼图；支付为模拟状态机；登录为自写 JWT；游客以 `guestId` 标识。

---

## 1. 技术栈

| 层次 | 选型 | 说明 |
|---|---|---|
| 后端 | Spring Boot 3.2.5 / JDK 17 | 三层架构：Controller → Service → Repository |
| 持久层 | MyBatis 3（注解式 Mapper） | 动态 SQL 用 `<script>`，列表页批量装配避免 N+1 |
| 数据库 | MySQL 8.0（utf8mb4） | 18 张在用表 + 1 张系统配置表 + 6 张预留表 |
| 认证 | 自写 JWT（HS256，jjwt 0.12） | 令牌写在 HttpOnly Cookie，不进 localStorage |
| 前端 | 原生 HTML/CSS/JS 多页 | 零构建、同源部署；滑卡用 Pointer Events，拼图用 Canvas |
| 密码 | BCrypt（spring-security-crypto） | 只借用加密工具，不使用 Security 过滤器链 |

## 2. 快速开始

### 2.1 前置条件
- JDK 17+
- Maven 3.8+
- MySQL 8.0（本机 3306）

Windows 下若系统 `JAVA_HOME` 仍指向 JDK 11，可直接用 `scripts/mvn.cmd`：它会优先使用 `JAVA17_HOME`，否则自动查找 JDK 17+。也可手动将 `JAVA_HOME` 设为 JDK 17 后使用原生 `mvn`。

### 2.2 准备数据库

```bash
mysql -u root -p < db/init.sql
```

应用启动时会自动执行 `src/main/resources/schema.sql`（全部 `CREATE TABLE IF NOT EXISTS`，幂等），并首次写入演示数据。

### 2.3 配置

```bash
cp .env.example .env      # 或直接设置环境变量
```

最小配置（也可直接改 `application.yml`）：

| 变量 | 默认值 | 说明 |
|---|---|---|
| `DB_URL` | `jdbc:mysql://127.0.0.1:3306/fashion?...` | 带 `createDatabaseIfNotExist=true`，首次自动建库 |
| `DB_USER` / `DB_PASSWORD` | `root` / `root` | 请按实际环境修改 |
| `APP_JWT_SECRET` | 内置开发密钥 | **生产必须替换**，长度 < 32 字节启动即失败 |
| `APP_UPLOAD_DIR` | `./data/upload` | 商品图与搭配预览的本地目录 |
| `APP_PORT` | `8080` | 服务端口 |
| `DEEPSEEK_API_KEY` | 空 | AI 顾问（DeepSeek）。**只从环境变量注入，禁止写入代码/配置文件**；未配置时自动走纯规则兜底（返回 `fallback=true` 的确定性文案），功能不中断 |
| `APP_JWT_TTL_MINUTES` | `120` | 登录令牌有效期（分钟），临近过期自动滑动续期；登出/停用/角色降级立即失效 |
| `APP_RATE_LIMIT_*` | 见 `application.yml` | 登录/注册/上传/AI 的滑动窗口限流；超限返回 `42900`。`APP_RATE_LIMIT_ENABLED=false` 可关闭（仅限测试环境） |

### 2.4 启动

```bat
scripts\mvn.cmd -s config/maven-settings.xml clean spring-boot:run
```

打开 <http://127.0.0.1:8080>。所有页面与接口同源，无需另起前端服务。

### 2.5 演示账号（密码均为 `123456`）

| 账号 | 角色 | 用途 |
|---|---|---|
| `user1` | 普通用户 | 已填身材档案（165/52/86/66/90），带一间「通勤衣橱」 |
| `user2` | 普通用户 | 未填档案，用于演示尺码推荐降级 |
| `merchant1` | 商家 | 云裳衣橱，可发布商品、发货 |
| `admin` | 管理员 | 商品审核、用户启停、标签/配色/推荐参数、商家开户 |

## 3. 功能与路由

| 模块 | 页面 / 接口 | 说明 |
|---|---|---|
| M3 商品 | `/index.html`、`/product.html` | 搜索联想 + 分类/风格/颜色/季节/尺码/价格组合筛选；详情含 SKU 尺码表、营销活动、问大家、图文/视频买家秀 |
| M4 身材档案 | `/profile.html` | 三围、肩宽、体型、宽松/修身偏好；仅本人可读写 |
| M5 尺码推荐 | `GET /api/products/{id}/size-recommend` | 硬性过滤 → 偏好加权 → 排序；无档案自动降级 |
| M8 衣帽间 | `/wardrobe.html` | 房间管理、四类衣物、滑卡搭配、Canvas 拼图、搭配列表 |
| 双收藏 | `POST /api/wishlist`、`POST /api/wardrobe/items` | 两张表独立，同一商品可同时存在 |
| M7 订单 | `/cart.html`、`/orders.html` | 购物车 → 拆单 → 支付 → 发货 → 收货；乐观锁扣库存 |
| M9 后台 | `/admin.html` | 审核、用户、标签、颜色矩阵、推荐参数、商家开户 |
| M2 商家 | `/merchant.html` | 店铺信息、发布商品（含 SKU 尺码表）、多图图册、上下架、发货 |
| 商家批量运营 | `/merchant.html` 商品管理页 | 一键导入数据集（CSV+图片批量建品）、勾选批量上架/下架、批量改价改库存、草稿/复制/定时上架 |
| 营销活动 | `/merchant.html` 营销活动页 | 优惠券、满减、折扣、秒杀、拼团；下单自动取最优一项并落订单优惠明细 |
| 客服与物流 | `/merchant.html`、`/orders.html` | 问大家、客服工单、物流轨迹补录与展示；商品页可提问/联系客服 |
| 数据报表 | `/merchant.html` 数据报表页 | 浏览→加购→下单→支付漏斗 + 商品/订单/退款 CSV 导出 |

完整接口清单见 `docs/项目综合文档.md` 第 6 章。

## 4. 目录结构

```
clo/
├── pom.xml
├── config/maven-settings.xml        # 阿里云镜像加速
├── db/init.sql                      # 建库脚本
├── scripts/mvn.cmd                  # Windows Maven 包装器：自动选择 JDK 17+
├── scripts/smoke-test.sh            # 端到端冒烟测试（实际断言条数见运行结果）
├── docs/                            # 项目综合文档、PPT、截图
└── src/main/
    ├── java/com/example/fashion/
    │   ├── common/      # 统一响应、异常、上传、健康检查、请求 ID 日志
    │   ├── config/      # 配置校验、Web 配置、演示数据初始化、SVG 图生成
    │   ├── auth/        # JWT、guestId 拦截器、@RequireAuth
    │   ├── user/        # M1 用户、身材档案、游客合并
    │   ├── merchant/    # M2 商家与店铺
    │   ├── product/     # M3 商品 / SKU / 尺码规格 / 标签
    │   ├── recommend/   # M5 策略族 + 推荐服务 + 参数
    │   ├── wardrobe/    # M8 房间 / 衣物 / 滑卡候选 / 搭配
    │   ├── order/       # M7 购物车 / 订单 / 状态机
    │   ├── admin/       # M9 后台
    │   └── community/   # M6 预留空包
    └── resources/
        ├── application.yml
        ├── schema.sql                 # 25 张表 DDL（幂等）
        └── static/                    # 9 个页面 + 4 个 JS 模块 + 设计系统 CSS
```

## 5. 测试

```bat
rem 单元测试：尺码策略、订单/退款、限流与上传安全（当前 38 条）
scripts\mvn.cmd -s config/maven-settings.xml test

rem 端到端冒烟：结果以脚本末尾统计为准
"C:\Program Files\Git\bin\bash.exe" scripts/smoke-test.sh
```

四段回归**必须串行**（共用 cookie 与同一 MySQL 库，并发会互相污染）：

| 脚本 | 断言 | 覆盖 |
|---|---|---|
| `scripts/smoke-test.sh` | 306 | 主流程 + 四角色权限矩阵 |
| `scripts/qa-role-matrix-deep.sh` | 447 | A–M 组深挖 + 跨用户隔离 |
| `scripts/qa-uicheck.js` | 313 | 四角色页面渲染 + 功能 + 控制台零报错 |
| `scripts/qa-prod-hardening.sh` | 46 | 商品图册 / AI / 安全 / 幂等限流 |

合计 **1112 条**（详见 `docs/生产级重构-基线报告.md`）。

## 6. 实现要点

- **配置集中校验**：`AppProperties` 用 `@Validated` 校验；JWT 密钥过短直接拒绝启动（快速失败）。
- **统一错误出口**：`BizException` + `@RestControllerAdvice`，客户端只看到 `{code,message,data}`，永不返回堆栈。
- **并发安全**：扣库存用 `product_sku.version` 做 CAS，失败重试 3 次；订单状态迁移全部带 `WHERE status = 期望前置状态`。
- **越权防护**：衣帽间/收藏按 `owner_type + owner_id` 双条件校验；档案与订单按登录态 userId 定位，不接受请求体传入 id。
- **角色实时化**：拦截器回查数据库取角色与账号状态，取「库角色与 token 角色的更受限一方」——降级立即生效、升级需重新登录；`user.token_version` 可让旧令牌立刻失效。
- **上传按魔数校验**：只认 JPEG/PNG/GIF/WebP 文件头，拒绝 SVG（防同源脚本存储型 XSS）；dataURL 的 meta 必须与真实字节一致。
- **写操作幂等**：`Idempotency-Key` 头 + `idempotency_record` 表，同键重试回放首次响应；前端 `api.js` 自动生成并随 5xx 退避重试复用同一键。
- **限流与风控**：登录/注册/上传/AI 走滑动窗口限流，超限返回 `42900`；AI 走固定线程池 + 排队超时 + 丢弃策略。
- **安全响应头**：CSP、X-Content-Type-Options、X-Frame-Options、Referrer-Policy 等由 `SecurityHeadersFilter` 统一下发；CORS 白名单收敛。
- **商品图册**：`product_image` 表支持单商品 ≤8 张图（上传/删除/设主图/排序），设主图同步 `product.cover_url`；老商品无图册时详情仍 200。
- **AI 智能体**：后端先顺序执行只读 Tool（`search_products` → `recommend_size`），再把**快照**作为可信上下文交给模型；用户原文与工具结果均按不可信数据包裹，输出做接地校验，失败走确定性降级文案。
- **避免 N+1**：商品列表用一次 `IN` 查询批量取标签与图册；社区/投票/分区/榜单统一改批量查询装配。
- **零外链图片**：种子商品图由 `SeedImageFactory` 程序化生成 SVG，写进本地上传目录。

## 7. 已知限制（与文档「风险与降级」一致）

- 滑卡为 CSS Transform 手势版，若需复杂动效可降级为「上一张/下一张 + 加入这套」按钮版（语义一致）。
- Canvas 拼图为固定四区域叠放，不做智能抠图；预览图为 900×1200 PNG。
- 支付为本地状态机，「已付款 → 待发货」由定时任务模拟支付回调（约 5 秒）。
- 退款（REFUNDING/REFUNDED）、评价、社区、通知等状态与表已就位，代码尚未实现。

## 8. 商品数据来源与许可证

本项目 `src/main/resources/static/images/products/prod_001.jpg` ~ `prod_046.jpg`
及 `data.sql` 中 ID 1001–1046 的 46 条商品数据，来自以下开源数据集：

- **数据集名称**：Fashion Product Images Dataset（44k 商品，含高清商品图与配套元数据）
- **作者**：Param Aggarwal
- **来源链接**：https://www.kaggle.com/datasets/paramaggarwal/fashion-product-images-dataset
- **许可证**：**MIT License**，允许任意使用（含商用），需保留许可证声明。
  许可证全文：https://opensource.org/license/mit

商品名（`productDisplayName`）、类目（`masterCategory`/`articleType`）、颜色（`baseColour`）、季节（`season`）
均直接取自数据集原生 `styles.csv` 字段，未经人工编造。导入前已逐张检查，图片为白底棚拍商品图，
无淘宝/天猫/亚马逊/Myntra/Flipkart 等平台水印。原图统一中心裁剪为 800×1000、JPEG 压缩至单张 300KB 以内，
并重命名为小写文件名 `prod_NNN.jpg`。

该数据集不含价格字段，入库时按类目基准价小幅浮动补全（T恤 ¥99 / 衬衫 ¥159 / 卫衣 ¥229 / 外套 ¥459 / 牛仔裤 ¥259 / 连衣裙 ¥329 等）；
库存落在 `product_sku.stock`（统一均码，12–36）；材质按类目映射补全。
图片以 `/images/products/prod_NNN.jpg` 绝对路径写入 `product.cover_url` 与 `product_image.url`，
经 Spring Boot 默认静态资源映射 `classpath:/static/` 对外提供，无 context-path 前缀，可离线运行。
原有的 39 条程序化 SVG 演示商品（ID 1–39）已统一置为 `OFF_SALE` 下架，不影响历史订单数据。

## 9. 商家批量运营（一键导入 / 批量上新）

以 `merchant1 / 123456` 登录后进入 `/merchant.html` →「商品管理」：

- **一键导入数据集**：点「一键导入数据集」，选择商品元数据 CSV（UTF-8）和对应图片文件，
  点「开始导入」即可批量建商品。图片自动逐张走 `POST /api/upload` 上传到 `./data/upload`，
  再随商品元数据一起提交到 `POST /api/merchant/products/import`。
  - CSV 表头支持 `name, price, category, colorCode, season, subtitle, description, stock, image`，
    也识别 `productDisplayName / articleType / baseColour` 等数据集原生列名及常见中文列名。
  - `image` 列填图片文件名，多个用分号 `;` 或竖线 `|` 分隔；首张自动成为封面，最多 8 张。
  - 可勾选「导入后直接上架」（否则进 `PENDING` 待审核）和「跳过同名商品」。
  - 单条数据出错不影响其余条目，完成后显示成功/跳过/失败数量及失败明细。
  - 后端接口：`POST /api/merchant/products/import`（MERCHANT 权限，单次最多 100 条）。
- **批量上架/下架**：表格勾选多行 → 点「批量上架 / 批量下架」。
- **批量改价/改库存**：勾选多行 → 填「统一价格 / 统一库存」→ 点「应用改价/库存」。
- 对应后端接口：`POST /api/merchant/products/batch/sale`、`PUT /api/merchant/products/batch`。

与专业电商系统的完整能力差距见 `docs/与专业电商系统差距分析.md`。

## 10. 平台能力补齐（搜索 / 营销 / 履约 / 客服 / 报表）

- **搜索与组合筛选**：`/index.html` 搜索框带联想词；侧栏支持价格区间、颜色、季节、尺码筛选，条件写回 URL，刷新/分享可还原。后端 `GET /api/products` 新增 `sizeLabel` 参数，`GET /api/products/suggest` 返回联想词。
- **营销工具**：商家中心「营销活动」可配置优惠券、满减、折扣、秒杀、拼团。买家在商品页查看活动、领券；购物车与下单自动选择**最优一项**（不叠加），订单优惠写入 `order_promotion`。优惠券领取与核销由 `user_coupon` 去重。
- **物流轨迹**：商家在订单卡片点「录入轨迹」，填写时间/地点/描述后，买家 `/orders.html` 的订单时间线立即追加节点；未接外部物流 API，全部本地模拟。
- **客服 / 问大家**：商品页可提问，商家在「客服与问答」回复；商品页「联系客服」提交工单，买家在订单页看回复，商家可回复/关闭工单。
- **草稿 / 复制 / 定时上架**：发布弹窗可「存草稿」；商品行可「复制」为草稿、「提交审核」或设置「定时上架」。定时任务每分钟扫描 `product_schedule`，到期自动上架。
- **报表与漏斗**：商家中心「数据报表」展示近 7 天浏览→加购→下单→支付去重用户漏斗；商品/订单/退款可导出 UTF-8 BOM CSV，Excel 直接打开。
- **买家秀评价**：评价可晒最多 6 张图 + 2 段视频（mp4/webm/mov，≤20MB，按魔数校验）。服饰类（上装/下装/外套/连衣裙）评价默认展示「头像 + 昵称 + 身高 + 体重 + 体型」，鞋/包/配饰因尺码固定只展示头像和昵称；写评价时从身材档案预填身高体重。个人中心点击头像可上传自定义头像。

新增表全部在 `schema.sql` 中以 `CREATE TABLE IF NOT EXISTS` 追加，老库启动即自动补齐；未引入新 Maven 依赖。
