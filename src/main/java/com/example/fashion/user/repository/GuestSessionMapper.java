package com.example.fashion.user.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Map;

@Mapper
public interface GuestSessionMapper {

    @Select("SELECT * FROM guest_session WHERE guest_id = #{guestId}")
    Map<String, Object> findByGuestId(String guestId);

    @Insert("""
            INSERT INTO guest_session (guest_id, created_at, last_active_at)
            VALUES (#{guestId}, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            """)
    int insert(String guestId);

    @Update("UPDATE guest_session SET last_active_at = CURRENT_TIMESTAMP WHERE guest_id = #{guestId}")
    int touch(String guestId);

    /** 查询已合并到的用户；非 null 表示该游客数据已被消费，不能再合并给第二个人 */
    @Select("SELECT merged_user_id FROM guest_session WHERE guest_id = #{guestId}")
    Long findMergedUserId(String guestId);

    /** 幂等认领：仅当尚未合并时写入，返回 0 表示已被其它登录抢先合并 */
    @Update("UPDATE guest_session SET merged_user_id = #{userId} WHERE guest_id = #{guestId} AND merged_user_id IS NULL")
    int markMergedIfUnmerged(@Param("guestId") String guestId, @Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM guest_session")
    long countAll();
}
