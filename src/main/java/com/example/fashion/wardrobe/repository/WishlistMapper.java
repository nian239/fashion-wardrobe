package com.example.fashion.wardrobe.repository;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface WishlistMapper {

    @Insert("""
            INSERT INTO user_wishlist (owner_type, owner_id, product_id, created_at)
            VALUES (#{ownerType}, #{ownerId}, #{productId}, CURRENT_TIMESTAMP)
            """)
    int insert(@Param("ownerType") String ownerType, @Param("ownerId") String ownerId,
               @Param("productId") Long productId);

    @Delete("""
            DELETE FROM user_wishlist
            WHERE owner_type = #{ownerType} AND owner_id = #{ownerId} AND product_id = #{productId}
            """)
    int delete(@Param("ownerType") String ownerType, @Param("ownerId") String ownerId,
               @Param("productId") Long productId);

    @Select("""
            SELECT COUNT(*) FROM user_wishlist
            WHERE owner_type = #{ownerType} AND owner_id = #{ownerId} AND product_id = #{productId}
            """)
    int countExists(@Param("ownerType") String ownerType, @Param("ownerId") String ownerId,
                    @Param("productId") Long productId);

    @Select("SELECT COUNT(*) FROM user_wishlist WHERE owner_type = #{ownerType} AND owner_id = #{ownerId}")
    int countByOwner(@Param("ownerType") String ownerType, @Param("ownerId") String ownerId);

    @Select("""
            SELECT product_id FROM user_wishlist
            WHERE owner_type = #{ownerType} AND owner_id = #{ownerId}
            ORDER BY id DESC
            """)
    List<Long> findProductIds(@Param("ownerType") String ownerType, @Param("ownerId") String ownerId);

    /**
     * 游客收藏合并：目标用户已有同款时跳过（避免唯一键冲突），随后清理残留游客记录。
     */
    @org.apache.ibatis.annotations.Update("""
            UPDATE user_wishlist w SET w.owner_type = 'USER', w.owner_id = #{userId}
            WHERE w.owner_type = 'GUEST' AND w.owner_id = #{guestId}
              AND NOT EXISTS (
                SELECT 1 FROM (
                  SELECT product_id FROM user_wishlist
                  WHERE owner_type = 'USER' AND owner_id = #{userId}
                ) t WHERE t.product_id = w.product_id
              )
            """)
    int transferToUser(@Param("guestId") String guestId, @Param("userId") String userId);

    @Delete("DELETE FROM user_wishlist WHERE owner_type = 'GUEST' AND owner_id = #{guestId}")
    int deleteGuestLeftover(String guestId);

    /* ---------------- 尺码到货提醒订阅（设计 03 功能①） ---------------- */

    @Select("""
            SELECT owner_type AS ownerType, owner_id AS ownerId, product_id AS productId,
                   watched_size AS watchedSize, last_alert_at AS lastAlertAt
            FROM user_wishlist
            WHERE watched_sku_id = #{skuId} AND alert_enabled = 1 AND owner_type = 'USER'
            """)
    List<Map<String, Object>> findAlertWatchers(Long skuId);

    @Update("""
            UPDATE user_wishlist
            SET watched_sku_id = #{watchedSkuId}, watched_size = #{watchedSize},
                alert_enabled = #{alertEnabled}, last_alert_at = NULL
            WHERE owner_type = 'USER' AND owner_id = #{ownerId} AND product_id = #{productId}
            """)
    int updateAlert(@Param("ownerId") String ownerId, @Param("productId") Long productId,
                    @Param("watchedSkuId") Long watchedSkuId, @Param("watchedSize") String watchedSize,
                    @Param("alertEnabled") int alertEnabled);

    @Update("UPDATE user_wishlist SET last_alert_at = CURRENT_TIMESTAMP WHERE owner_type = 'USER' AND owner_id = #{ownerId} AND product_id = #{productId}")
    int touchAlert(@Param("ownerId") String ownerId, @Param("productId") Long productId);

    @Select("""
            SELECT watched_sku_id AS watchedSkuId, watched_size AS watchedSize, alert_enabled AS alertEnabled,
                   last_alert_at AS lastAlertAt
            FROM user_wishlist
            WHERE owner_type = 'USER' AND owner_id = #{ownerId} AND product_id = #{productId}
            """)
    Map<String, Object> findAlertState(@Param("ownerId") String ownerId, @Param("productId") Long productId);
}
