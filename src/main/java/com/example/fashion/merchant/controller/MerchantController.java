package com.example.fashion.merchant.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.PageResult;
import com.example.fashion.common.R;
import com.example.fashion.common.UploadService;
import com.example.fashion.common.UserContext;
import com.example.fashion.merchant.service.MerchantService;
import com.example.fashion.merchant.service.MerchantStatsService;
import com.example.fashion.order.service.LogisticsService;
import com.example.fashion.order.service.OrderService;
import com.example.fashion.order.service.RefundService;
import com.example.fashion.product.service.ProductService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 商家侧接口。
 * <p>
 * 类级不再统一限定 MERCHANT：入驻申请（/apply）必须由普通用户提交（申请期间账号仍是 USER），
 * 其余工作台接口逐个标注 {@code @RequireAuth(Role.MERCHANT)}。
 */
@RestController
@RequestMapping("/api/merchant")
public class MerchantController {

    private final MerchantService merchantService;
    private final ProductService productService;
    private final OrderService orderService;
    private final RefundService refundService;
    private final LogisticsService logisticsService;
    private final MerchantStatsService merchantStatsService;
    private final UploadService uploadService;

    public MerchantController(MerchantService merchantService, ProductService productService,
                              OrderService orderService, RefundService refundService,
                              LogisticsService logisticsService,
                              MerchantStatsService merchantStatsService, UploadService uploadService) {
        this.merchantService = merchantService;
        this.productService = productService;
        this.orderService = orderService;
        this.refundService = refundService;
        this.logisticsService = logisticsService;
        this.merchantStatsService = merchantStatsService;
        this.uploadService = uploadService;
    }

    public record ShopReq(@NotBlank @Size(max = 60) String shopName,
                          @Size(max = 255) String description,
                          @Size(max = 255) String logoUrl) {
    }

    /** 发货入参：快递公司与单号必填，缺失返回 40000 */
    public record ShipReq(@NotBlank @Size(max = 40) String expressCompany,
                          @NotBlank @Size(max = 60) String trackingNo) {
    }

    /** 改价改库存入参：两者都可只传其一 */
    public record SkuUpdateReq(@DecimalMin(value = "0.01") @Digits(integer = 8, fraction = 2) BigDecimal price,
                               @Min(0) @Max(1000000) Integer stock) {
    }

    /** 图册排序入参 */
    public record ImageOrderReq(@NotNull @Size(min = 1, max = 8) List<@Positive Long> imageIds) {
    }

    /* ---------------- 自助入驻（USER） ---------------- */

    @PostMapping("/apply")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> apply(@Valid @RequestBody MerchantService.ApplyReq req) {
        return R.ok(merchantService.apply(UserContext.userId(), req));
    }

    @GetMapping("/apply")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> applyStatus() {
        return R.ok(merchantService.applyStatus(UserContext.userId()));
    }

    /* ---------------- 工作台（MERCHANT） ---------------- */

    @GetMapping("/overview")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> overview() {
        return R.ok(merchantService.overview(UserContext.userId()));
    }

    /* ---------------- FR-8 经营趋势 ---------------- */

    @GetMapping("/trend")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> trend(@RequestParam(defaultValue = "7") int days) {
        return R.ok(merchantStatsService.trend(days));
    }

    @GetMapping("/top-products")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> topProducts(@RequestParam(defaultValue = "7") int days,
                                              @RequestParam(defaultValue = "5") int limit) {
        return R.ok(merchantStatsService.topProducts(days, limit));
    }

    @GetMapping("/shop")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> shop() {
        return R.ok(merchantService.shopView(UserContext.userId()));
    }

    @PutMapping("/shop")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> updateShop(@Valid @RequestBody ShopReq req) {
        return R.ok(merchantService.updateShop(UserContext.userId(), req.shopName(), req.description(), req.logoUrl()));
    }

    @GetMapping("/products")
    @RequireAuth(Role.MERCHANT)
    public R<PageResult<Map<String, Object>>> products(@RequestParam(required = false) String status,
                                                       @RequestParam(defaultValue = "1") int page,
                                                       @RequestParam(defaultValue = "12") int size) {
        return R.ok(productService.merchantProducts(UserContext.userId(), status, page, size));
    }

    @PostMapping("/products")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> createProduct(@Valid @RequestBody ProductService.ProductReq req) {
        return R.ok(productService.create(UserContext.userId(), req));
    }

    /** 存草稿：与发布共用完整表单，不进入审核、不在前台展示 */
    @PostMapping("/products/draft")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> createDraft(@Valid @RequestBody ProductService.ProductReq req) {
        return R.ok(productService.createDraft(UserContext.userId(), req));
    }

