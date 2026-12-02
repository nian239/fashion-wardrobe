package com.example.fashion.review.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 「有帮助」去重表：唯一键 (review_id, user_id) 保证同一用户只计一次。 */
@Mapper
public interface ReviewHelpfulMapper {

    @Insert("INSERT IGNORE INTO review_helpful (review_id, user_id) VALUES (#{reviewId}, #{userId})")
    int insertIgnore(@Param("reviewId") Long reviewId, @Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM review_helpful WHERE review_id = #{reviewId} AND user_id = #{userId}")
    int count(@Param("reviewId") Long reviewId, @Param("userId") Long userId);
}
