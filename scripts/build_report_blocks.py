# -*- coding: utf-8 -*-
"""重建《软件项目综合报告》正文内容：分批次 doc_batch_execute 写入"""
import subprocess, json, os, sys
from PIL import Image

FID = "D://Downloads//模版.doc"
SKILL = r"E:\LenovoSoftstore\Install\WorkBuddy\resources\app.asar.unpacked\resources\plugins\workbuddy-builtin\skills\workbuddy-local-office-edit"
FIG = r"E:\code\projects\clo\docs\report-figs"
OUT = r"E:\code\projects\clo\report_blocks"
os.makedirs(OUT, exist_ok=True)

def img_run(name, target_w=560):
    p = os.path.join(FIG, name)
    w, h = Image.open(p).size
    tw = target_w
    th = round(h * tw / w)
    return {"type": "image", "image_path": p, "w": tw, "h": th}

def body(text, indent=True):
    b = {"block": "paragraph", "calls": [
        {"tool": "doc_insert_paragraph_with_text",
         "args": {"text": text, "paragraph_property": {"jc": "both", "line_spacing": 1.5, "line_spacing_rule": 1}}}]}
    if indent:
        b["calls"].append({"tool": "doc_modify_paragraph", "args": {"first_line_indent_chars": 2}})
    return b

def h1(text, page_break=True):
    b = {"block": "paragraph", "calls": [
        {"tool": "doc_insert_paragraph_with_text", "args": {"text": text, "level": 1}}]}
    if page_break:
        b["calls"].append({"tool": "doc_modify_paragraph", "args": {"page_break_before": True}})
    return b

def h2(text):
    return {"block": "paragraph", "calls": [
        {"tool": "doc_insert_paragraph_with_text", "args": {"text": text, "level": 2}}]}

def figure(name, caption, tw=560):
    return [  # 图片段（居中）+ 图题段（居中小字）
        {"block": "paragraph", "calls": [
            {"tool": "doc_insert_paragraph_with_text",
             "args": {"runs": [img_run(name, tw)], "paragraph_property": {"jc": "center"}}}]},
        {"block": "paragraph", "calls": [
            {"tool": "doc_insert_paragraph_with_text",
             "args": {"text": caption, "text_format": {"font_size": 10.5, "bold": True},
                      "paragraph_property": {"jc": "center", "spacing_after": 6}}}]}]

def code_block(lines):
    return [{"block": "paragraph", "calls": [
        {"tool": "doc_insert_paragraph_with_text",
         "args": {"text": ln if ln else " ",
                  "text_format": {"font_family": "Consolas", "font_size": 9.5, "background_color": "F2F2F2"},
                  "paragraph_property": {"jc": "left", "line_spacing": 1.15, "line_spacing_rule": 1}}}]}
        for ln in lines]

def table(header, rows, desc_col=None):
    cells = []
    for c, t in enumerate(header, 1):
        cells.append({"row": 1, "col": c, "text": t,
                      "text_format": {"bold": True, "font_size": 10.5}})
    for r, row in enumerate(rows, 2):
        for c, t in enumerate(row, 1):
            cells.append({"row": r, "col": c, "text": t, "text_format": {"font_size": 10.5}})
    return {"block": "table", "calls": [
        {"tool": "doc_insert_table", "args": {"row_count": len(rows) + 1, "col_count": len(header)}},
        {"tool": "doc_set_table_cells",
         "args": {"cells": cells, "common_cell_properties": {"horizontal_align": "center"}}}]}

