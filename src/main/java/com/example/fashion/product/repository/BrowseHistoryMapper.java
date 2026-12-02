package com.example.fashion.product.repository;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/** P1-3 浏览足迹：按用户隔离，同一商品只留一条，最多保留最近 50 条 */
@Mapper
public interface BrowseHistoryMapper {

    @Insert("""
            INSERT INTO browse_history (user_id, product_id, viewed_at)
            VALUES (#{userId}, #{productId}, CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE viewed_at = CURRENT_TIMESTAMP
            """)
    int upsert(@Param("userId") Long userId, @Param("productId") Long productId);

    @Select("""
            SELECT h.product_id AS productId, h.viewed_at AS viewedAt,
                   p.name AS productName, p.cover_url AS imageUrl, p.price, p.category
            FROM browse_history h JOIN product p ON p.id = h.product_id
            WHERE h.user_id = #{userId}
            ORDER BY h.viewed_at DESC LIMIT 50
            """)
    List<Map<String, Object>> list(Long userId);

    @Delete("DELETE FROM browse_history WHERE user_id = #{userId} AND product_id = #{productId}")
    int deleteOne(@Param("userId") Long userId, @Param("productId") Long productId);

    @Delete("DELETE FROM browse_history WHERE user_id = #{userId}")
    int clear(Long userId);

    @Delete("""
            DELETE FROM browse_history WHERE user_id = #{userId} AND id NOT IN (
              SELECT id FROM (SELECT id FROM browse_history WHERE user_id = #{userId}
                              ORDER BY viewed_at DESC LIMIT 50) t)
            """)
    int trimOld(Long userId);
}
