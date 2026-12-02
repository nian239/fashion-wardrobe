package com.example.fashion.zone.repository;

import com.example.fashion.zone.domain.ZoneTagRule;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ZoneTagRuleMapper {

    @Select("SELECT * FROM zone_tag_rule WHERE zone_id = #{zoneId} ORDER BY weight DESC, tag_id ASC")
    List<ZoneTagRule> findByZoneId(@Param("zoneId") Long zoneId);

    @Select("SELECT COUNT(*) FROM zone_tag_rule WHERE zone_id = #{zoneId}")
    int countByZoneId(@Param("zoneId") Long zoneId);

    @Delete("DELETE FROM zone_tag_rule WHERE zone_id = #{zoneId}")
    int deleteByZoneId(@Param("zoneId") Long zoneId);

    @Insert("INSERT INTO zone_tag_rule (zone_id, tag_id, weight) VALUES (#{zoneId}, #{tagId}, #{weight})")
    int insert(ZoneTagRule rule);
}
