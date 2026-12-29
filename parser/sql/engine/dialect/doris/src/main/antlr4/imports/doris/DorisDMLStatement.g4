/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

grammar DorisDMLStatement;

import BaseRule;

// DORIS CHANGED BEGIN
insert
    : INSERT insertSpecification INTO? tableName partitionNames? (insertValuesClause | setAssignmentsClause | insertSelectClause) onDuplicateKeyClause?
    ;
// DORIS CHANGED END

insertSpecification
    : (LOW_PRIORITY | DELAYED | HIGH_PRIORITY)? IGNORE?
    ;

insertValuesClause
    : (LP_ fields? RP_ )? (VALUES | VALUE) (assignmentValues (COMMA_ assignmentValues)* | rowConstructorList) valueReference?
    ;

fields
    : insertIdentifier (COMMA_ insertIdentifier)*
    ;

insertIdentifier
    : columnRef | tableWild
    ;

tableWild
    : identifier DOT_ (identifier DOT_)? ASTERISK_
    ;

// DORIS CHANGED BEGIN
insertSelectClause
    : valueReference? (LP_ fields? RP_)? select
    ;

onDuplicateKeyClause
    : (AS identifier derivedColumns?)?  ON DUPLICATE KEY UPDATE assignment (COMMA_ assignment)*
    ;
// DORIS CHANGED END

valueReference
    : AS alias derivedColumns?
    ;

derivedColumns
    : LP_ alias (COMMA_ alias)* RP_
    ;

// DORIS CHANGED BEGIN
replace
    : REPLACE replaceSpecification? INTO? tableName partitionNames? (replaceValuesClause | setAssignmentsClause | replaceSelectClause)
    ;
// DORIS CHANGED END

replaceSpecification
    : LOW_PRIORITY | DELAYED
    ;

replaceValuesClause
    : (LP_ fields? RP_)? (VALUES | VALUE) (assignmentValues (COMMA_ assignmentValues)* | rowConstructorList) valueReference?
    ;

replaceSelectClause
    : valueReference? (LP_ fields? RP_)? select
    ;

update
    : withClause? UPDATE updateSpecification tableReferences setAssignmentsClause whereClause? orderByClause? limitClause?
    ;

updateSpecification
    : LOW_PRIORITY? IGNORE?
    ;

assignment
    : columnRef EQ_ assignmentValue
    ;

// DORIS CHANGED BEGIN
setAssignmentsClause
    : valueReference? SET assignment (COMMA_ assignment)*
    ;
// DORIS CHANGED END

assignmentValues
    : LP_ assignmentValue (COMMA_ assignmentValue)* RP_
    | LP_ RP_
    ;

assignmentValue
    : blobValue | expr | DEFAULT
    ;

blobValue
    : UL_BINARY string
    ;

// DORIS CHANGED BEGIN
delete
    : DELETE deleteSpecification (singleTableClause | multipleTablesClause) whereClause? orderByClause? limitClause?
    ;
// DORIS CHANGED END

deleteSpecification
    : LOW_PRIORITY? QUICK? IGNORE?
    ;

singleTableClause
    : FROM tableName (AS? alias)? partitionNames?
    ;

multipleTablesClause
    : tableAliasRefList FROM tableReferences | FROM tableAliasRefList USING tableReferences
    ;

select
    : queryExpression lockClauseList?
    | queryExpressionParens
    | selectWithInto
    ;

selectWithInto
    : LP_ selectWithInto RP_
    | queryExpression selectIntoExpression lockClauseList?
    | queryExpression lockClauseList selectIntoExpression
    ;

queryExpression
    : withClause? (queryExpressionBody | queryExpressionParens) orderByClause? limitClause?
    ;

queryExpressionBody
    : queryPrimary
    | queryExpressionParens
    | queryExpressionBody INTERSECT combineOption? queryExpressionBody
    | queryExpressionBody (UNION | EXCEPT) combineOption? queryExpressionBody
    ;

queryExpressionParens
    : LP_ (queryExpressionParens | queryExpression lockClauseList?) RP_
    ;

queryPrimary
    : querySpecification
    | tableValueConstructor
    | tableStatement
    ;

