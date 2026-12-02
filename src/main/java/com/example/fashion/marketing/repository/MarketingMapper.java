package com.example.fashion.marketing.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface MarketingMapper {

    @Insert("""
            INSERT INTO marketing_campaign
              (merchant_id, product_id, name, type, discount, discount_rate, threshold, group_size, start_at, end_at, status)
            VALUES
              (#{merchantId}, #{productId}, #{name}, #{type}, #{discount}, #{discountRate}, #{threshold}, #{groupSize}, #{startAt}, #{endAt}, 'ENABLED')
            """)
    int insertCampaign(@Param("merchantId") Long merchantId,
                       @Param("productId") Long productId,
                       @Param("name") String name,
                       @Param("type") String type,
                       @Param("discount") BigDecimal discount,
                       @Param("discountRate") BigDecimal discountRate,
                       @Param("threshold") BigDecimal threshold,
                       @Param("groupSize") Integer groupSize,
                       @Param("startAt") LocalDateTime startAt,
                       @Param("endAt") LocalDateTime endAt);

    @Select("""
            SELECT * FROM marketing_campaign
            WHERE merchant_id = #{merchantId}
            ORDER BY id DESC LIMIT 100
            """)
    List<Map<String, Object>> listByMerchant(@Param("merchantId") Long merchantId);

    @Select("""
            <script>
            SELECT c.* FROM marketing_campaign c
            WHERE c.status = 'ENABLED' AND c.start_at &lt;= NOW() AND c.end_at &gt;= NOW()
            <if test="productId != null">
              AND (c.product_id IS NULL OR c.product_id = #{productId})
            </if>
            ORDER BY c.id DESC LIMIT 50
            </script>
            """)
    List<Map<String, Object>> activeCampaigns(@Param("productId") Long productId);

    @Select("SELECT * FROM marketing_campaign WHERE id = #{id}")
    Map<String, Object> findCampaign(@Param("id") Long id);

    @Update("UPDATE marketing_campaign SET status = #{status} WHERE id = #{id} AND merchant_id = #{merchantId}")
    int updateCampaignStatus(@Param("id") Long id, @Param("merchantId") Long merchantId,
                             @Param("status") String status);

    @Insert("""
            INSERT INTO user_coupon (user_id, campaign_id, status)
            VALUES (#{userId}, #{campaignId}, 'UNUSED')
            """)
    int claimCoupon(@Param("userId") Long userId, @Param("campaignId") Long campaignId);

    @Select("""
            SELECT c.*, uc.id AS couponId, uc.status AS couponStatus, uc.claimed_at AS claimedAt
            FROM user_coupon uc JOIN marketing_campaign c ON c.id = uc.campaign_id
            WHERE uc.user_id = #{userId} AND uc.status = 'UNUSED'
              AND c.end_at >= NOW() AND c.status = 'ENABLED'
            ORDER BY uc.id DESC
            """)
    List<Map<String, Object>> myCoupons(@Param("userId") Long userId);

    @Update("""
            UPDATE user_coupon SET status = 'USED', used_at = CURRENT_TIMESTAMP, order_id = #{orderId}
            WHERE id = #{couponId} AND user_id = #{userId} AND status = 'UNUSED'
            """)
    int useCoupon(@Param("couponId") Long couponId, @Param("userId") Long userId, @Param("orderId") Long orderId);

    @Insert("""
            INSERT INTO order_promotion (order_id, campaign_id, coupon_id, promo_type, promo_name, discount)
            VALUES (#{orderId}, #{campaignId}, #{couponId}, #{promoType}, #{promoName}, #{discount})
            """)
    int insertOrderPromotion(@Param("orderId") Long orderId,
                             @Param("campaignId") Long campaignId,
                             @Param("couponId") Long couponId,
                             @Param("promoType") String promoType,
                             @Param("promoName") String promoName,
                             @Param("discount") BigDecimal discount);

    @Select("SELECT * FROM order_promotion WHERE order_id = #{orderId}")
    Map<String, Object> findOrderPromotion(@Param("orderId") Long orderId);
}
