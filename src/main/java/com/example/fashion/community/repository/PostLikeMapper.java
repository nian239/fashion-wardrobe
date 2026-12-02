package com.example.fashion.community.repository;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 帖子点赞去重与取消，唯一键由 post_like 主键保证。 */
@Mapper
public interface PostLikeMapper {

    @Insert("INSERT IGNORE INTO post_like (post_id, user_id) VALUES (#{postId}, #{userId})")
    int insertIgnore(@Param("postId") Long postId, @Param("userId") Long userId);

    @Delete("DELETE FROM post_like WHERE post_id = #{postId} AND user_id = #{userId}")
    int delete(@Param("postId") Long postId, @Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM post_like WHERE post_id = #{postId} AND user_id = #{userId}")
    int countExists(@Param("postId") Long postId, @Param("userId") Long userId);

    @Delete("DELETE FROM post_like WHERE post_id = #{postId}")
    int deleteByPostId(Long postId);
}
