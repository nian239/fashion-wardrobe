package com.example.fashion.order.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface LogisticsTraceMapper {

    @Insert("""
            INSERT INTO logistics_trace (order_id, merchant_id, trace_time, location, description, created_by)
            VALUES (#{orderId}, #{merchantId}, #{traceTime}, #{location}, #{description}, #{createdBy})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(@Param("orderId") Long orderId,
               @Param("merchantId") Long merchantId,
               @Param("traceTime") LocalDateTime traceTime,
               @Param("location") String location,
               @Param("description") String description,
               @Param("createdBy") Long createdBy);

    @Select("""
            SELECT id, order_id AS orderId, trace_time AS traceTime, location, description, created_by AS createdBy
            FROM logistics_trace WHERE order_id = #{orderId}
            ORDER BY trace_time ASC, id ASC
            """)
    List<Map<String, Object>> findByOrder(@Param("orderId") Long orderId);
}
