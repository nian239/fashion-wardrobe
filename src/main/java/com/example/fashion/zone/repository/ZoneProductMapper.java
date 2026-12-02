package com.example.fashion.zone.repository;

import com.example.fashion.product.domain.Product;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 分区商品聚合：按 zone_tag_rule 的映射标签取商品，不新增任何商品字段。
 * 只聚合平台在售且商家未停业的商品，排序时同一商品取命中的最高映射权重。
 */
@Mapper
public interface ZoneProductMapper {

    String MAPPED = """
            FROM product p
            JOIN (SELECT pt.product_id AS pid, MAX(ztr.weight) AS zone_weight
                  FROM product_tag pt JOIN zone_tag_rule ztr ON ztr.tag_id = pt.tag_id
                  WHERE ztr.zone_id = #{zoneId}
                  GROUP BY pt.product_id) m ON m.pid = p.id
            WHERE p.status = 'ON_SALE'
              AND p.merchant_id IN (SELECT id FROM merchant WHERE status = 'APPROVED')
            """;

    @Select("SELECT p.* " + MAPPED + " ORDER BY m.zone_weight DESC, p.sales DESC, p.id DESC LIMIT #{limit} OFFSET #{offset}")
    List<Product> pageProducts(@Param("zoneId") Long zoneId, @Param("limit") int limit, @Param("offset") int offset);

    @Select("SELECT p.* " + MAPPED + " ORDER BY p.created_at DESC, p.id DESC LIMIT #{limit} OFFSET #{offset}")
    List<Product> pageNewArrivals(@Param("zoneId") Long zoneId, @Param("limit") int limit, @Param("offset") int offset);

    @Select("SELECT COUNT(*) " + MAPPED)
    long countProducts(@Param("zoneId") Long zoneId);
}
