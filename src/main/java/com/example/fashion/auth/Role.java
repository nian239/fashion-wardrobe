package com.example.fashion.auth;

/**
 * 系统角色。游客不入库，仅以 guestId 标识，无角色值。
 */
public enum Role {
    USER,
    MERCHANT,
    ADMIN
}
