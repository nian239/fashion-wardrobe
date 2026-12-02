package com.example.fashion.wardrobe.service;

import com.example.fashion.common.BizException;
import com.example.fashion.common.UserContext;
import com.example.fashion.play.service.BadgeService;
import com.example.fashion.product.domain.Category;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.domain.ProductSku;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.product.repository.ProductSkuMapper;
import com.example.fashion.wardrobe.domain.WardrobeItem;
import com.example.fashion.wardrobe.domain.WardrobeRoom;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import com.example.fashion.wardrobe.repository.WardrobeOutfitMapper;
import com.example.fashion.wardrobe.repository.WardrobeRoomMapper;
import com.example.fashion.wardrobe.repository.WishlistMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 衣帽间：我的衣物（资产）、场景分组、想买收藏。
 * <p>
 * 语义约定：
 * <ul>
 *   <li>衣物 = 我已经拥有的单品（订单入库 + 手动录入），product_id 可为空；</li>
 *   <li>场景分组（room）= 通勤/约会/度假 标签，衣物可以不属于任何分组；</li>
 *   <li>想买收藏 = 商城里我还没有的商品，与衣物互相独立。</li>
 * </ul>
 * 所有写操作都以 ownerType + ownerId 双重校验归属，杜绝越权。
 */
@Service
public class WardrobeService {

    /** 衣物品类：与商品同源，唯一真相源 = 后端 Category 枚举（TR-2） */
    public static final List<String> CATEGORIES = Category.codes();
    private static final List<String> SEASONS = List.of("SPRING", "SUMMER", "AUTUMN", "WINTER", "ALL");
    private static final List<String> THICKNESSES = List.of("THIN", "MEDIUM", "THICK");
    private static final List<String> OCCASIONS = List.of("COMMUTE", "CASUAL", "DATE", "SPORT", "FORMAL");
    private static final List<String> STATUSES = List.of(WardrobeItem.STATUS_ACTIVE, WardrobeItem.STATUS_RETIRED);

    private final WardrobeRoomMapper roomMapper;
    private final WardrobeItemMapper itemMapper;
    private final WardrobeOutfitMapper outfitMapper;
    private final WishlistMapper wishlistMapper;
    private final ProductMapper productMapper;
    private final ProductSkuMapper productSkuMapper;
    private final BadgeService badgeService;

    public WardrobeService(WardrobeRoomMapper roomMapper, WardrobeItemMapper itemMapper,
                           WardrobeOutfitMapper outfitMapper, WishlistMapper wishlistMapper,
                           ProductMapper productMapper, ProductSkuMapper productSkuMapper,
                           BadgeService badgeService) {
        this.roomMapper = roomMapper;
        this.itemMapper = itemMapper;
        this.outfitMapper = outfitMapper;
        this.wishlistMapper = wishlistMapper;
        this.productMapper = productMapper;
        this.productSkuMapper = productSkuMapper;
        this.badgeService = badgeService;
    }

    /* ---------------- 通用枚举校验（搭配/补齐复用） ---------------- */

    /** 品类校验：为空或非法直接抛 40000（TR-2：判定统一走 Category 枚举） */
    public static String requireCategory(String category) {
        String cat = categoryOrNull(category);
        if (cat == null) {
            throw new BizException("请指定品类（" + Category.codes() + "）");
        }
        return cat;
    }

    /** 品类归一化：空白返回 null，非法取值抛 40000 */
    public static String categoryOrNull(String category) {
        return Category.normalize(category);
    }

    /** 颜色编码 → 中文名，用于生成推荐理由文案 */
    public static String colorName(String code) {
        if (code == null) {
            return "未知色";
        }
        return switch (code) {
            case "black" -> "黑色";
            case "white" -> "白色";
            case "beige" -> "米色";
            case "navy" -> "藏蓝";
            case "gray" -> "灰色";
            case "brown" -> "棕色";
            case "khaki" -> "卡其";
            case "red" -> "红色";
            case "pink" -> "粉色";
            case "blue" -> "蓝色";
            case "green" -> "绿色";
            default -> code;
        };
    }

