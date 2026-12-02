package com.example.fashion.product.repository;

import com.example.fashion.product.domain.SizeSpec;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SizeSpecMapper {

    @Select("SELECT * FROM size_spec WHERE sku_id = #{skuId}")
    SizeSpec findBySkuId(Long skuId);

    @Select("""
            <script>
            SELECT * FROM size_spec WHERE sku_id IN
            <foreach collection="skuIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<SizeSpec> findBySkuIds(@Param("skuIds") List<Long> skuIds);

    @Insert("""
            INSERT INTO size_spec (sku_id, chest_min, chest_max, waist_min, waist_max, hip_min, hip_max,
                                   shoulder_min, shoulder_max, length_min, length_max)
            VALUES (#{skuId}, #{chestMin}, #{chestMax}, #{waistMin}, #{waistMax}, #{hipMin}, #{hipMax},
                    #{shoulderMin}, #{shoulderMax}, #{lengthMin}, #{lengthMax})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(SizeSpec spec);

    @Insert("""
            INSERT INTO size_spec (sku_id, chest_min, chest_max, waist_min, waist_max, hip_min, hip_max,
                                   shoulder_min, shoulder_max, length_min, length_max)
            VALUES (#{skuId}, #{chestMin}, #{chestMax}, #{waistMin}, #{waistMax}, #{hipMin}, #{hipMax},
                    #{shoulderMin}, #{shoulderMax}, #{lengthMin}, #{lengthMax})
            ON DUPLICATE KEY UPDATE chest_min = VALUES(chest_min), chest_max = VALUES(chest_max),
                   waist_min = VALUES(waist_min), waist_max = VALUES(waist_max),
                   hip_min = VALUES(hip_min), hip_max = VALUES(hip_max),
                   shoulder_min = VALUES(shoulder_min), shoulder_max = VALUES(shoulder_max),
                   length_min = VALUES(length_min), length_max = VALUES(length_max)
            """)
    int upsert(SizeSpec spec);

    @Delete("DELETE FROM size_spec WHERE sku_id = #{skuId}")
    int deleteBySku(Long skuId);

    @Select("SELECT COUNT(*) FROM size_spec")
    long countAll();
}
