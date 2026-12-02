package com.example.fashion.admin.repository;

import com.example.fashion.admin.domain.ColorHarmony;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ColorHarmonyMapper {

    @Select("SELECT * FROM color_harmony ORDER BY harmony_score DESC, id ASC")
    List<ColorHarmony> findAll();

    @Select("SELECT * FROM color_harmony WHERE id = #{id}")
    ColorHarmony findById(Long id);

    /** 双向匹配：A-B 与 B-A 视为同一组 */
    @Select("""
            SELECT harmony_score FROM color_harmony
            WHERE (color_a = #{a} AND color_b = #{b}) OR (color_a = #{b} AND color_b = #{a})
            LIMIT 1
            """)
    Integer findScore(@Param("a") String a, @Param("b") String b);

    @Insert("""
            INSERT INTO color_harmony (color_a, color_b, harmony_score, remark)
            VALUES (#{colorA}, #{colorB}, #{harmonyScore}, #{remark})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ColorHarmony harmony);

    @Update("""
            UPDATE color_harmony SET color_a = #{colorA}, color_b = #{colorB},
                   harmony_score = #{harmonyScore}, remark = #{remark}
            WHERE id = #{id}
            """)
    int update(ColorHarmony harmony);

    @Delete("DELETE FROM color_harmony WHERE id = #{id}")
    int delete(Long id);

    @Select("SELECT COUNT(*) FROM color_harmony")
    long countAll();
}