    /* ---------------- 场景分组（原房间） ---------------- */

    public List<Map<String, Object>> rooms() {
        List<WardrobeRoom> rooms = roomMapper.listByOwner(UserContext.OWNER_USER, UserContext.requireOwnerId());
        return rooms.stream().map(r -> {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("id", r.getId());
            view.put("roomName", r.getRoomName());
            view.put("styleTagId", r.getStyleTagId());
            view.put("coverUrl", r.getCoverUrl());
            view.put("sortNo", r.getSortNo());
            view.put("itemCount", r.getItemCount());
            return view;
        }).toList();
    }

    @Transactional
    public Map<String, Object> createRoom(String roomName, Long styleTagId, String coverUrl) {
        if (roomName == null || roomName.isBlank()) {
            throw new BizException("请给场景分组起个名字");
        }
        if (roomName.trim().length() > 20) {
            throw new BizException("场景名不超过 20 个字");
        }
        WardrobeRoom room = new WardrobeRoom();
        room.setOwnerType(UserContext.OWNER_USER);
        room.setOwnerId(UserContext.requireOwnerId());
        room.setRoomName(roomName.trim());
        room.setStyleTagId(styleTagId);
        room.setCoverUrl(coverUrl);
        room.setSortNo(roomMapper.maxSortNo(room.getOwnerType(), room.getOwnerId()) + 1);
        roomMapper.insert(room);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", room.getId());
        view.put("roomName", room.getRoomName());
        view.put("styleTagId", room.getStyleTagId());
        view.put("sortNo", room.getSortNo());
        view.put("itemCount", 0);
        return view;
    }

    @Transactional
    public Map<String, Object> updateRoom(Long roomId, String roomName, Long styleTagId, String coverUrl, Integer sortNo) {
        WardrobeRoom room = requireRoom(roomId);
        if (roomName != null && !roomName.isBlank()) {
            room.setRoomName(roomName.trim());
        }
        room.setStyleTagId(styleTagId == null ? room.getStyleTagId() : styleTagId);
        room.setCoverUrl(coverUrl == null ? room.getCoverUrl() : coverUrl);
        room.setSortNo(sortNo == null ? room.getSortNo() : sortNo);
        roomMapper.updateOwned(room);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", room.getId());
        view.put("roomName", room.getRoomName());
        view.put("styleTagId", room.getStyleTagId());
        view.put("coverUrl", room.getCoverUrl());
        view.put("sortNo", room.getSortNo());
        return view;
    }

    /**
     * 删除场景分组：FR-6 要求衣物转移到「默认」分组，不丢失；搭配仍只摘掉分组标签。
     */
    @Transactional
    public void deleteRoom(Long roomId) {
        requireRoom(roomId);
        String owner = UserContext.requireOwnerId();
        Long defaultRoomId = ensureDefaultRoom(owner);
        if (!defaultRoomId.equals(roomId)) {
            itemMapper.moveRoom(roomId, defaultRoomId, UserContext.OWNER_USER, owner);
        } else {
            itemMapper.clearRoom(roomId, UserContext.OWNER_USER, owner);
        }
        outfitMapper.clearRoom(roomId, UserContext.OWNER_USER, owner);
        roomMapper.deleteOwned(roomId, UserContext.OWNER_USER, owner);
    }

    /** 默认分组兜底：老账号可能没有默认分组，删除场景时按需创建 */
    private Long ensureDefaultRoom(String owner) {
        List<WardrobeRoom> rooms = roomMapper.listByOwner(UserContext.OWNER_USER, owner);
        for (WardrobeRoom r : rooms) {
            if ("默认".equals(r.getRoomName())) return r.getId();
        }
        WardrobeRoom room = new WardrobeRoom();
        room.setOwnerType(UserContext.OWNER_USER);
        room.setOwnerId(owner);
        room.setRoomName("默认");
        room.setSortNo(0);
        roomMapper.insert(room);
        return room.getId();
    }

