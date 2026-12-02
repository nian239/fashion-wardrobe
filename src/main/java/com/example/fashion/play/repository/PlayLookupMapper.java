package com.example.fashion.play.repository;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** 玩法层只读查询：分区↔标签→商品的联动（复用第一批分区映射） */
@Mapper
public interface PlayLookupMapper {

    @Select("""
            SELECT DISTINCT pt.product_id FROM product_tag pt
            JOIN zone_tag_rule z ON z.tag_id = pt.tag_id
            WHERE z.zone_id = #{zoneId}
            """)
    List<Long> findProductIdsByZone(@Param("zoneId") Long zoneId);
}
