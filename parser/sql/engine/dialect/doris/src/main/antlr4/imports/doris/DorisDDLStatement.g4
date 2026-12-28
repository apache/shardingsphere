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

grammar DorisDDLStatement;

import DorisDMLStatement, DorisDALStatement, DorisTCLStatement;

alterStatement
    : alterTable
    | alterDatabase
    | alterProcedure
    | alterFunction
    | alterEvent
    | alterView
    | alterLogfileGroup
    | alterInstance
    | alterServer
    // DORIS ADDED BEGIN
    | alterCatalog
    | alterStoragePolicy
    | alterColocateGroup
    | alterWorkloadGroup
    // DORIS ADDED END
    ;

// DORIS CHANGED BEGIN
createTable
    : CREATE TEMPORARY? TABLE ifNotExists? tableName (createDefinitionClause? createTableOptions? duplicatekeyClause? commentClause?
      partitionClause? distributedbyClause? rollupClause? propertiesClause? duplicateAsQueryExpression? startTransaction? | createLikeClause)
    ;
// DORIS CHANGED END

// DORIS ADDED BEGIN
duplicatekeyClause
    : (DUPLICATE | UNIQUE | AGGREGATE) KEY LP_ columnNames RP_
    ;

commentClause
    : COMMENT EQ_? literals
    ;

distributedbyClause
    : DISTRIBUTED BY (HASH LP_ columnNames RP_ | RANDOM) (BUCKETS (NUMBER_ | AUTO))?
    ;

rollupClause
    : ROLLUP LP_ rollupItem (COMMA_ rollupItem)* RP_
    ;

modifyDistributionClause
    : DISTRIBUTED BY HASH LP_ columnNames RP_ BUCKETS (NUMBER_ | AUTO)
    | DISTRIBUTED BY RANDOM BUCKETS (NUMBER_ | AUTO)
    ;

propertiesClause
    : PROPERTIES LP_ properties RP_
    ;

properties
    : property (COMMA_ property)*
    ;

property
    : (identifier | SINGLE_QUOTED_TEXT | DOUBLE_QUOTED_TEXT) EQ_? literals
    ;
// DORIS ADDED END

startTransaction
    : START TRANSACTION
    ;

partitionClause
    : PARTITION BY partitionTypeDef (PARTITIONS NUMBER_)? subPartitions? partitionDefinitions?
    ;

partitionTypeDef
    : LINEAR? KEY partitionKeyAlgorithm? LP_ columnNames? RP_
    | LINEAR? HASH LP_ bitExpr RP_
    // DORIS CHANGED BEGIN
    | (RANGE | LIST) (LP_ bitExpr (COMMA_ bitExpr)* RP_ | COLUMNS LP_ columnNames RP_ )
    // DORIS CHANGED END
    ;

subPartitions
    : SUBPARTITION BY LINEAR? ( HASH LP_ bitExpr RP_ | KEY partitionKeyAlgorithm? LP_ columnNames RP_ ) (SUBPARTITIONS NUMBER_)?
    ;

partitionKeyAlgorithm
    : ALGORITHM EQ_ NUMBER_
    ;

duplicateAsQueryExpression
    : (REPLACE | IGNORE)? AS? LP_? select RP_?
    ;

alterTable
    : ALTER TABLE tableName alterTableActions?
    | ALTER TABLE tableName standaloneAlterTableAction
    ;

standaloneAlterTableAction
    : (alterCommandsModifierList COMMA_)? standaloneAlterCommands
    ;

alterTableActions
    : alterCommandList alterTablePartitionOptions?
    | alterTablePartitionOptions
    ;

alterTablePartitionOptions
    : partitionClause | REMOVE PARTITIONING
    ;

alterCommandList
    : alterCommandsModifierList
    | (alterCommandsModifierList COMMA_)? alterList
    ;

alterList
    : (alterListItem | createTableOptionsSpaceSeparated) (COMMA_ (alterListItem | alterCommandsModifier| createTableOptionsSpaceSeparated))*
    ;

createTableOptionsSpaceSeparated
    : createTableOption+
    ;

