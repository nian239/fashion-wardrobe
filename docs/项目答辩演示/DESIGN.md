# DESIGN.md — 女性服饰电商与智能穿搭衣帽间系统 · 项目答辩演示

## 0. 需求对齐（Step 1 结论）

| 维度 | 结论 |
|---|---|
| 主题 | 全栈项目答辩：女性服饰电商 + 智能穿搭衣帽间 |
| 目标 | 讲清"做了什么、关键机制怎么实现的、验证到什么程度" |
| 受众 | 评审老师 / 课程答辩现场 / 组内互评 |
| 页数 | 16 页（封面 1 + 目录 1 + 4 章扉页 + 8 内容页 + 封底 1） |
| 场合 | 课堂答辩，投影播放，单人讲解 10-12 分钟 |
| 调性 | 简洁高级：暖白底 + 玫瑰色点缀，宋体标题 + 雅黑正文 |

## 1. 全局视觉约定

### ① 画布与安全区

- 画布 1280 × 720
- padding：上下左右各 60px（硬下限）
- 内容区 1160 × 600
- 内容页结构固定：标题区（y 60–124，高 64）→ 1px 细线（y 144）→ 主体区（y 165–660，高 515）
- 封面 / 目录 / 章节页 / 封底：**不加页码**

### ② 配色方案（消费粉橙，去饱和改写为玫瑰）

| 槽位 | Hex | 用途 |
|---|---|---|
| 主色 | `#B05F5C` | 标题竖条 / 编号 / 强调线 / 状态色 |
| 辅色 | `#F2E7E0` | 卡片底 / 区块填充 |
| 强调色 | `#7A3B39` | 巨型数字 / 核心结论 |
| 底色 | `#FAF6F1` | 页面主背景 |
| 正文色 | `#2E2A27` | 主文字 |
| 弱化色 | `#8A8078` | 注释 / 单位 / 页码 |
| 分隔线 | `#E6DAD2` | 1px 细线 |

色彩纪律：内容页强调色 ≤ 5%；Hero 页（P1/P8/P14）强调色可到 15–20%；深色大块每页 ≤ 1（仅 P8 用一块 `#2E2A27`）。

### ③ 字体系统

- 标题族：`SimSun`（宋体，Bold）— 封面主标 / 章节大字 / 页面主标
- 正文族：`Microsoft YaHei`（微软雅黑）— 正文 / 卡片小标 / 数字 / 注释
- 字号阶梯：封面主标 72 / 章节大字 68 / 巨型数据 88 / 页面主标 36 / 卡片小标 22 / 正文 18 / 注释 14
- 一页内「字体 + 字号 + 字重」组合 ≤ 4 种；数字跟随所在句子的字体，只有巨型数字放大

### ④ 视觉母题（全篇复用）

1. 页面主标左侧：`4 × 44px` 玫瑰色竖条（圆角 2px），竖条与标题间距 18px
2. 标题下方 1px `#E6DAD2` 细线贯通整个内容宽度
3. 所有容器圆角统一 `8px`，禁用阴影，层次靠底色 + 1px 线 + 留白
4. 页眉右侧：`章节名 · 页码`，14px `#8A8078`

### ⑤ 配图清单

| 文件 | 等级 | 方式 | 真实内容 | 使用页 |
|---|---|---|---|---|
| 无位图 | — | — | 全篇以排版 + 结构图为主；产品截图若在本地 `docs/screenshots` 可用则作为 L2 证据图 | — |

> 说明：本 deck 为技术答辩，叙事载体是结构、流程、数据，不用装饰性摄影图，避免"贴片"痕迹。图形一律用 Box / SVG 结构图绘制，风格统一为线框 + 浅底填充。

## 2. 页面清单与分章

| 章 | 标题 | 页码 |
|---|---|---|
| 01 | 项目定位与需求边界 | P3–P5 |
| 02 | 核心机制：推荐与搭配 | P6–P9 |
| 03 | 交易闭环与数据底座 | P10–P12 |
| 04 | 验证与交付 | P13–P15 |

