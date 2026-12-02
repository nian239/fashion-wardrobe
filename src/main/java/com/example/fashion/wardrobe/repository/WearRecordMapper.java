package com.example.fashion.wardrobe.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/** 穿着记录：avoidRecent 与 cost-per-wear 的数据来源 */
@Mapper
public interface WearRecordMapper {

    @Insert("INSERT INTO wear_record (user_id, outfit_id, item_id, worn_at) VALUES (#{userId}, #{outfitId}, #{itemId}, CURDATE())")
    int insert(@Param("userId") Long userId, @Param("outfitId") Long outfitId, @Param("itemId") Long itemId);

    @Select("SELECT DISTINCT item_id FROM wear_record WHERE user_id = #{userId} AND item_id IS NOT NULL AND worn_at >= DATE_SUB(CURDATE(), INTERVAL #{days} DAY)")
    List<Long> recentItemIds(@Param("userId") Long userId, @Param("days") int days);

    @Select("SELECT item_id AS itemId, COUNT(*) AS times FROM wear_record WHERE user_id = #{userId} AND item_id IS NOT NULL GROUP BY item_id")
    List<Map<String, Object>> countByItem(Long userId);
}
