package com.example.fashion.vote.domain;

import lombok.Data;

@Data
public class HelpVoteOption {
    private Long id;
    private Long voteId;
    /** PRODUCT / WARDROBE_ITEM 二选一 */
    private String sourceType;
    private Long sourceId;
    private String optionLabel;
    private Integer sortOrder;
}
