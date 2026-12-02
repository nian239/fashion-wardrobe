package com.example.fashion.play.repository;

import com.example.fashion.play.domain.OutfitScore;
import com.example.fashion.play.domain.RankedOutfitRow;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OutfitScoreMapper {

    @Insert("""
            INSERT INTO outfit_score (outfit_id, user_id, total_score, dimension_scores, suggestions, scored_at)
            VALUES (#{outfitId}, #{userId}, #{totalScore}, #{dimensionScores}, #{suggestions}, CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE total_score = VALUES(total_score),
                                    dimension_scores = VALUES(dimension_scores),
                                    suggestions = VALUES(suggestions),
                                    scored_at = CURRENT_TIMESTAMP
            """)
    int upsert(OutfitScore score);

    @Select("SELECT * FROM outfit_score WHERE outfit_id = #{outfitId}")
    OutfitScore findByOutfitId(@Param("outfitId") Long outfitId);

    /** 榜单候选集：只取已打分搭配，weekly 按 scored_at 7 天窗口过滤 */
    @Select("""
            <script>
            SELECT os.id AS scoreId, os.outfit_id AS outfitId, os.user_id AS userId,
                   u.nickname AS nickname, u.username AS username,
                   wo.outfit_name AS outfitName, wo.preview_url AS previewUrl,
                   os.total_score AS totalScore, os.dimension_scores AS dimensionScores,
                   os.suggestions AS suggestions, os.scored_at AS scoredAt
            FROM outfit_score os
            JOIN wardrobe_outfit wo ON wo.id = os.outfit_id
            JOIN user u ON u.id = os.user_id
            <if test='period != null and period == "weekly"'>WHERE os.scored_at &gt;= DATE_SUB(NOW(), INTERVAL 7 DAY)</if>
            ORDER BY os.total_score DESC, os.scored_at ASC, os.id ASC
            LIMIT 200
            </script>
            """)
    List<RankedOutfitRow> rankAll(@Param("period") String period);

    /** 当前分数在总榜的名次（1 起） */
    @Select("""
            SELECT COUNT(*) FROM outfit_score o
            WHERE o.total_score > (SELECT total_score FROM outfit_score WHERE id = #{scoreId})
               OR (o.total_score = (SELECT total_score FROM outfit_score WHERE id = #{scoreId})
                   AND (o.scored_at < (SELECT scored_at FROM outfit_score WHERE id = #{scoreId})
                        OR (o.scored_at = (SELECT scored_at FROM outfit_score WHERE id = #{scoreId})
                            AND o.id <= #{scoreId})))
            """)
    int rankOf(@Param("scoreId") Long scoreId);
}
