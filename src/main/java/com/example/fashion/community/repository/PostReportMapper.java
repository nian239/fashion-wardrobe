package com.example.fashion.community.repository;

import com.example.fashion.community.domain.PostReport;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/** 社区举报访问层：处理动作由 ADMIN 写入，结果通知举报人。 */
@Mapper
public interface PostReportMapper {

    @Insert("""
            INSERT INTO post_report (post_id, comment_id, user_id, reason, status, created_at)
            VALUES (#{postId}, #{commentId}, #{userId}, #{reason}, 'PENDING', CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(PostReport report);

    @Select("SELECT * FROM post_report WHERE id = #{id}")
    PostReport findById(Long id);

    @Select("""
            <script>
            SELECT * FROM post_report
            <if test="status != null and status != ''"> WHERE status = #{status} </if>
            ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<PostReport> listByStatus(@Param("status") String status,
                                  @Param("limit") int limit, @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM post_report
            <if test="status != null and status != ''"> WHERE status = #{status} </if>
            </script>
            """)
    long countByStatus(@Param("status") String status);

    @Update("""
            UPDATE post_report
            SET status = #{status}, result = #{result}, handler_id = #{handlerId},
                remark = #{remark}, handled_at = CURRENT_TIMESTAMP
            WHERE id = #{id}
            """)
    int handle(@Param("id") Long id, @Param("status") String status, @Param("result") String result,
               @Param("handlerId") Long handlerId, @Param("remark") String remark);

    @Delete("DELETE FROM post_report WHERE post_id = #{postId}")
    int deleteByPostId(Long postId);
}
