+++
title = "Appendix with SQL operator"
weight = 3
+++

Limited supported SQL:

- When using `getGeneratedKeys` interface of JDBC specification to return auto-increment key, it is necessary to use a distributed key generator that supports auto-increment, and does not support other types of distributed key generators

Unsupported SQL:

- CASE WHEN contains sub-query
- Logical table names are used in CASE WHEN( Please use an alias)
- INSERT INTO tbl_name (col1, col2, …) SELECT * FROM tbl_name WHERE col3 = ?（The SELECT clause does not support * and the built-in distributed primary key generator）
- REPLACE INTO tbl_name (col1, col2, …) SELECT * FROM tbl_name WHERE col3 = ?（The SELECT clause does not support * and the built-in distributed primary key generator）
- SELECT MAX(tbl_name.col1) FROM tbl_name (If the query column is a function expression, use the table alias instead of the table name）

Distributed table locks:

- `LOCK TABLES` and `UNLOCK TABLES` are supported on MySQL and MariaDB storage units in ShardingSphere-Proxy, while other storage units such as Doris are rejected because they have no table lock semantics; ShardingSphere-JDBC keeps its previous execution behavior and does not guarantee the lock lifetime because it does not pin the connections that hold the locks.
- The Proxy locks every data node of the locked sharding tables and keeps the backend connections of the locked data sources until `UNLOCK TABLES`, `START TRANSACTION` or the session ends, and statements that access tables are only executed on these connections. Such statements reuse one connection per locked data source and are routed to primary data sources while the locks are held.
- The `DATA_SOURCE_NAME` SQL hint executes the lock statement only on the hinted storage unit without rewriting table names, the `SKIP_SQL_REWRITE` SQL hint keeps logical table names, and the `SHADOW` SQL hint locks the shadow data sources following the shadow routing result.
- While tables are locked, statements without tables still work, while statements routed to data sources that are not locked are rejected; only tables of the current logic database can be locked, and cross-database references are rejected.
- The locked session follows MySQL transaction semantics: `LOCK TABLES` commits the active transaction, an explicit `START TRANSACTION` releases the locks, and a session that holds the locks can not start XA/BASE transactions implicitly; `UNLOCK TABLES` without table locks succeeds directly without committing a transaction.
- PostgreSQL `LOCK TABLE` is out of the scope of this feature.

Other：

- You should keep actual tables, sharding columns and key generate columns in sharding rule same capitalization with tables and columns in database.