blocks_abstract = [
    {"block": "styles", "calls": [
        {"tool": "doc_set_document_style", "args": {"default_text_style": {"font_family": "宋体", "font_size": 12}}},
        {"tool": "doc_update_named_style", "args": {"named_style_type": "HEADING_1", "text_style": {"font_family": "黑体", "font_size": 16, "bold": True, "color": "000000"}}},
        {"tool": "doc_update_named_style", "args": {"named_style_type": "HEADING_2", "text_style": {"font_family": "黑体", "font_size": 14, "bold": True, "color": "000000"}}},
        {"tool": "doc_update_named_style", "args": {"named_style_type": "HEADING_3", "text_style": {"font_family": "黑体", "font_size": 12, "bold": True, "color": "000000"}}}]},
    body("随着互联网技术与电子商务的迅猛发展，网络购物已经成为女性消费者选购服饰的重要渠道。与传统线下购衣相比，线上服饰消费长期存在“尺码不敢买、买回不好搭、衣橱难管理”三大痛点：用户无法试穿，难以判断哪一个尺码真正合身；买回的服饰缺少系统化的管理工具；日常搭配造型则完全依赖个人经验，缺少科学指导。"),
    body("着数据库技术与后端开发框架的日益成熟，将商品交易与个人衣橱数字化管理结合起来成为可能。本系统以 Spring Boot 为后端框架、以 MySQL 作为数据管理核心，通过设计开发女性服饰电商与智能穿搭衣帽间系统，将商品浏览、尺码推荐、购物车、订单支付与衣橱管理、智能搭配整合于同一平台，形成“浏览—购买—收货入库—搭配—缺件补齐—复购”的完整闭环。"),
    body("本选题对女性服饰电商与智能穿搭衣帽间系统进行分析与设计，系统采用开发环境为 IDEA、JDK 17、Spring Boot 3.2.5 与 MySQL 8.0。本文详细介绍了该系统的需求分析、数据库的概念结构设计、逻辑结构设计、物理结构设计以及系统实现与测试过程。系统面向游客、普通用户、商家、管理员四种角色，实现了商品展示与检索、三维尺码推荐、购物车与模拟支付、衣橱管理、颜色协调度搭配推荐等核心功能。"),
    {"block": "paragraph", "calls": [
        {"tool": "doc_insert_paragraph_with_text",
         "args": {"runs": [
             {"type": "text", "text": "关键词：", "format": {"bold": True}},
             {"type": "text", "text": "女性服饰电商；智能穿搭；衣帽间；Spring Boot；MySQL"}],
             "paragraph_property": {"jc": "both", "line_spacing": 1.5, "line_spacing_rule": 1}}},
        {"tool": "doc_modify_paragraph", "args": {"first_line_indent_chars": 2}}]},
    # 目录页
    {"block": "paragraph", "calls": [
        {"tool": "doc_insert_paragraph_with_text",
         "args": {"text": "目  录", "text_format": {"font_family": "黑体", "font_size": 16, "bold": True},
                  "paragraph_property": {"jc": "center", "spacing_after": 12}}},
        {"tool": "doc_modify_paragraph", "args": {"page_break_before": True}}]},
]

# ============ 第 1 章 ============
blocks_ch1 = [
    h1("系统概述"),
    h2("1.1 系统设计的目的和意义"),
    body("本次课程设计的目的在于掌握基于 Spring Boot 的企业级 Web 应用开发规范，学会在团队配合下完成从需求分析、数据库设计到编码测试的完整流程，增强对 Java Web 技术栈的综合运用能力，完成软件工程综合实践的训练要求。"),
    body("在意义层面，本系统尝试解决女性服饰消费中的真实痛点：以三维身材档案与尺码区间计算解决“买不准”；以订单确认收货自动入库与手动录入解决“管不住”；以颜色协调度矩阵与四区拼图解决“搭不好”。系统将电商交易与个人衣橱管理融合为一个有机整体，形成了区别于普通服饰商城的产品特色。"),
    h2("1.2 系统可行性分析"),
    body("系统要求：", indent=False),
    body("游客完成商品浏览与检索；普通用户完成购物车、订单支付、身材档案、衣橱管理与智能搭配；商家完成商品发布、价格库存管理、订单发货；管理员完成商品审核、商家入驻审核、用户管理与平台参数配置。四类角色的功能域从导航、页面守卫到接口鉴权三层隔离，互不越界。"),
    body("操作可行性"),
    body("此次项目设计参考了多个主流服饰电商产品的交互模式，对其操作界面进行分析，将众多案例结合在一起，突出以人为本、简化操作。系统导航按角色动态渲染，界面采用卡片式布局与分栏设计，具有基本计算机使用能力的用户即可完成全部业务操作。"),
    body("因此操作可行性没有问题。"),
    body("经济可行性分析"),
    body("经济可行性在此仅代表系统的运维成本，开发成本不在此考虑。"),
    body("系统全部采用开源免费技术栈（JDK、Spring Boot、MySQL），无第三方付费接口与授权费用；商品图片采用本地文件存储，支付为模拟状态机，日常运维成本主要是云主机与域名费用。用户规模扩大后，可由商家入驻与推广位收入填补运维成本。"),
    body("所以经济可行性没有问题。"),
    body("技术可行性分析"),
    body("本系统后端采用 Spring Boot 3.2.5 与 MyBatis 的成熟组合，数据库选用 MySQL 8.0；登录鉴权基于 JWT 与 BCrypt，库存扣减采用乐观锁并配合重试，尺码推荐采用策略模式实现，均为业界经过验证的成熟方案，后期可以通过增加接口来进行扩展以及维护，技术风险可控。"),
    body("社会可行性分析"),
    body("本系统的功能设计符合现行法律法规与公序良俗，不涉及用户敏感信息的违规采集；商家入驻采用人工审核制，商品上架采用管理员审核制，内容质量可控。团队通过本次开发提高自身工程能力，并争取能够承担真实项目中的基本编码与设计工作。"),
    body("综上所述，女性服饰电商与智能穿搭衣帽间系统设计与实现具有可行性。"),
    h2("1.3 系统开发环境"),
    body("操作系统：Windows 10 / Windows 11", indent=False),
    body("开发语言：Java 17、SQL", indent=False),
    body("后端框架：Spring Boot 3.2.5、MyBatis 3.0.3", indent=False),
    body("数据库：MySQL 8.0（utf8mb4 字符集、InnoDB 存储引擎）", indent=False),
    body("开发工具：IntelliJ IDEA、Maven 3.9、Postman、Navicat", indent=False),
    body("客户端浏览器：Chrome、Edge、Firefox", indent=False),
]

