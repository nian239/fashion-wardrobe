package com.example.fashion.play.repository;

import com.example.fashion.play.domain.ChallengeActivity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ChallengeActivityMapper {

    @Insert("""
            INSERT INTO challenge_activity (title, rule, description, attr_requirements, badge_code,
                                            difficulty, start_at, end_at, status)
            VALUES (#{title}, #{rule}, #{description}, #{attrRequirements}, #{badgeCode},
                    #{difficulty}, #{startAt}, #{endAt}, #{status})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ChallengeActivity challenge);

    @Update("""
            UPDATE challenge_activity SET title = #{title}, rule = #{rule}, description = #{description},
                   attr_requirements = #{attrRequirements}, badge_code = #{badgeCode},
                   difficulty = #{difficulty}, start_at = #{startAt}, end_at = #{endAt}
            WHERE id = #{id}
            """)
    int update(ChallengeActivity challenge);

    @Update("UPDATE challenge_activity SET status = #{status} WHERE id = #{id}")
    int updateStatus(@Param("id") Long id, @Param("status") String status);

    @Delete("DELETE FROM challenge_activity WHERE id = #{id}")
    int delete(@Param("id") Long id);

    @Select("SELECT * FROM challenge_activity WHERE id = #{id}")
    ChallengeActivity findById(@Param("id") Long id);

    @Select("<script>SELECT * FROM challenge_activity " +
            "<where><if test='status != null and status != \"\"'> AND status = #{status} </if></where> " +
            "ORDER BY id DESC</script>")
    List<ChallengeActivity> findAll(@Param("status") String status);

    @Select("SELECT COUNT(*) FROM challenge_activity")
    long countAll();
}
