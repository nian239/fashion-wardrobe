# -*- coding: utf-8 -*-
"""生成《软件项目综合报告》全部插图（matplotlib，中文字体微软雅黑）"""
import os
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
import matplotlib.patches as mp
from matplotlib.patches import FancyBboxPatch

plt.rcParams['font.sans-serif'] = ['Microsoft YaHei']
plt.rcParams['axes.unicode_minus'] = False

OUT = r'E:\code\projects\clo\docs\report-figs'
os.makedirs(OUT, exist_ok=True)

C_ACTOR = '#4A5568'
C_BOX_F = '#E8F0FE'
C_BOX_E = '#4A6FA5'
C_ELL_F = '#FDF2E9'
C_ELL_E = '#C77B4F'
C_STORE = '#E6F4EA'
C_STORE_E = '#3E8E5A'
LW = 1.3

# ---------- 通用元件 ----------
def actor(ax, x, y, name):
    r = 0.045
    ax.add_patch(plt.Circle((x, y + 0.16), r, fill=False, lw=LW, ec=C_ACTOR))
    ax.plot([x, x], [y + 0.115, y - 0.03], color=C_ACTOR, lw=LW)
    ax.plot([x - 0.07, x + 0.07], [y + 0.06, y + 0.06], color=C_ACTOR, lw=LW)
    ax.plot([x, x - 0.055], [y - 0.03, y - 0.13], color=C_ACTOR, lw=LW)
    ax.plot([x, x + 0.055], [y - 0.03, y - 0.13], color=C_ACTOR, lw=LW)
    ax.text(x, y - 0.19, name, ha='center', va='top', fontsize=10.5)

def usecase(ax, x, y, text, w=0.155, h=0.075):
    ax.add_patch(mp.Ellipse((x, y), w, h, fc=C_ELL_F, ec=C_ELL_E, lw=LW))
    ax.text(x, y, text, ha='center', va='center', fontsize=9)

def box(ax, x, y, w, h, text, fs=10, fc=C_BOX_F, ec=C_BOX_E):
    ax.add_patch(FancyBboxPatch((x - w / 2, y - h / 2), w, h,
                 boxstyle='round,pad=0.012', fc=fc, ec=ec, lw=LW))
    ax.text(x, y, text, ha='center', va='center', fontsize=fs)

def store(ax, x, y, w, h, text, fs=9.5):
    ax.add_patch(mp.Rectangle((x - w / 2, y - h / 2), w, h, fc=C_STORE, ec=C_STORE_E, lw=LW))
    ax.plot([x - w / 2, x + w / 2], [y + h / 2 - 0.045, y + h / 2 - 0.045], color=C_STORE_E, lw=LW)
    ax.text(x, y - 0.012, text, ha='center', va='center', fontsize=fs)

def arrow(ax, x1, y1, x2, y2, label=None, lo=0.0):
    ax.annotate('', xy=(x2, y2), xytext=(x1, y1),
                arrowprops=dict(arrowstyle='-|>', color='#555', lw=LW,
                                shrinkA=2, shrinkB=2))
    if label:
        ax.text((x1 + x2) / 2, (y1 + y2) / 2 + lo, label, ha='center',
                va='bottom', fontsize=8.5, color='#333')

def blank(figsize=(7.6, 4.6), xlim=(0, 1), ylim=(0, 1)):
    fig, ax = plt.subplots(figsize=figsize, dpi=150)
    ax.set_xlim(*xlim); ax.set_ylim(*ylim); ax.axis('off')
    return fig, ax

def save(fig, name):
    fig.savefig(os.path.join(OUT, name), bbox_inches='tight',
                facecolor='white', pad_inches=0.06)
    plt.close(fig)
    print('saved', name)

