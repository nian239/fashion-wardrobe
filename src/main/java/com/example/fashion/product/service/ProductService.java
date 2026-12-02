package com.example.fashion.product.service;

import com.example.fashion.common.BizException;
import com.example.fashion.common.PageParams;
import com.example.fashion.common.SecurityAuditService;
import com.example.fashion.common.PageResult;
import com.example.fashion.common.UserContext;
import com.example.fashion.merchant.domain.Merchant;
import com.example.fashion.merchant.domain.Shop;
import com.example.fashion.merchant.repository.MerchantMapper;
import com.example.fashion.merchant.repository.ShopMapper;
import com.example.fashion.merchant.service.MerchantService;
import com.example.fashion.notification.service.RestockAlertService;
import com.example.fashion.product.domain.Category;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.domain.ProductImage;
import com.example.fashion.product.domain.ProductSchedule;
import com.example.fashion.product.domain.ProductSku;
import com.example.fashion.product.domain.ProductTagRow;
import com.example.fashion.product.domain.SizeSpec;
import com.example.fashion.product.domain.Tag;
import com.example.fashion.product.repository.ProductImageMapper;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.product.repository.ProductScheduleMapper;
import com.example.fashion.product.repository.ProductSkuMapper;
import com.example.fashion.product.repository.SizeSpecMapper;
import com.example.fashion.product.repository.TagMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class ProductService {

    /** 改价改库存的乐观锁重试次数 */
    private static final int MAX_STOCK_RETRY = 3;
    /** 单个商品图册上限 */
    public static final int MAX_PRODUCT_IMAGES = 8;

    private final ProductMapper productMapper;
    private final ProductScheduleMapper scheduleMapper;
    private final ProductImageMapper productImageMapper;
    private final ProductSkuMapper skuMapper;
    private final SizeSpecMapper sizeSpecMapper;
    private final TagMapper tagMapper;
    private final ShopMapper shopMapper;
    private final MerchantMapper merchantMapper;
    private final MerchantService merchantService;
    private final RestockAlertService restockAlertService;
    /** 安全审计日志（改价等敏感操作） */
    private final SecurityAuditService securityAuditService;

    public ProductService(ProductMapper productMapper, ProductScheduleMapper scheduleMapper,
                          ProductImageMapper productImageMapper,
                          ProductSkuMapper skuMapper, SizeSpecMapper sizeSpecMapper,
                          TagMapper tagMapper, ShopMapper shopMapper, MerchantMapper merchantMapper,
                          MerchantService merchantService, RestockAlertService restockAlertService,
                          SecurityAuditService securityAuditService) {
        this.productMapper = productMapper;
        this.scheduleMapper = scheduleMapper;
        this.productImageMapper = productImageMapper;
        this.skuMapper = skuMapper;
        this.sizeSpecMapper = sizeSpecMapper;
        this.tagMapper = tagMapper;
        this.shopMapper = shopMapper;
        this.merchantMapper = merchantMapper;
        this.merchantService = merchantService;
        this.restockAlertService = restockAlertService;
        this.securityAuditService = securityAuditService;
    }

    /* ---------------- 查询 ---------------- */

    /** 兼容旧调用方：不带尺码筛选 */
    @Transactional(readOnly = true)
    public PageResult<Map<String, Object>> list(String status, String category, String colorCode, String season,
                                                Long styleTagId, String keyword, BigDecimal minPrice, BigDecimal maxPrice,
                                                Long merchantId, int page, int size) {
        return list(status, category, colorCode, season, styleTagId, null, keyword, minPrice, maxPrice,
                merchantId, page, size);
    }

    @Transactional(readOnly = true)
    public PageResult<Map<String, Object>> list(String status, String category, String colorCode, String season,
                                                Long styleTagId, String sizeLabel, String keyword,
                                                BigDecimal minPrice, BigDecimal maxPrice,
                                                Long merchantId, int page, int size) {
        int p = PageParams.page(page);
        int s = PageParams.size(size, 60);
        int offset = PageParams.offset(p, s);
        long total = productMapper.countSearch(status, category, colorCode, season, merchantId,
                keyword, styleTagId, sizeLabel, minPrice, maxPrice);
        List<Product> products = productMapper.search(status, category, colorCode, season, merchantId,
                keyword, styleTagId, sizeLabel, minPrice, maxPrice, s, offset);

        // 批量装配标签，避免 N+1
        Map<Long, List<Tag>> tagMap = new LinkedHashMap<>();
        // 批量装配图册首图与图数，避免逐商品查图（N+1）
        Map<Long, List<ProductImage>> imageMap = new LinkedHashMap<>();
        if (!products.isEmpty()) {
            List<Long> ids = products.stream().map(Product::getId).toList();
            for (ProductTagRow row : tagMapper.findByProductIds(ids)) {
                Tag tag = new Tag();
                tag.setId(row.getId());
                tag.setType(row.getType());
                tag.setName(row.getName());
                tag.setCode(row.getCode());
                tag.setSortNo(row.getSortNo() == null ? 0 : row.getSortNo());
                tagMap.computeIfAbsent(row.getProductId(), k -> new ArrayList<>()).add(tag);
            }
            for (ProductImage image : productImageMapper.findByProductIds(ids)) {
                imageMap.computeIfAbsent(image.getProductId(), k -> new ArrayList<>()).add(image);
            }
        }

        List<Map<String, Object>> list = products.stream()
                .map(prod -> card(prod, tagMap.getOrDefault(prod.getId(), List.of()),
                        imageMap.getOrDefault(prod.getId(), List.of())))
                .toList();
        return new PageResult<>(list, total, p, s);
    }

    /**
     * 商品详情可见性规则：
     * <ul>
     *   <li>商家停业（merchant.status != APPROVED）→ 商品对所有人不可见，除管理员与店主商家自己；</li>
     *   <li>未上架（PENDING/OFF_SALE/REJECTED）→ 仅管理员与"店主商家"可见；
     *       非自家商家不能再借 MERCHANT 身份读他人未上架商品（越权修复）。</li>
     * </ul>
     * 两种情况统一返回 40400，不泄露商品是否存在。
     */
    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long id, boolean includeOffline) {
        Product product = productMapper.findById(id);
        if (product == null) {
            throw BizException.notFound("商品不存在");
        }
        Merchant merchant = merchantMapper.findById(product.getMerchantId());
        String role = UserContext.role() == null ? "GUEST" : UserContext.role();
        Long currentUserId = UserContext.userId();
        boolean admin = "ADMIN".equals(role);
        boolean ownerMerchant = "MERCHANT".equals(role) && merchant != null
                && currentUserId != null && currentUserId.equals(merchant.getUserId());
        boolean merchantOpen = merchant != null && Merchant.STATUS_APPROVED.equals(merchant.getStatus());

        if (!merchantOpen && !admin && !ownerMerchant) {
            throw BizException.notFound("商品不存在或已下架");
        }
        if (!includeOffline && !"ON_SALE".equals(product.getStatus())) {
            throw BizException.notFound("商品已下架");
        }
        // 非店主的 MERCHANT / 游客 / 用户：一律按"在售"过滤，杜绝借商家身份读他人未上架商品
        if (!admin && !ownerMerchant && !"ON_SALE".equals(product.getStatus())) {
            throw BizException.notFound("商品不存在或已下架");
        }
        List<ProductSku> skus = skuMapper.findByProductId(id);
        if (!skus.isEmpty()) {
            Map<Long, SizeSpec> specMap = sizeSpecMapper.findBySkuIds(skus.stream().map(ProductSku::getId).toList())
                    .stream().collect(Collectors.toMap(SizeSpec::getSkuId, s -> s));
            skus.forEach(sku -> sku.setSizeSpec(specMap.get(sku.getId())));
        }
        Shop shop = product.getShopId() == null ? null : shopMapper.findById(product.getShopId());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("product", product);
        data.put("skus", skus);
        data.put("tags", tagMapper.findByProductId(id));
        List<Map<String, Object>> images = imageViews(productImageMapper.findByProductId(id));
        data.put("images", images);
        data.put("imageCount", images.size());
        data.put("shop", shop == null ? null : Map.of(
                "id", shop.getId(),
                "shopName", shop.getShopName(),
                "description", shop.getDescription() == null ? "" : shop.getDescription()));
        return data;
    }

    /** 图册视图：[{id,url,sortOrder}]，老商品无图册时返回空列表（详情仍 200） */
    private List<Map<String, Object>> imageViews(List<ProductImage> images) {
        List<Map<String, Object>> views = new ArrayList<>();
        if (images == null) {
            return views;
        }
        for (ProductImage image : images) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("id", image.getId());
            view.put("url", image.getUrl());
            view.put("sortOrder", image.getSortOrder() == null ? 0 : image.getSortOrder());
            views.add(view);
        }
        return views;
    }

    /** 搜索联想词：最多 8 条商品名 */
    @Transactional(readOnly = true)
    public List<String> suggest(String keyword) {
        String q = keyword == null ? "" : keyword.trim().toLowerCase();
        return productMapper.suggest(q, 8);
    }

    /* ---------------- 商家维护 ---------------- */

    public record SkuReq(@NotBlank @Size(max = 20) String sizeLabel,
                         @DecimalMin(value = "0.01") @Digits(integer = 8, fraction = 2) BigDecimal price,
                         @Min(0) @Max(1000000) Integer stock,
                         @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal chestMin,
                         @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal chestMax,
                         @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal waistMin,
                         @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal waistMax,
                         @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal hipMin,
                         @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal hipMax,
                         @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal shoulderMin,
                         @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal shoulderMax,
                         @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal lengthMin,
                         @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal lengthMax) {
    }

    public record ProductReq(@NotBlank @Size(max = 120) String name,
                             @Size(max = 200) String subtitle,
                             @Size(max = 5000) String description,
                             @NotNull @DecimalMin(value = "0.01") @Digits(integer = 8, fraction = 2) BigDecimal price,
                             @NotBlank @Size(max = 20) String category,
                             @NotBlank @Size(max = 20) String colorCode,
                             @Size(max = 20) String season,
                             @Size(max = 255) String coverUrl,
                             @Size(max = 30) List<Long> tagIds,
                             @Size(max = 50) List<@Valid SkuReq> skus,
                             /** 商品图册图片地址列表；为 null 表示不改动已有图册 */
                             @Size(max = 8) List<@Size(max = 255) String> imageUrls) {

        /** 兼容旧调用方：只传前 11 个字段 */
        public ProductReq(String name, String subtitle, String description, BigDecimal price,
                          String category, String colorCode, String season, String coverUrl,
                          List<Long> tagIds, List<SkuReq> skus) {
            this(name, subtitle, description, price, category, colorCode, season, coverUrl, tagIds, skus, null);
        }
    }

    /** 归一化图册地址：去空、去重、限长 */
    private List<String> normalizeImageUrls(List<String> raw) {
        List<String> urls = new ArrayList<>();
        if (raw == null) {
            return urls;
        }
        for (String url : raw) {
            if (url == null) continue;
            String trimmed = url.trim();
            if (trimmed.isEmpty()) continue;
            if (trimmed.length() > 255) {
                throw new BizException("图片地址过长");
            }
            if (!urls.contains(trimmed)) {
                urls.add(trimmed);
            }
        }
        if (urls.size() > MAX_PRODUCT_IMAGES) {
            throw new BizException("单个商品最多 " + MAX_PRODUCT_IMAGES + " 张图片");
        }
        return urls;
    }

    /** 落图册（整表替换），并按首图同步封面 */
    private void replaceImages(Long productId, Long merchantId, String category, List<String> urls) {
        productImageMapper.deleteByProductId(productId);
        int order = 0;
        for (String url : urls) {
            ProductImage image = new ProductImage();
            image.setProductId(productId);
            image.setUrl(url);
            image.setSortOrder(order++);
            productImageMapper.insert(image);
        }
    }

    @Transactional
    public Map<String, Object> create(Long merchantUserId, ProductReq req) {
        return createInternal(merchantUserId, req, "PENDING");
    }

    /** 存草稿：与发布共用完整校验与装配，只是状态为 DRAFT，不进入审核/前台 */
    @Transactional
    public Map<String, Object> createDraft(Long merchantUserId, ProductReq req) {
        return createInternal(merchantUserId, req, "DRAFT");
    }

    private Map<String, Object> createInternal(Long merchantUserId, ProductReq req, String initialStatus) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        validate(req);
        Shop shop = shopMapper.findByMerchantId(merchant.getId());
        // TR-2：品类统一归一化为枚举码（后端唯一真相源）
        String category = Category.fromCode(req.category()).getCode();
        List<String> imageUrls = normalizeImageUrls(req.imageUrls());

        Product product = new Product();
        product.setMerchantId(merchant.getId());
        product.setShopId(shop == null ? null : shop.getId());
        product.setName(req.name().trim());
        product.setSubtitle(req.subtitle());
        product.setDescription(req.description());
        product.setPrice(req.price());
        product.setCategory(category);
        product.setColorCode(req.colorCode());
        product.setSeason(req.season() == null ? "ALL" : req.season());
        product.setCoverUrl(req.coverUrl() == null || req.coverUrl().isBlank()
                ? (imageUrls.isEmpty()
                    ? "/upload/seed/placeholder-" + category.toLowerCase() + ".svg"
                    : imageUrls.get(0))
                : req.coverUrl());
        // 新发布商品进入待审核；草稿只保存不审核，定时上架任务会直接置 ON_SALE
        product.setStatus(initialStatus);
        product.setSales(0);
        productMapper.insert(product);

        if (!imageUrls.isEmpty()) {
            replaceImages(product.getId(), merchant.getId(), category, imageUrls);
        }

        for (SkuReq skuReq : req.skus()) {
            ProductSku sku = new ProductSku();
            sku.setProductId(product.getId());
            sku.setSkuCode("P" + product.getId() + "-" + skuReq.sizeLabel().toUpperCase());
            sku.setSizeLabel(skuReq.sizeLabel());
            sku.setPrice(skuReq.price() == null ? req.price() : skuReq.price());
            sku.setStock(skuReq.stock() == null ? 0 : skuReq.stock());
            skuMapper.insert(sku);

            SizeSpec spec = new SizeSpec();
            spec.setSkuId(sku.getId());
            spec.setChestMin(skuReq.chestMin());
            spec.setChestMax(skuReq.chestMax());
            spec.setWaistMin(skuReq.waistMin());
            spec.setWaistMax(skuReq.waistMax());
            spec.setHipMin(skuReq.hipMin());
            spec.setHipMax(skuReq.hipMax());
            spec.setShoulderMin(skuReq.shoulderMin());
            spec.setShoulderMax(skuReq.shoulderMax());
            spec.setLengthMin(skuReq.lengthMin());
            spec.setLengthMax(skuReq.lengthMax());
            sizeSpecMapper.insert(spec);
        }

        if (req.tagIds() != null) {
            for (Long tagId : req.tagIds()) {
                if (tagId != null) {
                    tagMapper.bindProductTag(product.getId(), tagId);
                }
            }
        }
        return detail(product.getId(), true);
    }

    /** 复制商品：复制主体/图册/SKU/尺寸规格/标签，副本为 DRAFT，名称加「（副本）」 */
    @Transactional
    public Map<String, Object> copyProduct(Long merchantUserId, Long sourceId) {
        Product source = requireOwnedProduct(merchantUserId, sourceId);
        Product copy = new Product();
        copy.setMerchantId(source.getMerchantId());
        copy.setShopId(source.getShopId());
        copy.setName((source.getName() == null ? "商品" : source.getName()) + "（副本）");
        copy.setSubtitle(source.getSubtitle());
        copy.setDescription(source.getDescription());
        copy.setMaterial(source.getMaterial());
        copy.setPrice(source.getPrice());
        copy.setCategory(source.getCategory());
        copy.setColorCode(source.getColorCode());
        copy.setSeason(source.getSeason());
        copy.setCoverUrl(source.getCoverUrl());
        copy.setStatus("DRAFT");
        copy.setSales(0);
        productMapper.insert(copy);

        List<String> urls = productImageMapper.findByProductId(sourceId).stream()
                .map(ProductImage::getUrl).toList();
        if (!urls.isEmpty()) replaceImages(copy.getId(), source.getMerchantId(), source.getCategory(), urls);

        for (ProductSku s : skuMapper.findByProductId(sourceId)) {
            ProductSku sku = new ProductSku();
            sku.setProductId(copy.getId());
            sku.setSkuCode("P" + copy.getId() + "-" + s.getSizeLabel().toUpperCase().replaceAll("\\s+", ""));
            sku.setSizeLabel(s.getSizeLabel());
            sku.setPrice(s.getPrice());
            sku.setStock(0);
            sku.setEnabled(s.getEnabled() == null ? 1 : s.getEnabled());
            skuMapper.insert(sku);
            if (s.getSizeSpec() != null) {
                SizeSpec spec = s.getSizeSpec();
                SizeSpec target = new SizeSpec();
                target.setSkuId(sku.getId());
                target.setChestMin(spec.getChestMin()); target.setChestMax(spec.getChestMax());
                target.setWaistMin(spec.getWaistMin()); target.setWaistMax(spec.getWaistMax());
                target.setHipMin(spec.getHipMin()); target.setHipMax(spec.getHipMax());
                target.setShoulderMin(spec.getShoulderMin()); target.setShoulderMax(spec.getShoulderMax());
                target.setLengthMin(spec.getLengthMin()); target.setLengthMax(spec.getLengthMax());
                sizeSpecMapper.upsert(target);
            }
        }
        for (Tag tag : tagMapper.findByProductId(sourceId)) {
            if (tag.getId() != null) tagMapper.bindProductTag(copy.getId(), tag.getId());
        }
        securityAuditService.log("product_copy", "sourceId", sourceId, "copyId", copy.getId());
        return detail(copy.getId(), true);
    }

    /** 草稿提交审核：DRAFT → PENDING */
    @Transactional
    public int submitDraft(Long merchantUserId, Long productId) {
        Product product = requireOwnedProduct(merchantUserId, productId);
        if (!"DRAFT".equals(product.getStatus())) {
            throw new BizException("仅草稿可以提交审核");
        }
        int changed = productMapper.updateStatus(productId, "PENDING", null);
        securityAuditService.log("product_submit_draft", "productId", productId);
        return changed;
    }

    /** 创建/更新定时上架任务：已到点或已取消的任务会被新任务替换 */
    @Transactional
    public Map<String, Object> schedulePublish(Long merchantUserId, Long productId, LocalDateTime publishAt) {
        Product product = requireOwnedProduct(merchantUserId, productId);
        if (publishAt == null || !publishAt.isAfter(LocalDateTime.now())) {
            throw new BizException("上架时间必须晚于当前时间");
        }
        ProductSchedule old = scheduleMapper.findPendingByProduct(productId);
        if (old != null) scheduleMapper.cancelOwned(old.getId(), product.getMerchantId());
        ProductSchedule schedule = new ProductSchedule();
        schedule.setProductId(productId);
        schedule.setMerchantId(product.getMerchantId());
        schedule.setPublishAt(publishAt);
        schedule.setStatus(ProductSchedule.STATUS_PENDING);
        scheduleMapper.insert(schedule);
        securityAuditService.log("product_schedule", "productId", productId, "publishAt", publishAt.toString());
        return Map.of("scheduleId", schedule.getId(), "publishAt", publishAt.toString());
    }

    @Transactional
    public int cancelSchedule(Long merchantUserId, Long productId) {
        Product product = requireOwnedProduct(merchantUserId, productId);
        ProductSchedule schedule = scheduleMapper.findPendingByProduct(productId);
        if (schedule == null) return 0;
        return scheduleMapper.cancelOwned(schedule.getId(), product.getMerchantId());
    }

    /** 定时上架扫描：由 Spring @Scheduled 每分钟调用；先标记任务完成，再上架商品 */
    @Transactional
    public int publishDueSchedules(int limit) {
        List<ProductSchedule> due = scheduleMapper.findDue(LocalDateTime.now(), Math.max(1, Math.min(limit, 100)));
        int changed = 0;
        for (ProductSchedule schedule : due) {
            if (scheduleMapper.markDone(schedule.getId()) == 0) continue;
            Product product = productMapper.findById(schedule.getProductId());
            if (product == null || !product.getMerchantId().equals(schedule.getMerchantId())) continue;
            productMapper.updateSaleStatus(product.getId(), "ON_SALE", null, "定时上架");
            changed++;
        }
        if (changed > 0) securityAuditService.log("product_schedule_publish", "changed", changed);
        return changed;
    }

    /* ---------------- 批量导入数据集 / 批量上新 ---------------- */

    /** 单条导入记录：字段与商品表一一对应；imageUrls 为已上传到 /upload 的地址列表 */
    public record ImportItemReq(
            String name,
            BigDecimal price,
            String category,
            String colorCode,
            String season,
            String subtitle,
            String description,
            Integer stock,
            List<String> imageUrls,
            String sourceKey) {
    }

    /** 批量导入请求：items 最多 100 条；publish=true 表示导入后直接 ON_SALE（否则 PENDING 待审核） */
    public record ImportReq(
            @NotNull @Size(min = 1, max = 100) List<@Valid ImportItemReq> items,
            boolean publish,
            boolean skipDuplicate) {
    }

    /** 批量操作请求：IDs + 可选价格/库存 */
    public record BatchUpdateReq(@NotNull @Size(min = 1, max = 100) List<Long> ids,
                                 BigDecimal price,
                                 Integer stock,
                                 Boolean onSale) {
    }

    /**
     * 一键导入数据集：批量建商品（含多图图册 + 均码 SKU）。
     * 每条独立校验，单条失败不影响其它条目；返回成功/跳过/失败明细。
     * 图片地址须由调用方先通过 /api/upload 上传得到（本方法不接收文件内容）。
     */
    @Transactional
    public Map<String, Object> importProducts(Long merchantUserId, ImportReq req) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        Shop shop = shopMapper.findByMerchantId(merchant.getId());

        List<ImportItemReq> items = req.items();
        List<Map<String, Object>> failures = new ArrayList<>();
        List<Long> createdIds = new ArrayList<>();
        int skipped = 0;
        int index = 0;

        // 已存在名称（合并数据源去重）：避免重复导入产生完全相同的商品
        java.util.Set<String> existing = new java.util.HashSet<>();
        for (Product p : productMapper.search(null, null, null, null, merchant.getId(),
                null, null, null, null, null, 100, 0)) {
            if (p.getName() != null) existing.add(p.getName().trim());
        }

        String status = req.publish() ? "ON_SALE" : "PENDING";
        for (ImportItemReq item : items) {
            index++;
            try {
                if (item.name() == null || item.name().isBlank()) throw new BizException("商品名不能为空");
                if (item.name().trim().length() > 120) throw new BizException("商品名超过 120 字符");
                if (item.price() == null || item.price().compareTo(BigDecimal.ZERO) <= 0) {
                    throw new BizException("价格必须大于 0");
                }
                if (item.category() == null || item.category().isBlank()) {
                    throw new BizException("类目不能为空（" + Category.codes() + "）");
                }
                if (item.colorCode() == null || item.colorCode().isBlank()) {
                    throw new BizException("颜色不能为空");
                }
                if (item.stock() != null && item.stock() < 0) throw new BizException("库存不能为负");
                String name = item.name().trim();
                if (req.skipDuplicate() && existing.contains(name)) {
                    skipped++;
                    continue;
                }
                String category = Category.fromCode(item.category()).getCode();
                List<String> urls = normalizeImageUrls(item.imageUrls());
                int stock = item.stock() == null ? 0 : item.stock();

                Product product = new Product();
                product.setMerchantId(merchant.getId());
                product.setShopId(shop == null ? null : shop.getId());
                product.setName(name);
                product.setSubtitle(item.subtitle());
                product.setDescription(item.description());
                product.setMaterial(null);
                product.setPrice(item.price());
                product.setCategory(category);
                product.setColorCode(item.colorCode());
                product.setSeason(item.season() == null || item.season().isBlank() ? "ALL" : item.season());
                product.setCoverUrl(urls.isEmpty()
                        ? "/upload/seed/placeholder-" + category.toLowerCase() + ".svg"
                        : urls.get(0));
                product.setStatus(status);
                product.setSales(0);
                productMapper.insert(product);
                Long pid = product.getId();
                createdIds.add(pid);

                if (!urls.isEmpty()) replaceImages(pid, merchant.getId(), category, urls);

                ProductSku sku = new ProductSku();
                sku.setProductId(pid);
                sku.setSkuCode("P" + pid + "-UNI");
                sku.setSizeLabel("均码");
                sku.setPrice(item.price());
                sku.setStock(stock);
                skuMapper.insert(sku);
                existing.add(name);
            } catch (Exception e) {
                Map<String, Object> err = new LinkedHashMap<>();
                err.put("index", index);
                err.put("name", item.name());
                err.put("reason", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                failures.add(err);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", items.size());
        result.put("created", createdIds.size());
        result.put("skipped", skipped);
        result.put("failed", failures.size());
        result.put("ids", createdIds);
        result.put("failures", failures);
        result.put("status", status);
        securityAuditService.log("product_import", "created", createdIds.size(),
                "skipped", skipped, "failed", failures.size(), "status", status);
        return result;
    }

    /** 批量上架/下架：全部先做归属校验，再统一更新，避免部分成功 */
    @Transactional
    public Map<String, Object> batchSale(Long merchantUserId, BatchUpdateReq req) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        List<Long> ids = req.ids();
        int changed = 0;
        for (Long id : ids) {
            Product p = productMapper.findById(id);
            if (p == null || !merchant.getId().equals(p.getMerchantId())) {
                throw BizException.forbidden("包含非本商家商品：" + id);
            }
        }
        boolean onSale = Boolean.TRUE.equals(req.onSale());
        for (Long id : ids) {
            changed += productMapper.updateSaleStatus(id, onSale ? "ON_SALE" : "OFF_SALE",
                    onSale ? null : "MANUAL", onSale ? "批量上架" : "批量下架");
        }
        securityAuditService.log("product_batch_sale", "changed", changed,
                "onSale", onSale);
        return Map.of("changed", changed);
    }

    /** 批量改价 / 改库存：商品价与所有 SKU 价同步；库存写入均码 SKU */
    @Transactional
    public Map<String, Object> batchUpdate(Long merchantUserId, BatchUpdateReq req) {
        if (req.price() == null && req.stock() == null) {
            throw new BizException("改价与改库存至少填一项");
        }
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        List<Long> ids = req.ids();
        for (Long id : ids) {
            Product p = productMapper.findById(id);
            if (p == null || !merchant.getId().equals(p.getMerchantId())) {
                throw BizException.forbidden("包含非本商家商品：" + id);
            }
        }
        int priceChanged = 0, stockChanged = 0;
        for (Long id : ids) {
            if (req.price() != null) {
                priceChanged += productMapper.updatePriceOwned(id, merchant.getId(), req.price());
                for (ProductSku sku : skuMapper.findByProductId(id)) {
                    for (int attempt = 0; attempt < MAX_STOCK_RETRY; attempt++) {
                        if (skuMapper.updatePriceAndStock(sku.getId(), sku.getVersion(), req.price(),
                                req.stock() == null ? sku.getStock() : req.stock()) > 0) break;
                        ProductSku fresh = skuMapper.findById(sku.getId());
                        if (fresh == null) break;
                        sku.setVersion(fresh.getVersion());
                    }
                }
            } else if (req.stock() != null) {
                for (ProductSku sku : skuMapper.findByProductId(id)) {
                    stockChanged += skuMapper.setStock(sku.getId(), req.stock());
                }
            }
        }
        securityAuditService.log("product_batch_update", "priceChanged", priceChanged,
                "stockChanged", stockChanged);
        return Map.of("priceChanged", priceChanged, "stockChanged", stockChanged);
    }

    /**
     * 商家商品列表：在通用列表之上补库存与 SKU 明细，供工作台渲染库存列与行内改价/改库存。
     */
    public PageResult<Map<String, Object>> merchantProducts(Long merchantUserId, String status, int page, int size) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        PageResult<Map<String, Object>> result =
                list(status, null, null, null, null, null, null, null, merchant.getId(), page, size);
        List<Map<String, Object>> rows = result.getList();
        if (rows == null || rows.isEmpty()) {
            return result;
        }
        List<Long> ids = rows.stream().map(row -> (Long) row.get("id")).toList();
        Map<Long, List<ProductSku>> skuMap = new LinkedHashMap<>();
        for (ProductSku sku : skuMapper.findByProductIds(ids)) {
            skuMap.computeIfAbsent(sku.getProductId(), k -> new ArrayList<>()).add(sku);
        }
        for (Map<String, Object> row : rows) {
            Long productId = (Long) row.get("id");
            List<ProductSku> skus = skuMap.getOrDefault(productId, List.of());
            int stock = skus.stream().mapToInt(s -> s.getStock() == null ? 0 : s.getStock()).sum();
            row.put("stock", stock);
            row.put("skus", skus.stream().map(s -> {
                Map<String, Object> view = new LinkedHashMap<>();
                view.put("skuId", s.getId());
                view.put("sizeLabel", s.getSizeLabel());
                view.put("price", s.getPrice());
                view.put("stock", s.getStock());
                return view;
            }).toList());
        }
        return result;
    }

    /**
     * 商家改价改库存：归属校验 sku → product → merchant_id，库存走乐观锁 version（冲突重试 3 次）。
     * 改价同时同步 product.price，保证商品列表/详情页价格一致。
     */
    @Transactional
    public Map<String, Object> updateSku(Long merchantUserId, Long skuId, BigDecimal price, Integer stock) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        if (price == null && stock == null) {
            throw new BizException("请提供要修改的价格或库存");
        }
        if (price != null && price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException("价格必须大于 0");
        }
        if (stock != null && stock < 0) {
            throw new BizException("库存不能为负数");
        }
        ProductSku sku = skuMapper.findById(skuId);
        if (sku == null) {
            throw BizException.notFound("尺码不存在");
        }
        Product product = productMapper.findById(sku.getProductId());
        if (product == null) {
            throw BizException.notFound("商品不存在");
        }
        if (!merchant.getId().equals(product.getMerchantId())) {
            throw BizException.forbidden("无权操作其他商家的商品");
        }

        BigDecimal finalPrice = null;
        Integer finalStock = null;
        int beforeStock = 0;
        boolean updated = false;
        for (int attempt = 1; attempt <= MAX_STOCK_RETRY; attempt++) {
            ProductSku current = skuMapper.findById(skuId);
            if (current == null) {
                throw BizException.notFound("尺码不存在");
            }
            BigDecimal targetPrice = price == null ? current.getPrice() : price;
            Integer targetStock = stock == null ? current.getStock() : stock;
            beforeStock = current.getStock() == null ? 0 : current.getStock();
            if (skuMapper.updatePriceAndStock(skuId, current.getVersion(), targetPrice, targetStock) == 1) {
                finalPrice = targetPrice;
                finalStock = targetStock;
                updated = true;
                break;
            }
        }
        if (!updated) {
            throw BizException.conflict("该尺码正在被编辑，请稍后重试");
        }
        if (price != null) {
            productMapper.updatePriceOwned(product.getId(), merchant.getId(), price);
            // 安全审计：改价（不记录敏感数据）
            securityAuditService.log("sku_price_changed",
                    "skuId", skuId, "productId", product.getId(),
                    "merchantUserId", merchantUserId, "oldPrice", finalPrice, "newPrice", price);
        }
        // 设计 03：0 → 有货的跳变才触发到货提醒（5→10 不触发）
        notifyMerchantRestock(skuId, beforeStock, finalStock);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("skuId", skuId);
        data.put("productId", product.getId());
        data.put("sizeLabel", sku.getSizeLabel());
        data.put("price", finalPrice);
        data.put("stock", finalStock);
        return data;
    }

    @Transactional
    public Map<String, Object> audit(Long productId, boolean approve, String remark) {
        Product product = productMapper.findById(productId);
        if (product == null) {
            throw BizException.notFound("商品不存在");
        }
        String status = approve ? "ON_SALE" : "REJECTED";
        productMapper.updateStatus(productId, status, remark);
        return detail(productId, true);
    }

    @Transactional
    public void merchantToggleSale(Long merchantUserId, Long productId, boolean onSale) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        Product product = productMapper.findById(productId);
        if (product == null || !merchant.getId().equals(product.getMerchantId())) {
            throw BizException.forbidden("无法操作他人的商品");
        }
        // P0-5 GAP-5：主动下架打 MANUAL 标记，上架清空，便于平台恢复营业时只还原停业连锁下架
        productMapper.updateSaleStatus(productId, onSale ? "ON_SALE" : "OFF_SALE",
                onSale ? null : "MANUAL", onSale ? "商家上架" : "商家下架");
    }

    /* ---------------- FR-3 商品完整编辑 ---------------- */

    /** 编辑回显：复用 detail 的 SKU + 尺码表 + 标签装配，先做归属校验 */
    public Map<String, Object> editView(Long merchantUserId, Long productId) {
        requireOwnedProduct(merchantUserId, productId);
        return detail(productId, true);
    }

    /** 商品主体完整更新：复用发布校验，编辑后保持原审核状态不变 */
    @Transactional
    public Map<String, Object> updateProduct(Long merchantUserId, Long productId, ProductReq req) {
        Product product = requireOwnedProduct(merchantUserId, productId);
        List<SkuReq> skuReqs = req.skus();
        if (skuReqs == null || skuReqs.isEmpty()) {
            skuReqs = skuMapper.findByProductId(productId).stream().map(s -> {
                SizeSpec sp = s.getSizeSpec();
                return new SkuReq(s.getSizeLabel(), s.getPrice(), s.getStock(),
                        sp == null ? null : sp.getChestMin(), sp == null ? null : sp.getChestMax(),
                        sp == null ? null : sp.getWaistMin(), sp == null ? null : sp.getWaistMax(),
                        sp == null ? null : sp.getHipMin(), sp == null ? null : sp.getHipMax(),
                        sp == null ? null : sp.getShoulderMin(), sp == null ? null : sp.getShoulderMax(),
                        sp == null ? null : sp.getLengthMin(), sp == null ? null : sp.getLengthMax());
            }).toList();
        }
        validate(new ProductReq(req.name(), req.subtitle(), req.description(), req.price(), req.category(),
                req.colorCode(), req.season(), req.coverUrl(), req.tagIds(), skuReqs));

        product.setName(req.name().trim());
        product.setSubtitle(req.subtitle());
        product.setDescription(req.description());
        product.setPrice(req.price());
        product.setCategory(Category.fromCode(req.category()).getCode());
        product.setColorCode(req.colorCode());
        product.setSeason(req.season() == null ? "ALL" : req.season());
        // 图册：传 null 保持旧行为（不动已有图册）；传列表则整表替换并同步首图封面
        boolean replaceGallery = req.imageUrls() != null;
        List<String> imageUrls = replaceGallery ? normalizeImageUrls(req.imageUrls()) : List.of();
        if (req.coverUrl() != null && !req.coverUrl().isBlank()) {
            product.setCoverUrl(req.coverUrl());
        } else if (replaceGallery && !imageUrls.isEmpty()) {
            product.setCoverUrl(imageUrls.get(0));
        }
        productMapper.updateOwned(product);

        if (replaceGallery) {
            replaceImages(productId, merchantUserId, product.getCategory(), imageUrls);
        }

        tagMapper.unbindAll(productId);
        if (req.tagIds() != null) {
            for (Long tagId : req.tagIds()) {
                if (tagId != null && tagMapper.findById(tagId) != null) tagMapper.bindProductTag(productId, tagId);
            }
        }
        return detail(productId, true);
    }

    @Transactional
    public Map<String, Object> addSku(Long merchantUserId, Long productId, SkuReq req) {
        Product product = requireOwnedProduct(merchantUserId, productId);
        validateSku(req);
        ProductSku sku = new ProductSku();
        sku.setProductId(productId);
        String skuCode = "P" + productId + "-" + req.sizeLabel().trim().toUpperCase().replaceAll("\\s+", "")
                + "-" + System.currentTimeMillis();
        sku.setSkuCode(skuCode.substring(0, Math.min(skuCode.length(), 60)));
        sku.setSizeLabel(req.sizeLabel().trim());
        sku.setPrice(req.price() == null ? product.getPrice() : req.price());
        sku.setStock(req.stock() == null ? 0 : req.stock());
        sku.setEnabled(1);
        skuMapper.insert(sku);
        saveSizeSpec(sku.getId(), req);
        return detail(productId, true);
    }

    @Transactional
    public Map<String, Object> updateSkuFull(Long merchantUserId, Long skuId, SkuReq req) {
        ProductSku sku = requireOwnedSku(merchantUserId, skuId);
        validateSku(req);
        int beforeStock = sku.getStock() == null ? 0 : sku.getStock();
        Integer afterStock = req.stock() == null ? sku.getStock() : req.stock();
        skuMapper.updateFull(skuId, req.sizeLabel().trim(),
                req.price() == null ? sku.getPrice() : req.price(), afterStock);
        saveSizeSpec(skuId, req);
        // R-04：完整编辑补货与行内改库存共用同一提醒入口，避免再次遗漏
        notifyMerchantRestock(skuId, beforeStock, afterStock);
        return detail(sku.getProductId(), true);
    }

    /**
     * 商家主动补货的统一提醒入口（R-04 / R-13）：
     * 只有 ProductService 的商家编辑路径调用，订单取消/退款回补不经过这里。
     */
    private void notifyMerchantRestock(Long skuId, int beforeStock, Integer afterStock) {
        restockAlertService.onStockIncreased(skuId, beforeStock, afterStock == null ? 0 : afterStock,
                RestockAlertService.Source.MERCHANT_RESTOCK);
    }

    /** 有订单的 SKU 禁止删除（40900），只能停用；无订单可物理删除 */
    @Transactional
    public void deleteSku(Long merchantUserId, Long skuId) {
        ProductSku sku = requireOwnedSku(merchantUserId, skuId);
        if (skuMapper.countOrderItemsBySku(skuId) > 0) {
            throw BizException.conflict("该尺码已有订单记录，不能删除，请改为停用");
        }
        if (skuMapper.countByProduct(sku.getProductId()) <= 1) {
            throw new BizException("至少需要保留一个尺码 SKU");
        }
        sizeSpecMapper.deleteBySku(skuId);
        skuMapper.delete(skuId);
    }

    @Transactional
    public Map<String, Object> toggleSku(Long merchantUserId, Long skuId, int enabled) {
        ProductSku sku = requireOwnedSku(merchantUserId, skuId);
        skuMapper.updateEnabled(skuId, enabled == 0 ? 0 : 1);
        return detail(sku.getProductId(), true);
    }

    @Transactional
    public Map<String, Object> updateSizeSpec(Long merchantUserId, Long skuId, SizeSpecReq req) {
        ProductSku sku = requireOwnedSku(merchantUserId, skuId);
        SizeSpec spec = new SizeSpec();
        spec.setSkuId(skuId);
        spec.setChestMin(req.chestMin()); spec.setChestMax(req.chestMax());
        spec.setWaistMin(req.waistMin()); spec.setWaistMax(req.waistMax());
        spec.setHipMin(req.hipMin()); spec.setHipMax(req.hipMax());
        spec.setShoulderMin(req.shoulderMin()); spec.setShoulderMax(req.shoulderMax());
        spec.setLengthMin(req.lengthMin()); spec.setLengthMax(req.lengthMax());
        validateRanges(spec);
        sizeSpecMapper.upsert(spec);
        return detail(sku.getProductId(), true);
    }

    public record SizeSpecReq(@DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal chestMin,
                              @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal chestMax,
                              @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal waistMin,
                              @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal waistMax,
                              @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal hipMin,
                              @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal hipMax,
                              @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal shoulderMin,
                              @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal shoulderMax,
                              @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal lengthMin,
                              @DecimalMin("0.0") @DecimalMax("9999.9") @Digits(integer = 4, fraction = 1) BigDecimal lengthMax) {
    }

    private Product requireOwnedProduct(Long merchantUserId, Long productId) {
        Merchant merchant = merchantService.requireMerchant(merchantUserId);
        Product product = productMapper.findById(productId);
        if (product == null || !merchant.getId().equals(product.getMerchantId())) {
            throw BizException.forbidden("无权操作他人的商品");
        }
        return product;
    }

    private ProductSku requireOwnedSku(Long merchantUserId, Long skuId) {
        ProductSku sku = skuMapper.findById(skuId);
        if (sku == null) throw BizException.notFound("尺码不存在");
        requireOwnedProduct(merchantUserId, sku.getProductId());
        return sku;
    }

    /* ---------------- 商品图册（商家侧） ---------------- */

    /** 图册列表（商家视角）：含 coverUrl 便于前端同步主图 */
    @Transactional(readOnly = true)
    public Map<String, Object> listImages(Long merchantUserId, Long productId) {
        Product product = requireOwnedProduct(merchantUserId, productId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("productId", productId);
        data.put("coverUrl", product.getCoverUrl());
        data.put("maxImages", MAX_PRODUCT_IMAGES);
        data.put("images", imageViews(productImageMapper.findByProductId(productId)));
        return data;
    }

    /**
     * 上传前的归属与容量预检：避免先落盘再发现越权/超额，产生孤儿文件与磁盘滥用。
     * 真正的写入仍由 addImage 在事务内再次校验，防止并发超量。
     */
    @Transactional(readOnly = true)
    public void assertCanAddImage(Long merchantUserId, Long productId) {
        requireOwnedProduct(merchantUserId, productId);
        if (productImageMapper.countByProductId(productId) >= MAX_PRODUCT_IMAGES) {
            throw new BizException("单个商品最多上传 " + MAX_PRODUCT_IMAGES + " 张图片");
        }
    }

    /**
     * 新增图册图片：单商品最多 8 张；首张且封面为空时自动设为封面。
     * @param url 已落盘的本地图片地址
     */
    @Transactional
    public Map<String, Object> addImage(Long merchantUserId, Long productId, String url) {
        Product product = requireOwnedProduct(merchantUserId, productId);
        String trimmed = url == null ? "" : url.trim();
        if (trimmed.isEmpty()) {
            throw new BizException("图片地址不能为空");
        }
        if (trimmed.length() > 255) {
            throw new BizException("图片地址过长");
        }
        List<ProductImage> current = productImageMapper.findByProductId(productId);
        if (current.size() >= MAX_PRODUCT_IMAGES) {
            throw new BizException("单个商品最多上传 " + MAX_PRODUCT_IMAGES + " 张图片");
        }
        for (ProductImage exist : current) {
            if (trimmed.equals(exist.getUrl())) {
                throw BizException.conflict("该图片已存在，请勿重复上传");
            }
        }
        ProductImage image = new ProductImage();
        image.setProductId(productId);
        image.setUrl(trimmed);
        image.setSortOrder(current.size());
        productImageMapper.insert(image);
        // 首张图且当前没有封面 → 自动做封面
        if (current.isEmpty() && (product.getCoverUrl() == null || product.getCoverUrl().isBlank())) {
            productMapper.updateCoverOwned(productId, product.getMerchantId(), trimmed);
        }
        return listImages(merchantUserId, productId);
    }

    /** 删除图册图片：删掉的是主图时，自动把剩余首图设为封面 */
    @Transactional
    public Map<String, Object> deleteImage(Long merchantUserId, Long productId, Long imageId) {
        Product product = requireOwnedProduct(merchantUserId, productId);
        ProductImage target = productImageMapper.findById(productId, imageId);
        if (target == null) {
            throw BizException.notFound("图片不存在");
        }
        productImageMapper.deleteById(productId, imageId);
        boolean coverRemoved = target.getUrl().equals(product.getCoverUrl());
        List<ProductImage> rest = productImageMapper.findByProductId(productId);
        if (coverRemoved) {
            String cover = rest.isEmpty()
                    ? "/upload/seed/placeholder-" + product.getCategory().toLowerCase() + ".svg"
                    : rest.get(0).getUrl();
            productMapper.updateCoverOwned(productId, product.getMerchantId(), cover);
        }
        reindexImages(productId, rest);
        return listImages(merchantUserId, productId);
    }

    /** 设主图：同步更新 product.cover_url，并把该图排到图册首位 */
    @Transactional
    public Map<String, Object> setCover(Long merchantUserId, Long productId, Long imageId) {
        Product product = requireOwnedProduct(merchantUserId, productId);
        ProductImage target = productImageMapper.findById(productId, imageId);
        if (target == null) {
            throw BizException.notFound("图片不存在");
        }
        productMapper.updateCoverOwned(productId, product.getMerchantId(), target.getUrl());
        List<ProductImage> rest = productImageMapper.findByProductId(productId);
        List<ProductImage> reordered = new ArrayList<>();
        reordered.add(target);
        for (ProductImage image : rest) {
            if (!image.getId().equals(target.getId())) {
                reordered.add(image);
            }
        }
        reindexImages(productId, reordered);
        return listImages(merchantUserId, productId);
    }

    /** 图册排序：imageIds 为新的展示顺序，必须全部属于该商品 */
    @Transactional
    public Map<String, Object> reorderImages(Long merchantUserId, Long productId, List<Long> imageIds) {
        requireOwnedProduct(merchantUserId, productId);
        if (imageIds == null || imageIds.isEmpty()) {
            throw new BizException("请提供图片顺序");
        }
        if (imageIds.size() > MAX_PRODUCT_IMAGES) {
            throw new BizException("图片数量超出上限");
        }
        List<ProductImage> current = productImageMapper.findByProductId(productId);
        java.util.Set<Long> owned = current.stream().map(ProductImage::getId)
                .collect(java.util.stream.Collectors.toSet());
        for (Long imageId : imageIds) {
            if (imageId == null || !owned.contains(imageId)) {
                throw BizException.forbidden("无权操作不属于该商品的图片");
            }
        }
        List<ProductImage> reordered = new ArrayList<>();
        for (Long imageId : imageIds) {
            for (ProductImage image : current) {
                if (image.getId().equals(imageId)) {
                    reordered.add(image);
                }
            }
        }
        for (ProductImage image : current) {
            if (!imageIds.contains(image.getId())) {
                reordered.add(image);
            }
        }
        reindexImages(productId, reordered);
        return listImages(merchantUserId, productId);
    }

    private void reindexImages(Long productId, List<ProductImage> images) {
        int order = 0;
        for (ProductImage image : images) {
            productImageMapper.updateSortOrder(productId, image.getId(), order++);
        }
    }

    private void validateSku(SkuReq req) {
        if (req.sizeLabel() == null || req.sizeLabel().isBlank()) {
            throw new BizException("SKU 尺码标不能为空");
        }
        if (req.price() != null && req.price().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException("SKU 价格必须大于 0");
        }
        if (req.stock() != null && req.stock() < 0) {
            throw new BizException("库存不能为负数");
        }
        SizeSpec spec = new SizeSpec();
        spec.setChestMin(req.chestMin()); spec.setChestMax(req.chestMax());
        spec.setWaistMin(req.waistMin()); spec.setWaistMax(req.waistMax());
        spec.setHipMin(req.hipMin()); spec.setHipMax(req.hipMax());
        spec.setShoulderMin(req.shoulderMin()); spec.setShoulderMax(req.shoulderMax());
        spec.setLengthMin(req.lengthMin()); spec.setLengthMax(req.lengthMax());
        validateRanges(spec);
    }

    private void validateRanges(SizeSpec spec) {
        if (spec.getChestMin() != null && spec.getChestMax() != null
                && spec.getChestMin().compareTo(spec.getChestMax()) > 0) throw new BizException("胸围区间不合法");
        if (spec.getWaistMin() != null && spec.getWaistMax() != null
                && spec.getWaistMin().compareTo(spec.getWaistMax()) > 0) throw new BizException("腰围区间不合法");
        if (spec.getHipMin() != null && spec.getHipMax() != null
                && spec.getHipMin().compareTo(spec.getHipMax()) > 0) throw new BizException("臀围区间不合法");
        if (spec.getShoulderMin() != null && spec.getShoulderMax() != null
                && spec.getShoulderMin().compareTo(spec.getShoulderMax()) > 0) throw new BizException("肩宽区间不合法");
        if (spec.getLengthMin() != null && spec.getLengthMax() != null
                && spec.getLengthMin().compareTo(spec.getLengthMax()) > 0) throw new BizException("衣长区间不合法");
    }

    private void saveSizeSpec(Long skuId, SkuReq req) {
        SizeSpec spec = new SizeSpec();
        spec.setSkuId(skuId);
        spec.setChestMin(req.chestMin()); spec.setChestMax(req.chestMax());
        spec.setWaistMin(req.waistMin()); spec.setWaistMax(req.waistMax());
        spec.setHipMin(req.hipMin()); spec.setHipMax(req.hipMax());
        spec.setShoulderMin(req.shoulderMin()); spec.setShoulderMax(req.shoulderMax());
        spec.setLengthMin(req.lengthMin()); spec.setLengthMax(req.lengthMax());
        sizeSpecMapper.upsert(spec);
    }

    /* ---------------- 内部工具 ---------------- */

    private void validate(ProductReq req) {
        if (req.name() == null || req.name().isBlank()) {
            throw new BizException("商品名称不能为空");
        }
        if (req.price() == null || req.price().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException("商品价格必须大于 0");
        }
        if (req.category() == null || req.category().isBlank()) {
            throw new BizException("商品分类必须是 " + Category.codes() + " 之一");
        }
        // TR-2：品类合法性统一由 Category 枚举判定，非法品类 40000
        Category.fromCode(req.category());
        if (req.colorCode() == null || req.colorCode().isBlank()) {
            throw new BizException("请选择商品主色（用于颜色协调计算）");
        }
        if (req.skus() == null || req.skus().isEmpty()) {
            throw new BizException("至少需要配置一个尺码 SKU");
        }
        for (SkuReq sku : req.skus()) {
            if (sku.sizeLabel() == null || sku.sizeLabel().isBlank()) {
                throw new BizException("SKU 尺码标不能为空");
            }
            if (sku.price() != null && sku.price().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BizException("SKU 价格必须大于 0");
            }
            if (sku.stock() != null && sku.stock() < 0) {
                throw new BizException("库存不能为负数");
            }
            // 五个维度的区间都必须 min <= max（此前只校验胸围）
            SizeSpec spec = new SizeSpec();
            spec.setChestMin(sku.chestMin()); spec.setChestMax(sku.chestMax());
            spec.setWaistMin(sku.waistMin()); spec.setWaistMax(sku.waistMax());
            spec.setHipMin(sku.hipMin()); spec.setHipMax(sku.hipMax());
            spec.setShoulderMin(sku.shoulderMin()); spec.setShoulderMax(sku.shoulderMax());
            spec.setLengthMin(sku.lengthMin()); spec.setLengthMax(sku.lengthMax());
            validateRanges(spec);
        }
    }

    private Map<String, Object> card(Product p, List<Tag> tags, List<ProductImage> images) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", p.getId());
        view.put("name", p.getName());
        view.put("subtitle", p.getSubtitle());
        view.put("description", p.getDescription());
        view.put("material", p.getMaterial());
        view.put("price", p.getPrice());
        view.put("category", p.getCategory());
        view.put("colorCode", p.getColorCode());
        view.put("season", p.getSeason());
        view.put("status", p.getStatus());
        view.put("coverUrl", p.getCoverUrl());
        view.put("sales", p.getSales());
        view.put("merchantId", p.getMerchantId());
        view.put("tags", tags);
        // 图册信息：列表卡片用 coverUrl 渲染首图，imageCount/firstImage 供前端按需提示
        view.put("imageCount", images.size());
        view.put("firstImage", images.isEmpty() ? null : images.get(0).getUrl());
        return view;
    }
}
