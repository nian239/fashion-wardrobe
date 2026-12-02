package com.example.fashion.vote.repository;

import com.example.fashion.vote.domain.BallotView;
import com.example.fashion.vote.domain.HelpVoteBallot;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface HelpVoteBallotMapper {

    @Insert("INSERT INTO help_vote_ballot (vote_id, option_id, user_id, comment) VALUES (#{voteId}, #{optionId}, #{userId}, #{comment})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(HelpVoteBallot ballot);

    @Select("SELECT * FROM help_vote_ballot WHERE vote_id = #{voteId} AND user_id = #{userId}")
    HelpVoteBallot findByVoteAndUser(@Param("voteId") Long voteId, @Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM help_vote_ballot WHERE option_id = #{optionId}")
    long countByOptionId(@Param("optionId") Long optionId);

    @Select("""
            SELECT b.option_id AS optionId, b.user_id AS userId,
                   COALESCE(NULLIF(u.nickname, ''), u.username) AS voterName,
                   b.comment AS comment, b.created_at AS createdAt
            FROM help_vote_ballot b JOIN user u ON u.id = b.user_id
            WHERE b.vote_id = #{voteId} ORDER BY b.created_at DESC, b.id DESC
            """)
    List<BallotView> listByVoteId(@Param("voteId") Long voteId);
}
