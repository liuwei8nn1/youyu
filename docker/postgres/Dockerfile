# ==============================================================================
# YouYu 本地依赖镜像：PostgreSQL 19 + pgvector + pg_search(BM25 + jieba 分词)
# ==============================================================================
# 基础镜像 paradedb/paradedb:latest 当前对应 PostgreSQL 19，内置：
#   - pg_search：BM25 索引与排序（支持 pdb.jieba 中文分词）
#   - pgvector：vector(1024) 与 HNSW
#
# 所有服务的初始化 SQL 直接打进镜像的 /docker-entrypoint-initdb.d/，
# 容器首次初始化数据卷时按文件名字典序自动执行，无需额外 mount SQL 文件。
# 注意：初始化只在数据目录为空时执行一次；要重新初始化需删除数据卷。
# ==============================================================================
FROM paradedb/paradedb:latest

ENV TZ=Asia/Shanghai

COPY youyu-framework/sql/00-init-db.sql             /docker-entrypoint-initdb.d/00-init-db.sql
COPY youyu-framework/sql/mq-compensation-table.sql  /docker-entrypoint-initdb.d/00a-mq-compensation.sql
COPY youyu-framework/sql/mq-dead-letter-table.sql   /docker-entrypoint-initdb.d/00b-mq-dead-letter.sql
COPY youyu-auth/sql/init-auth.sql                   /docker-entrypoint-initdb.d/01-auth.sql
COPY youyu-user/sql/init-user.sql                   /docker-entrypoint-initdb.d/02-user.sql
COPY youyu-product/sql/init-product.sql             /docker-entrypoint-initdb.d/03-product.sql
COPY youyu-order/sql/init-order.sql                 /docker-entrypoint-initdb.d/04-order.sql
COPY youyu-seckill/sql/init-seckill.sql             /docker-entrypoint-initdb.d/05-seckill.sql
COPY youyu-basics/sql/init-file.sql                 /docker-entrypoint-initdb.d/06-file.sql
COPY youyu-basics/sql/init-oper-log.sql             /docker-entrypoint-initdb.d/07-oper-log.sql
COPY youyu-basics/sql/init-message.sql              /docker-entrypoint-initdb.d/08-message.sql
COPY youyu-basics/sql/init-meta.sql                 /docker-entrypoint-initdb.d/09-meta.sql
COPY youyu-ai/sql/init-ai.sql                       /docker-entrypoint-initdb.d/10-ai.sql

EXPOSE 5432