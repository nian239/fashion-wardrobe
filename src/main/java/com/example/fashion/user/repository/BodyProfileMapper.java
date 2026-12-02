package com.example.fashion.user.repository;

import com.example.fashion.user.domain.BodyProfile;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface BodyProfileMapper {

    @Select("SELECT * FROM user_body_profile WHERE user_id = #{userId}")
    BodyProfile findByUserId(Long userId);

    @Insert("""
            INSERT INTO user_body_profile (user_id, height, weight, bust, waist, hip, shoulder, body_type,
                                           fit_preference, updated_at)
            VALUES (#{userId}, #{height}, #{weight}, #{bust}, #{waist}, #{hip}, #{shoulder}, #{bodyType},
                    #{fitPreference}, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(BodyProfile profile);

    @Update("""
            UPDATE user_body_profile SET height = #{height}, weight = #{weight}, bust = #{bust}, waist = #{waist},
                   hip = #{hip}, shoulder = #{shoulder}, body_type = #{bodyType},
                   fit_preference = #{fitPreference}, updated_at = CURRENT_TIMESTAMP
            WHERE user_id = #{userId}
            """)
    int update(BodyProfile profile);
}