// DORIS CHANGED BEGIN
alterListItem
    : ADD COLUMN? (columnDefinition place? (TO identifier)? propertiesClause? | LP_ tableElementList RP_ (TO identifier)? propertiesClause?)  # addColumn
    | ADD tableConstraintDef  # addTableConstraint
    | ADD ROLLUP rollupItem (COMMA_ rollupItem)*  # addRollup
    | CHANGE COLUMN? columnInternalRef=identifier columnDefinition place?  # changeColumn
    | MODIFY COLUMN? columnInternalRef=identifier (fieldDefinition place? (FROM fromRollup=identifier)? propertiesClause? | COMMENT string)   # modifyColumn
    | DROP (COLUMN? columnInternalRef=identifier (restrict | FROM fromRollup=identifier)? | FOREIGN KEY columnInternalRef=identifier
      | PRIMARY KEY | keyOrIndex indexName | CHECK identifier | CONSTRAINT identifier) propertiesClause?  # alterTableDrop
    | DROP ROLLUP rollupNameItem (COMMA_ rollupNameItem)*  # dropRollup
    | DISABLE KEYS  # disableKeys
    | ENABLE KEYS   # enableKeys
    | ALTER COLUMN? columnInternalRef=identifier (SET DEFAULT (LP_ expr RP_| literals)| SET visibility | DROP DEFAULT) # alterColumn
    | ALTER INDEX indexName visibility  # alterIndex
    | ALTER CHECK constraintName constraintEnforcement  # alterCheck
    | ALTER CONSTRAINT constraintName constraintEnforcement # alterConstraint
    | RENAME COLUMN oldColumn TO? newColumn  # renameColumn
    | RENAME (TO | AS)? tableName # alterRenameTable
    | RENAME keyOrIndex indexName TO indexName  # renameIndex
    | RENAME ROLLUP oldRollupName=identifier newRollupName=identifier  # renameRollup
    | RENAME PARTITION oldPartitionName=identifier newPartitionName=identifier  # renamePartition
    | REPLACE WITH TABLE tableName propertiesClause?  # replaceTable
    | CONVERT TO charset charsetName collateClause?  # alterConvert
    | FORCE  # alterTableForce
    | ORDER BY LP_ alterOrderList RP_ (FROM identifier)? propertiesClause?  # alterTableOrder
    ;
// DORIS CHANGED END

alterOrderList
    : columnRef direction? (COMMA_ columnRef direction?)*
    ;

// DORIS ADDED BEGIN
rollupItem
    : rollupName=identifier LP_ rollupColumns=columnNames RP_ (DUPLICATE KEY LP_ duplicateKeyColumns=columnNames RP_)? (FROM fromIndexName=indexName)? propertiesClause?
    ;

rollupNameItem
    : rollupName=identifier propertiesClause?
    ;

alterStoragePolicy
    : ALTER STORAGE POLICY identifier propertiesClause
    ;

alterColocateGroup
    : ALTER COLOCATE GROUP (databaseName DOT_)? identifier SET LP_ properties RP_
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
alterWorkloadGroup
    : ALTER WORKLOAD GROUP identifier propertiesClause
    ;
// DORIS ADDED END

tableConstraintDef
    : keyOrIndex indexName? indexTypeClause? keyListWithExpression indexOption*
    | FULLTEXT keyOrIndex? indexName? keyListWithExpression fulltextIndexOption*
    | SPATIAL keyOrIndex? indexName? keyListWithExpression commonIndexOption*
    | constraintClause? (PRIMARY KEY | UNIQUE keyOrIndex?) indexName? indexTypeClause? keyListWithExpression indexOption*
    | constraintClause? FOREIGN KEY indexName? keyParts referenceDefinition
    | constraintClause? checkConstraint (constraintEnforcement)?
    ;

alterCommandsModifierList
    : alterCommandsModifier (COMMA_ alterCommandsModifier)*
    ;

alterCommandsModifier
    : alterAlgorithmOption
    | alterLockOption
    | withValidation
    ;

withValidation
    : (WITH | WITHOUT) VALIDATION
    ;

// DORIS CHANGED BEGIN
standaloneAlterCommands
    : DISCARD TABLESPACE
    | IMPORT TABLESPACE
    | alterPartition
    | (SECONDARY_LOAD | SECONDARY_UNLOAD)
    | SET LP_ properties RP_
    | ENABLE FEATURE string (WITH PROPERTIES LP_ properties RP_)?
    | MODIFY DISTRIBUTION modifyDistributionClause
    | MODIFY COMMENT string
    | MODIFY ENGINE TO identifier PROPERTIES LP_ properties RP_
    ;

alterPartition
    : ADD PARTITION noWriteToBinLog? (partitionDefinitions | PARTITIONS NUMBER_)
    | ADD PARTITION ifNotExists? partitionName dorisPartitionDesc (propertiesClause | LP_ properties RP_)? distributedbyClause?
    | ADD PARTITIONS FROM LP_ expr RP_ TO LP_ expr RP_ INTERVAL expr intervalUnit?
    | DROP PARTITION identifierList
    | MODIFY PARTITION LP_ (ASTERISK_ | identifierList) RP_ SET LP_ properties RP_
    | MODIFY PARTITION identifier SET LP_ properties RP_
    | REBUILD PARTITION noWriteToBinLog? allOrPartitionNameList
    | OPTIMIZE PARTITION noWriteToBinLog? allOrPartitionNameList noWriteToBinLog?
    | ANALYZE PARTITION noWriteToBinLog? allOrPartitionNameList
    | CHECK PARTITION allOrPartitionNameList checkType*
    | REPAIR PARTITION noWriteToBinLog? allOrPartitionNameList repairType*
    | COALESCE PARTITION noWriteToBinLog? NUMBER_
    | TRUNCATE PARTITION allOrPartitionNameList
    | REORGANIZE PARTITION noWriteToBinLog? (identifierList INTO partitionDefinitions)?
    | EXCHANGE PARTITION identifier WITH TABLE tableName withValidation?
    | DISCARD PARTITION allOrPartitionNameList TABLESPACE
    | IMPORT PARTITION allOrPartitionNameList TABLESPACE
    ;
