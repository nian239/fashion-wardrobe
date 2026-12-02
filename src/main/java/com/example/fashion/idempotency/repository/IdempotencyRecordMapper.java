package com.example.fashion.idempotency.repository;

import com.example.fashion.idempotency.domain.IdempotencyRecord;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 幂等记录 Mapper。
 */
@Mapper
public interface IdempotencyRecordMapper {

    @Select("SELECT * FROM idempotency_record WHERE scope = #{scope} AND idem_key = #{idemKey}")
    IdempotencyRecord find(@Param("scope") String scope, @Param("idemKey") String idemKey);

    @Insert("""
            INSERT INTO idempotency_record (scope, idem_key, endpoint, status, response_body, created_at)
            VALUES (#{scope}, #{idemKey}, #{endpoint}, #{status}, #{responseBody}, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(IdempotencyRecord record);

    /** 清理过期记录（保留窗口内的记录即可覆盖重试场景） */
    @Delete("DELETE FROM idempotency_record WHERE created_at < #{before}")
    int deleteExpired(@Param("before") java.time.LocalDateTime before);

    @Select("SELECT COUNT(*) FROM idempotency_record")
    long count();

    @Select("SELECT idem_key FROM idempotency_record WHERE scope = #{scope} ORDER BY id DESC LIMIT #{limit}")
    List<String> recentKeys(@Param("scope") String scope, @Param("limit") int limit);
}
