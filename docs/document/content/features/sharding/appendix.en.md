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

- `LOCK TABLES` and `UNLOCK TABLES` are supported on MySQL-compatible storage units in ShardingSphere-Proxy, and ShardingSphere-JDBC does not support them because it can not keep the backend connections that hold the locks.
- The Proxy locks every data node of the locked sharding tables and keeps the backend connections of the locked data sources until `UNLOCK TABLES`, `START TRANSACTION` or the session ends, and statements that access tables are only executed on these connections.
- While tables are locked, statements without tables still work, while statements routed to data sources that are not locked are rejected.
- The locked session follows MySQL transaction semantics: `LOCK TABLES` commits the active transaction, an explicit `START TRANSACTION` releases the locks, and a session that holds the locks can not start XA/BASE transactions implicitly.
- PostgreSQL `LOCK TABLE` keeps its transaction-scoped behavior and is rejected when the current routing can not cover every data node of the locked tables.

Other：

- You should keep actual tables, sharding columns and key generate columns in sharding rule same capitalization with tables and columns in database.