# ============ 第 2 章 ============
blocks_ch2 = [
    h1("需求分析"),
    h2("2.1 需求调研"),
    body("在整个软件开发流程中，需求分析是一个非常关键的环节，它的基础工作就是要解决“系统要实现什么功能、如何实现”的问题。项目组通过对身边女性用户购衣习惯的访谈以及对主流服饰电商产品的体验分析，归纳出三类典型诉求：一是购买环节希望获得明确的尺码建议，降低退换货率；二是希望对自己拥有的服饰建立数字化台账，方便管理与搭配；三是希望平台能够基于已有衣物给出穿搭建议，并在缺件时直接引导购买。"),
    body("基于上述调研，系统确定以“电商交易 + 衣橱管理”双主线组织功能，并按游客、普通用户、商家、管理员四种角色划分权限边界，各角色的功能域互不越界。"),
    h2("2.2 系统功能的设计和划分"),
    body("（1）功能模块的划分", indent=False),
    body("登录验证功能：为了实现系统的信息安全性，进入系统之前用户需要输入相对应的信息，如果输入的格式有误或者输入的信息错误都会被拦截提示。登录态通过 JWT 令牌维持，令牌写入 HttpOnly Cookie；游客通过游客标识自动建立会话，登录后可将其浏览数据合并入正式账号。"),
    *figure("fig2_1.png", "图 2.1  游客注册登录用例图", 430),
    body("商品浏览与尺码推荐功能：用户可按品类、风格、季节筛选商品并查看详情；完善身材档案后，系统基于“身材区间比对→穿着偏好加权→历史数据（预留）”三层策略给出推荐尺码与匹配度评分，无档案时自动降级为通用尺码推荐。"),
    body("衣橱管理与智能搭配功能：如图 2.2 所示，用户确认收货后订单商品自动进入衣橱，也可手动录入线下购买的衣物；搭配从“我的衣物”中挑选，按颜色协调度打分推荐；缺件时引导至商城补齐，形成从衣橱到复购的闭环。"),
    *figure("fig2_2.png", "图 2.2  用户衣帽间用例图", 470),
    body("商家工作台功能：商家自助提交入驻申请，管理员审核通过后升级为商家；商家可发布商品、调整价格与库存、填写快递公司及运单号发货、查看经营概览与库存预警。"),
    *figure("fig2_3.png", "图 2.3  商家工作台用例图", 430),
    body("平台管理功能：管理员对商家提交的商品进行审核与上下架，对入驻申请进行通过或驳回，管理用户账号，并配置尺码推荐参数与色彩协调数据。"),
    *figure("fig2_4.png", "图 2.4  管理员平台管理用例图", 430),
    body("（2）功能结构图", indent=False),
    *figure("fig2_5.png", "图 2.5  前台系统功能结构图", 540),
    *figure("fig2_6.png", "图 2.6  后台管理系统功能结构图", 540),
    body("经上述分析，我们得到了对于该系统的基本要求和系统模块的划分，在需求分析中形成的数据流图如下。"),
    h2("2.3 数据流程图"),
    body("（1）系统顶层数据流程图如图 2.7 所示。", indent=False),
    *figure("fig2_7.png", "图 2.7  系统顶层数据流程图", 470),
    body("（2）系统第二层数据流程图如图 2.8 所示。", indent=False),
    *figure("fig2_8.png", "图 2.8  系统第二层数据流程图", 540),
    body("（3）第三层的订单收货入库子系统数据流程图如图 2.9 所示。", indent=False),
    *figure("fig2_9.png", "图 2.9  订单收货入库子系统数据流程图", 540),
]

