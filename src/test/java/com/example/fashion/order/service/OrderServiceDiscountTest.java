package com.example.fashion.order.service;

import com.example.fashion.admin.repository.AppConfigMapper;
import com.example.fashion.merchant.service.MerchantService;
import com.example.fashion.notification.service.NotificationService;
import com.example.fashion.notification.service.RestockAlertService;
import com.example.fashion.order.domain.CartItem;
import com.example.fashion.order.domain.Order;
import com.example.fashion.order.repository.CartMapper;
import com.example.fashion.order.repository.OrderMapper;
import com.example.fashion.product.domain.Product;
import com.example.fashion.product.domain.ProductSku;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.product.repository.ProductSkuMapper;
import com.example.fashion.wardrobe.repository.WardrobeItemMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * R-03：跨店拆单满减金额守恒。
 * 购物车展示的 payable 必须等于各子单实付之和；分摊除不尽时余数归最后一单。
 */
class OrderServiceDiscountTest {

    private CartMapper cartMapper;
    private OrderMapper orderMapper;
    private AppConfigMapper appConfigMapper;
    private OrderService service;

    @BeforeEach
    void setUp() {
        cartMapper = mock(CartMapper.class);
        orderMapper = mock(OrderMapper.class);
        appConfigMapper = mock(AppConfigMapper.class);
        ProductMapper productMapper = mock(ProductMapper.class);
        ProductSkuMapper skuMapper = mock(ProductSkuMapper.class);
        service = new OrderService(cartMapper, orderMapper, productMapper, skuMapper,
                mock(MerchantService.class), mock(WardrobeItemMapper.class),
                mock(NotificationService.class), mock(RestockAlertService.class), appConfigMapper);

        Map<Long, Order> registered = new HashMap<>();
        AtomicLong idSeq = new AtomicLong(1000);
        doAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(idSeq.incrementAndGet());
            registered.put(o.getId(), o);
            return 1;
        }).when(orderMapper).insert(any(Order.class));
        when(orderMapper.findById(anyLong())).thenAnswer(inv -> registered.get(inv.getArgument(0)));
        when(orderMapper.findItems(anyLong())).thenReturn(List.of());
        when(orderMapper.insertItem(any())).thenReturn(1);
        when(cartMapper.deleteByIds(anyLong(), anyList())).thenReturn(1);

        when(productMapper.findById(anyLong())).thenAnswer(inv -> {
            long pid = inv.getArgument(0);
            Product p = new Product();
            p.setId(pid);
            p.setMerchantId(pid); // 每个商品属于不同商家 → 强制拆单
            p.setStatus("ON_SALE");
            return p;
        });
        when(skuMapper.findById(anyLong())).thenAnswer(inv -> {
            ProductSku s = new ProductSku();
            s.setId(inv.getArgument(0));
            s.setStock(50);
            s.setVersion(1);
            s.setEnabled(1);
            return s;
        });
        when(skuMapper.deductStock(anyLong(), anyInt(), anyInt())).thenReturn(1);
        when(productMapper.addSales(anyLong(), anyInt())).thenReturn(1);
        when(appConfigMapper.findValue("cart_discount_rules")).thenReturn("threshold:100,discount:10");
    }

    private CartItem item(long id, long productId, long skuId, String price, int qty) {
        CartItem i = new CartItem();
        i.setId(id);
        i.setUserId(10L);
        i.setProductId(productId);
        i.setSkuId(skuId);
        i.setPrice(new BigDecimal(price));
        i.setQuantity(qty);
        i.setProductStatus("ON_SALE");
        i.setProductName("商品" + id);
        i.setSizeLabel("M");
        return i;
    }

    private BigDecimal sumPayable(List<Map<String, Object>> orders) {
        return orders.stream()
                .map(o -> (BigDecimal) o.get("totalAmount"))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    @DisplayName("两店拆单：购物车应付 == 各子单实付之和")
    void twoMerchantSplitKeepsMoney() {
        when(cartMapper.listByUser(10L)).thenReturn(List.of(
                item(1, 101, 1001, "60.00", 2),   // 120.00
                item(2, 201, 2001, "80.00", 1))); // 80.00 → 整单 200，满减 10

        Map<String, Object> cart = service.cart(10L);
        BigDecimal payable = (BigDecimal) cart.get("payable");
        assertEquals(0, payable.compareTo(new BigDecimal("190.00")), "购物车应付应为 200-10=190");

        List<Map<String, Object>> orders = service.createOrder(10L,
                new OrderService.CreateOrderReq("张三", "13800000000", "某地址", null));
        assertEquals(2, orders.size());
        assertEquals(0, sumPayable(orders).compareTo(payable),
                "Σ子单实付必须严格等于购物车展示应付，避免跨店满减对不上");
    }

    @Test
    @DisplayName("三店拆单且除不尽：Σ子单优惠仍严格等于整单优惠，total 不为负")
    void threeMerchantSplitWithRemainderKeepsMoney() {
        when(cartMapper.listByUser(10L)).thenReturn(List.of(
                item(1, 101, 1001, "50.00", 2),  // 100.00
                item(2, 102, 1002, "100.00", 1), // 100.00
                item(3, 103, 1003, "1.00", 1))); // 1.00 → 整单 201，满减 10

        Map<String, Object> cart = service.cart(10L);
        BigDecimal payable = (BigDecimal) cart.get("payable");
        assertEquals(0, payable.compareTo(new BigDecimal("191.00")));

        List<Map<String, Object>> orders = service.createOrder(10L,
                new OrderService.CreateOrderReq("张三", "13800000000", "某地址", null));
        assertEquals(3, orders.size());
        assertEquals(0, sumPayable(orders).compareTo(payable));
        orders.forEach(o -> assertTrue(((BigDecimal) o.get("totalAmount")).compareTo(BigDecimal.ZERO) >= 0));
    }

    @Test
    @DisplayName("优惠大于 small 子单时不产生负金额")
    void discountNeverMakesTotalNegative() {
        // 门槛设为 0，确保 0.50 的小额子单也命中满减，才能验证「优惠封顶到小计」
        when(appConfigMapper.findValue("cart_discount_rules")).thenReturn("threshold:0,discount:100");
        when(cartMapper.listByUser(10L)).thenReturn(List.of(item(1, 101, 1001, "0.50", 1)));

        Map<String, Object> cart = service.cart(10L);
        BigDecimal payable = (BigDecimal) cart.get("payable");
        assertEquals(0, payable.compareTo(BigDecimal.ZERO), "优惠封顶到小计，不应出现负数应付");

        List<Map<String, Object>> orders = service.createOrder(10L,
                new OrderService.CreateOrderReq("张三", "13800000000", "某地址", null));
        assertEquals(0, sumPayable(orders).compareTo(payable));
    }
}
