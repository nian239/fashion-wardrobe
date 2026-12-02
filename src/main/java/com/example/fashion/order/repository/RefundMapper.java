package com.example.fashion.order.repository;

import com.example.fashion.order.domain.RefundRequest;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;

/**
 * 退款申请持久化（P0-3）。状态迁移全部使用 WHERE status = 期望前置状态，保证并发下不重复处理。
 */
@Mapper
public interface RefundMapper {

    @Insert("""
            INSERT INTO refund_request (refund_no, order_id, order_item_id, user_id, merchant_id,
                                        type, amount, reason, evidence, status, prev_status, created_at)
            VALUES (#{refundNo}, #{orderId}, #{orderItemId}, #{userId}, #{merchantId},
                    #{type}, #{amount}, #{reason}, #{evidence}, #{status}, #{prevStatus}, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(RefundRequest request);

    @Select("SELECT * FROM refund_request WHERE id = #{id}")
    RefundRequest findById(Long id);

    /** 一订单同一时刻只允许一笔进行中（PENDING/APPROVED）退款 */
    @Select("""
            SELECT * FROM refund_request WHERE order_id = #{orderId}
            AND status IN ('PENDING', 'APPROVED') LIMIT 1
            """)
    RefundRequest findActiveByOrder(Long orderId);

    /** 同一明细只允许一笔未终结的退款；REJECTED 已释放可再次申请 */
    @Select("""
            SELECT COUNT(*) FROM refund_request
            WHERE order_item_id = #{orderItemId} AND status IN ('PENDING', 'APPROVED', 'COMPLETED')
            """)
    int countActiveByOrderItem(Long orderItemId);

    /** 整单退款额度核定：该订单已退款完成的金额合计（COALESCE 保证正常库不为 null） */
    @Select("""
            SELECT COALESCE(SUM(amount), 0) FROM refund_request
            WHERE order_id = #{orderId} AND status = 'COMPLETED'
            """)
    BigDecimal sumCompletedRefundAmount(Long orderId);

    /** 已退款完成的明细ID：整单退款回补库存时必须排除，避免对同一明细二次回补 */
    @Select("""
            SELECT DISTINCT order_item_id FROM refund_request
            WHERE order_id = #{orderId} AND status = 'COMPLETED' AND order_item_id IS NOT NULL
            """)
    List<Long> findCompletedRefundItemIds(Long orderId);

    @Select("SELECT * FROM refund_request WHERE user_id = #{userId} ORDER BY id DESC")
    List<RefundRequest> listByUser(Long userId);

    @Select("""
            <script>
            SELECT r.* FROM refund_request r
            WHERE r.merchant_id = #{merchantId}
            <if test="status != null and status != ''"> AND r.status = #{status} </if>
            ORDER BY r.id DESC
            </script>
            """)
    List<RefundRequest> listByMerchant(@Param("merchantId") Long merchantId, @Param("status") String status);

    /** 商家同意（仅退款直接到 COMPLETED；退货退款到 APPROVED）+ 退货地址 */
    @Update("""
            UPDATE refund_request SET status = #{status}, return_addr = #{returnAddr}, audited_at = CURRENT_TIMESTAMP
            WHERE id = #{id} AND status = 'PENDING'
            """)
    int approve(@Param("id") Long id, @Param("status") String status, @Param("returnAddr") String returnAddr);

    /** 商家拒绝 */
    @Update("""
            UPDATE refund_request SET status = 'REJECTED', reject_reason = #{reason}, audited_at = CURRENT_TIMESTAMP
            WHERE id = #{id} AND status = 'PENDING'
            """)
    int reject(@Param("id") Long id, @Param("reason") String reason);

    /** 买家回填退货物流（仅退货退款 APPROVED 状态可填） */
    @Update("""
            UPDATE refund_request SET return_company = #{company}, return_tracking = #{tracking}
            WHERE id = #{id} AND status = 'APPROVED' AND type = 'RETURN_REFUND'
            """)
    int fillReturnShipping(@Param("id") Long id, @Param("company") String company, @Param("tracking") String tracking);

    /** 商家确认收货 → 退款完成（仅退货退款、已回填物流） */
    @Update("""
            UPDATE refund_request SET status = 'COMPLETED'
            WHERE id = #{id} AND status = 'APPROVED' AND type = 'RETURN_REFUND'
              AND return_tracking IS NOT NULL AND return_tracking != ''
            """)
    int completeReturn(@Param("id") Long id);
}
