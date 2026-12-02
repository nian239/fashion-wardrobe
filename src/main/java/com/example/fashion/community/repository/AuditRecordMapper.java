package com.example.fashion.community.repository;

import com.example.fashion.community.domain.AuditRecord;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;

/** 直接写入已有 audit_record，不改建表。 */
@Mapper
public interface AuditRecordMapper {

    @Insert("""
            INSERT INTO audit_record (operator_id, target_type, target_id, action, remark, created_at)
            VALUES (#{operatorId}, #{targetType}, #{targetId}, #{action}, #{remark}, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AuditRecord record);
}
