package com.example.fashion.zone.repository;

import com.example.fashion.zone.domain.StyleZone;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ZoneMapper {

    @Select("SELECT * FROM style_zone ORDER BY sort_order ASC, id ASC")
    List<StyleZone> findAll();

    @Select("SELECT * FROM style_zone WHERE status = 'ENABLED' ORDER BY sort_order ASC, id ASC")
    List<StyleZone> findEnabled();

    @Select("SELECT * FROM style_zone WHERE id = #{id}")
    StyleZone findById(@Param("id") Long id);

    @Select("SELECT COUNT(*) FROM style_zone")
    long countAll();

    @Insert("INSERT INTO style_zone (name, description, status, sort_order) VALUES (#{name}, #{description}, #{status}, #{sortOrder})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(StyleZone zone);

    @Update("UPDATE style_zone SET name = #{name}, description = #{description}, sort_order = #{sortOrder} WHERE id = #{id}")
    int update(StyleZone zone);

    @Update("UPDATE style_zone SET status = #{status} WHERE id = #{id}")
    int updateStatus(@Param("id") Long id, @Param("status") String status);

    @Delete("DELETE FROM style_zone WHERE id = #{id}")
    int delete(@Param("id") Long id);
}