    /** 复制商品：生成 DRAFT 副本，可在工作中继续编辑后定时上架 */
    @PostMapping("/products/{id}/copy")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> copyProduct(@PathVariable Long id) {
        return R.ok(productService.copyProduct(UserContext.userId(), id));
    }

    @PostMapping("/products/{id}/submit")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> submitDraft(@PathVariable Long id) {
        return R.ok(Map.of("changed", productService.submitDraft(UserContext.userId(), id)));
    }

    /** 定时上架：publishAt 为 ISO 本地时间，如 2026-11-28T10:00 */
    @PostMapping("/products/{id}/schedule")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> schedulePublish(@PathVariable Long id,
                                                   @RequestParam String publishAt) {
        return R.ok(productService.schedulePublish(UserContext.userId(), id, LocalDateTime.parse(publishAt)));
    }

    @PostMapping("/products/{id}/schedule/cancel")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> cancelSchedule(@PathVariable Long id) {
        return R.ok(Map.of("cancelled", productService.cancelSchedule(UserContext.userId(), id)));
    }

    @PostMapping("/products/{id}/sale")
    @RequireAuth(Role.MERCHANT)
    public R<Void> toggleSale(@PathVariable Long id, @RequestParam boolean onSale) {
        productService.merchantToggleSale(UserContext.userId(), id, onSale);
        return R.ok();
    }

    /* ---------------- 一键导入 / 批量上新 ---------------- */

    /**
     * 一键导入数据集：图片由前端先经 /api/upload 上传，本接口只接收商品元数据与已上传的图片地址。
     * 单条失败不影响其余条目，返回 created/skipped/failed 明细。
     */
    @PostMapping("/products/import")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> importProducts(@Valid @RequestBody ProductService.ImportReq req) {
        return R.ok(productService.importProducts(UserContext.userId(), req));
    }

    /** 批量上架/下架 */
    @PostMapping("/products/batch/sale")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> batchSale(@Valid @RequestBody ProductService.BatchUpdateReq req) {
        return R.ok(productService.batchSale(UserContext.userId(), req));
    }

    /** 批量改价/改库存 */
    @PutMapping("/products/batch")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> batchUpdate(@Valid @RequestBody ProductService.BatchUpdateReq req) {
        return R.ok(productService.batchUpdate(UserContext.userId(), req));
    }

    /* ---------------- FR-3 商品完整编辑 ---------------- */

    @GetMapping("/products/{id}/edit")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> productEdit(@PathVariable Long id) {
        return R.ok(productService.editView(UserContext.userId(), id));
    }

    @PutMapping("/products/{id}")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> updateProduct(@PathVariable Long id,
                                                @Valid @RequestBody ProductService.ProductReq req) {
        return R.ok(productService.updateProduct(UserContext.userId(), id, req));
    }

    @PostMapping("/products/{id}/skus")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> addSku(@PathVariable Long id,
                                         @Valid @RequestBody ProductService.SkuReq req) {
        return R.ok(productService.addSku(UserContext.userId(), id, req));
    }

    /* ---------------- 商品图册（MERCHANT，全部走 requireOwnedProduct 归属校验） ---------------- */

    /** 图册列表 */
    @GetMapping("/products/{id}/images")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> productImages(@PathVariable Long id) {
        return R.ok(productService.listImages(UserContext.userId(), id));
    }

    /** 上传图片：multipart，落盘后写入图册；单商品最多 8 张、单张 8MB、按魔数校验 */
    @PostMapping("/products/{id}/images")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> uploadProductImage(@PathVariable Long id,
                                                      @RequestParam("file") MultipartFile file) {
        // 先校验归属与容量，避免越权/超额请求先把文件写到磁盘
        productService.assertCanAddImage(UserContext.userId(), id);
        String url = uploadService.save(file);
        return R.ok(productService.addImage(UserContext.userId(), id, url));
    }

    /** 删除图片：删的是主图时自动把剩余首图设为封面 */
    @DeleteMapping("/products/{id}/images/{imageId}")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> deleteProductImage(@PathVariable Long id, @PathVariable Long imageId) {
        return R.ok(productService.deleteImage(UserContext.userId(), id, imageId));
    }

    /** 设主图：同步更新 product.cover_url */
    @PostMapping("/products/{id}/images/{imageId}/cover")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> setProductCover(@PathVariable Long id, @PathVariable Long imageId) {
        return R.ok(productService.setCover(UserContext.userId(), id, imageId));
    }