# ---------- 图 2.1 游客注册登录用例 ----------
fig, ax = blank((6.8, 4.2))
actor(ax, 0.10, 0.52, '游客')
usecase(ax, 0.42, 0.82, '注册账号')
usecase(ax, 0.42, 0.62, '登录系统')
usecase(ax, 0.42, 0.42, '浏览商品')
usecase(ax, 0.42, 0.22, '查看尺码推荐')
usecase(ax, 0.78, 0.82, '校验信息合法性', w=0.18)
arrow(ax, 0.135, 0.56, 0.335, 0.80)
arrow(ax, 0.135, 0.52, 0.335, 0.62)
arrow(ax, 0.135, 0.48, 0.335, 0.42)
arrow(ax, 0.135, 0.42, 0.335, 0.22)
arrow(ax, 0.50, 0.82, 0.685, 0.82, '<<extend>>', 0.012)
ax.set_title('图 2.1  游客注册登录用例图', fontsize=11.5, y=-0.06)
save(fig, 'fig2_1.png')

# ---------- 图 2.2 用户衣橱搭配用例 ----------
fig, ax = blank((7.4, 4.4))
actor(ax, 0.09, 0.5, '普通用户')
usecase(ax, 0.40, 0.86, '维护身材档案', w=0.17)
usecase(ax, 0.40, 0.68, '手动录入衣物', w=0.17)
usecase(ax, 0.40, 0.50, '确认收货自动入库', w=0.20)
usecase(ax, 0.40, 0.32, '挑选搭配并保存', w=0.18)
usecase(ax, 0.40, 0.14, '缺件补齐去商城', w=0.19)
usecase(ax, 0.78, 0.50, '按颜色协调度推荐', w=0.21)
arrow(ax, 0.125, 0.55, 0.305, 0.85)
arrow(ax, 0.125, 0.52, 0.305, 0.67)
arrow(ax, 0.125, 0.50, 0.30, 0.50)
arrow(ax, 0.125, 0.47, 0.305, 0.32)
arrow(ax, 0.125, 0.44, 0.305, 0.14)
arrow(ax, 0.50, 0.50, 0.67, 0.50, '<<include>>', 0.012)
ax.set_title('图 2.2  用户衣帽间用例图', fontsize=11.5, y=-0.06)
save(fig, 'fig2_2.png')

# ---------- 图 2.3 商家工作台用例 ----------
fig, ax = blank((6.8, 4.2))
actor(ax, 0.10, 0.5, '商家')
usecase(ax, 0.44, 0.82, '发布商品')
usecase(ax, 0.44, 0.60, '修改价格与库存')
usecase(ax, 0.44, 0.38, '订单发货', )
usecase(ax, 0.44, 0.16, '查看经营概览', w=0.18)
usecase(ax, 0.80, 0.38, '填写快递公司\n与运单号', w=0.19, h=0.10)
arrow(ax, 0.135, 0.53, 0.365, 0.80)
arrow(ax, 0.135, 0.51, 0.365, 0.60)
arrow(ax, 0.135, 0.49, 0.365, 0.38)
arrow(ax, 0.135, 0.47, 0.365, 0.16)
arrow(ax, 0.51, 0.38, 0.70, 0.38, '<<include>>', 0.012)
ax.set_title('图 2.3  商家工作台用例图', fontsize=11.5, y=-0.06)
save(fig, 'fig2_3.png')

# ---------- 图 2.4 管理员用例 ----------
fig, ax = blank((6.8, 4.4))
actor(ax, 0.10, 0.5, '管理员')
usecase(ax, 0.44, 0.86, '商品审核上下架', w=0.18)
usecase(ax, 0.44, 0.64, '商家入驻审核', w=0.18)
usecase(ax, 0.44, 0.42, '用户账号管理', w=0.18)
usecase(ax, 0.44, 0.20, '推荐参数与\n色彩协调配置', w=0.20, h=0.11)
usecase(ax, 0.80, 0.64, '升级用户为商家\n并自动开店', w=0.21, h=0.11)
arrow(ax, 0.135, 0.53, 0.36, 0.85)
arrow(ax, 0.135, 0.51, 0.36, 0.64)
arrow(ax, 0.135, 0.49, 0.36, 0.42)
arrow(ax, 0.135, 0.47, 0.36, 0.20)
arrow(ax, 0.53, 0.64, 0.69, 0.64, '<<extend>>', 0.012)
ax.set_title('图 2.4  管理员平台管理用例图', fontsize=11.5, y=-0.06)
save(fig, 'fig2_4.png')

