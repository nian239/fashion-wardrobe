package com.example.fashion.admin.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface AppConfigMapper {

    @Select("SELECT * FROM app_config")
    List<Map<String, Object>> findAll();

    @Select("SELECT config_value FROM app_config WHERE config_key = #{key}")
    String findValue(String key);

    @Insert("""
            INSERT INTO app_config (config_key, config_value, remark, updated_at)
            VALUES (#{key}, #{value}, #{remark}, CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE config_value = VALUES(config_value), remark = VALUES(remark),
                                    updated_at = CURRENT_TIMESTAMP
            """)
    int upsert(@org.apache.ibatis.annotations.Param("key") String key,
               @org.apache.ibatis.annotations.Param("value") String value,
               @org.apache.ibatis.annotations.Param("remark") String remark);
}
