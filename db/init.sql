-- ============================================================
-- 数据库初始化脚本（首次部署时以 root 执行一次）
-- 表结构由应用启动时自动执行 schema.sql 创建，无需手工导入
-- ============================================================

CREATE DATABASE IF NOT EXISTS fashion
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci;

-- 可选：为应用创建独立账号（生产环境不要直接用 root）
-- CREATE USER IF NOT EXISTS 'fashion'@'%' IDENTIFIED BY 'ChangeMe_2026';
-- GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP
--     ON fashion.* TO 'fashion'@'%';
-- FLUSH PRIVILEGES;

USE fashion;

-- 验证
SELECT VERSION() AS mysql_version, @@character_set_server AS charset;
