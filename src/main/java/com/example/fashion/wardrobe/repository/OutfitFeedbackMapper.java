package com.example.fashion.wardrobe.repository;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 搭配喜欢/不喜欢反馈（风格 DNA 来源） */
@Mapper
public interface OutfitFeedbackMapper {

    @Select("SELECT feedback FROM outfit_feedback WHERE user_id = #{userId} AND outfit_id = #{outfitId}")
    String find(@Param("userId") Long userId, @Param("outfitId") Long outfitId);

    @Insert("INSERT INTO outfit_feedback (user_id, outfit_id, feedback) VALUES (#{userId}, #{outfitId}, #{feedback})")
    int insert(@Param("userId") Long userId, @Param("outfitId") Long outfitId, @Param("feedback") String feedback);

    @Update("UPDATE outfit_feedback SET feedback = #{feedback} WHERE user_id = #{userId} AND outfit_id = #{outfitId}")
    int update(@Param("userId") Long userId, @Param("outfitId") Long outfitId, @Param("feedback") String feedback);

    @Delete("DELETE FROM outfit_feedback WHERE user_id = #{userId} AND outfit_id = #{outfitId}")
    int delete(@Param("userId") Long userId, @Param("outfitId") Long outfitId);
}
