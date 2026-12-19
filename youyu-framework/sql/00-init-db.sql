-- =====================================================
-- 数据库级初始化（库 youyu_db，最先执行）
-- 执行顺序：先于所有服务建表脚本（00a / 00b / 01~10）。
-- 说明：
--   1. 时区固定为 Asia/Shanghai：CURRENT_TIMESTAMP 与 TIMESTAMP 列按 +08:00 解释，对齐应用 LocalDateTime 口径；
--   2. 启用 pgvector 扩展（AI 知识库向量列使用 vector(1024) + HNSW；需服务端已安装 pgvector）。
-- =====================================================

ALTER DATABASE youyu_db SET timezone TO 'Asia/Shanghai';

CREATE EXTENSION IF NOT EXISTS vector;

-- ParadeDB 镜像（docker/postgres/Dockerfile）自带 pg_search（BM25 + jieba 分词）；
-- 普通 pgvector 镜像没有该扩展，这里按可用性条件启用，避免两种镜像初始化脚本分叉。
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_available_extensions WHERE name = 'pg_search') THEN
        CREATE EXTENSION IF NOT EXISTS pg_search;
    END IF;
END
$$;