# ============ 第 3 章 ============
blocks_ch3 = [
    h1("概念设计"),
    h2("3.1 实体类的设计"),
    body("用户实体(user)，如图 3.1 所示。"),
    *figure("fig3_1.png", "图 3.1  用户实体图", 430),
    body("商品实体(product)，如图 3.2 所示。"),
    *figure("fig3_2.png", "图 3.2  商品实体图", 430),
    body("订单实体(orders)，如图 3.3 所示。"),
    *figure("fig3_3.png", "图 3.3  订单实体图", 430),
    body("订单项实体(order item)，如图 3.4 所示。"),
    *figure("fig3_4.png", "图 3.4  订单项实体图", 430),
    body("衣橱衣物实体(wardrobe_item)，如图 3.5 所示。"),
    *figure("fig3_5.png", "图 3.5  衣橱衣物实体图", 430),
    h2("3.2 局部E-R图的设计"),
    body("用户下单子系统的局部 E-R 图设计如图 3.6 所示。"),
    *figure("fig3_6.png", "图 3.6  用户下单局部 E-R 图", 480),
    h2("3.3 总体E-R图的设计"),
    body("本系统的总体 E-R 图如图 3.7 所示，覆盖用户、商家、商品、商品SKU、订单、订单项、衣橱衣物、搭配与想买收藏九个实体。"),
    *figure("fig3_7.png", "图 3.7  系统总体 E-R 图", 560),
]

# ============ 第 4 章 ============
blocks_ch4 = [
    h1("逻辑设计"),
    h2("4.1 将概念模型转换关系模型"),
    body("以下是本系统的主要关系模型（每组的第一个属性为主键）：", indent=False),
    body("用户（用户ID, 用户名, 密码哈希, 昵称, 手机号, 角色, 状态, 注册时间）", indent=False),
    body("商家（商家ID, 用户ID, 商家名称, 主营类目, 营业执照号, 联系人, 状态, 申请时间, 审核时间, 驳回原因）", indent=False),
    body("商品（商品ID, 商家ID, 名称, 副标题, 详情, 价格, 品类, 主色, 适用季节, 销量, 状态, 封面图）", indent=False),
    body("商品SKU（SKU ID, 商品ID, 尺码, 价格, 库存, 版本号）", indent=False),
    body("订单（订单ID, 订单号, 用户ID, 商家ID, 总金额, 状态, 收货人, 收货电话, 收货地址, 快递公司, 运单号, 下单时间）", indent=False),
    body("订单项（订单项ID, 订单ID, 商品ID, SKU ID, 商品名称快照, 尺码, 单价快照, 数量）", indent=False),
    body("衣橱衣物（衣物ID, 归属用户, 来源商品ID, 场景分组ID, 来源订单项ID, 名称, 品类, 主色, 季节, 厚薄, 场合, 图片, 来源, 状态）", indent=False),
    body("搭配（搭配ID, 用户ID, 场景分组ID, 上装ID, 下装ID, 包袋ID, 配饰ID列表, 名称, 预览图）", indent=False),
    body("想买收藏（收藏ID, 用户ID, 商品ID, 创建时间）", indent=False),
    body("色彩协调（颜色A, 颜色B, 协调分）", indent=False),
    h2("4.2 子模式的设计"),
    body("针对不同的应用需求，分别设计对应的子模式（视图）。"),
    body("用户信息查询", indent=False),
    body("管理员查询可以得到用户的全部信息，但普通用户只能查看与维护自己的信息。故需要分别设计不同的视图以提供支持。"),
    body("View_admin（用户ID, 用户名, 昵称, 手机号, 角色, 状态, 注册时间）", indent=False),
    body("View_user（用户ID, 用户名, 昵称, 手机号）", indent=False),
    body("商品信息查询", indent=False),
    body("管理员与商家可以查询到商品的全部信息（含库存与审核状态），普通用户只能浏览在售商品且不显示库存。故需要分别设计不同的视图以提供支持。"),
    body("View_admin（商品ID, 名称, 品类, 价格, 库存合计, 状态, 商家名称）", indent=False),
    body("View_user（商品ID, 名称, 品类, 价格, 主色, 销量, 封面图）", indent=False),
    body("订单信息查询", indent=False),
    body("管理员与商家可以查询订单的全部字段，普通用户只能查看本人订单。"),
    body("View_merchant（订单ID, 用户ID, 总金额, 收货人, 收货电话, 收货地址, 状态, 下单时间）", indent=False),
    body("View_user（订单ID, 总金额, 状态, 收货信息, 快递公司, 运单号, 下单时间）", indent=False),
]

