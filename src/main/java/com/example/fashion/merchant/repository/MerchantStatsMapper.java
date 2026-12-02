package com.example.fashion.merchant.repository;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/** FR-8 经营趋势：本地 SQL 聚合，只按当前商家 merchant_id 过滤 */
@Mapper
public interface MerchantStatsMapper {

    @Select("""
            SELECT DATE_FORMAT(created_at, '%m-%d') AS date,
                   COALESCE(SUM(total_amount), 0) AS sales, COUNT(*) AS orders
            FROM orders
            WHERE merchant_id = #{merchantId}
              AND status IN ('PAID','PENDING_SHIPMENT','SHIPPED','COMPLETED')
              AND created_at >= DATE_SUB(CURDATE(), INTERVAL #{days} - 1 DAY)
            GROUP BY DATE_FORMAT(created_at, '%m-%d')
            ORDER BY MIN(created_at) ASC
            """)
    List<Map<String, Object>> trend(@Param("merchantId") Long merchantId, @Param("days") int days);

    @Select("""
            SELECT p.id AS productId, p.name AS productName,
                   SUM(oi.quantity) AS qty, COALESCE(SUM(oi.price * oi.quantity), 0) AS sales
            FROM order_item oi
            JOIN orders o ON o.id = oi.order_id
            JOIN product p ON p.id = oi.product_id
            WHERE o.merchant_id = #{merchantId}
              AND o.status IN ('PAID','PENDING_SHIPMENT','SHIPPED','COMPLETED')
              AND o.created_at >= DATE_SUB(CURDATE(), INTERVAL #{days} - 1 DAY)
            GROUP BY p.id, p.name
            ORDER BY qty DESC, sales DESC LIMIT #{limit}
            """)
    List<Map<String, Object>> topProducts(@Param("merchantId") Long merchantId,
                                          @Param("days") int days, @Param("limit") int limit);
}
