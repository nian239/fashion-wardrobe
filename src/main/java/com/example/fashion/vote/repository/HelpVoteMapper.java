package com.example.fashion.vote.repository;

import com.example.fashion.vote.domain.HelpVote;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface HelpVoteMapper {

    @Insert("INSERT INTO help_vote (user_id, title, question, status) VALUES (#{userId}, #{title}, #{question}, 'OPEN')")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(HelpVote vote);

    @Select("SELECT * FROM help_vote WHERE id = #{id}")
    HelpVote findById(@Param("id") Long id);

    @Select("SELECT * FROM help_vote WHERE user_id = #{userId} ORDER BY id DESC")
    List<HelpVote> findByUser(@Param("userId") Long userId);

    /** 创建投票的 24h 限流：参照 RESTOCK_ALERT 的窗口计数口径 */
    @Select("SELECT COUNT(*) FROM help_vote WHERE user_id = #{userId} AND created_at > DATE_SUB(NOW(), INTERVAL 24 HOUR)")
    int countRecentByUser(@Param("userId") Long userId);

    @Update("UPDATE help_vote SET status = #{status} WHERE id = #{id} AND status = 'OPEN'")
    int close(@Param("id") Long id, @Param("status") String status);
}