    /** 图册排序 */
    @PutMapping("/products/{id}/images/order")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> reorderProductImages(@PathVariable Long id,
                                                        @Valid @RequestBody ImageOrderReq req) {
        return R.ok(productService.reorderImages(UserContext.userId(), id, req == null ? null : req.imageIds()));
    }

    @PutMapping("/skus/{skuId}/size-spec")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> updateSizeSpec(@PathVariable Long skuId,
                                                 @Valid @RequestBody ProductService.SizeSpecReq req) {
        return R.ok(productService.updateSizeSpec(UserContext.userId(), skuId, req));
    }

    @PutMapping("/skus/{skuId}/enabled")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> toggleSku(@PathVariable Long skuId, @RequestParam int enabled) {
        return R.ok(productService.toggleSku(UserContext.userId(), skuId, enabled));
    }

    /** 有订单的 SKU 删除返回 40900，前端引导改用停用 */
    @DeleteMapping("/skus/{skuId}")
    @RequireAuth(Role.MERCHANT)
    public R<Void> deleteSku(@PathVariable Long skuId) {
        productService.deleteSku(UserContext.userId(), skuId);
        return R.ok();
    }

    /** 改价改库存：归属校验 sku → product → merchant_id，库存走乐观锁 version */
    @PutMapping("/skus/{skuId}")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> updateSku(@PathVariable Long skuId, @Valid @RequestBody SkuUpdateReq req) {
        return R.ok(productService.updateSku(UserContext.userId(), skuId, req.price(), req.stock()));
    }

    @PutMapping("/skus/{skuId}/full")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> updateSkuFull(@PathVariable Long skuId,
                                                @Valid @RequestBody ProductService.SkuReq req) {
        return R.ok(productService.updateSkuFull(UserContext.userId(), skuId, req));
    }

    @GetMapping("/orders")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> orders(@RequestParam(required = false) String status,
                                         @RequestParam(defaultValue = "1") int page,
                                         @RequestParam(defaultValue = "10") int size) {
        return R.ok(orderService.listByMerchant(UserContext.userId(), status, page, size));
    }

    @PostMapping("/orders/{id}/ship")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> ship(@PathVariable Long id, @Valid @RequestBody(required = false) ShipReq req) {
        String expressCompany = req == null ? null : req.expressCompany();
        String trackingNo = req == null ? null : req.trackingNo();
        return R.ok(orderService.ship(UserContext.userId(), id, expressCompany, trackingNo));
    }

    /* ---------------- 物流轨迹 ---------------- */

    @GetMapping("/orders/{id}/traces")
    @RequireAuth(Role.MERCHANT)
    public R<List<Map<String, Object>>> orderTraces(@PathVariable Long id) {
        return R.ok(logisticsService.merchantTraces(UserContext.userId(), id));
    }

    @PostMapping("/orders/{id}/traces")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> addOrderTrace(@PathVariable Long id,
                                                 @RequestBody(required = false) LogisticsService.TraceReq req) {
        return R.ok(logisticsService.merchantAdd(UserContext.userId(), id, req));
    }

    /* ---------------- 退款处理（P0-3） ---------------- */

    public record RefundApproveReq(@Size(max = 255) String returnAddr) {
    }

    public record RefundRejectReq(@NotBlank @Size(max = 200) String reason) {
    }

    @GetMapping("/refunds")
    @RequireAuth(Role.MERCHANT)
    public R<java.util.List<Map<String, Object>>> refunds(@RequestParam(required = false) String status) {
        return R.ok(refundService.listByMerchant(UserContext.userId(), status));
    }

    @GetMapping("/refunds/{id}")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> refundDetail(@PathVariable Long id) {
        return R.ok(refundService.detail(UserContext.userId(), id, true));
    }

    @PostMapping("/refunds/{id}/approve")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> refundApprove(@PathVariable Long id,
                                                 @Valid @RequestBody(required = false) RefundApproveReq req) {
        return R.ok(refundService.approve(UserContext.userId(), id, req == null ? null : req.returnAddr()));
    }

    @PostMapping("/refunds/{id}/reject")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> refundReject(@PathVariable Long id, @Valid @RequestBody RefundRejectReq req) {
        return R.ok(refundService.reject(UserContext.userId(), id, req == null ? null : req.reason()));
    }

    @PostMapping("/refunds/{id}/confirm-return")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> refundConfirmReturn(@PathVariable Long id) {
        return R.ok(refundService.confirmReturn(UserContext.userId(), id));
    }
}
