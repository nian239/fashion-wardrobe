package com.example.fashion.order.service;

import com.example.fashion.admin.repository.AppConfigMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * FR-4：未支付订单超时自动取消。
 * 时长从 app_config.order_pay_timeout_minutes 读取（默认 30 分钟，可后台调整），
 * 扫描与库存回补复用 OrderService.cancelTimeoutOrders 的状态机逻辑。
 */
@Component
public class OrderTimeoutJob {

    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutJob.class);
    private static final String CONFIG_KEY = "order_pay_timeout_minutes";
    private static final int DEFAULT_MINUTES = 30;

    private final AppConfigMapper appConfigMapper;
    private final OrderService orderService;

    public OrderTimeoutJob(AppConfigMapper appConfigMapper, OrderService orderService) {
        this.appConfigMapper = appConfigMapper;
        this.orderService = orderService;
    }

    @Scheduled(fixedDelayString = "${app.order-timeout.scan-ms:60000}", initialDelay = 30000)
    public void cancelTimeoutOrders() {
        try {
            int minutes = readTimeoutMinutes();
            int cancelled = orderService.cancelTimeoutOrders(minutes, 50);
            if (cancelled > 0) {
                log.info("order_timeout_scan cancelled={} minutes={}", cancelled, minutes);
            }
        } catch (Exception ex) {
            log.warn("order_timeout_scan_failed msg={}", ex.getMessage());
        }
    }

    private int readTimeoutMinutes() {
        try {
            String raw = appConfigMapper.findValue(CONFIG_KEY);
            if (raw != null && !raw.isBlank()) {
                int value = Integer.parseInt(raw.trim());
                if (value > 0) return value;
            }
        } catch (Exception ex) {
            log.warn("order_timeout_config_invalid raw={}", ex.getMessage());
        }
        return DEFAULT_MINUTES;
    }
}
