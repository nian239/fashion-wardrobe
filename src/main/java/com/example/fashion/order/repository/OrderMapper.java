package com.example.fashion.order.repository;

import com.example.fashion.order.domain.Order;
import com.example.fashion.order.domain.OrderItem;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface OrderMapper {

    @Insert("""
            INSERT INTO orders (order_no, user_id, merchant_id, total_amount, status, receiver_name, receiver_phone,
                                receiver_address, created_at)
            VALUES (#{orderNo}, #{userId}, #{merchantId}, #{totalAmount}, #{status}, #{receiverName},
                    #{receiverPhone}, #{receiverAddress}, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Order order);

    @Insert("""
            INSERT INTO order_item (order_id, product_id, sku_id, product_name, size_label, price, quantity, image_url)
            VALUES (#{orderId}, #{productId}, #{skuId}, #{productName}, #{sizeLabel}, #{price}, #{quantity}, #{imageUrl})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertItem(OrderItem item);

    @Select("SELECT * FROM orders WHERE id = #{id}")
    Order findById(Long id);

    @Select("SELECT * FROM orders WHERE order_no = #{orderNo}")
    Order findByNo(String orderNo);

    @Select("SELECT * FROM order_item WHERE order_id = #{orderId}")
    List<OrderItem> findItems(Long orderId);

    @Select("SELECT * FROM order_item WHERE id = #{id}")
    OrderItem findItemById(Long id);

    @Select("SELECT * FROM orders WHERE user_id = #{userId} ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}")
    List<Order> listByUser(@Param("userId") Long userId, @Param("limit") int limit, @Param("offset") int offset);

    @Select("SELECT COUNT(*) FROM orders WHERE user_id = #{userId}")
    long countByUser(Long userId);

    @Select("""
            <script>
            SELECT * FROM orders WHERE merchant_id = #{merchantId}
            <if test="status != null and status != ''"> AND status = #{status} </if>
            ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<Order> listByMerchant(@Param("merchantId") Long merchantId, @Param("status") String status,
                               @Param("limit") int limit, @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM orders WHERE merchant_id = #{merchantId}
            <if test="status != null and status != ''"> AND status = #{status} </if>
            </script>
            """)
    long countByMerchant(@Param("merchantId") Long merchantId, @Param("status") String status);

    /* ---------------- 商家工作台经营概览 ---------------- */

    @Select("SELECT COUNT(*) FROM orders WHERE merchant_id = #{merchantId} AND created_at >= CURDATE()")
    long countTodayByMerchant(Long merchantId);

    @Select("""
            SELECT COALESCE(SUM(total_amount), 0) FROM orders
            WHERE merchant_id = #{merchantId} AND status IN ('PAID', 'PENDING_SHIPMENT', 'SHIPPED', 'COMPLETED')
            """)
    BigDecimal sumSalesByMerchant(Long merchantId);

    /* ---------------- 状态机迁移：全部使用 WHERE status = 期望前置状态，保证并发下状态不倒退 ---------------- */

    @Update("UPDATE orders SET status = 'PAID', paid_at = CURRENT_TIMESTAMP WHERE id = #{id} AND status = 'PENDING_PAYMENT'")
    int markPaid(Long id);

    @Update("UPDATE orders SET status = 'PENDING_SHIPMENT' WHERE id = #{id} AND status = 'PAID'")
    int markPendingShipment(Long id);

    /** 发货：同一次 UPDATE 落到待发货 → 已发货，并写入快递公司与单号 */
    @Update("""
            UPDATE orders SET status = 'SHIPPED', shipped_at = CURRENT_TIMESTAMP,
                   express_company = #{expressCompany}, tracking_no = #{trackingNo}
            WHERE id = #{id} AND status = 'PENDING_SHIPMENT'
            """)
    int markShipped(@Param("id") Long id, @Param("expressCompany") String expressCompany,
                    @Param("trackingNo") String trackingNo);

    @Update("UPDATE orders SET status = 'COMPLETED', completed_at = CURRENT_TIMESTAMP WHERE id = #{id} AND status = 'SHIPPED'")
    int markCompleted(Long id);

    @Update("""
            UPDATE orders SET status = 'CANCELLED', cancel_reason = #{reason}, cancelled_at = CURRENT_TIMESTAMP
            WHERE id = #{id} AND status IN ('PENDING_PAYMENT', 'PAID')
            """)
    int markCancelled(@Param("id") Long id, @Param("reason") String reason);

    /* ---------------- 退款状态联动（P0-3） ---------------- */

    /** 申请退款：订单进入 REFUNDING 并同步退款状态 */
    @Update("""
            UPDATE orders SET status = 'REFUNDING', refund_status = #{refundStatus}
            WHERE id = #{id} AND status IN ('PAID', 'PENDING_SHIPMENT', 'SHIPPED', 'COMPLETED')
            """)
    int markRefunding(@Param("id") Long id, @Param("refundStatus") String refundStatus);

    /** 退货退款审核通过：订单已在 REFUNDING，仅推进退款子状态 */
    @Update("UPDATE orders SET refund_status = #{refundStatus} WHERE id = #{id} AND status = 'REFUNDING'")
    int updateRefundStatus(@Param("id") Long id, @Param("refundStatus") String refundStatus);

    /** 退款完成：订单置 REFUNDED */
    @Update("""
            UPDATE orders SET status = 'REFUNDED', refund_status = 'COMPLETED'
            WHERE id = #{id} AND status = 'REFUNDING'
            """)
    int markRefunded(Long id);

    /**
     * 从 REFUNDING 回退到指定状态（退款被拒 / 部分退款完成共用）。
     * status 由 RefundService 按 refund_request.prev_status 计算，CAS 条件保证并发下只恢复一次。
     */
    @Update("""
            UPDATE orders SET status = #{status}, refund_status = NULL
            WHERE id = #{id} AND status = 'REFUNDING'
            """)
    int restoreFromRefunding(@Param("id") Long id, @Param("status") String status);

    /** 查商家关联的登录用户 ID（退款申请通知商家用） */
    @Select("SELECT user_id FROM merchant WHERE id = #{merchantId}")
    List<Long> findMerchantUserIds(Long merchantId);

    /** 种子数据：把演示订单直接置为已完成并补上物流与各阶段时间戳 */
    @Update("""
            UPDATE orders SET status = 'COMPLETED', paid_at = CURRENT_TIMESTAMP, shipped_at = CURRENT_TIMESTAMP,
                   completed_at = CURRENT_TIMESTAMP, express_company = #{expressCompany},
                   tracking_no = #{trackingNo}
            WHERE id = #{id}
            """)
    int markSeedDelivered(@Param("id") Long id, @Param("expressCompany") String expressCompany,
                          @Param("trackingNo") String trackingNo);

    /** 模拟支付回调确认：把 PAID 且已支付超过 n 秒的订单推进到待发货 */
    @Select("""
            SELECT * FROM orders
            WHERE status = 'PAID' AND paid_at <= DATE_SUB(NOW(), INTERVAL #{seconds} SECOND)
            LIMIT 50
            """)
    List<Order> findPaidToAdvance(@Param("seconds") int seconds);

    /** FR-4：扫描超过配置时长仍未支付的订单（按 id 升序，先到先处理） */
    @Select("""
            SELECT * FROM orders WHERE status = 'PENDING_PAYMENT'
              AND created_at <= DATE_SUB(NOW(), INTERVAL #{minutes} MINUTE)
            ORDER BY id ASC LIMIT #{limit}
            """)
    List<Order> findTimeoutPendingPayment(@Param("minutes") int minutes, @Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM orders")
    long countAll();
}
