package com.example.fashion.product.repository;

import com.example.fashion.product.domain.ProductSchedule;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface ProductScheduleMapper {

    @Insert("""
            INSERT INTO product_schedule (product_id, merchant_id, publish_at, status)
            VALUES (#{productId}, #{merchantId}, #{publishAt}, #{status})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ProductSchedule schedule);

    @Select("""
            SELECT * FROM product_schedule
            WHERE status = 'PENDING' AND publish_at <= #{now}
            ORDER BY publish_at ASC LIMIT #{limit}
            """)
    List<ProductSchedule> findDue(@Param("now") LocalDateTime now, @Param("limit") int limit);

    @Select("SELECT * FROM product_schedule WHERE product_id = #{productId} AND status = 'PENDING' ORDER BY id DESC LIMIT 1")
    ProductSchedule findPendingByProduct(@Param("productId") Long productId);

    @Update("UPDATE product_schedule SET status = 'DONE' WHERE id = #{id} AND status = 'PENDING'")
    int markDone(@Param("id") Long id);

    @Update("""
            UPDATE product_schedule SET status = 'CANCELLED'
            WHERE id = #{id} AND merchant_id = #{merchantId} AND status = 'PENDING'
            """)
    int cancelOwned(@Param("id") Long id, @Param("merchantId") Long merchantId);
}
