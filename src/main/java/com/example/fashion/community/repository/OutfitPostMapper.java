package com.example.fashion.community.repository;

import com.example.fashion.community.domain.OutfitPost;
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

/** 社区帖子访问层：公开查询强制 APPROVED + PUBLISHED。 */
@Mapper
public interface OutfitPostMapper {

    @Insert("""
            INSERT INTO outfit_post (user_id, title, content, cover_url, zone_id, post_type,
                                     audit_status, status, like_count, created_at, updated_at)
            VALUES (#{userId}, #{title}, #{content}, #{coverUrl}, #{zoneId}, #{postType},
                    #{auditStatus}, 'PUBLISHED', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(OutfitPost post);

    @Select("SELECT * FROM outfit_post WHERE id = #{id}")
    OutfitPost findById(Long id);

    @Select("SELECT * FROM outfit_post WHERE user_id = #{userId} ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}")
    List<OutfitPost> listMine(@Param("userId") Long userId, @Param("limit") int limit, @Param("offset") int offset);

    @Select("SELECT COUNT(*) FROM outfit_post WHERE user_id = #{userId}")
    long countMine(Long userId);

    /** 种草姬徽章统计：只计已过审且仍公开的帖子 */
    @Select("SELECT COUNT(*) FROM outfit_post WHERE user_id = #{userId} AND audit_status = 'APPROVED' AND status = 'PUBLISHED'")
    long countPublishedApprovedByUser(Long userId);

    /** 种草姬徽章统计：作者已过审公开帖子的累计获赞 */
    @Select("SELECT COALESCE(SUM(like_count), 0) FROM outfit_post WHERE user_id = #{userId} AND audit_status = 'APPROVED' AND status = 'PUBLISHED'")
    long sumLikesByUser(Long userId);

    @Select("""
            <script>
            SELECT * FROM outfit_post
            WHERE audit_status = 'APPROVED' AND status = 'PUBLISHED'
            <if test="zoneId != null"> AND zone_id = #{zoneId} </if>
            ORDER BY
            <choose>
              <when test="sort == 'hot'"> like_count DESC, </when>
            </choose>
            id DESC
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<OutfitPost> listFeed(@Param("zoneId") Long zoneId, @Param("sort") String sort,
                              @Param("limit") int limit, @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM outfit_post
            WHERE audit_status = 'APPROVED' AND status = 'PUBLISHED'
            <if test="zoneId != null"> AND zone_id = #{zoneId} </if>
            </script>
            """)
    long countFeed(@Param("zoneId") Long zoneId);

    @Select("""
            <script>
            SELECT * FROM outfit_post
            WHERE audit_status = 'APPROVED' AND status = 'PUBLISHED'
              AND zone_id IN
              <foreach collection="zoneIds" item="z" open="(" separator="," close=")">#{z}</foreach>
            ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<OutfitPost> listByZones(@Param("zoneIds") List<Long> zoneIds,
                                 @Param("limit") int limit, @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM outfit_post
            WHERE audit_status = 'APPROVED' AND status = 'PUBLISHED'
              AND zone_id IN
              <foreach collection="zoneIds" item="z" open="(" separator="," close=")">#{z}</foreach>
            </script>
            """)
    long countByZones(@Param("zoneIds") List<Long> zoneIds);

    @Select("""
            <script>
            SELECT p.* FROM outfit_post p
            JOIN user_body_profile bp ON bp.user_id = p.user_id
            WHERE p.audit_status = 'APPROVED' AND p.status = 'PUBLISHED'
              AND p.user_id &lt;&gt; #{viewerId}
              AND bp.height BETWEEN #{hMin} AND #{hMax}
              AND bp.weight BETWEEN #{wMin} AND #{wMax}
            <if test="zoneId != null"> AND p.zone_id = #{zoneId} </if>
            ORDER BY p.id DESC LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<OutfitPost> listSimilar(@Param("viewerId") Long viewerId,
                                 @Param("hMin") BigDecimal hMin, @Param("hMax") BigDecimal hMax,
                                 @Param("wMin") BigDecimal wMin, @Param("wMax") BigDecimal wMax,
                                 @Param("zoneId") Long zoneId,
                                 @Param("limit") int limit, @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM outfit_post p
            JOIN user_body_profile bp ON bp.user_id = p.user_id
            WHERE p.audit_status = 'APPROVED' AND p.status = 'PUBLISHED'
              AND p.user_id &lt;&gt; #{viewerId}
              AND bp.height BETWEEN #{hMin} AND #{hMax}
              AND bp.weight BETWEEN #{wMin} AND #{wMax}
            <if test="zoneId != null"> AND p.zone_id = #{zoneId} </if>
            </script>
            """)
    long countSimilar(@Param("viewerId") Long viewerId,
                      @Param("hMin") BigDecimal hMin, @Param("hMax") BigDecimal hMax,
                      @Param("wMin") BigDecimal wMin, @Param("wMax") BigDecimal wMax,
                      @Param("zoneId") Long zoneId);

    @Select("""
            SELECT z.id AS zoneId, z.name AS zoneName, COUNT(p.id) AS postCount
            FROM style_zone z
            LEFT JOIN outfit_post p ON p.zone_id = z.id AND p.audit_status = 'APPROVED' AND p.status = 'PUBLISHED'
            WHERE z.status = 'ENABLED'
            GROUP BY z.id, z.name
            ORDER BY z.sort_order ASC, z.id ASC
            """)
    List<Map<String, Object>> zoneCounts();

    @Select("""
            <script>
            SELECT * FROM outfit_post
            <if test="status != null and status != ''"> WHERE audit_status = #{status} </if>
            ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<OutfitPost> listByAuditStatus(@Param("status") String status,
                                       @Param("limit") int limit, @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM outfit_post
            <if test="status != null and status != ''"> WHERE audit_status = #{status} </if>
            </script>
            """)
    long countByAuditStatus(@Param("status") String status);

    @Update("""
            UPDATE outfit_post
            SET audit_status = #{status}, reject_reason = #{reason}, updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id}
            """)
    int setAudit(@Param("id") Long id, @Param("status") String status, @Param("reason") String reason);

    @Update("""
            UPDATE outfit_post
            SET status = 'REMOVED', audit_status = 'REJECTED', reject_reason = #{reason},
                updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id}
            """)
    int setRemoved(@Param("id") Long id, @Param("reason") String reason);

    @Update("UPDATE outfit_post SET like_count = like_count + 1 WHERE id = #{id}")
    int incLike(Long id);

    @Update("UPDATE outfit_post SET like_count = GREATEST(like_count - 1, 0) WHERE id = #{id}")
    int decLike(Long id);

    @Update("""
            UPDATE outfit_post
            SET title = #{title}, content = #{content}, cover_url = #{coverUrl},
                zone_id = #{zoneId}, post_type = #{postType}, updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id} AND user_id = #{userId}
            """)
    int updateOwned(OutfitPost post);

    @Delete("DELETE FROM outfit_post WHERE id = #{id} AND user_id = #{userId}")
    int deleteOwned(@Param("id") Long id, @Param("userId") Long userId);
}
