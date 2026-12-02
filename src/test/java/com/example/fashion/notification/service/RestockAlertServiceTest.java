package com.example.fashion.notification.service;

import com.example.fashion.product.domain.Product;
import com.example.fashion.product.domain.ProductSku;
import com.example.fashion.product.repository.ProductMapper;
import com.example.fashion.product.repository.ProductSkuMapper;
import com.example.fashion.wardrobe.repository.WishlistMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * R-13：只有商家主动补货（MERCHANT_RESTOCK）才触发到货提醒；
 * 订单取消/退款回补（ORDER_RESTORE）必须静默。
 */
class RestockAlertServiceTest {

    private WishlistMapper wishlistMapper;
    private NotificationService notificationService;
    private ProductMapper productMapper;
    private ProductSkuMapper skuMapper;
    private RestockAlertService service;

    @BeforeEach
    void setUp() {
        wishlistMapper = mock(WishlistMapper.class);
        notificationService = mock(NotificationService.class);
        productMapper = mock(ProductMapper.class);
        skuMapper = mock(ProductSkuMapper.class);
        service = new RestockAlertService(wishlistMapper, notificationService, productMapper, skuMapper);
    }

    @Test
    @DisplayName("ORDER_RESTORE 即使库存 0→正数，也不发送任何到货提醒")
    void orderRestoreNeverAlerts() {
        ProductSku sku = new ProductSku();
        sku.setId(11L);
        sku.setProductId(22L);
        when(skuMapper.findById(11L)).thenReturn(sku);
        Product product = new Product();
        product.setId(22L);
        product.setName("连衣裙");
        when(productMapper.findById(22L)).thenReturn(product);
        when(wishlistMapper.findAlertWatchers(11L)).thenReturn(List.of(Map.of("ownerId", "7", "watchedSize", "M")));
        when(notificationService.notifyRestock(anyLong(), anyLong(), anyString(), anyString())).thenReturn(true);

        int sent = service.onStockIncreased(11L, 0, 5, RestockAlertService.Source.ORDER_RESTORE);

        assertEquals(0, sent, "系统回补不得打扰订阅用户");
        verify(notificationService, never()).notifyRestock(anyLong(), anyLong(), anyString(), anyString());
        verify(wishlistMapper, never()).touchAlert(anyString(), anyLong());
    }

    @Test
    @DisplayName("MERCHANT_RESTOCK 0→正数会向订阅者发送提醒")
    void merchantRestockAlertsWhenCrossingZero() {
        ProductSku sku = new ProductSku();
        sku.setId(11L);
        sku.setProductId(22L);
        when(skuMapper.findById(11L)).thenReturn(sku);
        Product product = new Product();
        product.setId(22L);
        product.setName("连衣裙");
        when(productMapper.findById(22L)).thenReturn(product);
        when(wishlistMapper.findAlertWatchers(11L)).thenReturn(List.of(Map.of("ownerId", "7", "watchedSize", "M")));
        when(notificationService.notifyRestock(7L, 22L, "连衣裙", "M")).thenReturn(true);

        int sent = service.onStockIncreased(11L, 0, 5, RestockAlertService.Source.MERCHANT_RESTOCK);

        assertEquals(1, sent);
        verify(wishlistMapper).touchAlert("7", 22L);
    }

    @Test
    @DisplayName("商家补货但未跨越 0 库存（1→5）不触发提醒")
    void merchantRestockWithoutCrossingZeroDoesNotAlert() {
        int sent = service.onStockIncreased(11L, 1, 5, RestockAlertService.Source.MERCHANT_RESTOCK);
        assertEquals(0, sent);
        verify(wishlistMapper, never()).findAlertWatchers(anyLong());
    }
}