节奏预算：Hero = P1（封面）、P8（拼图）、P14（测试数字），共 3 页 / 16 页 = 19%，不相邻。

## 3. 逐页设计

### P1 封面
- type: cover / role: hero / rhythm: peak / layout: 大字报式（§5.1 b）
- visual: SVG 右侧 1px 竖线 + 玫瑰色 96×96 圆角色块（无位图）；visual_role: atmosphere
- density: 字数约 40 / 图 0 张 / 留白约 55%
- anti_pattern: 禁止数据指标与"数据来源"注释；禁止在封面放功能清单；禁止居中对称排版
- description: 主标题「女性服饰电商与智能穿搭衣帽间系统」两行排布，副标一行点明技术栈与交付物性质；底部信息层写"软件项目综合文档 · 答辩演示 / 2025"，不写任何数字成绩。

### P2 目录
- type: catalog / role: supporting / rhythm: valley / layout: 经典纵排（§5.6 a）
- visual: 贯通内容区的 1px 竖线 + 四个编号；visual_role: evidence
- density: 字数约 90 / 图 0 张 / 留白约 60%
- anti_pattern: 禁止"N 个章节/全篇 N 页"统计块；禁止阅读顺序复述条；禁止给章节加一句简介
- description: 左上「目录 CONTENTS」，下方四行：01 项目定位与需求边界 / 02 核心机制：推荐与搭配 / 03 交易闭环与数据底座 / 04 验证与交付，每行右侧标页码区间，编号与后面四个章节扉页逐字一致。

### P3 章节扉页 01
- type: section / role: transition / rhythm: transition / layout: 章节大字（§5.4 a）
- visual: 超大编号 01（200px，`#F2E7E0` 描边字）；visual_role: atmosphere
- density: 字数约 20 / 图 0 张 / 留白约 70%
- anti_pattern: 禁止本章看点列表；禁止大段导语；禁止放四卡片预览
- description: 巨大的 01 占据左侧，右侧仅章节名「项目定位与需求边界」+ 一行不超过 18 字的定位句。

### P4 四角色与权限边界
- type: content / role: supporting / rhythm: valley / layout: 左标题色块 + 右内容（§5.2 m）
- visual: 左侧 320px 深玫瑰色块放"4 类身份"标题；右侧四条横向权限行；visual_role: evidence
- density: 字数约 230 / 图 0 张 / 留白约 25%
- anti_pattern: 禁止四等宽卡片横排；禁止把"游客"写成次要脚注
- description: 讲清游客（Cookie 内 guestId，180 天，无需注册即可建衣帽间）、普通用户（JWT 双 Cookie，登录时合并游客数据）、商家（APPROVED 才能发品，商品默认 PENDING 待审）、管理员（审核 / 标签 / 色相矩阵 / 推荐参数）；右侧每条给出"能做什么 + 卡在哪"，点明权限靠 `@RequireAuth(Role.X)` 拦截器统一收口。

### P5 M1–M9 功能模块地图
- type: content / role: supporting / rhythm: valley / layout: 分层架构图（Box 矩阵，非等分）
- visual: 三行分层：入口层 9 页前端 / 能力层 M1-M5、M7-M9 / 数据层 25 表；visual_role: evidence
- density: 字数约 250 / 图 1 张结构图 / 留白约 20%
- anti_pattern: 禁止 3×3 等大方格；禁止 M6 空包被漏掉不解释
- description: 九个模块横向铺开但按"已完成 / 预留"分色：M1 商品、M2 推荐、M3 衣帽间、M4 搭配、M5 订单、M7 商家、M8 管理、M9 公共能力为实心玫瑰块，M6 社区用虚线框标"空包预留"，并说明为什么先留空——社区依赖内容审核与图片存储成本，不在本期闭环内。

### P6 章节扉页 02
- type: section / role: transition / rhythm: transition / layout: 章节大字（与 P3 同版式）
- visual: 超大编号 02；visual_role: atmosphere
- density: 字数约 20 / 图 0 张 / 留白约 70%
- anti_pattern: 禁止本章看点列表；禁止与 P3 换版式
- description: 编号 02 + 章节名「核心机制：推荐与搭配」。

