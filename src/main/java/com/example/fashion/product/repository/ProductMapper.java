package com.example.fashion.product.repository;

import com.example.fashion.product.domain.Product;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ProductMapper {

    String SEARCH_WHERE = """
            <where>
              <if test="status != null and status != ''"> AND status = #{status} </if>
              <!-- 售卖侧过滤：按在售语义查询时，排除已停业（merchant.status != APPROVED）商家的商品 -->
              <if test="'ON_SALE'.equals(status)">
                AND merchant_id IN (SELECT id FROM merchant WHERE status = 'APPROVED')
              </if>
              <if test="category != null and category != ''"> AND category = #{category} </if>
              <if test="colorCode != null and colorCode != ''"> AND color_code = #{colorCode} </if>
              <if test="season != null and season != ''"> AND season = #{season} </if>
              <if test="merchantId != null"> AND merchant_id = #{merchantId} </if>
              <if test="keyword != null and keyword != ''">
                AND (LOWER(name) LIKE CONCAT('%', #{keyword}, '%') OR LOWER(subtitle) LIKE CONCAT('%', #{keyword}, '%'))
              </if>
              <if test="styleTagId != null"> AND id IN (SELECT product_id FROM product_tag WHERE tag_id = #{styleTagId}) </if>
              <if test="sizeLabel != null and sizeLabel != ''">
                AND EXISTS (SELECT 1 FROM product_sku s WHERE s.product_id = product.id AND s.size_label = #{sizeLabel} AND s.enabled = 1)
              </if>
              <if test="minPrice != null"> AND price &gt;= #{minPrice} </if>
              <if test="maxPrice != null"> AND price &lt;= #{maxPrice} </if>
            </where>
            """;

    @Select("<script> SELECT * FROM product " + SEARCH_WHERE
            + " ORDER BY sales DESC, id DESC LIMIT #{limit} OFFSET #{offset} </script>")
    List<Product> search(@Param("status") String status,
                         @Param("category") String category,
                         @Param("colorCode") String colorCode,
                         @Param("season") String season,
                         @Param("merchantId") Long merchantId,
                         @Param("keyword") String keyword,
                         @Param("styleTagId") Long styleTagId,
                         @Param("sizeLabel") String sizeLabel,
                         @Param("minPrice") java.math.BigDecimal minPrice,
                         @Param("maxPrice") java.math.BigDecimal maxPrice,
                         @Param("limit") int limit,
                         @Param("offset") int offset);

    @Select("<script> SELECT COUNT(*) FROM product " + SEARCH_WHERE + " </script>")
    long countSearch(@Param("status") String status,
                     @Param("category") String category,
                     @Param("colorCode") String colorCode,
                     @Param("season") String season,
                     @Param("merchantId") Long merchantId,
                     @Param("keyword") String keyword,
                     @Param("styleTagId") Long styleTagId,
                     @Param("sizeLabel") String sizeLabel,
                     @Param("minPrice") java.math.BigDecimal minPrice,
                     @Param("maxPrice") java.math.BigDecimal maxPrice);

    /** 搜索联想：按商品名/副标题前缀或包含匹配，返回去重词，供前端下拉提示 */
    @Select("""
            <script>
            SELECT DISTINCT name AS value FROM product
            WHERE status = 'ON_SALE'
              AND merchant_id IN (SELECT id FROM merchant WHERE status = 'APPROVED')
              <if test="q != null and q != ''">
                AND (LOWER(name) LIKE CONCAT('%', #{q}, '%') OR LOWER(subtitle) LIKE CONCAT('%', #{q}, '%'))
              </if>
            ORDER BY name LIMIT #{limit}
            </script>
            """)
    List<String> suggest(@Param("q") String q, @Param("limit") int limit);

    @Select("SELECT * FROM product WHERE id = #{id}")
    Product findById(Long id);

    @Select("""
            <script>
            SELECT * FROM product WHERE id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<Product> findByIds(@Param("ids") List<Long> ids);

    @Insert("""
            INSERT INTO product (merchant_id, shop_id, name, subtitle, description, material, price, category, color_code,
                                 season, status, cover_url, sales, created_at, updated_at)
            VALUES (#{merchantId}, #{shopId}, #{name}, #{subtitle}, #{description}, #{material}, #{price}, #{category},
                    #{colorCode}, #{season}, #{status}, #{coverUrl}, #{sales}, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Product product);

    @Update("""
            UPDATE product SET status = #{status}, audit_remark = #{remark}, updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id}
            """)
    int updateStatus(@Param("id") Long id, @Param("status") String status, @Param("remark") String remark);

    /**
     * 商家停业/恢复时的商品批量联动（P0-5 GAP-5）：
     * 停业只下架在售商品并写 off_shelf_reason='DISABLE'（不动 PENDING/REJECTED）；
     * 恢复只还原 off_shelf_reason='DISABLE' 的 OFF_SALE 商品，商家主动下架（MANUAL）保持不动。
     */
    @Update("""
            <script>
            UPDATE product SET status = #{status}, audit_remark = #{remark},
                   off_shelf_reason = #{offShelfReason}, updated_at = CURRENT_TIMESTAMP
            WHERE merchant_id = #{merchantId} AND status = #{fromStatus}
            <if test="onlyReason != null and onlyReason != ''"> AND off_shelf_reason = #{onlyReason} </if>
            </script>
            """)
    int updateStatusByMerchant(@Param("merchantId") Long merchantId, @Param("status") String status,
                               @Param("fromStatus") String fromStatus, @Param("remark") String remark,
                               @Param("offShelfReason") String offShelfReason, @Param("onlyReason") String onlyReason);

    /** 商家主动上下架（P0-5）：下架写 MANUAL，上架清空原因，与平台停业下架区分 */
    @Update("""
            UPDATE product SET status = #{status}, off_shelf_reason = #{reason},
                   audit_remark = #{remark}, updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id}
            """)
    int updateSaleStatus(@Param("id") Long id, @Param("status") String status,
                         @Param("reason") String reason, @Param("remark") String remark);

    @Update("UPDATE product SET sales = sales + #{delta}, updated_at = CURRENT_TIMESTAMP WHERE id = #{id}")
    int addSales(@Param("id") Long id, @Param("delta") int delta);

    /** 商家改价：SKU 价格变化后同步商品展示价，保证列表页/详情页价格一致 */
    @Update("""
            UPDATE product SET price = #{price}, updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id} AND merchant_id = #{merchantId}
            """)
    int updatePriceOwned(@Param("id") Long id, @Param("merchantId") Long merchantId,
                         @Param("price") java.math.BigDecimal price);

    @Update("""
            UPDATE product SET name = #{name}, subtitle = #{subtitle}, description = #{description},
                   material = #{material}, price = #{price}, category = #{category}, color_code = #{colorCode}, season = #{season},
                   cover_url = #{coverUrl}, updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id} AND merchant_id = #{merchantId}
            """)
    int updateOwned(Product product);

    /** 商家改封面（设主图）：与图册保持一致，带归属条件 */
    @Update("""
            UPDATE product SET cover_url = #{coverUrl}, updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id} AND merchant_id = #{merchantId}
            """)
    int updateCoverOwned(@Param("id") Long id, @Param("merchantId") Long merchantId,
                         @Param("coverUrl") String coverUrl);
}
