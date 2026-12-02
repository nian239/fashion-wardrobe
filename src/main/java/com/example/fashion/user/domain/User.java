package com.example.fashion.user.domain;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class User {
    private Long id;
    private String username;
    private String passwordHash;
    private String nickname;
    /** 头像地址（/upload/...），未上传时前端按昵称首字生成默认头像 */
    private String avatarUrl;
    private String phone;
    private String role;
    private String status;
    /** 令牌版本号：登出时自增，令旧 JWT 立即失效 */
    private Integer tokenVersion;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