// DORIS CHANGED END

// DORIS ADDED BEGIN
dorisPartitionDesc
    : VALUES LESS THAN LP_ (MAXVALUE | partitionValueList) RP_
    | VALUES LBT_ LP_ partitionValueList RP_ COMMA_ LP_ partitionValueList RP_ RP_
    ;
// DORIS ADDED END

constraintClause
    : CONSTRAINT constraintName?
    ;

tableElementList
    : tableElement (COMMA_ tableElement)*
    ;

tableElement
    : columnDefinition
    | tableConstraintDef
    ;

restrict
    : RESTRICT | CASCADE
    ;

fulltextIndexOption
    : commonIndexOption
    | WITH PARSER identifier
    ;

// DORIS CHANGED BEGIN
dropTable
    : DROP TEMPORARY? tableOrTables ifExists? tableList (restrict | FORCE)?
    ;

dropIndex
    : DROP INDEX ifExists? indexName ON tableName algorithmOptionAndLockOption?
    ;
// DORIS CHANGED END

// DORIS ADDED BEGIN
buildIndex
    : BUILD INDEX indexName ON tableName partitionNames?
    ;

cancelBuildIndex
    : CANCEL BUILD INDEX ON tableName jobIdList?
    ;

cancelAlterTable
    : CANCEL ALTER TABLE (COLUMN | MATERIALIZED VIEW | ROLLUP) FROM tableName jobIdList?
    ;

jobIdList
    : LP_ jobId (COMMA_ jobId)* RP_
    ;

jobId
    : NUMBER_
    ;
// DORIS ADDED END

algorithmOptionAndLockOption
    : alterLockOption
    | alterAlgorithmOption
    | alterLockOption alterAlgorithmOption
    | alterAlgorithmOption alterLockOption
    ;

alterAlgorithmOption
    : ALGORITHM EQ_? (DEFAULT | INSTANT | INPLACE | COPY)
    ;

alterLockOption
    : LOCK EQ_? (DEFAULT | NONE | SHARED | EXCLUSIVE)
    ;

// DORIS CHANGED BEGIN
truncateTable
    : TRUNCATE TABLE? tableName partitionNames?
    ;

createIndex
    : CREATE createIndexSpecification? INDEX ifNotExists? indexName ON tableName keyListWithExpression
      (dorisIndexTypeClause | indexTypeClause)? propertiesClause? commentClause? algorithmOptionAndLockOption?
    ;
// DORIS CHANGED END

// DORIS ADDED BEGIN
dorisIndexTypeClause
    : USING (INVERTED | NGRAM_BF | ANN)
    ;
// DORIS ADDED END

// DORIS CHANGED BEGIN
createDatabase
    : CREATE (DATABASE | SCHEMA) ifNotExists? databaseName createDatabaseSpecification* propertiesClause?
    ;
// DORIS CHANGED END

alterDatabase
    : ALTER (DATABASE | SCHEMA) databaseName? alterDatabaseSpecification*
    // DORIS ADDED BEGIN
    | ALTER (DATABASE | SCHEMA) databaseName RENAME identifier
    | ALTER (DATABASE | SCHEMA) databaseName SET DATA QUOTA dataQuotaValue
    | ALTER (DATABASE | SCHEMA) databaseName SET (REPLICA | TRANSACTION) QUOTA NUMBER_
    | ALTER (DATABASE | SCHEMA) databaseName SET PROPERTIES LP_ properties RP_
    // DORIS ADDED END
    ;

// DORIS ADDED BEGIN
dataQuotaValue
    : FILESIZE_LITERAL | NUMBER_ | IDENTIFIER_
    ;
// DORIS ADDED END

createDatabaseSpecification
    : defaultCharset
    | defaultCollation
    | defaultEncryption
    ;

alterDatabaseSpecification
    : createDatabaseSpecification
    | READ ONLY EQ_? (DEFAULT | NUMBER_)
    ;

// DORIS CHANGED BEGIN
dropDatabase
    : DROP (DATABASE | SCHEMA) ifExists? databaseName FORCE?
    ;
// DORIS CHANGED END

// DORIS ADDED BEGIN
alterCatalog
    : ALTER CATALOG catalogName (RENAME identifier | SET PROPERTIES LP_ properties RP_ | MODIFY COMMENT string)
    ;
// DORIS ADDED END

alterInstance
    : ALTER INSTANCE instanceAction
    ;

instanceAction
    : (ENABLE | DISABLE) INNODB REDO_LOG
    | ROTATE INNODB MASTER KEY
    | ROTATE BINLOG MASTER KEY
    | RELOAD TLS (FOR CHANNEL channel)? (NO ROLLBACK ON ERROR)?
    ;

