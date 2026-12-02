package com.example.fashion.vote.repository;

import com.example.fashion.vote.domain.HelpVoteOption;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface HelpVoteOptionMapper {

    @Insert("INSERT INTO help_vote_option (vote_id, source_type, source_id, option_label, sort_order) VALUES (#{voteId}, #{sourceType}, #{sourceId}, #{optionLabel}, #{sortOrder})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(HelpVoteOption option);

    @Select("SELECT * FROM help_vote_option WHERE vote_id = #{voteId} ORDER BY sort_order ASC, id ASC")
    List<HelpVoteOption> findByVoteId(@Param("voteId") Long voteId);

    @Select("SELECT * FROM help_vote_option WHERE id = #{id}")
    HelpVoteOption findById(@Param("id") Long id);
}