    /** FR-5 批量导入：复用单件录入校验，单事务最多 20 件 */
    @Transactional
    public int batchAdd(List<ItemReq> reqs) {
        if (reqs == null || reqs.isEmpty()) throw new BizException("请至少填写一件衣物");
        if (reqs.size() > 20) throw new BizException("单批最多导入 20 件衣物");
        for (ItemReq req : reqs) addItem(req);
        return reqs.size();
    }

    /** FR-6 批量移动/淘汰/删除：逐件做归属校验，越权 40300 */
    private List<Long> requireOwnedItems(List<Long> ids) {
        if (ids == null || ids.isEmpty()) throw new BizException("请选择要操作的衣物");
        if (ids.size() > 100) throw new BizException("单次最多操作 100 件衣物");
        for (Long id : ids) {
            if (id == null) throw new BizException("衣物 ID 不合法");
            requireOwnedItem(id);
        }
        return ids;
    }

    @Transactional
    public int batchMove(List<Long> ids, Long roomId) {
        requireOwnedItems(ids);
        if (roomId != null) requireRoom(roomId);
        return itemMapper.moveOwned(ids, roomId, UserContext.OWNER_USER, UserContext.requireOwnerId());
    }

    @Transactional
    public int batchRetire(List<Long> ids) {
        requireOwnedItems(ids);
        return itemMapper.retireOwned(ids, UserContext.OWNER_USER, UserContext.requireOwnerId());
    }

    @Transactional
    public int batchDelete(List<Long> ids) {
        requireOwnedItems(ids);
        return itemMapper.deleteOwnedByIds(ids, UserContext.OWNER_USER, UserContext.requireOwnerId());
    }

    public WardrobeRoom requireRoom(Long roomId) {
        if (roomId == null) {
            throw new BizException("请指定场景分组");
        }
        WardrobeRoom room = roomMapper.findById(roomId);
        if (room == null) {
            throw BizException.notFound("场景分组不存在");
        }
        if (!UserContext.OWNER_USER.equals(room.getOwnerType()) || !UserContext.requireOwnerId().equals(room.getOwnerId())) {
            throw BizException.forbidden("无权访问该场景分组");
        }
        return room;
    }

    /** 场景分组内的衣物（保留兼容入口） */
    public List<Map<String, Object>> roomItems(Long roomId, String category) {
        requireRoom(roomId);
        return itemMapper.listByRoom(roomId, UserContext.OWNER_USER, UserContext.requireOwnerId(), categoryOrNull(category))
                .stream().map(this::itemView).toList();
    }

    /* ---------------- 我的衣物 ---------------- */

    /**
     * 我的衣物全量列表（不按房间聚合），支持品类/季节/场合/状态筛选。
     */
    public List<Map<String, Object>> items(String category, String season, String occasion, String status) {
        String st = (status == null || status.isBlank()) ? null : normalizeStatus(status);
        List<WardrobeItem> list = itemMapper.listByOwner(UserContext.OWNER_USER, UserContext.requireOwnerId(),
                categoryOrNull(category), blankToNull(season), blankToNull(occasion), st);
        List<Map<String, Object>> views = new ArrayList<>();
        for (WardrobeItem item : list) {
            views.add(itemView(item));
        }
        return views;
    }

    /** 新增衣物的入参（手动录入 / 从商品"标记已拥有"） */
    public record ItemReq(String name, String category, String colorCode, String season, String thickness,
                          String occasion, String imageUrl, String sizeLabel, Long productId, Long roomId,
                          BigDecimal purchasePrice, LocalDate purchaseDate) {
    }

