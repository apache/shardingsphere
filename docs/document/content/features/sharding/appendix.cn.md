+++
title = "附录"
weight = 3
+++

有限支持的 SQL：

- 使用 JDBC 规范 `getGeneratedKeys` 接口返回自增主键时，需要配合使用支持自增的分布式主键生成器，不支持其他类型的分布式主键生成器

不支持的 SQL：

- CASE WHEN 中包含子查询
- CASE WHEN 中使用逻辑表名（请使用表别名）
- INSERT INTO tbl_name (col1, col2, …) SELECT * FROM tbl_name WHERE col3 = ?（SELECT 子句不支持 * 和内置分布式主键生成器）
- REPLACE INTO tbl_name (col1, col2, …) SELECT * FROM tbl_name WHERE col3 = ?（SELECT 子句不支持 * 和内置分布式主键生成器）
- SELECT MAX(tbl_name.col1) FROM tbl_name（查询列是函数表达式时，查询列前不能使用表名，可以使用表别名）

分布式表锁：

- `LOCK TABLES` 与 `UNLOCK TABLES` 在 ShardingSphere-Proxy 中对 MySQL、MariaDB 存储单元生效，其他存储单元（例如 Doris）会因不具备表锁语义而被拒绝；ShardingSphere-JDBC 保持原有执行行为，由于无法固定持有表锁的后端连接，不保证表锁的生命周期。
- Proxy 会锁定分片表的所有数据节点，并在 `UNLOCK TABLES`、`START TRANSACTION` 或会话结束前保留已锁数据源的后端连接，访问表的语句只在上述连接上执行；此类语句按已锁数据源复用单个连接，并在持锁期间强制路由到主数据源。
- `DATA_SOURCE_NAME` SQL Hint 会将加锁语句只下发到指定存储单元且不重写表名，`SKIP_SQL_REWRITE` SQL Hint 会保留逻辑表名，`SHADOW` SQL Hint 会按影子路由结果锁定影子数据源。
- 表锁生效期间，不访问表的语句仍可执行，而路由到未加锁数据源的语句会被拒绝；只支持锁定当前逻辑库中的表，跨库引用会被拒绝。
- 加锁会话遵循 MySQL 事务语义：`LOCK TABLES` 会提交当前事务，显式 `START TRANSACTION` 会释放表锁，且持有表锁的会话无法隐式开启 XA/BASE 事务；未持有表锁时执行 `UNLOCK TABLES` 直接成功且不提交事务。
- PostgreSQL `LOCK TABLE` 不在此特性的支持范围内。

其他：

- 分片规则中配置的真实表、分片列和分布式序列需要和数据库中的列保持大小写一致。