channel
    : DORIS_MAIN | DORIS_ADMIN
    ;

createEvent
    : CREATE ownerStatement? EVENT ifNotExists? eventName
      ON SCHEDULE scheduleExpression
      (ON COMPLETION NOT? PRESERVE)?
      (ENABLE | DISABLE | DISABLE ON SLAVE)?
      (COMMENT string)?
      DO routineBody
    ;

alterEvent
    : ALTER ownerStatement? EVENT eventName
      (ON SCHEDULE scheduleExpression)?
      (ON COMPLETION NOT? PRESERVE)?
      (RENAME TO eventName)? (ENABLE | DISABLE | DISABLE ON SLAVE)?
      (COMMENT string)?
      (DO routineBody)?
    ;

dropEvent
    : DROP EVENT ifExists? eventName
    ;

// DORIS CHANGED BEGIN
createFunction
    : CREATE GLOBAL? (AGGREGATE | TABLES | ALIAS)? FUNCTION functionName
      LP_ (dataType (COMMA_ dataType)*)? RP_
      (RETURNS dataType)?
      (INTERMEDIATE dataType)?
      (WITH PARAMETER LP_ identifier (COMMA_ identifier)* RP_ AS expr)?
      (PROPERTIES LP_ properties RP_)?
    | CREATE ownerStatement?
      FUNCTION ifNotExists? functionName LP_ (identifier dataType)? (COMMA_ identifier dataType)* RP_
      RETURNS dataType
      routineOption*
      routineBody
    ;
// DORIS CHANGED END

alterFunction
    : ALTER FUNCTION functionName routineOption*
    ;

// DORIS ADDED BEGIN
dorisDropFunction
    : DROP GLOBAL? FUNCTION functionName LP_ dataType (COMMA_ dataType)* RP_
    ;

createFile
    : CREATE FILE fileName ((FROM | IN) databaseName)? propertiesClause
    ;

dropFile
    : DROP FILE fileName ((FROM | IN) databaseName)? propertiesClause
    ;

fileName
    : identifier | SINGLE_QUOTED_TEXT | DOUBLE_QUOTED_TEXT
    ;
// DORIS ADDED END

// DORIS CHANGED BEGIN
createProcedure
    : CREATE ownerStatement?
      PROCEDURE functionName LP_ procedureParameter? (COMMA_ procedureParameter)* RP_
      routineOption*
      routineBody
    ;
// DORIS CHANGED END

alterProcedure
    : ALTER PROCEDURE functionName routineOption*
    ;

dropProcedure
    : DROP PROCEDURE ifExists? functionName
    ;

createServer
    : CREATE SERVER serverName
      FOREIGN DATA WRAPPER wrapperName
      OPTIONS LP_ serverOption (COMMA_ serverOption)* RP_
    ;

alterServer
    : ALTER SERVER serverName OPTIONS
      LP_ serverOption (COMMA_ serverOption)* RP_
    ;

dropServer
    : DROP SERVER ifExists? serverName
    ;

// DORIS ADDED BEGIN
createEncryptKey
    : CREATE ENCRYPTKEY encryptKeyName AS string
    ;

dropEncryptKey
    : DROP ENCRYPTKEY ifExists? encryptKeyName
    ;
// DORIS ADDED END

createView
    : CREATE (OR REPLACE)?
      (ALGORITHM EQ_ (UNDEFINED | MERGE | TEMPTABLE))?
      ownerStatement?
      (SQL SECURITY (DEFINER | INVOKER))?
      // DORIS CHANGED BEGIN
      VIEW ifNotExists? viewName (LP_ (columnNames | viewColumnDefinitions) RP_)? commentClause?
      // DORIS CHANGED END
      AS select
      (WITH (CASCADED | LOCAL)? CHECK OPTION)?
    ;

// DORIS ADDED BEGIN
createMaterializedView
    : CREATE MATERIALIZED VIEW ifNotExists? name (LP_ columnDefinition RP_)? buildMode? (REFRESH refreshMethod? refreshTrigger?)?
      ((DUPLICATE)? KEY keys= LP_ identifierList RP_)? commentClause? partitionClause? distributedbyClause? propertiesClause? AS select
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
buildMode
    : BUILD (IMMEDIATE | DEFERRED)
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
refreshMethod
    : COMPLETE | AUTO
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
refreshTrigger
    : ON MANUAL | ON SCHEDULE refreshSchedule | ON COMMIT
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
refreshSchedule
    : EVERY intervalValue (STARTS timestampValue)?
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
refreshMaterializedView
    : REFRESH MATERIALIZED VIEW name (partitionSpec | refreshMethod)
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
partitionSpec
    : PARTITIONS LP_ identifierList RP_
    ;
// DORIS ADDED END