# ---------- 功能结构图 ----------
def tree(ax, root, children, x=0.5, y=0.88, cw=0.115, cy=0.38, w=0.17, h=0.09):
    box(ax, x, y, 0.34, 0.1, root, fs=11.5)
    n = len(children)
    xs = [0.5 + (i - (n - 1) / 2) * cw * (n / max(n - 1, 1)) * (n - 1) * 0.55 / max(n - 1, 1) if n > 1 else 0.5 for i in range(n)]
    xs = [0.5 + (i - (n - 1) / 2) * 2 * 0.42 / max(n - 1, 1) for i in range(n)]
    for cx, c in zip(xs, children):
        ax.plot([x, x], [y - 0.05, y - 0.16], color='#555', lw=LW)
        ax.plot([min(xs), max(xs)], [y - 0.16, y - 0.16], color='#555', lw=LW)
        ax.plot([cx, cx], [y - 0.16, cy + h / 2], color='#555', lw=LW)
        box(ax, cx, cy, w, h, c, fs=9.5)
    return xs

# 图 2.5 前台功能结构
fig, ax = blank((8.2, 3.4), (0, 1), (0, 1))
box(ax, 0.5, 0.86, 0.36, 0.12, '女性服饰商城前台', fs=12)
kids = ['商品浏览', '尺码推荐', '购物车', '订单支付', '衣帽间', '个人中心']
xs = [0.5 + (i - 2.5) * 0.155 for i in range(6)]
ax.plot([0.5, 0.5], [0.80, 0.68], color='#555', lw=LW)
ax.plot([xs[0], xs[-1]], [0.68, 0.68], color='#555', lw=LW)
for cx, c in zip(xs, kids):
    ax.plot([cx, cx], [0.68, 0.52], color='#555', lw=LW)
    box(ax, cx, 0.44, 0.14, 0.11, c, fs=9.5)
    if c == '衣帽间':
        sub = ['我的衣物', '我的搭配', '缺件补齐']
        for j, s in enumerate(sub):
            sx = cx + (j - 1) * 0.085
            ax.plot([cx, cx], [0.385, 0.30], color='#555', lw=LW)
            ax.plot([cx - 0.085, cx + 0.085], [0.30, 0.30], color='#555', lw=LW)
            ax.plot([sx, sx], [0.30, 0.24], color='#555', lw=LW)
            ax.text(sx, 0.19, s, ha='center', va='top', fontsize=8.2,
                    bbox=dict(boxstyle='round,pad=0.25', fc='#FFF7ED', ec='#C77B4F', lw=1.0))
ax.set_ylim(0.05, 0.95)
ax.set_title('图 2.5  前台系统功能结构图', fontsize=11.5, y=-0.08)
save(fig, 'fig2_5.png')

# 图 2.6 后台功能结构
fig, ax = blank((8.2, 3.6), (0, 1), (0, 1))
def sbox(ax, x, y, w, h, text, fs=9.5):
    ax.add_patch(FancyBboxPatch((x - w / 2, y - h / 2), w, h,
                 boxstyle='round,pad=0.004', fc=C_BOX_F, ec=C_BOX_E, lw=LW))
    ax.text(x, y, text, ha='center', va='center', fontsize=fs)