    /**
     * 手动录入衣物，或从商品详情"标记为已拥有"：带 productId 时用商品快照初始化，缺失字段由商品补齐。
     * 图片允许为空（前端用主色块 + 品类首字占位），降低录入门槛。
     */
    @Transactional
    public Map<String, Object> addItem(ItemReq req) {
        String owner = UserContext.requireOwnerId();
        WardrobeItem item = new WardrobeItem();
        item.setOwnerType(UserContext.OWNER_USER);
        item.setOwnerId(owner);
        item.setSource(WardrobeItem.SOURCE_MANUAL);
        item.setStatus(WardrobeItem.STATUS_ACTIVE);

        if (req.productId() != null) {
            Product product = productMapper.findById(req.productId());
            if (product == null) {
                throw BizException.notFound("商品不存在");
            }
            // 仅在售商品可"标记已拥有"：待审/已下架/被驳回商品不应进入个人资产
            if (!"ON_SALE".equals(product.getStatus())) {
                throw new BizException("仅在售商品可标记为已拥有");
            }
            item.setProductId(product.getId());
            item.setName(product.getName());
            item.setCategory(product.getCategory());
            item.setColorCode(product.getColorCode());
            item.setSeason(product.getSeason());
            item.setImageUrl(product.getCoverUrl());
        }
        applyEditableFields(item, req.name(), req.category(), req.colorCode(), req.season(),
                req.thickness(), req.occasion(), req.imageUrl(), req.sizeLabel(),
                req.purchasePrice(), req.purchaseDate());
        validateItem(item);

        if (req.roomId() != null) {
            requireRoom(req.roomId());
            item.setRoomId(req.roomId());
        }
        item.setSeason(item.getSeason() == null ? "ALL" : item.getSeason());
        item.setThickness(item.getThickness() == null ? "MEDIUM" : item.getThickness());
        item.setOccasion(item.getOccasion() == null ? "CASUAL" : item.getOccasion());
        itemMapper.insert(item);
        badgeService.evaluateWardrobe(UserContext.userId());
        return itemView(item);
    }

    /**
     * 局部更新衣物：只有显式传入的字段被覆盖（null 表示不改）。
     */
    @Transactional
    public Map<String, Object> updateItem(Long itemId, ItemReq req) {
        WardrobeItem item = requireOwnedItem(itemId);
        applyEditableFields(item, req.name(), req.category(), req.colorCode(), req.season(),
                req.thickness(), req.occasion(), req.imageUrl(), req.sizeLabel(),
                req.purchasePrice(), req.purchaseDate());
        validateItem(item);
        if (req.roomId() != null) {
            requireRoom(req.roomId());
            item.setRoomId(req.roomId());
        }
        item.setOwnerType(UserContext.OWNER_USER);
        item.setOwnerId(UserContext.requireOwnerId());
        itemMapper.updateOwned(item);
        return itemView(item);
    }

    /** 淘汰：status → RETIRED，淘汰后的衣物不再进入搭配候选 */
    @Transactional
    public Map<String, Object> retireItem(Long itemId) {
        requireOwnedItem(itemId);
        itemMapper.updateStatusOwned(itemId, UserContext.OWNER_USER, UserContext.requireOwnerId(), WardrobeItem.STATUS_RETIRED);
        return itemView(requireOwnedItem(itemId));
    }

    @Transactional
    public void removeItem(Long itemId) {
        requireOwnedItem(itemId);
        itemMapper.deleteOwned(itemId, UserContext.OWNER_USER, UserContext.requireOwnerId());
    }

    public WardrobeItem requireOwnedItem(Long itemId) {
        WardrobeItem item = itemMapper.findById(itemId);
        if (item == null) {
            throw BizException.notFound("衣物不存在");
        }
        if (!UserContext.OWNER_USER.equals(item.getOwnerType()) || !UserContext.requireOwnerId().equals(item.getOwnerId())) {
            throw BizException.forbidden("无权操作该衣物");
        }
        return item;
    }

    /* ---------------- 想买收藏 ---------------- */