# ============ 第 5 章 物理设计 ============
H6 = ["字段名", "数据类型", "是否为空", "是否主键", "默认值", "描述"]
blocks_ch5 = [
    h1("物理设计"),
    h2("5.1 数据库的存储结构"),
    body("数据库命名为 fashion，字符集 utf8mb4，存储引擎 InnoDB，共设计 25 张数据表（含 6 张预留扩展表），核心业务表结构如下。"),
    body("user表：该表用于保存系统全部账号信息，普通用户、商家与管理员共用一张表，以 role 字段区分角色。", indent=False),
    table(H6, [
        ["id", "BIGINT", "否", "是", "自增", "用户ID"],
        ["username", "VARCHAR(50)", "否", "否", "NULL", "登录名（唯一）"],
        ["password_hash", "VARCHAR(100)", "否", "否", "NULL", "BCrypt 密码哈希"],
        ["nickname", "VARCHAR(50)", "是", "否", "NULL", "昵称"],
        ["phone", "VARCHAR(20)", "是", "否", "NULL", "手机号"],
        ["role", "VARCHAR(20)", "否", "否", "USER", "角色 USER/MERCHANT/ADMIN"],
        ["status", "VARCHAR(20)", "否", "否", "ENABLED", "账号状态 ENABLED/DISABLED"],
        ["created_at", "TIMESTAMP", "否", "否", "当前时间", "注册时间"],
    ]),
    body("product表：该表用于保存商家发布的商品信息。", indent=False),
    table(H6, [
        ["id", "BIGINT", "否", "是", "自增", "商品ID"],
        ["merchant_id", "BIGINT", "否", "否", "NULL", "所属商家"],
        ["name", "VARCHAR(120)", "否", "否", "NULL", "商品名称"],
        ["subtitle", "VARCHAR(200)", "是", "否", "NULL", "副标题"],
        ["price", "DECIMAL(10,2)", "否", "否", "NULL", "展示价格"],
        ["category", "VARCHAR(20)", "否", "否", "NULL", "品类（7 类）"],
        ["color_code", "VARCHAR(20)", "否", "否", "NULL", "主色编码，关联色彩协调矩阵"],
        ["season", "VARCHAR(20)", "是", "否", "ALL", "适用季节"],
        ["status", "VARCHAR(20)", "否", "否", "PENDING", "状态：待审/在售/下架/驳回"],
        ["cover_url", "VARCHAR(255)", "是", "否", "NULL", "封面图"],
        ["sales", "INT", "否", "否", "0", "累计销量"],
        ["created_at", "TIMESTAMP", "否", "否", "当前时间", "创建时间"],
    ]),
    body("orders表：该表用于保存订单信息。", indent=False),
    table(H6, [
        ["id", "BIGINT", "否", "是", "自增", "订单ID"],
        ["order_no", "VARCHAR(40)", "否", "否", "NULL", "业务订单号（唯一）"],
        ["user_id", "BIGINT", "否", "否", "NULL", "买家用户ID"],
        ["merchant_id", "BIGINT", "是", "否", "NULL", "商家ID（按商家拆单）"],
        ["total_amount", "DECIMAL(10,2)", "否", "否", "NULL", "订单总金额"],
        ["status", "VARCHAR(30)", "否", "否", "PENDING_PAYMENT", "订单状态（六态状态机）"],
        ["receiver_name", "VARCHAR(40)", "是", "否", "NULL", "收货人"],
        ["receiver_phone", "VARCHAR(20)", "是", "否", "NULL", "收货电话"],
        ["receiver_address", "VARCHAR(255)", "是", "否", "NULL", "收货地址"],
        ["express_company", "VARCHAR(60)", "是", "否", "NULL", "快递公司（商家发货填写）"],
        ["tracking_no", "VARCHAR(60)", "是", "否", "NULL", "快递单号（买家可见）"],
        ["created_at", "TIMESTAMP", "否", "否", "当前时间", "下单时间"],
    ]),
    body("order_item表：该表用于保存订单明细快照。", indent=False),
    table(H6, [
        ["id", "BIGINT", "否", "是", "自增", "订单项ID"],
        ["order_id", "BIGINT", "否", "否", "NULL", "所属订单"],
        ["product_id", "BIGINT", "否", "否", "NULL", "商品ID"],
        ["sku_id", "BIGINT", "否", "否", "NULL", "商品SKU ID"],
        ["product_name", "VARCHAR(120)", "否", "否", "NULL", "商品名称快照"],
        ["size_label", "VARCHAR(20)", "是", "否", "NULL", "尺码快照"],
        ["price", "DECIMAL(10,2)", "否", "否", "NULL", "单价快照"],
        ["quantity", "INT", "否", "否", "1", "购买数量"],
    ]),
    body("wardrobe_item表：该表用于保存用户衣橱中的自有衣物。", indent=False),
    table(H6, [
        ["id", "BIGINT", "否", "是", "自增", "衣物ID"],
        ["owner_id", "VARCHAR(64)", "否", "否", "NULL", "归属用户ID"],
        ["product_id", "BIGINT", "是", "否", "NULL", "来源商品ID（手动录入为空）"],
        ["name", "VARCHAR(120)", "否", "否", "NULL", "衣物名称"],
        ["category", "VARCHAR(20)", "否", "否", "NULL", "品类（7 类）"],
        ["color_code", "VARCHAR(20)", "否", "否", "NULL", "主色编码"],
        ["season", "VARCHAR(20)", "否", "否", "ALL", "适用季节"],
        ["occasion", "VARCHAR(20)", "否", "否", "CASUAL", "适用场合"],
        ["image_url", "VARCHAR(255)", "是", "否", "NULL", "图片（可空，前端色块占位）"],
        ["order_item_id", "BIGINT", "是", "否", "NULL", "来源订单项ID（入库幂等键）"],
        ["source", "VARCHAR(10)", "否", "否", "MANUAL", "来源 ORDER/MANUAL"],
        ["status", "VARCHAR(20)", "否", "否", "ACTIVE", "状态 ACTIVE/RETIRED"],
    ]),
]

