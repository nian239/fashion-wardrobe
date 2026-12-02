package com.example.fashion.play.repository;

import com.example.fashion.play.domain.UserBadge;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface UserBadgeMapper {

    @Insert("INSERT INTO user_badge (user_id, badge_code, source) VALUES (#{userId}, #{badgeCode}, #{source})")
    int insert(UserBadge badge);

    @Select("SELECT * FROM user_badge WHERE user_id = #{userId} ORDER BY granted_at DESC, id DESC")
    List<UserBadge> findByUser(@Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM user_badge WHERE user_id = #{userId} AND badge_code = #{badgeCode}")
    int countByUserAndCode(@Param("userId") Long userId, @Param("badgeCode") String badgeCode);
}
