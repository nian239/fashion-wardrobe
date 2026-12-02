package com.example.fashion.play.repository;

import com.example.fashion.play.domain.BadgeDefinition;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface BadgeDefinitionMapper {

    @Select("SELECT * FROM badge_definition ORDER BY criteria_type, criteria_value, code")
    List<BadgeDefinition> findAll();

    @Select("SELECT * FROM badge_definition WHERE code = #{code}")
    BadgeDefinition findByCode(@Param("code") String code);

    @Insert("""
            INSERT INTO badge_definition (code, name, description, icon_key, criteria_type, criteria_value)
            VALUES (#{code}, #{name}, #{description}, #{iconKey}, #{criteriaType}, #{criteriaValue})
            """)
    int insert(BadgeDefinition definition);

    @Select("SELECT COUNT(*) FROM badge_definition")
    long countAll();
}
