package com.example.fashion.wardrobe.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 用户级衣橱偏好（缺件补齐提示开关） */
@Mapper
public interface WardrobePrefMapper {

    @Select("SELECT fill_hint_enabled FROM wardrobe_pref WHERE user_id = #{userId}")
    Integer findEnabled(Long userId);

    @Insert("INSERT INTO wardrobe_pref (user_id, fill_hint_enabled) VALUES (#{userId}, #{enabled})")
    int insert(@Param("userId") Long userId, @Param("enabled") int enabled);

    @Update("UPDATE wardrobe_pref SET fill_hint_enabled = #{enabled} WHERE user_id = #{userId}")
    int update(@Param("userId") Long userId, @Param("enabled") int enabled);
}