sbox(ax, 0.25, 0.86, 0.22, 0.12, '管理后台', fs=12)
sbox(ax, 0.75, 0.86, 0.22, 0.12, '商家工作台', fs=12)
for x0, kids in [
    (0.25, ['商品审核', '商家审核', '用户管理', '参数配置']),
    (0.75, ['经营概览', '商品管理', '订单发货', '店铺信息'])]:
    xs = [x0 + (i - 1.5) * 0.121 for i in range(4)]
    ax.plot([x0, x0], [0.80, 0.66], color='#555', lw=LW)
    ax.plot([xs[0], xs[-1]], [0.66, 0.66], color='#555', lw=LW)
    for cx, c in zip(xs, kids):
        ax.plot([cx, cx], [0.66, 0.51], color='#555', lw=LW)
        sbox(ax, cx, 0.45, 0.105, 0.11, c, fs=9.5)
ax.set_ylim(0.2, 0.95)
ax.set_title('图 2.6  后台管理系统功能结构图', fontsize=11.5, y=-0.08)
save(fig, 'fig2_6.png')

# ---------- 图 2.7 顶层数据流 ----------
fig, ax = blank((7.6, 4.0))
actor(ax, 0.10, 0.62, '游客/用户')
actor(ax, 0.10, 0.22, '商家')
actor(ax, 0.90, 0.40, '管理员')
box(ax, 0.5, 0.40, 0.30, 0.28, '女性服饰电商与\n智能穿搭衣帽间\n系统  P0', fs=10.5)
arrow(ax, 0.145, 0.60, 0.35, 0.48, '购物/搭配请求', 0.02)
arrow(ax, 0.35, 0.33, 0.145, 0.30, '商品/物流信息', 0.02)
arrow(ax, 0.145, 0.24, 0.35, 0.38, '商品供给', -0.03)
arrow(ax, 0.66, 0.44, 0.85, 0.42, '运营数据', -0.03)
arrow(ax, 0.85, 0.36, 0.66, 0.34, '审核指令', -0.03)
ax.set_title('图 2.7  系统顶层数据流程图', fontsize=11.5, y=-0.06)
save(fig, 'fig2_7.png')

# ---------- 图 2.8 第二层数据流 ----------
fig, ax = blank((8.4, 4.6), (0, 1), (0, 1))
actor(ax, 0.08, 0.62, '用户')
box(ax, 0.32, 0.78, 0.17, 0.11, 'P1 商品浏览\n与推荐', fs=9.5)
box(ax, 0.58, 0.78, 0.17, 0.11, 'P2 购物车\n管理', fs=9.5)
box(ax, 0.84, 0.78, 0.15, 0.11, 'P3 订单与\n支付', fs=9.5)
box(ax, 0.32, 0.36, 0.17, 0.11, 'P4 衣橱管理\n与搭配', fs=9.5)
box(ax, 0.58, 0.36, 0.17, 0.11, 'P5 商家\n工作台', fs=9.5)
box(ax, 0.84, 0.36, 0.15, 0.11, 'P6 平台\n管理', fs=9.5)
store(ax, 0.32, 0.10, 0.22, 0.12, 'D1 商品库')
store(ax, 0.58, 0.10, 0.22, 0.12, 'D2 订单库')
store(ax, 0.84, 0.10, 0.22, 0.12, 'D3 衣橱库')
arrow(ax, 0.115, 0.62, 0.235, 0.75, '查询/推荐请求', 0.015)
arrow(ax, 0.115, 0.60, 0.495, 0.75, '加购', 0.01)
arrow(ax, 0.405, 0.78, 0.495, 0.78, '选购清单', 0.012)
arrow(ax, 0.665, 0.78, 0.765, 0.78, '结算', 0.012)
arrow(ax, 0.115, 0.58, 0.235, 0.40, '录入/搭配', 0.01)
arrow(ax, 0.405, 0.36, 0.495, 0.36)
arrow(ax, 0.58, 0.415, 0.58, 0.47, '', 0)
arrow(ax, 0.765, 0.36, 0.665, 0.36)
arrow(ax, 0.235, 0.31, 0.235, 0.165, '', 0)
arrow(ax, 0.58, 0.305, 0.58, 0.165)
arrow(ax, 0.765, 0.305, 0.84, 0.165)
ax.set_title('图 2.8  系统第二层数据流程图', fontsize=11.5, y=-0.05)
save(fig, 'fig2_8.png')