### P7 尺码推荐的三层策略链
- type: content / role: supporting / rhythm: valley / layout: 流程链（§5.2 g）
- visual: 三段策略串联 + 右侧容差参数表；visual_role: evidence
- density: 字数约 280 / 图 1 张流程图 + 1 张小表 / 留白约 15%
- anti_pattern: 禁止把三个策略写成并列卡片；禁止只讲"用了策略模式"而不给评分公式
- description: BodyMeasure（@Order 10，硬过滤：超上限 3cm 内记 TIGHT 扣 8–25 分，超 3cm 判 UNWEARABLE 直接 −45）→ Preference（@Order 20，偏好加成封顶 ±8）→ History（@Order 30，`supports()` 返回 false 预留）。给出单维评分公式 `100 − min(45, 偏差/半区 × 30)`，并强调偏好层最多 ±8 分、**无法推翻硬过滤**——这是被单测钉住的设计事实。右侧小表列 3 / 8 / 0.35 / 0.30 / 0.25 / 0.10 六个可配参数，说明它们存在 `app_config` 里、管理端可改、30 秒缓存失效。

### P8 滑卡选品 + Canvas 四区拼图
- type: content / role: hero / rhythm: peak / layout: 左图右文 7:3（§5.2 a）
- visual: 左侧 760×481 深色画布示意图（900×1200 的 4 个区 TOP/BOTTOM/BAG/ACCESSORY 按真实坐标缩放）；visual_role: anchor
- density: 字数约 180 / 图 1 张结构图 / 留白约 25%
- anti_pattern: 禁止 50:50 双栏；禁止把四区画成等大四宫格（真实区尺寸不等）
- description: 左边是深色画布，按真实坐标画出四区：TOP 60,96,400×596 / BOTTOM 480,96,360×596 / BAG 60,716,360×380 / ACCESSORY 440,716,400×380，标注"contain 等比缩放 + roundRect 裁剪"；右边三步讲交互：Pointer Events 拖拽 90px 阈值判定左右滑、候选排序 = 色相和谐分（同色 86、无记录 50）+ 当季加成 6，游标 `base64(score:id)` 保证翻页不重不漏。

### P9 双身份数据模型
- type: content / role: supporting / rhythm: valley / layout: 对比式非对称 62:38（§5.2 h）
- visual: 左"游客域"浅底卡，右"登录后"玫瑰描边卡，中间一条向下箭头；visual_role: evidence
- density: 字数约 200 / 图 1 张关系示意 / 留白约 30%
- anti_pattern: 禁止 50:50 等分；禁止把合并写成"直接 UPDATE 改 owner_id"
- description: 所有业务表统一 `owner_type(USER/GUEST) + owner_id`，游客与登录用户共用一套表结构与业务代码，只是 owner 不同。登录时按 房间 → 单品 → 搭配 → 收藏 顺序在**一个事务**里迁移；收藏表用 `NOT EXISTS` 子查询跳过重复，迁移完再删游客残留，避免唯一键冲突。点明收益：未登录也能玩完整链路，注册不丢数据。

### P10 章节扉页 03
- type: section / role: transition / rhythm: transition / layout: 章节大字（同 P3）
- visual: 超大编号 03；visual_role: atmosphere
- density: 字数约 20 / 图 0 张 / 留白约 70%
- anti_pattern: 禁止本章看点列表
- description: 编号 03 + 章节名「交易闭环与数据底座」。

### P11 订单状态机与库存乐观锁
- type: content / role: supporting / rhythm: valley / layout: 横向状态链 + 底部代码条
- visual: 6 个状态节点 + 条件更新代码块；visual_role: evidence
- density: 字数约 260 / 图 1 张状态图 + 1 段代码 / 留白约 20%
- anti_pattern: 禁止把状态机画成线性流程（PAID 有 CANCELLED 与 REFUNDING 两个分支）；禁止用"加锁"代替乐观锁
- description: 6 态：待付款 → 已付款 → 待发货 → 已发货 → 已完成，旁挂已取消 / 退款中。每次迁移都是 `UPDATE ... WHERE status = 期望值`，靠影响行数判断成败，杜绝并发下的重复迁移；模拟支付回调用 `@Scheduled(fixedDelay=5000)` 扫 PAID 超 5 秒的订单推进。库存侧 `product_sku` 带 `version`，扣减语句 `SET stock=stock-?, version=version+1 WHERE id=? AND version=? AND stock>=?`，失败重试 3 次。

