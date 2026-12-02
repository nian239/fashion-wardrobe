package com.example.fashion.community.repository;

import com.example.fashion.community.domain.OutfitComment;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/** 社区评论访问层：公开查询只取 VISIBLE，举报下架改为 REMOVED。 */
@Mapper
public interface OutfitCommentMapper {

    @Insert("INSERT INTO outfit_comment (post_id, user_id, content, status, created_at) VALUES (#{postId}, #{userId}, #{content}, 'VISIBLE', CURRENT_TIMESTAMP)")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(OutfitComment comment);

    @Select("SELECT * FROM outfit_comment WHERE id = #{id}")
    OutfitComment findById(Long id);

    @Select("SELECT * FROM outfit_comment WHERE post_id = #{postId} AND status = 'VISIBLE' ORDER BY id ASC")
    List<OutfitComment> listVisibleByPost(Long postId);

    @Select("SELECT COUNT(*) FROM outfit_comment WHERE post_id = #{postId} AND status = 'VISIBLE'")
    int countByPost(Long postId);

    @Update("UPDATE outfit_comment SET status = 'REMOVED' WHERE id = #{id}")
    int setRemoved(Long id);

    @Delete("DELETE FROM outfit_comment WHERE post_id = #{postId}")
    int deleteByPostId(Long postId);
}
