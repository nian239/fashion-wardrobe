package com.example.fashion.play.repository;

import com.example.fashion.play.domain.ChallengeAttempt;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface ChallengeAttemptMapper {

    @Insert("""
            INSERT INTO challenge_attempt (challenge_id, user_id, clothing_ids, total_score, passed, result, attempted_at)
            VALUES (#{challengeId}, #{userId}, #{clothingIds}, #{totalScore}, #{passed}, #{result}, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ChallengeAttempt attempt);

    @Select("""
            SELECT * FROM challenge_attempt
            WHERE challenge_id = #{challengeId} AND user_id = #{userId}
            ORDER BY total_score DESC, attempted_at DESC
            """)
    List<ChallengeAttempt> listByChallengeAndUser(@Param("challengeId") Long challengeId,
                                                   @Param("userId") Long userId);

    @Select("""
            SELECT COUNT(*) FROM challenge_attempt
            WHERE challenge_id = #{challengeId} AND user_id = #{userId}
            """)
    int countByChallengeAndUser(@Param("challengeId") Long challengeId, @Param("userId") Long userId);

    /** 社区赛事榜：只按客观最高分排序；点赞数仅展示，不参与排序 */
    @Select("""
            SELECT a.user_id AS userId, MAX(a.total_score) AS bestScore,
                   u.nickname AS nickname, u.username AS username
            FROM challenge_attempt a JOIN user u ON u.id = a.user_id
            WHERE a.challenge_id = #{challengeId}
            GROUP BY a.user_id, u.nickname, u.username
            ORDER BY bestScore DESC, a.user_id ASC
            """)
    List<Map<String, Object>> leaderboardRows(@Param("challengeId") Long challengeId);

    @Select("""
            SELECT * FROM challenge_attempt
            WHERE challenge_id = #{challengeId} AND user_id = #{userId}
            ORDER BY total_score DESC, attempted_at DESC LIMIT 1
            """)
    ChallengeAttempt bestAttempt(@Param("challengeId") Long challengeId, @Param("userId") Long userId);

    /** 点赞只做展示：统计该用户已发布帖子的累计赞数 */
    @Select("SELECT COALESCE(SUM(like_count), 0) FROM outfit_post WHERE user_id = #{userId} AND audit_status = 'APPROVED'")
    int sumLikesByUser(@Param("userId") Long userId);
}
