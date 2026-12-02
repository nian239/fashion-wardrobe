# CodeBuddy 接手 Prompt（第二批续作 / 2026-11-18）

> ⚠️ **历史归档 / 已过时（2026-11-19 标注）**：本文件是第二批续作阶段的**历史 prompt**，其中「第三批完全未动」「前端只做最小接线、不做视觉样式」等描述均已失效——第三批及前端新版式现已全部完成。**请勿再按本 prompt 执行**。当前状态以 `docs/交接文档.md`、`docs/交接补充-第二批已实现部分-2026-11-18.md`、`docs/测试报告-全量回归-2026-11-18.md` 及当前代码/脚本为准。保留本文件仅供追溯历史决策。

> 用途：整段复制下面代码块内容，粘贴给 CodeBuddy 作为新会话开场。
> 它打开 `E:\code\projects\clo` 工作区后即可从指定边界继续，不会与已落地的代码冲突。
> 更新：用户明确「当前前端不满意，之后要大改」，故第 1 步改为**只做功能接线、不做视觉样式**，新增铁律 7；第 4 步补充 qa-uicheck 断言口径（只断言功能、不断言样式）。

---

```text
请继续推进 clo 服饰电商项目的剩余功能落地。你打开 E:\code\projects\clo 工作区后，先按下面的「必读文档」把上下文补齐，再从「任务范围」第 1 步开始做。

【项目与技术栈】
E:\code\projects\clo，Spring Boot 3.2.5 + JDK 17 + MySQL 8 + 原生 HTML/CSS/JS，零外部付费 API、零 Key。角色模型固定 USER / MERCHANT / ADMIN 单角色，不引入多身份。用户目标是「真实用户可用，而非课程演示」。

【必读文档（按此顺序）】
1. docs/交接补充-第二批已实现部分-2026-11-18.md —— 本次接手的权威边界，最重要，先读。
2. docs/交接文档.md —— 22 项总范围、定版状态、回归纪律、踩坑速查。
3. docs/需求报告-细致化.md + docs/细致化设计-01~06.md —— 需求口径与功能细节。
4. docs/统一DDL-全量收口.sql —— 全部表结构，已落地，禁止再改。

【当前状态（不要重做）】
- 第一批已全部完成：通知中心、品类字典 TR-2、评价晒单 P0-2、身材相似尺码参考、尺码到货提醒、D-1 降级引导、ADMIN 店铺只读 TR-3/O-2、账号状态即时生效 P0-1。回归基线 543/543（smoke 139 + qa-deep 252 + qa-uicheck 152）。
- 第二批我已亲自写完并端到端验证通过，你不要重写：
  · P0-3 退款售后后端：买家侧 /api/refunds（apply/mine/detail/return-ship）4 端点 + 商家侧 /api/merchant/refunds（list/detail/approve/reject/confirm-return）5 端点；金额后端计算、库存回补一次防重、退款状态机、通知、越权 40300 全部实测通过。
  · P0-4 地址簿后端：/api/addresses（list/default/create/update/delete/setDefault）6 端点；每用户≤10、默认唯一、手机号校验、按 userId 隔离、游客 40100 实测通过。
  接口清单和验证结果见交接补充文档第一节。
- 注意：退款和地址簿的【前端 UI 尚未做】，api.js 也还没封装这些接口。
- 前端处理原则：用户对现有前端不满意，之后会整体大改。本轮前端只做最小功能接线，【不做任何视觉样式】（详见第 1 步与铁律 7）。

【任务范围（严格按顺序做）】
第 1 步 · 前端只做「功能接线」，不做视觉样式
- 背景：现有前端之后要整体大改。本轮【禁止投入任何视觉样式工作】——不要改 CSS、不要调排版配色、不要做美化、不要重构页面视觉。
- 但功能必须可验收：在现有页面上做最小接线，让新功能能被触发、能被测试脚本选中即可：
  · orders.html：订单卡片加「申请退款」按钮（能点开退款申请弹窗）、退款进度文字展示；物流时间线用最简单的 DOM 占位（不需要好看）。
  · profile.html：地址管理区加列表 + 新增/编辑/删除/设默认的操作入口（能用即可，样式不管）。
  · cart.html：结算区加地址下拉选择，选择后回填 name/phone/address。
  · merchant.html：退款处理 Tab（待审列表 + 同意/拒绝，退货退款需填退货地址）。
  · static/assets/js/api.js：封装上述全部接口（重点，纯逻辑，不受前端大改影响）。
- 判断标准：只写「能让功能跑通并被测试选中」的最小 HTML/JS，视觉部分留给之后的前端大改。若某个 UI 必须做较多样式才能验收，先停下来问我，不要自行美化。

第 2 步 · 第二批剩余后端（设计 04）
- P1-4 物流时间线：GET /api/orders/{id} 的 view 增加 timeline:[{label,time,done,desc}]，节点取 created_at/paid_at/shipped_at/delivered_at/completed_at，不接外部 API。
- FR-4 超时自动取消：@Scheduled 扫 PENDING_PAYMENT 超时订单，复用 OrderService.cancel 的库存回补逻辑；配置项 order_pay_timeout_minutes=30 已在种子里。
- P0-5 GAP-5：merchantToggleSale 下架写 off_shelf_reason='MANUAL'、上架清空；平台禁用连锁下架写 'DISABLE'，恢复营业只还原 'DISABLE' 的（AdminService.updateUserStatus 里的 updateStatusByMerchant 需按 off_shelf_reason 过滤）。

第 3 步 · 第三批（设计 05 / 06，完全未动）
- 设计 05：P1-1 购物车满减、P1-3 浏览足迹、FR-3 商品编辑、FR-8 经营趋势图。
- 设计 06：功能③缺件补齐场景化、P2-1 AI 造型师（纯规则）、P2-2 今天穿什么增强、P2-3 反馈闭环风格 DNA、P2-4 衣橱洞察+单次穿着成本、FR-5 导入向导、FR-6 分组批量、D-2 三态文案。

第 4 步 · 补测试断言
为以上所有新功能补 scripts/smoke-test.sh、scripts/qa-role-matrix-deep.sh、scripts/qa-uicheck.js 的断言。本轮我做的是 curl 局部验证，尚未写入任何脚本断言。
- qa-uicheck.js 断言口径（重要）：只断言「元素存在、能触发、数据回填正确、接口与权限码正确」，【不要断言任何样式类、CSS 属性或视觉表现】。用户之后会整体重做前端样式，样式类断言届时会大面积误报。现有 qa-uicheck.js 里若有依赖 class/样式的旧断言，不要照抄这套写法。

第 5 步 · 全量回归 + 更新基线
串行跑三脚本（禁止并发），全部全绿后更新 docs/测试报告 与交接文档的基线数字（注意：543 是新增功能之前的旧值）。

【铁律 / 必须遵守】
1. DDL 已全部定稿落地在 src/main/resources/schema.sql，禁止任何分次改表；确实缺字段就先停下来告诉我，不要自行改表。
2. 回归脚本必须串行，禁止并发；回归期间不要手动拉起脚本、不要重启应用——并发和重启曾造成大量假失败。
3. 中文 JSON 必须用 --data-binary @UTF8文件（或全用 ASCII），规避 Git Bash/MSYS2 的 argv 转义导致 40000。
4. 应用必须用后台任务持有进程，否则普通工具调用结束时 java 子进程被沙箱回收（表现为 PID 一直变、health 反复 000）。curl 前先 unset HTTP_PROXY/HTTPS_PROXY/http_proxy/https_proxy/ALL_PROXY/all_proxy 并加 --noproxy '*'，否则 localhost 被代理拦截。
5. Maven: E:/code/.toolchain/apache-maven-3.9.9/bin/mvn，JDK: E:/code/.toolchain/jdk-17.0.21+9；jar 被占用时 clean 会失败，用 mvn -q compile 或先停应用。
6. 越权统一返回 40300，游客访问受保护资源返回 40100；不接任何外部 API/Key。
7. 前端视觉样式本轮一律不做：用户之后要整体大改前端。只做最小功能接线（按钮、DOM、api.js 封装），不改 CSS、不美化、不重构视觉。

【验收标准】
每完成一个垂直切片：mvn -q compile 通过 → 打包重启 → 接口/页面实测 → 补断言。全部完成后三脚本全绿、控制台零错误，并更新交接文档。

从第 1 步开始。遇到设计文档中口径不清的地方，先查 docs/需求报告-细致化.md 与对应设计文档；仍不确定就停下来问我，不要自行假设。
```