// DORIS CHANGED BEGIN
alterView
    : ALTER (ALGORITHM EQ_ (UNDEFINED | MERGE | TEMPTABLE))?
      ownerStatement?
      (SQL SECURITY (DEFINER | INVOKER))?
      VIEW viewName (LP_ (columnNames | viewColumnDefinitions) RP_)?
      AS select
      (WITH (CASCADED | LOCAL)? CHECK OPTION)?
    ;
// DORIS CHANGED END

dropView
    : DROP VIEW ifExists? viewNames restrict?
    ;

createTablespace
    : CREATE UNDO? TABLESPACE identifier (createTablespaceInnodb | createTablespaceNdb | createTablespaceInnodbAndNdb)*
    ;

createTablespaceInnodb
    : FILE_BLOCK_SIZE EQ_ fileSizeLiteral
    | ENCRYPTION EQ_ y_or_n=string
    | ENGINE_ATTRIBUTE EQ_? jsonAttribute = string
    ;

createTablespaceNdb
    : USE LOGFILE GROUP identifier
    | EXTENT_SIZE EQ_? fileSizeLiteral
    | INITIAL_SIZE EQ_? fileSizeLiteral
    | MAX_SIZE EQ_? fileSizeLiteral
    | NODEGROUP EQ_? identifier
    | WAIT
    | COMMENT EQ_? string
    ;

createTablespaceInnodbAndNdb
    : ADD DATAFILE string
    | AUTOEXTEND_SIZE EQ_? fileSizeLiteral
    | ENGINE EQ_? engineRef
    ;

alterTablespace
    : alterTablespaceInnodb | alterTablespaceNdb
    ;

alterTablespaceNdb
    : ALTER UNDO? TABLESPACE tablespace=identifier
      (ADD | DROP) DATAFILE string
      (INITIAL_SIZE EQ_? fileSizeLiteral)?
      WAIT? (RENAME TO renameTableSpace=identifier)?
      (ENGINE EQ_? identifier)?
    ;

alterTablespaceInnodb
    : ALTER UNDO? TABLESPACE tablespace=identifier
      (SET (ACTIVE | INACTIVE))?
      (AUTOEXTEND_SIZE EQ_? fileSizeLiteral)?
      (ENCRYPTION EQ_? y_or_n=string)?
      (ENGINE_ATTRIBUTE EQ_? jsonAttribute = string)?
      (RENAME TO renameTablespace=identifier)?
      (ENGINE EQ_? identifier)?
    ;

dropTablespace
    : DROP UNDO? TABLESPACE identifier (ENGINE EQ_? identifier)?
    ;

createLogfileGroup
    : CREATE LOGFILE GROUP identifier
      ADD UNDOFILE string
      (INITIAL_SIZE EQ_? fileSizeLiteral)?
      (UNDO_BUFFER_SIZE EQ_? fileSizeLiteral)?
      (REDO_BUFFER_SIZE EQ_? fileSizeLiteral)?
      (NODEGROUP EQ_? identifier)?
      WAIT?
      (COMMENT EQ_? string)?
      (ENGINE EQ_? identifier)?
    ;

alterLogfileGroup
    : ALTER LOGFILE GROUP identifier
      ADD UNDOFILE string
      (INITIAL_SIZE EQ_? fileSizeLiteral)?
      WAIT?
      (ENGINE EQ_? identifier)?
    ;

dropLogfileGroup
    : DROP LOGFILE GROUP identifier (ENGINE EQ_? identifier)?
    ;

createTrigger
    : CREATE ownerStatement? TRIGGER ifNotExists? triggerName triggerTime triggerEvent ON tableName FOR EACH ROW triggerOrder? routineBody
    ;

dropTrigger
    : DROP TRIGGER ifExists? (databaseName DOT_)? triggerName
    ;

renameTable
    : RENAME (TABLE | TABLES) tableName TO tableName (COMMA_ tableName TO tableName)*
    ;

createDefinitionClause
    : LP_ tableElementList RP_
    ;

// DORIS CHANGED BEGIN
columnDefinition
    : column_name=identifier fieldDefinition referenceDefinition? | NAME EQ_ columnName
    ;
// DORIS CHANGED END

// DORIS CHANGED BEGIN
fieldDefinition
    : dataType dorisColumnAggType? (columnAttribute* | collateClause? generatedOption? AS LP_ expr RP_ storedAttribute=(VIRTUAL | STORED)? columnAttribute*)
    ;
// DORIS CHANGED END

// DORIS ADDED BEGIN
dorisColumnAggType
    : SUM | MIN | MAX | REPLACE | HLL_UNION | BITMAP_UNION | REPLACE_IF_NOT_NULL
    ;
// DORIS ADDED END