### P12 数据库设计：25 张表
- type: content / role: supporting / rhythm: valley / layout: 左标题色块 + 右内容（与 P4 不同的内部结构：分组清单 + 表）
- visual: 右侧 19 张在用表按 5 组罗列，底部 6 张预留表用虚线框；visual_role: evidence
- density: 字数约 300 / 图 0 张 / 留白约 15%
- anti_pattern: 禁止把 25 张表拉成 25 行等宽清单；禁止只报表名不说设计取舍
- description: 分 5 组：身份 4（user / guest_session / user_body_profile / merchant+shop 归到商家）、商品 5（product / product_sku / size_spec / tag / product_tag）、衣帽间 4、交易 3、配置 2。强调两处取舍：`product_sku` 把尺码与库存绑在一行，避免"尺码表 + 库存表"两表联动；`color_harmony` 存有向配色对，查询时双向匹配，缺记录默认 50 分而不是报错。6 张预留表（评价 / 通知 / 审计 / 社区帖子 / 帖子商品 / 挑战活动）建表但不接代码。

### P13 章节扉页 04
- type: section / role: transition / rhythm: transition / layout: 章节大字（同 P3）
- visual: 超大编号 04；visual_role: atmosphere
- density: 字数约 20 / 图 0 张 / 留白约 70%
- anti_pattern: 禁止本章看点列表
- description: 编号 04 + 章节名「验证与交付」。

### P14 测试结果：三道验证全通过
- type: content / role: hero / rhythm: peak / layout: 巨型数字 + 洞察（§5.3 a）
- visual: 三个巨型数字 26 / 8 / 14（88px）；visual_role: anchor
- density: 字数约 160 / 图 0 张 / 留白约 35%
- anti_pattern: 禁止三等分卡片装数字；禁止只写"全部通过"不给覆盖面
- description: 26 项接口冒烟（健康检查、游客会话、衣帽间、合并、身材档案与推荐、无档案降级、下单支付、越权拦截、管理端、商家端、搭配保存）+ 8 项尺码策略单测 + 14 项页面 DOM 检查；配一句判断：冒烟覆盖的是"链路能不能跑通"，单测覆盖的是"策略边界对不对"，DOM 检查覆盖的是"页面有没有报错"，三者互补才叫验证。

### P15 预留扩展与降级预案
- type: content / role: supporting / rhythm: valley / layout: 左右不对称 55:45（左"已预留"清单，右"降级"卡片）
- visual: 左侧 6 张预留表的扩展路径，右侧三条降级预案；visual_role: evidence
- density: 字数约 240 / 图 0 张 / 留白约 25%
- anti_pattern: 禁止把降级写成"如果不行就简化"这种空话；禁止与 P9 同构
- description: 左：社区（outfit_post + outfit_post_product）、评价（order_review）、通知（notification）、审计（audit_record）、活动（challenge_activity）各自接哪一层、需要补什么；右：三条具体降级——配色矩阵缺失时默认 50 分而非阻断推荐、身材档案不全时走"中间码 + 降级提示"、图片存储从本地目录切 OSS 只需替换 `UploadService` 一个实现。

### P16 封底
- type: ending / role: hero / rhythm: peak / layout: 收束金句 + 落款（§5.5 b）
- visual: 无图，仅一条 1px 线与小色块；visual_role: atmosphere
- density: 字数约 30 / 图 0 张 / 留白约 65%
- anti_pattern: 禁止只写"谢谢"占一整页；禁止在封底重复罗列功能
- description: 一句收束：「零第三方付费依赖，四角色、九模块、25 张表全部可运行」；下方落款"女性服饰电商与智能穿搭衣帽间系统 · 项目组"，不写日期以外的其他信息。
