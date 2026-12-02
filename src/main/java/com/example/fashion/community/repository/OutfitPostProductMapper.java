package com.example.fashion.community.repository;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** 帖子拆解单品：outfit_post_product 已满足 post_id/product_id，不改建。 */
@Mapper
public interface OutfitPostProductMapper {

    @Insert("INSERT INTO outfit_post_product (post_id, product_id) VALUES (#{postId}, #{productId})")
    int insert(@Param("postId") Long postId, @Param("productId") Long productId);

    @Select("SELECT product_id FROM outfit_post_product WHERE post_id = #{postId} ORDER BY id ASC")
    List<Long> listProductIds(Long postId);

    @Select("SELECT COUNT(*) FROM outfit_post_product WHERE post_id = #{postId} AND product_id = #{productId}")
    int countInPost(@Param("postId") Long postId, @Param("productId") Long productId);

    @Delete("DELETE FROM outfit_post_product WHERE post_id = #{postId}")
    int deleteByPostId(Long postId);
}
