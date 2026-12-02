package com.example.fashion.order.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.order.service.LogisticsService;
import com.example.fashion.order.service.OrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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

import java.util.List;
import java.util.Map;

/**
 * 购物车与订单：个人资产与交易行为，仅普通用户（Role.USER）。
 * 游客 → 40100；商家/管理员 → 40300（商家是卖家不是买家，管理员不参与交易）。
 */
@RestController
@RequestMapping("/api")
@RequireAuth(Role.USER)
public class OrderController {

    private final OrderService orderService;
    private final LogisticsService logisticsService;

    public OrderController(OrderService orderService, LogisticsService logisticsService) {
        this.orderService = orderService;
        this.logisticsService = logisticsService;
    }

    public record CartAddReq(@NotNull Long skuId, @Min(1) int quantity) {
    }

    public record CartQtyReq(@Min(1) int quantity) {
    }

    public record CreateOrderReq(@NotBlank @Size(max = 40) String receiverName,
                                 @NotBlank @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确（应为 11 位数字）") String receiverPhone,
                                 @NotBlank @Size(max = 255) String receiverAddress,
                                 @Size(max = 100) List<@Positive Long> cartItemIds) {
    }

    public record CancelReq(@Size(max = 200) String reason) {
    }

    /* ---------- 购物车 ---------- */

    @GetMapping("/cart")
    public R<Map<String, Object>> cart() {
        return R.ok(orderService.cart(UserContext.userId()));
    }

    @PostMapping("/cart")
    public R<Void> addCart(@Valid @RequestBody CartAddReq req) {
        orderService.addToCart(UserContext.userId(), req.skuId(), req.quantity());
        return R.ok();
    }

    @PutMapping("/cart/{id}")
    public R<Void> updateCart(@PathVariable Long id, @Valid @RequestBody CartQtyReq req) {
        orderService.updateCartQuantity(UserContext.userId(), id, req.quantity());
        return R.ok();
    }

    @DeleteMapping("/cart/{id}")
    public R<Void> removeCart(@PathVariable Long id) {
        orderService.removeCartItem(UserContext.userId(), id);
        return R.ok();
    }

    /* ---------- 订单 ---------- */

    @PostMapping("/orders")
    public R<List<Map<String, Object>>> create(@Valid @RequestBody CreateOrderReq req) {
        OrderService.CreateOrderReq serviceReq = new OrderService.CreateOrderReq(
                req.receiverName(), req.receiverPhone(), req.receiverAddress(), req.cartItemIds());
        return R.ok(orderService.createOrder(UserContext.userId(), serviceReq));
    }

    @GetMapping("/orders")
    public R<List<Map<String, Object>>> list(@RequestParam(defaultValue = "1") int page,
                                             @RequestParam(defaultValue = "10") int size) {
        return R.ok(orderService.listByUser(UserContext.userId(), page, size));
    }

    @GetMapping("/orders/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(orderService.detail(UserContext.userId(), id));
    }

    /** 物流轨迹：订单本人可见 */
    @GetMapping("/orders/{id}/traces")
    public R<List<Map<String, Object>>> traces(@PathVariable Long id) {
        return R.ok(logisticsService.buyerTraces(UserContext.userId(), id));
    }

    @PostMapping("/orders/{id}/pay")
    public R<Map<String, Object>> pay(@PathVariable Long id) {
        return R.ok(orderService.pay(UserContext.userId(), id));
    }

    @PostMapping("/orders/{id}/cancel")
    public R<Map<String, Object>> cancel(@PathVariable Long id, @Valid @RequestBody(required = false) CancelReq req) {
        return R.ok(orderService.cancel(UserContext.userId(), id, req == null ? null : req.reason()));
    }

    @PostMapping("/orders/{id}/confirm")
    public R<Map<String, Object>> confirm(@PathVariable Long id) {
        return R.ok(orderService.confirm(UserContext.userId(), id));
    }
}