# ---------- 图 2.9 第三层：下单收货入库 ----------
fig, ax = blank((8.4, 3.6), (0, 1), (0, 1))
actor(ax, 0.08, 0.5, '用户')
box(ax, 0.28, 0.72, 0.16, 0.12, '3.1 提交订单\n扣减库存', fs=9)
box(ax, 0.50, 0.72, 0.16, 0.12, '3.2 支付\n（模拟回调）', fs=9)
box(ax, 0.72, 0.72, 0.16, 0.12, '3.3 商家发货\n填写运单', fs=9)
box(ax, 0.92, 0.72, 0.13, 0.12, '3.4 确认\n收货', fs=9)
box(ax, 0.92, 0.30, 0.13, 0.12, '3.5 衣橱\n自动入库', fs=9)
store(ax, 0.28, 0.28, 0.20, 0.12, 'D2 订单库')
store(ax, 0.60, 0.30, 0.20, 0.12, 'D3 衣橱库')
arrow(ax, 0.115, 0.52, 0.21, 0.68, '下单', 0.02)
arrow(ax, 0.36, 0.72, 0.42, 0.72, '', 0)
arrow(ax, 0.58, 0.72, 0.64, 0.72)
arrow(ax, 0.80, 0.72, 0.855, 0.72)
arrow(ax, 0.985, 0.66, 0.985, 0.36)
arrow(ax, 0.855, 0.30, 0.70, 0.30)
arrow(ax, 0.50, 0.30, 0.38, 0.28, '写入 order_item 快照', 0.015)
ax.set_title('图 2.9  订单收货入库子系统（第三层）数据流程图', fontsize=11.5, y=-0.06)
save(fig, 'fig2_9.png')

# ---------- 实体图 ----------
def entity_fig(name, en_name, attrs, fname, out):
    n = len(attrs)
    fig, ax = blank((6.6, 4.4), (-1, 1), (-1, 1))
    ax.add_patch(mp.Rectangle((-0.30, -0.13), 0.60, 0.26, fc='#EDE7F6', ec='#5E35B1', lw=1.6))
    ax.text(0, 0.02, name, ha='center', va='center', fontsize=14, weight='bold')
    ax.text(0, -0.08, en_name, ha='center', va='center', fontsize=10, color='#5E35B1')
    import math
    for i, a in enumerate(attrs):
        ang = math.pi * (i + 1) / (n + 1)
        x, y = -math.cos(ang) * 0.82, math.sin(ang) * 0.80
        ax.add_patch(mp.Ellipse((x, y), 0.34, 0.17, fc=C_ELL_F, ec=C_ELL_E, lw=LW))
        ax.text(x, y, a, ha='center', va='center', fontsize=9)
        ax.plot([x * 0.86, 0 if abs(x) < 0.3 else x * 0.36], [y * 0.86, y * 0.13],
                color='#888', lw=1.0)
        ax.plot([x * 0.36, 0.30 if x > 0 else -0.30], [y * 0.13, 0], color='#888', lw=1.0)
    ax.set_title(fname, fontsize=11.5, y=-0.04)
    save(fig, out)

entity_fig('用户', 'user', ['用户ID', '用户名', '密码', '昵称', '角色', '状态', '注册时间'], '图 3.1 用户实体图', 'fig3_1.png')
entity_fig('商品', 'product', ['商品ID', '名称', '副标题', '价格', '品类', '主色', '销量', '状态'], '图 3.2 商品实体图', 'fig3_2.png')
entity_fig('订单', 'orders', ['订单ID', '用户ID', '金额', '收货人', '地址', '电话', '状态', '快递单号'], '图 3.3 订单实体图', 'fig3_3.png')
entity_fig('订单项', 'order_item', ['订单项ID', '订单ID', 'SKU ID', '商品快照', '单价', '数量'], '图 3.4 订单项实体图', 'fig3_4.png')
entity_fig('衣橱衣物', 'wardrobe_item', ['衣物ID', '归属用户', '名称', '品类', '颜色', '季节', '来源', '状态'], '图 3.5 衣橱衣物实体图', 'fig3_5.png')

