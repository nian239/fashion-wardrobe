package com.example.fashion.community.domain;

import lombok.Data;

import java.time.LocalDateTime;

/** 审核/操作留痕：对应已有 audit_record，不改建表结构。 */
@Data
public class AuditRecord {
    private Long id;
    private Long operatorId;
    private String targetType;
    private Long targetId;
    private String action;
    private String remark;
    private LocalDateTime createdAt;
}
