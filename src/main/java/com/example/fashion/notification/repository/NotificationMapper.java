package com.example.fashion.notification.repository;

import com.example.fashion.notification.domain.Notification;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 通知访问层。所有读写都以 user_id 收口（数据按登录用户定位）。
 * <p>
 * 列表与计数按「全部 / 指定分类 / 仅未读」拆成固定 SQL，避免动态标签带来的歧义。
 */
@Mapper
public interface NotificationMapper {

    @Insert("""
            INSERT INTO notification (user_id, type, category, event_code, biz_type, biz_id, link_url, extra,
                                      title, content, is_read, created_at)
            VALUES (#{userId}, #{type}, #{category}, #{eventCode}, #{bizType}, #{bizId}, #{linkUrl}, #{extra},
                    #{title}, #{content}, 0, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Notification notification);

    /* ---------------- 列表 / 计数 ---------------- */

    @Select("SELECT * FROM notification WHERE user_id = #{userId} ORDER BY created_at DESC, id DESC LIMIT #{limit} OFFSET #{offset}")
    List<Notification> listAll(@Param("userId") Long userId, @Param("limit") int limit, @Param("offset") int offset);

    @Select("SELECT * FROM notification WHERE user_id = #{userId} AND category = #{category} ORDER BY created_at DESC, id DESC LIMIT #{limit} OFFSET #{offset}")
    List<Notification> listByCategory(@Param("userId") Long userId, @Param("category") String category,
                                      @Param("limit") int limit, @Param("offset") int offset);

    @Select("SELECT * FROM notification WHERE user_id = #{userId} AND is_read = 0 ORDER BY created_at DESC, id DESC LIMIT #{limit} OFFSET #{offset}")
    List<Notification> listUnread(@Param("userId") Long userId, @Param("limit") int limit, @Param("offset") int offset);

    @Select("SELECT * FROM notification WHERE user_id = #{userId} AND category = #{category} AND is_read = 0 ORDER BY created_at DESC, id DESC LIMIT #{limit} OFFSET #{offset}")
    List<Notification> listByCategoryUnread(@Param("userId") Long userId, @Param("category") String category,
                                            @Param("limit") int limit, @Param("offset") int offset);

    @Select("SELECT COUNT(*) FROM notification WHERE user_id = #{userId}")
    long countAll(@Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM notification WHERE user_id = #{userId} AND category = #{category}")
    long countByCategory(@Param("userId") Long userId, @Param("category") String category);

    @Select("SELECT COUNT(*) FROM notification WHERE user_id = #{userId} AND is_read = 0")
    long countUnread(@Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM notification WHERE user_id = #{userId} AND is_read = 0 AND category = #{category}")
    long countUnreadByCategory(@Param("userId") Long userId, @Param("category") String category);

    /* ---------------- 已读标记 ---------------- */

    /** 单条标记已读：带 user_id 条件，跨用户不生效（service 层再抛 40300） */
    @Update("UPDATE notification SET is_read = 1, read_at = CURRENT_TIMESTAMP WHERE id = #{id} AND user_id = #{userId} AND is_read = 0")
    int markRead(@Param("id") Long id, @Param("userId") Long userId);

    @Update("UPDATE notification SET is_read = 1, read_at = CURRENT_TIMESTAMP WHERE user_id = #{userId} AND is_read = 0")
    int markAllRead(@Param("userId") Long userId);

    @Update("UPDATE notification SET is_read = 1, read_at = CURRENT_TIMESTAMP WHERE user_id = #{userId} AND is_read = 0 AND category = #{category}")
    int markAllReadByCategory(@Param("userId") Long userId, @Param("category") String category);

    @Select("SELECT * FROM notification WHERE id = #{id}")
    Notification findById(@Param("id") Long id);

    /**
     * 补货提醒 24 小时频率控制：同一用户 + 同一商品 + 同一尺码，24 小时内最多一条。
     * extra 里存的是 JSON 片段（含 "size":"M"），用精确片段匹配避免 ML 误命中 M。
     */
    @Select("SELECT COUNT(*) FROM notification WHERE user_id = #{userId} AND event_code = 'RESTOCK_ALERT' AND biz_type = 'PRODUCT' AND biz_id = #{productId} AND extra LIKE CONCAT('%\"size\":\"', #{size}, '\"%') AND created_at > DATE_SUB(NOW(), INTERVAL 24 HOUR)")
    int countRestockAlert(@Param("userId") Long userId, @Param("productId") Long productId,
                          @Param("size") String size);

    /** 平台级通知：全体 ADMIN / 全体用户 */
    @Select("SELECT id FROM user WHERE role = #{role} AND status = 'ENABLED'")
    List<Long> findUserIdsByRole(@Param("role") String role);
}