// DORIS CHANGED BEGIN
querySpecification
    : SELECT selectSpecification* projections selectIntoExpression? fromClause? whereClause? groupByClause? havingClause?
    ;
// DORIS CHANGED END

call
    : CALL (owner DOT_)? identifier (LP_ (expr (COMMA_ expr)*)? RP_)?
    ;

doStatement
    : DO expr (AS? alias)? (COMMA_ expr (AS? alias)?)*
    ;

handlerStatement
    : handlerOpenStatement | handlerReadIndexStatement | handlerReadStatement | handlerCloseStatement
    ;

handlerOpenStatement
    : HANDLER tableName OPEN (AS? identifier)?
    ;

handlerReadIndexStatement
    : HANDLER tableName READ indexName ( comparisonOperator LP_ identifier RP_ | (FIRST | NEXT | PREV | LAST) )
      whereClause? limitClause?
    ;

handlerReadStatement
    : HANDLER tableName READ (FIRST | NEXT)
      whereClause? limitClause?
    ;

handlerCloseStatement
    : HANDLER tableName CLOSE
    ;

importStatement
    : IMPORT TABLE FROM textString (COMMA_ textString)?
    ;

// DORIS CHANGED BEGIN
loadStatement
    : dorisLoadDataStatement | loadXmlStatement | brokerLoadStatement
    ;
// DORIS CHANGED END

// DORIS ADDED BEGIN
createRoutineLoad
    : CREATE ROUTINE LOAD (owner DOT_)? jobName (ON tableName)?
      (WITH mergeType)?
      (loadProperty (COMMA_ loadProperty)*)?
      jobProperties?
      FROM dataSource
      dataSourceProperties?
      (COMMENT string)?
    ;

loadProperty
    : columnSeparatorClause
    | columnsClause
    | precedingFilterClause
    | whereClause
    | partitionNames
    | deleteOnClause
    | orderByClause
    ;

jobName
    : identifier
    ;

mergeType
    : MERGE | DELETE
    ;

columnSeparatorClause
    : COLUMNS TERMINATED BY string
    ;

columnsClause
    : COLUMNS LP_ columnMapping (COMMA_ columnMapping)* RP_
    ;

columnMapping
    : columnName (EQ_ expr)?
    ;

precedingFilterClause
    : PRECEDING FILTER expr
    ;

deleteOnClause
    : DELETE ON expr
    ;

jobProperties
    : PROPERTIES LP_ jobProperty (COMMA_ jobProperty)* RP_
    ;

jobProperty
    : (identifier | SINGLE_QUOTED_TEXT | DOUBLE_QUOTED_TEXT) EQ_? literals
    ;

dataSource
    : KAFKA
    ;

dataSourceProperties
    : LP_ dataSourceProperty (COMMA_ dataSourceProperty)* RP_
    ;

dataSourceProperty
    : (identifier | SINGLE_QUOTED_TEXT | DOUBLE_QUOTED_TEXT) EQ_? literals
    ;

alterRoutineLoad
    : ALTER ROUTINE LOAD FOR (owner DOT_)? jobName jobProperties? (FROM dataSource dataSourceProperties?)?
    ;

pauseRoutineLoad
    : PAUSE (ALL ROUTINE LOAD | (ROUTINE LOAD FOR (owner DOT_)? jobName))
    ;

resumeRoutineLoad
    : RESUME (ALL ROUTINE LOAD | (ROUTINE LOAD FOR (owner DOT_)? jobName))
    ;

stopRoutineLoad
    : STOP ROUTINE LOAD FOR (owner DOT_)? jobName
    ;

dorisLoadDataStatement
    : LOAD DATA LOCAL? INFILE loadDataFileName=string INTO TABLE tableName
      partitionNames?
      loadDataColumnTerminator?
      loadDataLineTerminator?
      loadDataIgnoreLines?
      fieldOrVarSpec?
      loadDataSetClause?
      loadDataProperties?
    ;

loadDataColumnTerminator
    : COLUMNS TERMINATED BY string
    ;

loadDataLineTerminator
    : LINES TERMINATED BY string
    ;

loadDataIgnoreLines
    : IGNORE numberLiterals (LINES | ROWS)
    ;

