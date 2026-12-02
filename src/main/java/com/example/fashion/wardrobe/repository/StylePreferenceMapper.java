package com.example.fashion.wardrobe.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

/** 风格偏好权重：LIKE +2 / DISLIKE -1，按 (user,color,category) 累计 */
@Mapper
public interface StylePreferenceMapper {

    @Select("SELECT color_code AS colorCode, category, score FROM style_preference WHERE user_id = #{userId}")
    List<Map<String, Object>> findByUser(Long userId);

    @Insert("INSERT INTO style_preference (user_id, color_code, category, score) VALUES (#{userId}, #{colorCode}, #{category}, #{delta})")
    int insert(@Param("userId") Long userId, @Param("colorCode") String colorCode,
               @Param("category") String category, @Param("delta") int delta);

    @Update("UPDATE style_preference SET score = score + #{delta} WHERE user_id = #{userId} AND color_code = #{colorCode} AND category = #{category}")
    int addScore(@Param("userId") Long userId, @Param("colorCode") String colorCode,
                 @Param("category") String category, @Param("delta") int delta);
}
