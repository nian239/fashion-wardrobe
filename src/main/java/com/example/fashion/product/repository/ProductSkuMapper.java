package com.example.fashion.product.repository;

import com.example.fashion.product.domain.ProductSku;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface ProductSkuMapper {

    @Select("SELECT * FROM product_sku WHERE product_id = #{productId} ORDER BY id ASC")
    List<ProductSku> findByProductId(Long productId);

    @Select("""
            <script>
            SELECT * FROM product_sku WHERE product_id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY product_id ASC, id ASC
            </script>
            """)
    List<ProductSku> findByProductIds(@Param("ids") List<Long> ids);

    @Select("SELECT * FROM product_sku WHERE id = #{id}")
    ProductSku findById(Long id);

    @Insert("""
            INSERT INTO product_sku (product_id, sku_code, size_label, price, stock, version, created_at)
            VALUES (#{productId}, #{skuCode}, #{sizeLabel}, #{price}, #{stock}, 0, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ProductSku sku);

    /**
     * 乐观锁扣减库存：version 作为 CAS 条件，返回 0 表示并发冲突或库存不足。
     */
    @Update("""
            UPDATE product_sku SET stock = stock - #{qty}, version = version + 1
            WHERE id = #{id} AND version = #{version} AND stock >= #{qty}
            """)
    int deductStock(@Param("id") Long id, @Param("version") Integer version, @Param("qty") int qty);

    @Update("UPDATE product_sku SET stock = stock + #{qty}, version = version + 1 WHERE id = #{id}")
    int restoreStock(@Param("id") Long id, @Param("qty") int qty);

    /** 商家改价改库存：version 作为 CAS 条件，冲突时由 service 重试 */
    @Update("""
            UPDATE product_sku SET price = #{price}, stock = #{stock}, version = version + 1
            WHERE id = #{id} AND version = #{version}
            """)
    int updatePriceAndStock(@Param("id") Long id, @Param("version") Integer version,
                            @Param("price") BigDecimal price, @Param("stock") Integer stock);

    @Select("SELECT COUNT(*) FROM product_sku WHERE product_id = #{productId}")
    int countByProduct(Long productId);

    /** 直接设置库存（播种演示缺货 SKU 用；不参与下单路径的乐观锁） */
    @Update("UPDATE product_sku SET stock = #{stock}, version = version + 1 WHERE id = #{id}")
    int setStock(@Param("id") Long id, @Param("stock") int stock);

    /** SKU 是否被订单引用（有历史订单则禁止删除，只能停用） */
    @Select("SELECT COUNT(*) FROM order_item WHERE sku_id = #{skuId}")
    int countOrderItemsBySku(Long skuId);

    /** 停用 / 启用 SKU（停用替代删除，保护历史订单） */
    @Update("UPDATE product_sku SET enabled = #{enabled}, version = version + 1 WHERE id = #{id}")
    int updateEnabled(@Param("id") Long id, @Param("enabled") int enabled);

    /** 批量置 enabled：删除商品下所有 SKU 时用 */
    @Update("UPDATE product_sku SET enabled = #{enabled} WHERE product_id = #{productId}")
    int updateEnabledByProduct(@Param("productId") Long productId, @Param("enabled") int enabled);

    /** FR-3 完整编辑：更新尺码标 / 价格 / 库存（version 递增，不走扣减） */
    @Update("""
            UPDATE product_sku SET size_label = #{sizeLabel}, price = #{price}, stock = #{stock},
                   version = version + 1 WHERE id = #{id}
            """)
    int updateFull(@Param("id") Long id, @Param("sizeLabel") String sizeLabel,
                   @Param("price") BigDecimal price, @Param("stock") Integer stock);

    /** 无历史订单的 SKU 允许物理删除（有订单走 updateEnabled 停用） */
    @Delete("DELETE FROM product_sku WHERE id = #{id}")
    int delete(Long id);
}
