-- =====================================================
-- 数据库级初始化（库 youyu_db，最先执行）
-- 执行顺序：先于所有服务建表脚本（00a / 00b / 01~10）。
-- 说明：
--   1. 时区固定为 Asia/Shanghai：CURRENT_TIMESTAMP 与 TIMESTAMP 列按 +08:00 解释，对齐应用 LocalDateTime 口径；
--   2. 启用 pgvector 扩展（AI 知识库向量列使用 vector(1024) + HNSW；需服务端已安装 pgvector）。
-- =====================================================

ALTER DATABASE youyu_db SET timezone TO 'Asia/Shanghai';

CREATE EXTENSION IF NOT EXISTS vector;