# ============ 第 6 章 系统实现 ============
blocks_ch6 = [
    h1("系统实现"),
    h2("6.1 建立实际数据库结构"),
    body("根据以上需求分析、概念设计、逻辑设计、物理设计等各个阶段的分析与设计，我们完成了系统的开发。DBMS 选用 MySQL 8.0，业务库为 fashion。数据库的创建脚本如下："),
    *code_block([
        "CREATE DATABASE IF NOT EXISTS fashion",
        "  DEFAULT CHARACTER SET utf8mb4",
        "  COLLATE utf8mb4_unicode_ci;",
    ]),
    body("user表创建：", indent=False),
    *code_block([
        "CREATE TABLE IF NOT EXISTS user (",
        "  id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '用户ID',",
        "  username      VARCHAR(50)  NOT NULL COMMENT '登录名',",
        "  password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码哈希',",
        "  nickname      VARCHAR(50)  DEFAULT NULL,",
        "  phone         VARCHAR(20)  DEFAULT NULL,",
        "  role          VARCHAR(20)  NOT NULL DEFAULT 'USER' COMMENT 'USER/MERCHANT/ADMIN',",
        "  status        VARCHAR(20)  NOT NULL DEFAULT 'ENABLED',",
        "  created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,",
        "  PRIMARY KEY (id),",
        "  UNIQUE KEY uk_user_username (username)",
        ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户账号表';",
    ]),
    body("orders表创建：", indent=False),
    *code_block([
        "CREATE TABLE IF NOT EXISTS orders (",
        "  id               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '订单ID',",
        "  order_no         VARCHAR(40)   NOT NULL COMMENT '业务订单号',",
        "  user_id          BIGINT        NOT NULL COMMENT '买家ID',",
        "  merchant_id      BIGINT        DEFAULT NULL COMMENT '商家ID（拆单）',",
        "  total_amount     DECIMAL(10,2) NOT NULL COMMENT '总金额',",
        "  status           VARCHAR(30)   NOT NULL DEFAULT 'PENDING_PAYMENT' COMMENT '订单状态',",
        "  receiver_name    VARCHAR(40)   DEFAULT NULL,",
        "  receiver_phone   VARCHAR(20)   DEFAULT NULL,",
        "  receiver_address VARCHAR(255)  DEFAULT NULL,",
        "  express_company  VARCHAR(60)   DEFAULT NULL COMMENT '快递公司',",
        "  tracking_no      VARCHAR(60)   DEFAULT NULL COMMENT '快递单号',",
        "  created_at       TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,",
        "  PRIMARY KEY (id),",
        "  UNIQUE KEY uk_orders_no (order_no),",
        "  KEY idx_orders_user (user_id)",
        ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单主表';",
    ]),
    body("wardrobe_item表创建：", indent=False),
    *code_block([
        "CREATE TABLE IF NOT EXISTS wardrobe_item (",
        "  id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '衣物ID',",
        "  owner_id      VARCHAR(64)  NOT NULL COMMENT '归属用户',",
        "  product_id    BIGINT       DEFAULT NULL COMMENT '来源商品，手动录入为 NULL',",
        "  name          VARCHAR(120) NOT NULL COMMENT '衣物名称',",
        "  category      VARCHAR(20)  NOT NULL COMMENT '品类',",
        "  color_code    VARCHAR(20)  NOT NULL COMMENT '主色编码',",
        "  season        VARCHAR(20)  NOT NULL DEFAULT 'ALL',",
        "  occasion      VARCHAR(20)  NOT NULL DEFAULT 'CASUAL',",
        "  image_url     VARCHAR(255) DEFAULT NULL COMMENT '无图时前端色块占位',",
        "  order_item_id BIGINT       DEFAULT NULL COMMENT '订单入库幂等键',",
        "  source        VARCHAR(10)  NOT NULL DEFAULT 'MANUAL' COMMENT 'ORDER/MANUAL',",
        "  status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/RETIRED',",
        "  PRIMARY KEY (id),",
        "  KEY idx_item_owner (owner_id)",
        ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='衣橱衣物表';",
    ]),
    h2("6.2 实验数据示例"),
    body("(1)．插入数据", indent=False),
    body("插入管理员与种子商品信息：", indent=False),
    *code_block([
        "INSERT INTO user (username, password_hash, nickname, role)",
        "VALUES ('admin', '$2a$10$e0NRzCk……（BCrypt 哈希，略）', '平台管理员', 'ADMIN');",
        "",
        "INSERT INTO product (merchant_id, name, subtitle, price, category,",
        "                     color_code, season, status)",
        "VALUES (1, '缎面法式衬衫', '通勤百搭 · 白', 299.00, 'TOP',",
        "        'white', 'SPRING', 'ON_SALE');",
    ]),
    body("执行后 user 表新增 1 行（role=ADMIN），product 表新增 1 行（状态为在售）。"),
    body("(2)．查询数据", indent=False),
    body("查询某在售商品的尺码与库存：", indent=False),
    *code_block([
        "SELECT p.id, p.name, s.size_label, s.price, s.stock",
        "FROM product p JOIN product_sku s ON s.product_id = p.id",
        "WHERE p.id = 1 AND p.status = 'ON_SALE';",
    ]),
    body("查询结果返回该商品 S/M/L/XL 四个 SKU 的价格与库存，与商品详情页展示一致。"),
    body("(3)．修改数据", indent=False),
    body("商家发货时写入物流信息并推进订单状态（条件更新保证状态机合法）：", indent=False),
    *code_block([
        "UPDATE orders",
        "SET status = 'SHIPPED', express_company = '顺丰速运',",
        "    tracking_no = 'SF1234567890', shipped_at = NOW()",
        "WHERE id = 2 AND status = 'PENDING_SHIPMENT';",
    ]),
    body("影响行数为 1 表示发货成功；若订单状态不是待发货，影响行数为 0，发货被状态机拒绝。商家调整库存采用乐观锁扣减，防止并发超卖："),
    *code_block([
        "UPDATE product_sku",
        "SET stock = stock - 1, version = version + 1",
        "WHERE id = 3 AND version = 6 AND stock >= 1;",
    ]),
    body("(4)．删除数据", indent=False),
    body("用户取消未支付订单，系统将订单置为已取消并恢复对应库存：", indent=False),
    *code_block([
        "UPDATE orders SET status = 'CANCELLED', cancelled_at = NOW()",
        "WHERE id = 2 AND status = 'PENDING_PAYMENT';",
        "",
        "UPDATE product_sku s JOIN order_item oi ON oi.sku_id = s.id",
        "SET s.stock = s.stock + oi.quantity",
        "WHERE oi.order_id = 2;",
    ]),
    h2("6.3 数据库应用程序开发"),
    body("登录鉴权模块：基于自签发 JWT（HS256）实现登录态管理，令牌写入 HttpOnly Cookie 防止脚本窃取；密码使用 BCrypt 加盐哈希存储；拦截器统一完成游客会话建立与四角色鉴权，被停用账号的旧令牌在拦截器回查用户状态后立即失效。"),
    body("商品与尺码推荐模块：推荐引擎按策略模式组织，第一层身材测量硬过滤（超容差判为不可穿），第二层穿着偏好加权，第三层预留历史行为；无身材档案时自动降级为通用尺码推荐。"),
    body("订单交易模块：下单按商家拆单，扣减库存采用乐观锁加重试；支付为模拟状态机，回调定时任务将已支付订单自动推进到待发货；订单状态流转全部采用条件更新实现，如图 6.1 所示。"),
    *figure("fig6_1.png", "图 6.1  订单状态机图", 540),
    body("衣帽间与搭配模块：确认收货时按订单明细幂等写入衣橱；搭配画布分上装、下装、包袋、配饰四区，候选衣物按颜色协调度矩阵评分排序；连衣裙占据上装区并自动锁定下装区。"),
    body("商家工作台与管理后台：商家可完成发品、改价改库存、发货与经营概览；管理员完成商品审核、入驻审核、用户管理与推荐参数配置；停用商家时系统在同一事务内停用账号、置商家为停业并下架其在售商品，杜绝“无人可发货”的死角订单。"),
]

