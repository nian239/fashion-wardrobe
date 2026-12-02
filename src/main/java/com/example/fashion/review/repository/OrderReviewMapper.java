package com.example.fashion.review.repository;

import com.example.fashion.review.domain.OrderReview;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 评价访问层。列表只取审核通过的评价；聚合查询只读脱敏身材快照与尺码，不返回身份。
 */
@Mapper
public interface OrderReviewMapper {

    @Insert("""
            INSERT INTO order_review (order_id, product_id, user_id, order_item_id, rating, content, images, videos,
                                      size_label, review_height, review_weight, review_body_type, anonymous,
                                      audit_status, helpful_count, created_at)
            VALUES (#{orderId}, #{productId}, #{userId}, #{orderItemId}, #{rating}, #{content}, #{images}, #{videos},
                    #{sizeLabel}, #{reviewHeight}, #{reviewWeight}, #{reviewBodyType}, #{anonymous},
                    #{auditStatus}, 0, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(OrderReview review);

    @Select("SELECT * FROM order_review WHERE id = #{id}")
    OrderReview findById(Long id);

    /** 判重只看仍占用唯一键的评价；REJECTED 已释放，允许重新提交 */
    @Select("SELECT COUNT(*) FROM order_review WHERE order_item_id = #{orderItemId} AND audit_status <> 'REJECTED'")
    int countByOrderItem(Long orderItemId);

    /** 兼容历史数据：驳回后仍残留在库里的 REJECTED 行，重新提交前清掉以释放 uk_review_order_item */
    @Select("SELECT * FROM order_review WHERE order_item_id = #{orderItemId} AND audit_status = 'REJECTED' LIMIT 1")
    OrderReview findRejectedByOrderItem(Long orderItemId);

    /** 审核驳回后物理删除，释放明细唯一键；带状态条件避免误删正常评价 */
    @Delete("DELETE FROM order_review WHERE id = #{id} AND audit_status = 'REJECTED'")
    int deleteRejected(@Param("id") Long id);

    @Select("""
            SELECT oi.id AS itemId, oi.size_label AS sizeLabel, o.id AS orderId
            FROM order_item oi JOIN orders o ON o.id = oi.order_id
            LEFT JOIN order_review r ON r.order_item_id = oi.id AND r.audit_status <> 'REJECTED'
            WHERE o.user_id = #{userId} AND o.status = 'COMPLETED' AND oi.product_id = #{productId}
              AND r.id IS NULL
            ORDER BY o.completed_at DESC, oi.id DESC
            LIMIT 10
            """)
    List<Map<String, Object>> findEligibleItems(@Param("userId") Long userId, @Param("productId") Long productId);

    @Select("""
            <script>
            SELECT COUNT(*) FROM order_review
            WHERE product_id = #{productId} AND audit_status = 'APPROVED'
            <if test="status != null and status != ''"> AND audit_status = #{status} </if>
            </script>
            """)
    long countByProduct(@Param("productId") Long productId, @Param("status") String status);

    @Select("""
            <script>
            SELECT * FROM order_review
            WHERE product_id = #{productId} AND audit_status = 'APPROVED'
            <if test="status != null and status != ''"> AND audit_status = #{status} </if>
            ORDER BY
            <choose>
              <when test="sort == 'helpful'"> helpful_count DESC, </when>
            </choose>
            created_at DESC, id DESC
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<OrderReview> listByProduct(@Param("productId") Long productId, @Param("status") String status,
                                    @Param("sort") String sort, @Param("limit") int limit, @Param("offset") int offset);

    @Select("SELECT COUNT(*) AS cnt, COALESCE(AVG(rating), 0) AS avgRating FROM order_review WHERE product_id = #{productId} AND audit_status = 'APPROVED'")
    Map<String, Object> summary(Long productId);

    @Update("UPDATE order_review SET append_content = #{content}, append_at = CURRENT_TIMESTAMP WHERE id = #{id} AND append_content IS NULL")
    int append(@Param("id") Long id, @Param("content") String content);

    @Update("UPDATE order_review SET merchant_reply = #{content}, reply_at = CURRENT_TIMESTAMP WHERE id = #{id} AND merchant_reply IS NULL")
    int reply(@Param("id") Long id, @Param("content") String content);

    @Update("UPDATE order_review SET audit_status = #{status} WHERE id = #{id}")
    int setAudit(@Param("id") Long id, @Param("status") String status);

    @Update("UPDATE order_review SET helpful_count = helpful_count + 1 WHERE id = #{id}")
    int incHelpful(Long id);

    @Select("""
            SELECT size_label AS sizeLabel, COUNT(*) AS cnt
            FROM order_review
            WHERE product_id = #{productId} AND audit_status = 'APPROVED' AND size_label IS NOT NULL
              AND review_height BETWEEN #{hMin} AND #{hMax}
              AND review_weight BETWEEN #{wMin} AND #{wMax}
            GROUP BY size_label
            ORDER BY cnt DESC, size_label ASC
            """)
    List<Map<String, Object>> similarDistribution(@Param("productId") Long productId,
                                                  @Param("hMin") BigDecimal hMin, @Param("hMax") BigDecimal hMax,
                                                  @Param("wMin") BigDecimal wMin, @Param("wMax") BigDecimal wMax);

    @Select("""
            <script>
            SELECT * FROM order_review
            <if test="status != null and status != ''"> WHERE audit_status = #{status} </if>
            ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<OrderReview> listPending(@Param("status") String status, @Param("limit") int limit, @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM order_review
            <if test="status != null and status != ''"> WHERE audit_status = #{status} </if>
            </script>
            """)
    long countByStatus(@Param("status") String status);
}