loadDataSetClause
    : SET LP_ assignment (COMMA_ assignment)* RP_
    ;

loadDataProperties
    : PROPERTIES LP_ loadDataProperty (COMMA_ loadDataProperty)* RP_
    ;

loadDataProperty
    : (identifier | SINGLE_QUOTED_TEXT | DOUBLE_QUOTED_TEXT) EQ_ literals
    ;
// DORIS ADDED END

loadXmlStatement
    : LOAD XML
      (LOW_PRIORITY | CONCURRENT)? LOCAL?
      INFILE string
      (REPLACE | IGNORE)?
      INTO TABLE tableName
      (CHARACTER SET identifier)?
      (ROWS IDENTIFIED BY string)?
      ( IGNORE numberLiterals (LINES | ROWS) )?
      fieldOrVarSpec?
      (setAssignmentsClause)?
    ;

// DORIS ADDED BEGIN
brokerLoadStatement
    : LOAD LABEL (owner DOT_)? identifier
      LP_ brokerLoadDataDesc (COMMA_ brokerLoadDataDesc)* RP_
      brokerLoadWithClause
      brokerLoadProperties?
      (COMMENT string)?
    ;

brokerLoadDataDesc
    : (MERGE | APPEND | DELETE)?
      DATA INFILE LP_ string (COMMA_ string)* RP_
      NEGATIVE?
      INTO TABLE tableName
      partitionNames?
      brokerLoadColumnTerminator?
      brokerLoadLineTerminator?
      brokerLoadFormatClause?
      brokerLoadCompressClause?
      (LP_ brokerLoadColumnList RP_)?
      (COLUMNS FROM PATH AS LP_ columnName (COMMA_ columnName)* RP_)?
      (SET LP_ brokerLoadSetAssignment (COMMA_ brokerLoadSetAssignment)* RP_)?
      (PRECEDING FILTER expr)?
      (WHERE expr)?
      (DELETE ON expr)?
      (ORDER BY identifier)?
      brokerLoadDataProperties?
    ;

brokerLoadColumnTerminator
    : COLUMNS TERMINATED BY string
    ;

brokerLoadLineTerminator
    : LINES TERMINATED BY string
    ;

brokerLoadFormatClause
    : FORMAT AS string
    ;

brokerLoadCompressClause
    : COMPRESS_TYPE AS string
    ;

brokerLoadColumnList
    : columnName (COMMA_ columnName)*
    ;

brokerLoadSetAssignment
    : columnName EQ_ expr
    ;

brokerLoadDataProperties
    : PROPERTIES LP_ brokerLoadProperty (COMMA_ brokerLoadProperty)* RP_
    ;

brokerLoadWithClause
    : WITH (S3 | HDFS | BROKER string) LP_ brokerLoadProperty (COMMA_ brokerLoadProperty)* RP_
    ;

brokerLoadProperties
    : PROPERTIES LP_ brokerLoadProperty (COMMA_ brokerLoadProperty)* RP_
    ;

brokerLoadProperty
    : (identifier | SINGLE_QUOTED_TEXT | DOUBLE_QUOTED_TEXT) EQ_ literals
    ;
// DORIS ADDED END

tableStatement
    : TABLE tableName
    ;

tableValueConstructor
    : VALUES rowConstructorList
    ;

rowConstructorList
    : ROW assignmentValues (COMMA_ ROW assignmentValues)*
    ;

withClause
    : WITH RECURSIVE? cteClause (COMMA_ cteClause)*
    ;

cteClause
    : alias (LP_ columnNames RP_)? AS subquery
    ;

selectSpecification
    : duplicateSpecification | HIGH_PRIORITY | STRAIGHT_JOIN | SQL_SMALL_RESULT | SQL_BIG_RESULT | SQL_BUFFER_RESULT | SQL_NO_CACHE | SQL_CALC_FOUND_ROWS
    ;

duplicateSpecification
    : ALL | DISTINCT | DISTINCTROW
    ;

projections
    : (unqualifiedShorthand | projection) (COMMA_ projection)*
    ;

projection
    : expr (AS? alias)? | qualifiedShorthand
    ;

