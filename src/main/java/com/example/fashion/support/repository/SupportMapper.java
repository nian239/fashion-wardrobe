package com.example.fashion.support.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface SupportMapper {

    /* ---------- 商品问答 ---------- */

    @Insert("""
            INSERT INTO product_question (product_id, user_id, merchant_id, question)
            VALUES (#{productId}, #{userId}, #{merchantId}, #{question})
            """)
    int insertQuestion(@Param("productId") Long productId, @Param("userId") Long userId,
                       @Param("merchantId") Long merchantId, @Param("question") String question);

    @Select("""
            SELECT q.id, q.question, q.status, q.created_at AS createdAt,
                   a.content AS answer, a.created_at AS answeredAt
            FROM product_question q LEFT JOIN product_answer a ON a.question_id = q.id
            WHERE q.product_id = #{productId}
            ORDER BY q.created_at DESC, q.id DESC LIMIT 100
            """)
    List<Map<String, Object>> questionsByProduct(@Param("productId") Long productId);

    @Select("""
            SELECT q.id, q.question, q.status, q.created_at AS createdAt, p.name AS productName,
                   a.content AS answer
            FROM product_question q JOIN product p ON p.id = q.product_id
            LEFT JOIN product_answer a ON a.question_id = q.id
            WHERE q.merchant_id = #{merchantId}
            ORDER BY q.created_at DESC, q.id DESC LIMIT 100
            """)
    List<Map<String, Object>> questionsByMerchant(@Param("merchantId") Long merchantId);

    @Insert("INSERT INTO product_answer (question_id, merchant_id, content) VALUES (#{questionId}, #{merchantId}, #{content})")
    int insertAnswer(@Param("questionId") Long questionId, @Param("merchantId") Long merchantId,
                     @Param("content") String content);

    @Update("UPDATE product_question SET status = 'ANSWERED' WHERE id = #{questionId} AND merchant_id = #{merchantId}")
    int markAnswered(@Param("questionId") Long questionId, @Param("merchantId") Long merchantId);

    /* ---------- 客服工单 ---------- */

    @Insert("""
            INSERT INTO support_ticket (ticket_no, user_id, merchant_id, subject, content)
            VALUES (#{ticketNo}, #{userId}, #{merchantId}, #{subject}, #{content})
            """)
    int insertTicket(@Param("ticketNo") String ticketNo, @Param("userId") Long userId,
                     @Param("merchantId") Long merchantId,
                     @Param("subject") String subject, @Param("content") String content);

    @Select("""
            SELECT id, ticket_no AS ticketNo, subject, content, status, merchant_id AS merchantId,
                   created_at AS createdAt, updated_at AS updatedAt
            FROM support_ticket WHERE user_id = #{userId}
            ORDER BY id DESC LIMIT 100
            """)
    List<Map<String, Object>> ticketsByUser(@Param("userId") Long userId);

    @Select("""
            <script>
            SELECT id, ticket_no AS ticketNo, subject, content, status, user_id AS userId,
                   created_at AS createdAt, updated_at AS updatedAt
            FROM support_ticket
            WHERE merchant_id = #{merchantId}
            <if test="status != null and status != ''"> AND status = #{status} </if>
            ORDER BY id DESC LIMIT 100
            </script>
            """)
    List<Map<String, Object>> ticketsByMerchant(@Param("merchantId") Long merchantId,
                                                @Param("status") String status);

    @Select("""
            SELECT id, ticket_no AS ticketNo, subject, content, status, user_id AS userId,
                   merchant_id AS merchantId, created_at AS createdAt, updated_at AS updatedAt
            FROM support_ticket WHERE id = #{id}
            """)
    Map<String, Object> ticketById(@Param("id") Long id);

    @Insert("INSERT INTO support_ticket_reply (ticket_id, user_id, role, content) VALUES (#{ticketId}, #{userId}, #{role}, #{content})")
    int insertReply(@Param("ticketId") Long ticketId, @Param("userId") Long userId,
                    @Param("role") String role, @Param("content") String content);

    @Select("""
            SELECT role, content, created_at AS createdAt
            FROM support_ticket_reply WHERE ticket_id = #{ticketId} ORDER BY id ASC
            """)
    List<Map<String, Object>> replies(@Param("ticketId") Long ticketId);

    @Update("UPDATE support_ticket SET status = #{status} WHERE id = #{id}")
    int updateTicketStatus(@Param("id") Long id, @Param("status") String status);

    @Update("UPDATE support_ticket SET status = 'REPLIED' WHERE id = #{id}")
    int markReplied(@Param("id") Long id);
}