# ---------- 图 3.6 局部 E-R ----------
fig, ax = blank((7.8, 4.2), (0, 1), (0, 1))
def ent(ax, x, y, t):
    ax.add_patch(mp.Rectangle((x - 0.09, y - 0.06), 0.18, 0.12, fc='#EDE7F6', ec='#5E35B1', lw=1.5))
    ax.text(x, y, t, ha='center', va='center', fontsize=11, weight='bold')
def rel(ax, x, y, t, w=0.12):
    ax.add_patch(mp.Polygon([[x, y + 0.07], [x + w, y], [x, y - 0.07], [x - w, y]],
                fc=C_ELL_F, ec=C_ELL_E, lw=LW))
    ax.text(x, y, t, ha='center', va='center', fontsize=9)
ent(ax, 0.18, 0.62, '用户')
ent(ax, 0.18, 0.24, '商品')
rel(ax, 0.42, 0.62, '下单')
rel(ax, 0.42, 0.24, '包含')
ent(ax, 0.66, 0.62, '订单')
ent(ax, 0.66, 0.24, '订单项')
rel(ax, 0.85, 0.43, '生成')
ax.plot([0.27, 0.30, 0.30], [0.62, 0.62, 0.62], color='#888', lw=LW)
ax.plot([0.27, 0.30], [0.62, 0.62], color='#888', lw=LW)
ax.plot([0.27, 0.30], [0.24, 0.24], color='#888', lw=LW)
ax.plot([0.30, 0.30, 0.54], [0.62, 0.50, 0.62], color='#888', lw=1)
ax.plot([0.51, 0.57], [0.62, 0.62], color='#888', lw=LW)
ax.plot([0.51, 0.57], [0.24, 0.24], color='#888', lw=LW)
ax.plot([0.30, 0.30, 0.54], [0.24, 0.32, 0.24], color='#888', lw=1)
ax.plot([0.75, 0.75, 0.80], [0.55, 0.47, 0.43], color='#888', lw=LW)
ax.plot([0.75, 0.75, 0.80], [0.31, 0.39, 0.43], color='#888', lw=LW)
ax.text(0.33, 0.665, '1:n', fontsize=9, color='#333')
ax.text(0.33, 0.285, '1:n', fontsize=9, color='#333')
ax.text(0.87, 0.47, '1:n', fontsize=9, color='#333')
ax.set_title('图 3.6  用户下单局部 E-R 图', fontsize=11.5, y=-0.05)
save(fig, 'fig3_6.png')

# ---------- 图 3.7 总体 E-R ----------
fig, ax = blank((9.0, 5.4), (-0.06, 1.02), (-0.03, 1.03))
ents = {'用户': (0.15, 0.85), '衣橱衣物': (0.55, 0.85), '搭配': (0.88, 0.85),
        '订单': (0.15, 0.52), '商品SKU': (0.55, 0.52), '订单项': (0.88, 0.52),
        '商家': (0.15, 0.18), '商品': (0.55, 0.18), '想买收藏': (0.88, 0.18)}
for t, (x, y) in ents.items():
    w = 0.15 if len(t) <= 3 else 0.17
    ax.add_patch(mp.Rectangle((x - w / 2, y - 0.05), w, 0.10, fc='#EDE7F6', ec='#5E35B1', lw=1.4, zorder=3))
    ax.text(x, y, t, ha='center', va='center', fontsize=10.5, weight='bold', zorder=4)

def rel_dia(x, y, t):
    ax.add_patch(mp.Polygon([[x, y + 0.055], [x + 0.09, y], [x, y - 0.055], [x - 0.09, y]],
                fc=C_ELL_F, ec=C_ELL_E, lw=1.1, zorder=4))
    ax.text(x, y, t, ha='center', va='center', fontsize=8.5, zorder=5)

