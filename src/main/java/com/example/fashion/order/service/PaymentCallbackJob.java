package com.example.fashion.order.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 模拟支付回调：把"已付款"订单推进到"待发货"。
 * 真实系统由支付平台异步通知驱动；这里用定时任务模拟，保持状态机语义完整。
 */
@Component
public class PaymentCallbackJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentCallbackJob.class);

    private final OrderService orderService;

    public PaymentCallbackJob(OrderService orderService) {
        this.orderService = orderService;
    }

    @Scheduled(fixedDelay = 5000, initialDelay = 8000)
    public void advance() {
        try {
            int advanced = orderService.advancePaidOrders(5);
            if (advanced > 0) {
                log.info("payment_callback_advanced count={}", advanced);
            }
        } catch (Exception ex) {
            log.warn("payment_callback_failed msg={}", ex.getMessage());
        }
    }
}
