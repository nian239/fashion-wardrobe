package com.example.fashion.product.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 每分钟扫描到期商品，自动执行定时上架 */
@Component
public class ProductScheduleJob {

    private static final Logger log = LoggerFactory.getLogger(ProductScheduleJob.class);
    private final ProductService productService;

    public ProductScheduleJob(ProductService productService) {
        this.productService = productService;
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 30000)
    public void publishDue() {
        try {
            int changed = productService.publishDueSchedules(50);
            if (changed > 0) log.info("product_schedule_published changed={}", changed);
        } catch (Exception e) {
            log.warn("product_schedule_scan_failed: {}", e.getMessage());
        }
    }
}