unqualifiedShorthand
    : ASTERISK_
    ;

qualifiedShorthand
    : (identifier DOT_)? identifier (DOT_ASTERISK_ | DOT_ ASTERISK_)
    ;

fromClause
    : FROM (DUAL | tableReferences)
    ;

// DORIS CHANGED BEGIN
tableReferences
    : tableReference (COMMA_ tableReference)* (COMMA_ regularFunction)?
    ;
// DORIS CHANGED END

escapedTableReference
    : tableFactor joinedTable*
    ;

tableReference
    : (tableFactor | LBE_ OJ escapedTableReference RBE_) joinedTable*
    ;

// DORIS CHANGED BEGIN
tableFactor
    : tableName partitionNames? (AS? alias)? indexHintList?
    | subquery AS? alias (LP_ columnNames RP_)?
    | expr (AS? alias)?
    | LATERAL subquery AS? alias (LP_ columnNames RP_)?
    | LP_ tableReferences RP_
    ;
// DORIS CHANGED END

partitionNames
    : PARTITION LP_ identifier (COMMA_ identifier)* RP_
    ;

indexHintList
    : indexHint (indexHint)*
    ;

indexHint
    : USE (INDEX | KEY) indexHintClause LP_ (indexNameList)? RP_
    | (IGNORE | FORCE) (INDEX | KEY) indexHintClause LP_ indexNameList RP_
    ;

indexHintClause
    : (FOR (JOIN | ORDER BY | GROUP BY))?
    ;

indexNameList
    : indexName (COMMA_ indexName)*
    ;

joinedTable
    : innerJoinType tableReference joinSpecification?
    | outerJoinType tableReference joinSpecification
    | naturalJoinType tableFactor
    ;

innerJoinType
    : (INNER | CROSS)? JOIN
    | STRAIGHT_JOIN
    ;

outerJoinType
    : (LEFT | RIGHT) OUTER? JOIN
    ;

naturalJoinType
    : NATURAL INNER? JOIN
    | NATURAL (LEFT | RIGHT) OUTER? JOIN
    ;

joinSpecification
    : ON expr | USING LP_ columnNames RP_
    ;

whereClause
    : WHERE expr
    ;

groupByClause
    : GROUP BY orderByItem (COMMA_ orderByItem)* (WITH ROLLUP)?
    ;

havingClause
    : HAVING expr
    ;

limitClause
    : LIMIT ((limitOffset COMMA_)? limitRowCount | limitRowCount OFFSET limitOffset)
    ;

limitRowCount
    : numberLiterals | parameterMarker
    ;

limitOffset
    : numberLiterals | parameterMarker
    ;

subquery
    : queryExpressionParens
    ;

selectLinesInto
    : STARTING BY string | TERMINATED BY string
    ;

selectFieldsInto
    : TERMINATED BY string | OPTIONALLY? ENCLOSED BY string | ESCAPED BY string
    ;

// DORIS CHANGED BEGIN
selectIntoExpression
    : INTO variable (COMMA_ variable )* | INTO DUMPFILE string
    | INTO OUTFILE string (CHARACTER SET charsetName)?(COLUMNS selectFieldsInto+)? (LINES selectLinesInto+)? (FORMAT AS formatName)? outfileProperties?
    ;
// DORIS CHANGED END

// DORIS ADDED BEGIN
formatName
    : identifier
    ;

outfileProperties
    : PROPERTIES LP_ outfileProperty (COMMA_ outfileProperty)* RP_
    ;

outfileProperty
    : string EQ_ string
    ;
// DORIS ADDED END

lockClause
    : FOR lockStrength tableLockingList? lockedRowAction?
    | LOCK IN SHARE MODE
    ;

lockClauseList
    : lockClause+
    ;

lockStrength
    : UPDATE | SHARE
    ;

lockedRowAction
    : SKIP_SYMBOL LOCKED | NOWAIT
    ;

tableLockingList
    : OF tableAliasRefList
    ;

tableIdentOptWild
    : tableName DOT_ASTERISK_?
    ;

tableAliasRefList
    : tableIdentOptWild (COMMA_ tableIdentOptWild)*
    ;
