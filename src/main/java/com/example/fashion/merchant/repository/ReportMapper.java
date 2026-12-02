package com.example.fashion.merchant.repository;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/** 商家报表：本地 SQL 聚合，导出数据全部按 merchant_id 隔离 */
@Mapper
public interface ReportMapper {

    @Select("""
            SELECT
              (SELECT COUNT(DISTINCT bh.user_id)
                 FROM browse_history bh JOIN product p ON p.id = bh.product_id
                WHERE p.merchant_id = #{merchantId}
                  AND bh.viewed_at >= DATE_SUB(NOW(), INTERVAL #{days} DAY)) AS browseUsers,
              (SELECT COUNT(DISTINCT ci.user_id)
                 FROM cart_item ci JOIN product p ON p.id = ci.product_id
                WHERE p.merchant_id = #{merchantId}) AS cartUsers,
              (SELECT COUNT(DISTINCT o.user_id)
                 FROM orders o
                WHERE o.merchant_id = #{merchantId}
                  AND o.created_at >= DATE_SUB(NOW(), INTERVAL #{days} DAY)) AS orderUsers,
              (SELECT COUNT(DISTINCT o.user_id)
                 FROM orders o
                WHERE o.merchant_id = #{merchantId}
                  AND o.status IN ('PAID','PENDING_SHIPMENT','SHIPPED','COMPLETED')
                  AND o.created_at >= DATE_SUB(NOW(), INTERVAL #{days} DAY)) AS paidUsers
            """)
    Map<String, Object> funnel(@Param("merchantId") Long merchantId, @Param("days") int days);

    @Select("""
            SELECT p.id AS id, p.name AS name, p.category AS category, p.price AS price,
                   p.status AS status, p.sales AS sales, p.created_at AS createdAt
            FROM product p WHERE p.merchant_id = #{merchantId}
            ORDER BY p.id DESC
            """)
    List<Map<String, Object>> exportProducts(@Param("merchantId") Long merchantId);

    @Select("""
            SELECT o.id AS id, o.order_no AS orderNo, o.status AS status,
                   o.total_amount AS totalAmount, o.receiver_name AS receiverName,
                   o.express_company AS expressCompany, o.tracking_no AS trackingNo,
                   o.created_at AS createdAt
            FROM orders o WHERE o.merchant_id = #{merchantId}
            ORDER BY o.id DESC
            """)
    List<Map<String, Object>> exportOrders(@Param("merchantId") Long merchantId);

    @Select("""
            SELECT r.id AS id, r.refund_no AS refundNo, r.order_id AS orderId,
                   r.type AS type, r.amount AS amount, r.status AS status,
                   r.reason AS reason, r.created_at AS createdAt
            FROM refund_request r WHERE r.merchant_id = #{merchantId}
            ORDER BY r.id DESC
            """)
    List<Map<String, Object>> exportRefunds(@Param("merchantId") Long merchantId);
}
