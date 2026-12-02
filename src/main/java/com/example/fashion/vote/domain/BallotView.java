package com.example.fashion.vote.domain;

import lombok.Data;

import java.time.LocalDateTime;

/** 投票建议列表行：建议人昵称由 user 表回填，不返回手机号等隐私字段 */
@Data
public class BallotView {
    private Long optionId;
    private Long userId;
    private String voterName;
    private String comment;
    private LocalDateTime createdAt;
}