    public List<Map<String, Object>> wishlist() {
        List<Long> ids = wishlistMapper.findProductIds(UserContext.OWNER_USER, UserContext.requireOwnerId());
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<Long, Product> map = new LinkedHashMap<>();
        productMapper.findByIds(ids).forEach(p -> map.put(p.getId(), p));
        List<Map<String, Object>> list = new ArrayList<>();
        for (Long id : ids) {
            Product p = map.get(id);
            if (p == null) {
                continue;
            }
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("productId", p.getId());
            view.put("name", p.getName());
            view.put("price", p.getPrice());
            view.put("coverUrl", p.getCoverUrl());
            view.put("category", p.getCategory());
            view.put("colorCode", p.getColorCode());
            view.put("status", p.getStatus());
            list.add(view);
        }
        return list;
    }

    @Transactional
    public void addWishlist(Long productId) {
        Product product = productMapper.findById(productId);
        if (product == null) {
            throw BizException.notFound("商品不存在");
        }
        // 仅在售商品可收藏：待审/下架商品不应进入想买列表
        if (!"ON_SALE".equals(product.getStatus())) {
            throw new BizException("仅在售商品可加入想买收藏");
        }
        if (wishlistMapper.countExists(UserContext.OWNER_USER, UserContext.requireOwnerId(), productId) > 0) {
            throw BizException.conflict("已经收藏过了");
        }
        wishlistMapper.insert(UserContext.OWNER_USER, UserContext.requireOwnerId(), productId);
        badgeService.evaluateCollection(UserContext.userId());
    }

    @Transactional
    public void removeWishlist(Long productId) {
        wishlistMapper.delete(UserContext.OWNER_USER, UserContext.requireOwnerId(), productId);
    }

