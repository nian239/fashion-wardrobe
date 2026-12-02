package com.example.fashion.product.repository;

import com.example.fashion.product.domain.Tag;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface TagMapper {

    @Select("SELECT * FROM tag ORDER BY type ASC, sort_no ASC, id ASC")
    List<Tag> findAll();

    @Select("SELECT * FROM tag WHERE type = #{type} ORDER BY sort_no ASC, id ASC")
    List<Tag> findByType(String type);

    @Select("SELECT * FROM tag WHERE id = #{id}")
    Tag findById(Long id);

    @Insert("INSERT INTO tag (type, name, code, sort_no) VALUES (#{type}, #{name}, #{code}, #{sortNo})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Tag tag);

    @Update("UPDATE tag SET name = #{name}, code = #{code}, sort_no = #{sortNo}, type = #{type} WHERE id = #{id}")
    int update(Tag tag);

    @Delete("DELETE FROM tag WHERE id = #{id}")
    int delete(Long id);

    @Select("""
            SELECT t.* FROM tag t JOIN product_tag pt ON pt.tag_id = t.id
            WHERE pt.product_id = #{productId} ORDER BY t.type, t.sort_no
            """)
    List<Tag> findByProductId(Long productId);

    /**
     * 批量取标签，避免列表页 N+1 查询。
     */
    @Select("""
            <script>
            SELECT pt.product_id AS productId, t.id, t.type, t.name, t.code, t.sort_no
            FROM tag t JOIN product_tag pt ON pt.tag_id = t.id
            WHERE pt.product_id IN
            <foreach collection="productIds" item="pid" open="(" separator="," close=")">#{pid}</foreach>
            ORDER BY t.type, t.sort_no
            </script>
            """)
    List<com.example.fashion.product.domain.ProductTagRow> findByProductIds(@Param("productIds") List<Long> productIds);

    @Insert("INSERT INTO product_tag (product_id, tag_id) VALUES (#{productId}, #{tagId})")
    int bindProductTag(@Param("productId") Long productId, @Param("tagId") Long tagId);

    @Delete("DELETE FROM product_tag WHERE product_id = #{productId}")
    int unbindAll(Long productId);
}