def link(a, b, label, dx=0.0, dy=0.0, poly=None, dpos=None):
    x1, y1 = ents[a]; x2, y2 = ents[b]
    if poly:
        pts = poly
    else:
        pts = [(x1, y1), ((x1 + x2) / 2 + dx, (y1 + y2) / 2 + dy), (x2, y2)]
    ax.plot([p[0] for p in pts], [p[1] for p in pts], color='#999', lw=1.0, zorder=2)
    mx, my = dpos if dpos else pts[1]
    rel_dia(mx, my, label)

link('用户', '订单', '提交')
link('用户', '衣橱衣物', '拥有')
link('订单', '订单项', '包含', dx=-0.17)
link('订单项', '商品SKU', '对应')
link('商品', '商品SKU', '细分')
link('衣橱衣物', '搭配', '组成')
link('用户', '商家', '入驻升级',
     poly=[(0.15, 0.85), (0.02, 0.515), (0.15, 0.18)], dpos=(0.02, 0.515))
link('商家', '商品', '供货')
link('订单', '衣橱衣物', '收货入库')
link('用户', '想买收藏', '收藏',
     poly=[(0.15, 0.85), (0.15, 0.07), (0.515, 0.07), (0.88, 0.07), (0.88, 0.18)],
     dpos=(0.515, 0.07))
ax.set_title('图 3.7  系统总体 E-R 图', fontsize=11.5, y=-0.03)
save(fig, 'fig3_7.png')

# ---------- 图 6.1 订单状态机 ----------
fig, ax = blank((8.6, 4.0), (0, 1), (0, 1))
states = [('待支付', 0.10, 0.62), ('已支付', 0.30, 0.62), ('待发货', 0.52, 0.62),
          ('已发货', 0.74, 0.62), ('已完成', 0.92, 0.62),
          ('已取消', 0.30, 0.24), ('退款中', 0.74, 0.24)]
for t, x, y in states:
    fc = '#E6F4EA' if t == '已完成' else ('#FDE8E8' if t in ('已取消', '退款中') else C_BOX_F)
    ec = C_STORE_E if t == '已完成' else ('#C0564F' if t in ('已取消', '退款中') else C_BOX_E)
    box(ax, x, y, 0.14, 0.11, t, fs=10, fc=fc, ec=ec)
pts = {t: (x, y) for t, x, y in states}
def sa(a, b, label='', dy=0.055, via=None):
    x1, y1 = pts[a]; x2, y2 = pts[b]
    if via:
        xs, ys = via
        ax.annotate('', xy=(x2, y2 + dy), xytext=(xs, ys),
                    arrowprops=dict(arrowstyle='-|>', color='#555', lw=LW, shrinkA=0, shrinkB=4))
        ax.plot([x1, xs], [y1 + dy, ys], color='#555', lw=LW)
    else:
        ax.annotate('', xy=(x2 - 0.075, y2 + dy), xytext=(x1 + 0.075, y1 + dy),
                    arrowprops=dict(arrowstyle='-|>', color='#555', lw=LW, shrinkA=0, shrinkB=0))
    ax.text((x1 + x2) / 2, (y1 + y2) / 2 + dy + 0.015, label, ha='center', fontsize=8.5, color='#333')
sa('待支付', '已支付', '支付成功')
sa('已支付', '待发货', '发货回调(5s)')
sa('待发货', '已发货', '商家发货')
sa('已发货', '已完成', '确认收货')
sa('待支付', '已取消', '超时取消', via=(0.30, 0.40))
sa('已支付', '退款中', '申请退款', via=(0.74, 0.40))
ax.text(0.945, 0.50, '触发衣橱自动入库', fontsize=8.5, color='#3E8E5A', ha='center')
ax.set_title('图 6.1  订单状态机图', fontsize=11.5, y=-0.05)
save(fig, 'fig6_1.png')

print('ALL DONE, files:', len(os.listdir(OUT)))
