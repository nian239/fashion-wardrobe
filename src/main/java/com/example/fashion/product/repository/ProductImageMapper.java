package com.example.fashion.product.repository;

import com.example.fashion.product.domain.ProductImage;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 商品图册 Mapper。
 * <p>
 * 全部方法都带 product_id 维度，调用方必须先做归属校验（requireOwnedProduct），
 * 避免跨商品读写他人图册。
 */
@Mapper
public interface ProductImageMapper {

    @Select("""
            <script>
            SELECT * FROM product_image WHERE product_id IN
            <foreach collection="ids" item="pid" open="(" separator="," close=")">#{pid}</foreach>
            ORDER BY product_id ASC, sort_order ASC, id ASC
            </script>
            """)
    List<ProductImage> findByProductIds(@Param("ids") List<Long> productIds);

    @Select("SELECT * FROM product_image WHERE product_id = #{productId} ORDER BY sort_order ASC, id ASC")
    List<ProductImage> findByProductId(@Param("productId") Long productId);

    @Select("SELECT * FROM product_image WHERE id = #{id} AND product_id = #{productId}")
    ProductImage findById(@Param("productId") Long productId, @Param("id") Long id);

    @Select("SELECT COUNT(*) FROM product_image WHERE product_id = #{productId}")
    int countByProductId(@Param("productId") Long productId);

    @Insert("""
            INSERT INTO product_image (product_id, url, sort_order, created_at)
            VALUES (#{productId}, #{url}, #{sortOrder}, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ProductImage image);

    @Insert("""
            <script>
            INSERT INTO product_image (product_id, url, sort_order, created_at) VALUES
            <foreach collection="list" item="it" separator=",">
              (#{it.productId}, #{it.url}, #{it.sortOrder}, CURRENT_TIMESTAMP)
            </foreach>
            </script>
            """)
    int insertBatch(@Param("list") List<ProductImage> list);

    @Delete("DELETE FROM product_image WHERE product_id = #{productId}")
    int deleteByProductId(@Param("productId") Long productId);

    @Delete("DELETE FROM product_image WHERE id = #{id} AND product_id = #{productId}")
    int deleteById(@Param("productId") Long productId, @Param("id") Long id);

    @Update("UPDATE product_image SET sort_order = #{sortOrder} WHERE id = #{id} AND product_id = #{productId}")
    int updateSortOrder(@Param("productId") Long productId, @Param("id") Long id,
                        @Param("sortOrder") int sortOrder);
}
