package com.example.fashion.zone.repository;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ZoneFollowMapper {

    @Insert("INSERT IGNORE INTO zone_follow (user_id, zone_id) VALUES (#{userId}, #{zoneId})")
    int follow(@Param("userId") Long userId, @Param("zoneId") Long zoneId);

    @Delete("DELETE FROM zone_follow WHERE user_id = #{userId} AND zone_id = #{zoneId}")
    int unfollow(@Param("userId") Long userId, @Param("zoneId") Long zoneId);

    @Select("SELECT COUNT(*) FROM zone_follow WHERE user_id = #{userId} AND zone_id = #{zoneId}")
    int isFollowing(@Param("userId") Long userId, @Param("zoneId") Long zoneId);

    /** 社区第二批：关注分区流只取用户关注的分区ID。 */
    @Select("SELECT zone_id FROM zone_follow WHERE user_id = #{userId} ORDER BY zone_id ASC")
    List<Long> findZoneIdsByUser(Long userId);

    @Delete("DELETE FROM zone_follow WHERE zone_id = #{zoneId}")
    int deleteByZoneId(@Param("zoneId") Long zoneId);
}