    public Map<String, Object> state(Long productId) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("inWishlist", wishlistMapper.countExists(UserContext.OWNER_USER, UserContext.requireOwnerId(), productId) > 0);
        return data;
    }

    /* ---------------- 尺码到货提醒订阅 ---------------- */

    /** 订阅一个缺货尺码；一期每商品只订阅一个尺码（uk_wishlist 限制）。 */
    @Transactional
    public void subscribeAlert(Long productId, Long skuId) {
        Product product = productMapper.findById(productId);
        if (product == null) {
            throw BizException.notFound("商品不存在");
        }
        if (!"ON_SALE".equals(product.getStatus())) {
            throw new BizException("仅在售商品可订阅到货提醒");
        }
        if (skuId == null) {
            throw new BizException("请选择要关注的尺码");
        }
        ProductSku sku = productSkuMapper.findById(skuId);
        if (sku == null || !sku.getProductId().equals(productId)) {
            throw new BizException("该尺码不属于此商品");
        }
        if (sku.getStock() != null && sku.getStock() > 0) {
            throw new BizException("仅可为缺货尺码订阅提醒");
        }
        String ownerId = UserContext.requireOwnerId();
        if (wishlistMapper.countExists(UserContext.OWNER_USER, ownerId, productId) == 0) {
            wishlistMapper.insert(UserContext.OWNER_USER, ownerId, productId);
            badgeService.evaluateCollection(UserContext.userId());
            }
            wishlistMapper.updateAlert(ownerId, productId, skuId, sku.getSizeLabel(), 1);
    }

    @Transactional
    public void offAlert(Long productId) {
        wishlistMapper.updateAlert(UserContext.requireOwnerId(), productId, null, null, 0);
    }

    public Map<String, Object> alertState(Long productId) {
        String ownerId = UserContext.requireOwnerId();
        Map<String, Object> row = wishlistMapper.findAlertState(ownerId, productId);
        // MySQL Connector/J 可能把 TINYINT(1) 映射为 Boolean，两种类型都要兼容
        Object flag = row == null ? null : row.get("alertEnabled");
        boolean enabled = flag instanceof Number n ? n.intValue() == 1 : Boolean.TRUE.equals(flag);
        List<Map<String, Object>> watched = new ArrayList<>();
        if (enabled && row.get("watchedSkuId") != null) {
            Long skuId = ((Number) row.get("watchedSkuId")).longValue();
            ProductSku sku = productSkuMapper.findById(skuId);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("skuId", skuId);
            item.put("size", row.get("watchedSize"));
            item.put("stock", sku == null ? 0 : sku.getStock());
            watched.add(item);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("enabled", enabled);
        data.put("watchedSkus", watched);
        return data;
    }

    /* ---------------- 内部工具 ---------------- */

    private void applyEditableFields(WardrobeItem item, String name, String category, String colorCode,
                                     String season, String thickness, String occasion,
                                     String imageUrl, String sizeLabel,
                                     BigDecimal purchasePrice, LocalDate purchaseDate) {
        if (notBlank(name)) {
            item.setName(name.trim());
        }
        if (notBlank(category)) {
            item.setCategory(categoryOrNull(category));
        } else if (item.getCategory() != null) {
            item.setCategory(categoryOrNull(item.getCategory()));
        }
        if (notBlank(colorCode)) {
            item.setColorCode(colorCode.trim());
        }
        if (notBlank(season)) {
            item.setSeason(normalizeEnum(season, SEASONS, "季节必须是 SPRING/SUMMER/AUTUMN/WINTER/ALL 之一"));
        }
        if (notBlank(thickness)) {
            item.setThickness(normalizeEnum(thickness, THICKNESSES, "厚薄必须是 THIN/MEDIUM/THICK 之一"));
        }
        if (notBlank(occasion)) {
            item.setOccasion(normalizeEnum(occasion, OCCASIONS, "场合必须是 COMMUTE/CASUAL/DATE/SPORT/FORMAL 之一"));
        }
        if (notBlank(imageUrl)) {
            item.setImageUrl(imageUrl.trim());
        }
        if (notBlank(sizeLabel)) {
            item.setSizeLabel(sizeLabel.trim());
        }
        if (purchasePrice != null) {
            if (purchasePrice.compareTo(BigDecimal.ZERO) < 0) throw new BizException("入手价不能为负数");
            item.setPurchasePrice(purchasePrice);
        }
        if (purchaseDate != null) item.setPurchaseDate(purchaseDate);
    }

    private void validateItem(WardrobeItem item) {
        if (!notBlank(item.getName())) {
            throw new BizException("请填写衣物名称");
        }
        if (item.getCategory() == null || !Category.isValid(item.getCategory())) {
            throw new BizException("品类必须是 " + Category.codes() + " 之一");
        }
        if (!notBlank(item.getColorCode())) {
            throw new BizException("请选择衣物主色（颜色协调计算的核心输入）");
        }
    }

    private Map<String, Object> itemView(WardrobeItem item) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", item.getId());
        view.put("name", item.getName());
        view.put("category", item.getCategory());
        view.put("colorCode", item.getColorCode());
        view.put("season", item.getSeason());
        view.put("thickness", item.getThickness());
        view.put("occasion", item.getOccasion());
        view.put("imageUrl", item.getImageUrl());
        view.put("sizeLabel", item.getSizeLabel());
        view.put("source", item.getSource());
        view.put("status", item.getStatus());
        view.put("productId", item.getProductId());
        view.put("roomId", item.getRoomId());
        view.put("orderId", item.getOrderId());
        view.put("orderItemId", item.getOrderItemId());
        view.put("purchasePrice", item.getPurchasePrice());
        view.put("purchaseDate", item.getPurchaseDate());
        view.put("wearCount", item.getWearCount());
        view.put("createdAt", item.getCreatedAt());
        return view;
    }

    private String normalizeStatus(String status) {
        String up = status.trim().toUpperCase();
        if (!STATUSES.contains(up)) {
            throw new BizException("状态必须是 ACTIVE 或 RETIRED 之一");
        }
        return up;
    }

    private String normalizeEnum(String value, List<String> allowed, String message) {
        String up = value.trim().toUpperCase();
        if (!allowed.contains(up)) {
            throw new BizException(message);
        }
        return up;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String blankToNull(String value) {
        return notBlank(value) ? value.trim() : null;
    }
}