# ============ 第 7 章 总结 ============
blocks_ch7 = [
    h1("总结"),
    body("在本次课程设计中，我们团队以“女性服饰电商与智能穿搭衣帽间系统”为主题，基于 Spring Boot 与 MySQL 完成了从需求分析、数据库设计到编码实现与测试的完整流程，取得了一系列显著成果。"),
    body("我们设计的系统旨在通过现代化的网络技术和数据库管理，实现服饰商品的高效交易与个人衣橱的数字化管理。系统具备商品展示与检索、三维尺码推荐、购物车与模拟支付、衣橱管理、颜色协调度智能搭配、商家工作台与平台管理等能力，并严格划分了游客、普通用户、商家、管理员四种角色的权限边界。"),
    body("在数据库设计阶段，我们规划了 25 张数据表，通过合理的表关系、唯一约束与索引设计（如以订单项 ID 作为衣橱入库幂等键、以版本号实现 SKU 乐观锁），确保了数据的一致性和完整性。"),
    body("在 Spring Boot 开发过程中，我们采用了 MyBatis、JWT、BCrypt、策略模式等主流技术方案，提高了开发效率，降低了系统的复杂性；通过统一的响应封装、全局异常处理与访问日志，工程规范得到了保障。"),
    body("在项目实施中，团队按周推进并互相评审，先后通过了 109 项接口冒烟测试与 76 项页面自动化断言；针对测试中发现的“禁用商家后商品仍在售”“旧令牌停用后仍可用”等问题进行了修复与回归，最终全部用例通过。"),
    body("通过这次课程设计，我们不仅深入理解了数据库原理与应用的知识，还学到了如何运用 Spring Boot 技术进行实际项目开发，培养了团队协作和解决问题的能力。展望未来，我们希望继续完善社区分享、天气穿搭推荐等预留功能，将所学应用于更加复杂的项目中。"),
]

