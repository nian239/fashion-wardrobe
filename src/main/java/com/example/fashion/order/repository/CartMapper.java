package com.example.fashion.order.repository;

import com.example.fashion.order.domain.CartItem;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface CartMapper {

    @Select("""
            SELECT c.*, p.name AS product_name, p.cover_url AS image_url, p.status AS product_status,
                   s.size_label, s.price, s.stock, s.version
            FROM cart_item c
            JOIN product p ON p.id = c.product_id
            JOIN product_sku s ON s.id = c.sku_id
            WHERE c.user_id = #{userId}
            ORDER BY c.id DESC
            """)
    List<CartItem> listByUser(Long userId);

    @Select("SELECT * FROM cart_item WHERE user_id = #{userId} AND sku_id = #{skuId}")
    CartItem findByUserAndSku(@Param("userId") Long userId, @Param("skuId") Long skuId);

    @Select("SELECT * FROM cart_item WHERE id = #{id}")
    CartItem findById(Long id);

    @Insert("""
            INSERT INTO cart_item (user_id, product_id, sku_id, quantity, created_at)
            VALUES (#{userId}, #{productId}, #{skuId}, #{quantity}, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(CartItem item);

    @Update("UPDATE cart_item SET quantity = #{quantity} WHERE id = #{id}")
    int updateQuantity(@Param("id") Long id, @Param("quantity") int quantity);

    @Delete("DELETE FROM cart_item WHERE id = #{id} AND user_id = #{userId}")
    int delete(@Param("id") Long id, @Param("userId") Long userId);

    @Delete("""
            <script>
            DELETE FROM cart_item WHERE user_id = #{userId} AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int deleteByIds(@Param("userId") Long userId, @Param("ids") List<Long> ids);
}