columnAttribute
    : NOT? NULL
    | NOT SECONDARY
    | value = DEFAULT (literals | now | LP_ expr RP_)
    | value = ON UPDATE now
    | value = AUTO_INCREMENT
    | value = SERIAL DEFAULT VALUE
    | PRIMARY? value = KEY
    | value = UNIQUE KEY?
    | value = COMMENT string
    | collateClause
    | value = COLUMN_FORMAT columnFormat
    | value = STORAGE storageMedia
    | value = SRID NUMBER_
    | constraintClause? checkConstraint
    | constraintEnforcement
    | visibility
    | value = ENGINE_ATTRIBUTE EQ_? jsonAttribute = string
    ;

checkConstraint
    : CHECK LP_ expr RP_
    ;

constraintEnforcement
    : NOT? ENFORCED
    ;

generatedOption
    : GENERATED ALWAYS
    ;

referenceDefinition
    : REFERENCES tableName keyParts (MATCH FULL | MATCH PARTIAL | MATCH SIMPLE)? onUpdateDelete?
    ;

onUpdateDelete
    : ON UPDATE referenceOption (ON DELETE referenceOption)?
    | ON DELETE referenceOption (ON UPDATE referenceOption)?
    ;

referenceOption
    : RESTRICT | CASCADE | SET NULL | NO ACTION | SET DEFAULT
    ;

// DORIS CHANGED BEGIN
indexType
    : BTREE | RTREE | HASH | INVERTED
    ;
// DORIS CHANGED END

indexTypeClause
    : (USING | TYPE) indexType
    ;

keyParts
    : LP_ keyPart (COMMA_ keyPart)* RP_
    ;

keyPart
    : columnName fieldLength? direction?
    ;

keyPartWithExpression
    : keyPart | LP_ expr RP_ direction?
    ;

keyListWithExpression
    : LP_ keyPartWithExpression (COMMA_ keyPartWithExpression)* RP_
    ;

indexOption
    : commonIndexOption | indexTypeClause
    ;

commonIndexOption
    : KEY_BLOCK_SIZE EQ_? NUMBER_
    | COMMENT stringLiterals
    | visibility
    | ENGINE_ATTRIBUTE EQ_? jsonAttribute = string
    ;

visibility
    : VISIBLE | INVISIBLE
    ;

// DORIS CHANGED BEGIN
createLikeClause
    : LP_? LIKE tableName RP_? (WITH ROLLUP LP_ identifier (COMMA_ identifier)* RP_)?
    ;
// DORIS CHANGED END

createIndexSpecification
    : UNIQUE | FULLTEXT | SPATIAL
    ;

createTableOptions
    : createTableOption (COMMA_? createTableOption)*
    ;

createTableOption
    : option = ENGINE EQ_? engineRef
    | option = SECONDARY_ENGINE EQ_? (NULL | string | identifier)
    | option = MAX_ROWS EQ_? NUMBER_
    | option = MIN_ROWS EQ_? NUMBER_
    | option = AVG_ROW_LENGTH EQ_? NUMBER_
    | option = PASSWORD EQ_? string
    | option = COMMENT EQ_? string
    | option = COMPRESSION EQ_? textString
    | option = ENCRYPTION EQ_? textString
    | option = AUTO_INCREMENT EQ_? NUMBER_
    | option = PACK_KEYS EQ_? ternaryOption=(NUMBER_ | DEFAULT)
    | option = (STATS_AUTO_RECALC | STATS_PERSISTENT | STATS_SAMPLE_PAGES) EQ_? ternaryOption=(NUMBER_ | DEFAULT)
    | option = (CHECKSUM | TABLE_CHECKSUM) EQ_? NUMBER_
    | option = DELAY_KEY_WRITE EQ_? NUMBER_
    | option = ROW_FORMAT EQ_? format = (DEFAULT | DYNAMIC | FIXED | COMPRESSED | REDUNDANT | COMPACT)
    | option = UNION EQ_? LP_ tableList? RP_
    | defaultCharset
    | defaultCollation
    | option = INSERT_METHOD EQ_? method = (NO| FIRST| LAST)
    | option = DATA DIRECTORY EQ_? textString
    | option = INDEX DIRECTORY EQ_? textString
    | option = TABLESPACE EQ_? identifier
    | option = STORAGE (DISK | MEMORY)
    | option = CONNECTION EQ_? textString
    | option = KEY_BLOCK_SIZE EQ_? NUMBER_
    | option = ENGINE_ATTRIBUTE EQ_? jsonAttribute = string
    | option = SECONDARY_ENGINE_ATTRIBUTE EQ_ jsonAttribute = string
    | option = AUTOEXTEND_SIZE EQ_? fileSizeLiteral
    ;

createSRSStatement
    : CREATE OR REPLACE SPATIAL REFERENCE SYSTEM NUMBER_ srsAttribute*
    | CREATE SPATIAL REFERENCE SYSTEM ifNotExists? NUMBER_ srsAttribute*
    ;

dropSRSStatement
    : DROP SPATIAL REFERENCE SYSTEM ifNotExists? NUMBER_
    ;

srsAttribute
    : NAME string
    | DEFINITION string
    | ORGANIZATION string IDENTIFIED BY NUMBER_
    | DESCRIPTION string
    ;

