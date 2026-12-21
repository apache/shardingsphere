+++
title = "使用限制"
weight = 2
+++

## 基于 Hint 的影子算法
* 无

## 基于列的影子算法
SQL 不支持列表：
* 不支持 DDL
* 不支持范围、分组和子查询，如：BETWEEN、GROUP BY ... HAVING 等

SQL 支持列表：
  - INSERT
  
  | *SQL*                                                                            | *是否支持* |
  |----------------------------------------------------------------------------------|--------|
  | INSERT INTO table (column,...) VALUES (value,...)                                | 支持     |
  | INSERT INTO table (column,...) VALUES (value,...),(value,...),...                | 支持     |
  | INSERT INTO table (column,...) SELECT column1 from table1 where column1 = value1 | 不支持    |
  
  - SELECT/UPDATE/DELETE
  
  | *条件类型*                 | *SQL*                                                                                   | *是否支持* |
  |------------------------|-----------------------------------------------------------------------------------------|--------|
  | =                      | SELECT/UPDATE/DELETE ... WHERE column = value                                           | 支持     |
  | LIKE/NOT LIKE          | SELECT/UPDATE/DELETE ... WHERE column LIKE/NOT LIKE value                               | 支持     |                        
  | IN/NOT IN              | SELECT/UPDATE/DELETE ... WHERE column IN/NOT IN (value1,value2,...)                     | 支持     |
  | BETWEEN                | SELECT/UPDATE/DELETE ... WHERE column BETWEEN value1 AND value2                         | 不支持    |
  | GROUP BY ... HAVING... | SELECT/UPDATE/DELETE ... WHERE ... GROUP BY column HAVING column > value                | 不支持    |
  | 子查询                    | SELECT/UPDATE/DELETE ... WHERE column = (SELECT column FROM table WHERE column = value) | 不支持    |

## 批量 INSERT

多行 INSERT 在列影子算法仅匹配部分值且目标表未分片时按插入值逐条路由，匹配的值进入影子数据源，其余值进入生产数据源。
当路由包含分片、路由单元已被其它规则占用、语句为 INSERT IGNORE、INSERT 含数据修改型 WITH 子句或带 RETURNING 或 OUTPUT 子句，或启用 SKIP_SQL_REWRITE 时，语句保持 statement 级行为，由整条语句的影子映射决定数据源。
拆分后的语句会在两个数据源上执行，原子性取决于数据库配置的事务规则。