# ============ 第 8 章 参考文献 ============
refs = [
    "[1] 张书锋,尤澜涛.Java Web应用开发课程思政教学改革实践探索[J].电脑知识与技术,2023,19(12):158-160.",
    "[2] 胡辰轩,温红艳.基于B/S的设备管理系统研究[J].电脑与信息技术,2023,31(02):53-55.",
    "[3] 李驰.Java Web网络学习资源推荐系统的研究与实现[D].四川师范大学,2022.",
    "[4] 邱士庆,王燕.基于Java Web的兴趣培养机构推广系统设计与实现[J].北京印刷学院学报,2022,30(08):53-57.",
    "[5] 任健,兰全祥.类型转换在Java Web中的应用浅析[J].信息技术与信息化,2022,(07):125-128.",
    "[6] 朱军.基于Java Web的编程技术论坛的设计与实现[J].电子制作,2022,30(10):51-54.",
    "[7] 李昕宇.基于Java Web的中小型医院门诊管理系统的设计与实现[J].软件,2022,43(05):131-133.",
    "[8] 杨圣彬,刘亚琼.基于Java Web的企业人员岗位调动系统的设计与实现[J].信息与电脑(理论版),2022,34(04):151-153+157.",
    "[9] A Reusable SQL Injection Detection Method for Java Web Applications[J].KSII Transactions on Internet and Information Systems,2020,14(6).",
    "[10] Santos D R P J,Silva D P K,Gonçalves P B,et al.Selenium as a Free Tool to Test for Java Web Application[J].International Journal of Advanced Engineering Research and Science,2020,7(9).",
]
blocks_ch8 = [h1("参考文献")] + [
    {"block": "paragraph", "calls": [
        {"tool": "doc_insert_paragraph_with_text",
         "args": {"text": r, "text_format": {"font_size": 10.5},
                  "paragraph_property": {"jc": "left", "line_spacing": 1.5, "line_spacing_rule": 1}}}]}
    for r in refs]

groups = [
    ("b0_abstract", blocks_abstract, 389),
    ("b1_ch1", blocks_ch1, -1),
    ("b2_ch2", blocks_ch2, -1),
    ("b3_ch3", blocks_ch3, -1),
    ("b4_ch4", blocks_ch4, -1),
    ("b5_ch5", blocks_ch5, -1),
    ("b6_ch6", blocks_ch6, -1),
    ("b7_ch7", blocks_ch7, -1),
    ("b8_ch8", blocks_ch8, -1),
]

for name, blocks, idx in groups:
    path = os.path.join(OUT, name + '.json')
    json.dump({"file_id": FID, "idx": idx, "blocks": blocks},
              open(path, 'w', encoding='utf-8'), ensure_ascii=False)
    print('written', name, len(blocks), 'blocks')
print('ALL PREPARED')