place
    : FIRST | AFTER columnName
    ;

// DORIS CHANGED BEGIN
partitionDefinitions
    : LP_ (partitionDefinitionItem (COMMA_ partitionDefinitionItem)*)? RP_
    ;
// DORIS CHANGED END

// DORIS ADDED BEGIN
partitionDefinitionItem
    : partitionDefinition | dorisMultiRangePartition
    ;

dorisMultiRangePartition
    : FROM LP_ expr RP_ TO LP_ expr RP_ INTERVAL expr intervalUnit?
    ;
// DORIS ADDED END

// DORIS CHANGED BEGIN
partitionDefinition
    : PARTITION partitionName
      (VALUES (LESS THAN partitionLessThanValue | IN LP_ partitionValueList RP_ | LBT_ LP_ partitionValueList RP_ COMMA_ LP_ partitionValueList RP_ RP_))?
      partitionDefinitionOption*
      (LP_ properties RP_)?
      (LP_ subpartitionDefinition (COMMA_ subpartitionDefinition)* RP_)?
    ;
// DORIS CHANGED END

partitionLessThanValue
    : LP_ (expr | partitionValueList) RP_ | MAXVALUE
    ;

partitionValueList
    : expr (COMMA_ expr)*
    ;

partitionDefinitionOption
    : STORAGE? ENGINE EQ_? identifier
    | COMMENT EQ_? string
    | DATA DIRECTORY EQ_? string
    | INDEX DIRECTORY EQ_? string
    | MAX_ROWS EQ_? NUMBER_
    | MIN_ROWS EQ_? NUMBER_
    | TABLESPACE EQ_? identifier
    | NODEGROUP EQ_? numberLiterals
    ;

subpartitionDefinition
    : SUBPARTITION identifier partitionDefinitionOption*
    ;

ownerStatement
    : DEFINER EQ_ (username | CURRENT_USER ( LP_ RP_)?)
    ;

scheduleExpression
    : AT timestampValue (PLUS_ intervalExpression)*
    | EVERY intervalValue
      (STARTS timestampValue (PLUS_ intervalExpression)*)?
      (ENDS timestampValue (PLUS_ intervalExpression)*)?
    ;

timestampValue
    : CURRENT_TIMESTAMP | stringLiterals | numberLiterals | expr
    ;

routineBody
    : simpleStatement | compoundStatement
    ;

serverOption
    : HOST string
    | DATABASE string
    | USER string
    | PASSWORD string
    | SOCKET string
    | OWNER string
    | PORT numberLiterals
    ;

// DORIS CHANGED BEGIN
routineOption
    : COMMENT string
    | LANGUAGE SQL
    | NOT? DETERMINISTIC
    | (CONTAINS SQL | NO SQL | READS SQL DATA | MODIFIES SQL DATA)
    | SQL SECURITY (DEFINER | INVOKER)
    ;
// DORIS CHANGED END

procedureParameter
    : (IN | OUT | INOUT)? identifier dataType
    ;

fileSizeLiteral
    : FILESIZE_LITERAL | numberLiterals
    ;

simpleStatement
    : validStatement
    ;

compoundStatement
    : beginStatement
    ;

// DORIS CHANGED BEGIN
validStatement
    : (createTable
      | alterTable
      | dropTable
      | dropDatabase
      | truncateTable
      | insert
      | replace
      | update
      | delete
      | select
      | call
      | createView
      | prepare
      | executeStmt
      | commit
      | deallocate
      | setVariable
      | beginStatement
      | declareStatement
      | flowControlStatement
      | cursorStatement
      | conditionHandlingStatement
      | flush
      | kill) SEMI_?
    ;
// DORIS CHANGED END

beginStatement
    : (labelName COLON_)? BEGIN validStatement* END labelName? SEMI_?
    ;

declareStatement
    : DECLARE variable (COMMA_ variable)* dataType (DEFAULT simpleExpr)*
    ;

flowControlStatement
    : caseStatement | ifStatement | iterateStatement | leaveStatement | loopStatement | repeatStatement | returnStatement | whileStatement
    ;

caseStatement
    : CASE expr?
      (WHEN expr THEN validStatement+)+
      (ELSE validStatement+)?
      END CASE
    ;

ifStatement
    : IF expr THEN validStatement+
      (ELSEIF expr THEN validStatement+)*
      (ELSE validStatement+)?
      END IF
    ;

iterateStatement
    : ITERATE labelName
    ;

leaveStatement
    : LEAVE labelName
    ;

loopStatement
    : (labelName COLON_)? LOOP
      validStatement+
      END LOOP labelName?
    ;

repeatStatement
    : (labelName COLON_)? REPEAT
      validStatement+
      UNTIL expr
      END REPEAT labelName?
    ;

returnStatement
    : RETURN expr
    ;

whileStatement
    : (labelName COLON_)? WHILE expr DO
      validStatement+
      END WHILE labelName?
    ;

cursorStatement
    : cursorCloseStatement | cursorDeclareStatement | cursorFetchStatement | cursorOpenStatement
    ;

cursorCloseStatement
    : CLOSE cursorName
    ;

cursorDeclareStatement
    : DECLARE cursorName CURSOR FOR select
    ;

cursorFetchStatement
    : FETCH ((NEXT)? FROM)? cursorName INTO variable (COMMA_ variable)*
    ;

cursorOpenStatement
    : OPEN cursorName
    ;

conditionHandlingStatement
    : declareConditionStatement | declareHandlerStatement | getDiagnosticsStatement | resignalStatement | signalStatement
    ;

declareConditionStatement
    : DECLARE conditionName CONDITION FOR conditionValue
    ;

declareHandlerStatement
    : DECLARE handlerAction HANDLER FOR conditionValue (COMMA_ conditionValue)* validStatement
    ;

getDiagnosticsStatement
    : GET (CURRENT | STACKED)? DIAGNOSTICS (
      (statementInformationItem (COMMA_ statementInformationItem)*
      | (CONDITION conditionNumber conditionInformationItem (COMMA_ conditionInformationItem)*))
      )
    ;

statementInformationItem
    : variable EQ_ statementInformationItemName
    ;

conditionInformationItem
    : variable EQ_ conditionInformationItemName
    ;

conditionNumber
    : variable | numberLiterals
    ;

statementInformationItemName
    : NUMBER
    | ROW_COUNT
    ;

conditionInformationItemName
    : CLASS_ORIGIN
    | SUBCLASS_ORIGIN
    | RETURNED_SQLSTATE
    | MESSAGE_TEXT
    | DORIS_ERRNO
    | CONSTRAINT_CATALOG
    | CONSTRAINT_SCHEMA
    | CONSTRAINT_NAME
    | CATALOG_NAME
    | SCHEMA_NAME
    | TABLE_NAME
    | COLUMN_NAME
    | CURSOR_NAME
    ;

handlerAction
    : CONTINUE | EXIT | UNDO
    ;

conditionValue
    : numberLiterals | SQLSTATE (VALUE)? stringLiterals | conditionName | SQLWARNING | NOT FOUND | SQLEXCEPTION
    ;

resignalStatement
    : RESIGNAL conditionValue?
      (SET signalInformationItem (COMMA_ signalInformationItem)*)?
    ;

signalStatement
    : SIGNAL conditionValue
      (SET signalInformationItem (COMMA_ signalInformationItem)*)?
    ;

signalInformationItem
    : conditionInformationItemName EQ_ expr
    ;

// DORIS ADDED BEGIN
createJob
    : CREATE JOB jobName ON SCHEDULE jobScheduleExpression (COMMENT string)? DO insert
    ;

createStreamingJob
    : CREATE JOB jobName ON STREAMING (PROPERTIES LP_ jobProps=properties RP_)? (COMMENT string)?
      (DO insert | FROM streamingSourceType LP_ sourceProps=properties RP_ TO DATABASE databaseName (PROPERTIES? LP_ targetProps=properties RP_)?)
    ;

streamingSourceType
    : MYSQL
    | POSTGRES
    ;

jobScheduleExpression
    : AT timestampValue
    | EVERY intervalValue (STARTS timestampValue)? (ENDS timestampValue)?
    ;

resumeJob
    : RESUME JOB WHERE jobName EQ_ stringLiterals
    ;

pauseJob
    : PAUSE JOB WHERE jobName EQ_ stringLiterals
    ;

dropJob
    : DROP JOB WHERE jobName EQ_ stringLiterals
    ;

alterJob
    : ALTER JOB jobName propertiesClause? (DO insert)?
    ;

cancelTask
    : CANCEL TASK WHERE jobName EQ_ stringLiterals AND identifier EQ_ numberLiterals
    ;

cancelMaterializedViewTask
    : CANCEL MATERIALIZED VIEW TASK numberLiterals ON tableName
    ;

resumeSyncJob
    : RESUME SYNC JOB (owner DOT_)? identifier
    ;

pauseSyncJob
    : PAUSE SYNC JOB (owner DOT_)? identifier
    ;

stopSyncJob
    : STOP SYNC JOB (owner DOT_)? identifier
    ;

createSyncJob
    : CREATE SYNC (owner DOT_)? identifier LP_ channelDescription (COMMA_ channelDescription)* RP_ binlogDescription
    ;

channelDescription
    : FROM tableName INTO tableName (LP_ columnNames RP_)?
    ;

binlogDescription
    : FROM BINLOG LP_ properties RP_
    ;
// DORIS ADDED END

prepare
    : PREPARE identifier FROM (stringLiterals | userVariable)
    ;

executeStmt
    : EXECUTE identifier (USING executeVarList)?
    ;

executeVarList
    : userVariable (COMMA_ userVariable)*
    ;

deallocate
    : (DEALLOCATE | DROP) PREPARE identifier
    ;
