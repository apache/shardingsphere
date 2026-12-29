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

grammar DorisDALStatement;

import DorisDMLStatement;

use
    : USE databaseName
    ;

// DORIS ADDED BEGIN
switchCatalog
    : SWITCH catalogName
    ;
// DORIS ADDED END

help
    : HELP textOrIdentifier
    ;

// DORIS ADDED BEGIN
descFunction
    : DESC FUNCTION functionName (LP_ RP_)?
    ;
// DORIS ADDED END

// DORIS CHANGED BEGIN
explain
    : (DESC | DESCRIBE | EXPLAIN)
      (tableName (columnRef | textString)? ALL?
      | explainType? (explainableStatement | FOR CONNECTION connectionId)
      | ANALYZE (FORMAT EQ_ TREE)? (select | delete | update | insert))
    ;
// DORIS CHANGED END

fromDatabase
    : (FROM | IN) databaseName
    ;

fromTable
    : (FROM | IN) tableName
    ;

showLike
    : LIKE stringLiterals
    ;

showWhereClause
    : WHERE expr
    ;

showFilter
    : showLike | showWhereClause
    ;

showProfileType
    : ALL | BLOCK IO | CONTEXT SWITCHES | CPU | IPC | MEMORY | PAGE FAULTS | SOURCE | SWAPS
    ;

setVariable
    : SET optionValueList
    ;

optionValueList
    : optionValueNoOptionType (COMMA_ optionValue)*
    | optionType (internalVariableName EQ_ setExprOrDefault) (COMMA_ optionValue)*
    ;

optionValueNoOptionType
    : internalVariableName equal setExprOrDefault
    | userVariable equal expr
    | setSystemVariable equal setExprOrDefault
    | NAMES (equal expr | charsetName collateClause? | DEFAULT)
    ;

// DORIS ADDED BEGIN
unsetVariable
    : UNSET optionType? VARIABLE (LP_ unsetVariableName RP_ | unsetVariableName)
    ;

unsetVariableName
    : internalVariableName | ALL
    ;
// DORIS ADDED END

equal
    : EQ_ | ASSIGNMENT_
    ;

optionValue
    : optionType internalVariableName EQ_ setExprOrDefault | optionValueNoOptionType
    ;

showBinaryLogs
    : SHOW (BINARY | MASTER) LOGS
    ;

showBinlogEvents
    : SHOW BINLOG EVENTS (IN logName)? (FROM NUMBER_)? limitClause?
    ;

showCharacterSet
    : SHOW CHARACTER SET showFilter?
    ;

showCollation
    : SHOW COLLATION showFilter?
    ;

showColumns
    : SHOW EXTENDED? FULL? (COLUMNS | FIELDS) fromTable fromDatabase? showFilter?
    ;

showCreateDatabase
    : SHOW CREATE (DATABASE | SCHEMA) ifNotExists? databaseName
    ;

showCreateEvent
    : SHOW CREATE EVENT eventName
    ;

showCreateFunction
    : SHOW CREATE FUNCTION functionName
    ;

showCreateProcedure
    : SHOW CREATE PROCEDURE procedureName
    ;

// DORIS CHANGED BEGIN
showCreateTable
    : SHOW BRIEF? CREATE TABLE tableName
    ;
// DORIS CHANGED END

// DORIS ADDED BEGIN
showCreateRoutineLoad
    : SHOW ALL? CREATE ROUTINE LOAD FOR qualifiedJobName
    ;
// DORIS ADDED END

showCreateTrigger
    : SHOW CREATE TRIGGER triggerName
    ;

showCreateUser
    : SHOW CREATE USER username
    ;

showCreateView
    : SHOW CREATE VIEW viewName
    ;

// DORIS CHANGED BEGIN
showDatabases
    : SHOW (DATABASES | SCHEMAS) (FROM catalogName)? showFilter?
    ;
// DORIS CHANGED END

// DORIS ADDED BEGIN
showDatabase
    : SHOW DATABASE NUMBER_
    ;
// DORIS ADDED END

showEngine
    : SHOW ENGINE engineRef (STATUS | MUTEX)
    ;

showEngines
    : SHOW STORAGE? ENGINES
    ;

showErrors
    : SHOW (COUNT LP_ ASTERISK_ RP_)? ERRORS limitClause?
    ;

showEvents
    : SHOW EVENTS fromDatabase? showFilter?
    ;

showFunctionCode
    : SHOW FUNCTION CODE functionName
    ;

// DORIS ADDED BEGIN
showFunctions
    : SHOW GLOBAL FULL? FUNCTIONS showLike?
    | SHOW FULL? BUILTIN? FUNCTIONS fromDatabase? showLike?
    ;
// DORIS ADDED END

showFunctionStatus
    : SHOW FUNCTION STATUS showFilter?
    ;

showGrants
    : SHOW GRANTS (FOR (username | roleName) (USING roleName (COMMA_ roleName)*)?)?
    ;

showIndex
    : SHOW EXTENDED? (INDEX | INDEXES | KEYS) fromTable fromDatabase? showWhereClause?
    ;

// DORIS ADDED BEGIN
showBuildIndex
    : SHOW BUILD INDEX fromDatabase? showWhereClause? orderByClause? limitClause?
    ;

showAlterTable
    : SHOW ALTER TABLE (COLUMN | ROLLUP)? fromDatabase? showWhereClause? orderByClause? limitClause?
    ;
// DORIS ADDED END

showMasterStatus
    : SHOW MASTER STATUS
    ;

showOpenTables
    : SHOW OPEN TABLES fromDatabase? showFilter?
    ;

showPlugins
    : SHOW PLUGINS
    ;

showPrivileges
    : SHOW PRIVILEGES
    ;

showProcedureCode
    : SHOW PROCEDURE CODE functionName
    ;

showProcedureStatus
    : SHOW PROCEDURE STATUS showFilter?
    ;

showProcesslist
    : SHOW FULL? PROCESSLIST
    ;

showProfile
    : SHOW PROFILE (showProfileType (COMMA_ showProfileType)*)? (FOR QUERY NUMBER_)? limitClause?
    ;

showProfiles
    : SHOW PROFILES
    ;

showRelaylogEvent
    : SHOW RELAYLOG EVENTS (IN logName)? (FROM NUMBER_)? limitClause? (FOR CHANNEL channelName)?
    ;

showReplicas
    : SHOW REPLICAS
    ;

showSlaveHosts
    : SHOW SLAVE HOSTS
    ;

showReplicaStatus
    : SHOW REPLICA STATUS (FOR CHANNEL channelName)?
    ;

showSlaveStatus
    : SHOW SLAVE STATUS (FOR CHANNEL channelName)?
    ;

showStatus
    : SHOW (GLOBAL | SESSION)? STATUS showFilter?
    ;

showTableStatus
    : SHOW TABLE STATUS fromDatabase? showFilter?
    ;

// DORIS ADDED BEGIN
showTable
    : SHOW TABLE NUMBER_
    ;
// DORIS ADDED END

showTables
    : SHOW EXTENDED? FULL? TABLES fromDatabase? showFilter?
    ;

showTriggers
    : SHOW TRIGGERS fromDatabase? showFilter?
    ;

showVariables
    : SHOW (GLOBAL | SESSION)? VARIABLES showFilter?
    ;

showWarnings
    : SHOW (COUNT LP_ ASTERISK_ RP_)? WARNINGS limitClause?
    ;

showCharset
    : SHOW CHARSET
    ;

// DORIS ADDED BEGIN
showDataTypes
    : SHOW DATA TYPES
    ;

showData
    : SHOW DATA (FROM tableName)? orderByClause?
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
showDataSkew
    : SHOW DATA SKEW fromTable (PARTITION LP_ partitionName (COMMA_ partitionName)* RP_)?
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
showTrash
    : SHOW TRASH (ON (LP_ string (COMMA_ string)* RP_ | string))?
    ;

showFile
    : SHOW FILE fromDatabase?
    ;

showEncryptKeys
    : SHOW ENCRYPTKEYS fromDatabase? showLike?
    ;
// DORIS ADDED END

setCharacter
    : SET (CHARACTER SET | CHARSET) (charsetName | DEFAULT)
    ;

// DORIS ADDED BEGIN
sync
    : SYNC
    ;
// DORIS ADDED END

clone
    : CLONE cloneAction
    ;

cloneAction
    : LOCAL DATA DIRECTORY EQ_? cloneDir
    | INSTANCE FROM cloneInstance IDENTIFIED BY string (DATA DIRECTORY EQ_? cloneDir)? (REQUIRE NO? SSL)?
    ;

createLoadableFunction
    : CREATE AGGREGATE? FUNCTION functionName RETURNS (STRING | INTEGER | INT | REAL | DECIMAL | DEC) SONAME shardLibraryName
    ;

install
    : installComponent | installPlugin
    ;

uninstall
    : uninstallComponent | uninstallPlugin
    ;

installComponent
    : INSTALL COMPONENT componentName (COMMA_ componentName)*
      (SET (GLOBAL | PERSIST)? internalVariableName EQ_ setExprOrDefault (COMMA_ (GLOBAL | PERSIST)? internalVariableName EQ_ setExprOrDefault)*)?
    ;

// DORIS CHANGED BEGIN
installPlugin
    : INSTALL PLUGIN (pluginName SONAME shardLibraryName | FROM pluginSource (PROPERTIES LP_ pluginPropertiesList RP_)?)
    ;
// DORIS CHANGED END

// DORIS ADDED BEGIN
pluginSource
    : identifier | string
    ;

pluginPropertiesList
    : pluginProperty (COMMA_ pluginProperty)*
    ;

pluginProperty
    : pluginPropertyKey EQ_ pluginPropertyValue
    ;

pluginPropertyKey
    : identifier | string
    ;

pluginPropertyValue
    : literals | identifier
    ;
// DORIS ADDED END

uninstallComponent
    : UNINSTALL COMPONENT componentName (COMMA_ componentName)*
    ;

uninstallPlugin
    : UNINSTALL PLUGIN pluginName
    ;

// DORIS CHANGED BEGIN
analyzeTable
    : ANALYZE (NO_WRITE_TO_BINLOG | LOCAL)? tableOrTables tableList (LP_ columnNames RP_)? analyzeOption* histogram?
    ;
// DORIS CHANGED END

// DORIS ADDED BEGIN
analyzeOption
    : WITH SYNC
    | WITH SAMPLE (PERCENT | ROWS) numberLiterals
    ;
// DORIS ADDED END

histogram
    : UPDATE HISTOGRAM ON columnNames (WITH NUMBER_ BUCKETS | USING DATA string)?
    | DROP HISTOGRAM ON columnNames
    ;

checkTable
    : CHECK tableOrTables tableList checkTableOption?
    ;

checkTableOption
    : FOR UPGRADE | QUICK | FAST | MEDIUM | EXTENDED | CHANGED
    ;

checksumTable
    : CHECKSUM tableOrTables tableList (QUICK | EXTENDED)?
    ;

optimizeTable
    : OPTIMIZE (NO_WRITE_TO_BINLOG | LOCAL)? tableOrTables tableList
    ;

repairTable
    : REPAIR (NO_WRITE_TO_BINLOG | LOCAL)? tableOrTables tableList QUICK? EXTENDED? USE_FRM?
    ;

alterResourceGroup
    : ALTER RESOURCE GROUP groupName (VCPU EQ_? vcpuSpec (COMMA_ vcpuSpec)*)? (THREAD_PRIORITY EQ_? NUMBER_)?
      (ENABLE | DISABLE FORCE?)?
    ;

// DORIS ADDED BEGIN
alterResource
    : ALTER RESOURCE resourceName PROPERTIES LP_ propertyAssignments RP_
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
createResource
    : CREATE EXTERNAL? RESOURCE resourceName PROPERTIES LP_ propertyAssignments RP_
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
resourceName
    : identifier | string
    ;

propertyAssignments
    : propertyAssignment (COMMA_ propertyAssignment)*
    ;

propertyAssignment
    : propertyKey EQ_ propertyValue
    ;

propertyKey
    : identifier | string
    ;

propertyValue
    : literals | identifier
    ;

adminCleanTrash
    : ADMIN CLEAN TRASH (ON LP_ string (COMMA_ string)* RP_)?
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
cleanAllProfile
    : CLEAN ALL PROFILE
    ;

planReplayerPlay
    : PLAN REPLAYER PLAY DOUBLE_QUOTED_TEXT
    ;

recover
    : RECOVER DATABASE databaseName NUMBER_? (AS identifier)? #recoverDatabase
    | RECOVER TABLE tableName NUMBER_? (AS identifier)? #recoverTable
    | RECOVER PARTITION partitionName NUMBER_? (AS identifier)? FROM tableName (AS identifier)? #recoverPartition
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
dorisAlterSystem
    : ALTER SYSTEM dorisAlterSystemAction
    ;

dorisAlterSystemAction
    : ADD FOLLOWER string
    | ADD OBSERVER string
    | DROP FOLLOWER string
    | DROP OBSERVER string
    ;

adminSetReplicaStatus
    : ADMIN SET REPLICA STATUS propertiesClause
    ;

adminSetReplicaVersion
    : ADMIN SET REPLICA VERSION propertiesClause
    ;

adminCopyTablet
    : ADMIN COPY TABLET NUMBER_ propertiesClause?
    ;

adminCheckTablet
    : ADMIN CHECK TABLET LP_ NUMBER_ (COMMA_ NUMBER_)* RP_ propertiesClause
    ;

adminSetPartitionVersion
    : ADMIN SET TABLE tableName PARTITION VERSION propertiesClause
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
adminSetTableStatus
    : ADMIN SET TABLE tableName STATUS propertiesClause
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
adminRebalanceDisk
    : ADMIN REBALANCE DISK (ON LP_ string (COMMA_ string)* RP_)?
    ;

adminCancelRebalanceDisk
    : ADMIN CANCEL REBALANCE DISK (ON LP_ string (COMMA_ string)* RP_)?
    ;

adminRepair
    : ADMIN REPAIR TABLE tableName (PARTITION LP_ partitionName (COMMA_ partitionName)* RP_)?
    ;

adminCancelRepair
    : ADMIN CANCEL REPAIR TABLE tableName (PARTITION LP_ partitionName (COMMA_ partitionName)* RP_)?
    ;

createSqlBlockRule
    : CREATE SQL_BLOCK_RULE ruleName propertiesClause
    ;

alterSqlBlockRule
    : ALTER SQL_BLOCK_RULE ruleName propertiesClause
    ;

dropSqlBlockRule
    : DROP SQL_BLOCK_RULE ruleNames
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
showResources
    : SHOW RESOURCES (showResourcesWhereClause | showLike)? orderByClause? limitClause?
    ;

showResourcesWhereClause
    : WHERE showResourcesWhereCondition
    ;

showResourcesWhereCondition
    : showResourcesNameWhereCondition showResourcesResourceTypeWhereCondition?
    | showResourcesResourceTypeWhereCondition
    ;

showResourcesNameWhereCondition
    : NAME (EQ_ | LIKE) string
    ;

showResourcesResourceTypeWhereCondition
    : RESOURCETYPE EQ_ string
    ;

showTransaction
    : SHOW TRANSACTION fromDatabase? showWhereClause?
    ;
// DORIS ADDED END

// DORIS ADDED BEGIN
showSqlBlockRule
    : SHOW SQL_BLOCK_RULE (FOR ruleName)?
    ;

showLoadWarnings
    : SHOW LOAD WARNINGS (FROM databaseName)? (WHERE showLoadWarningsWhereCondition)?
    ;

showLoadWarningsWhereCondition
    : LABEL EQ_ string
    | LOAD_JOB_ID EQ_ string
    ;

showLoad
    : SHOW LOAD (FROM databaseName)? showWhereClause? orderByClause? limitClause?
    ;

showStreamLoad
    : SHOW STREAM LOAD (FROM databaseName)? showWhereClause? orderByClause? limitClause?
    ;

showCreateLoad
    : SHOW CREATE LOAD FOR identifier
    ;

showRoutineLoadTask
    : SHOW ROUTINE LOAD TASK showWhereClause
    ;

showRoutineLoad
    : SHOW ALL? ROUTINE LOAD (FOR qualifiedJobName)?
    ;

qualifiedJobName
    : (owner DOT_)? name
    ;

ruleName
    : identifier
    ;

ruleNames
    : ruleName (COMMA_ ruleName)*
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

vcpuSpec
    : NUMBER_ | NUMBER_ MINUS_ NUMBER_
    ;

createResourceGroup
    : CREATE RESOURCE GROUP groupName TYPE EQ_ (SYSTEM | USER) (VCPU EQ_? vcpuSpec (COMMA_ vcpuSpec)*)?
      (THREAD_PRIORITY EQ_? numberLiterals)? (ENABLE | DISABLE)?
    ;

// DORIS ADDED BEGIN
createWorkloadGroup
    : CREATE WORKLOAD GROUP ifNotExists? groupName propertiesClause
    ;
// DORIS ADDED END

dropResourceGroup
    : DROP RESOURCE GROUP groupName FORCE?
    ;

// DORIS ADDED BEGIN
dropRepository
    : DROP REPOSITORY repositoryName
    ;

createRepository
    : CREATE (READ ONLY)? REPOSITORY repositoryName
      WITH (S3 | HDFS)
      ON LOCATION string
      propertiesClause
    ;
// DORIS ADDED END

setResourceGroup
    : SET RESOURCE GROUP groupName (FOR NUMBER_ (COMMA_ NUMBER_)*)?
    ;

// DORIS ADDED BEGIN
showQueryStats
    : SHOW QUERY STATS (FOR databaseName | fromTable)? ALL? VERBOSE?
    ;

showProc
    : SHOW PROC string
    ;

showSyncJob
    : SHOW SYNC JOB (FROM databaseName)?
    ;
// DORIS ADDED END

binlog
    : BINLOG stringLiterals
    ;

cacheIndex
    : CACHE INDEX (cacheTableIndexList (COMMA_ cacheTableIndexList)* | tableName PARTITION LP_ partitionList RP_) IN (identifier | DEFAULT)
    ;

cacheTableIndexList
    : tableName ((INDEX | KEY) LP_ indexName (COMMA_ indexName)* RP_)?
    ;

// DORIS CHANGED BEGIN
partitionList
    : partitionName (COMMA_ partitionName)* | ALL
    ;
// DORIS CHANGED END

flush
    : FLUSH (NO_WRITE_TO_BINLOG | LOCAL)? (flushOption (COMMA_ flushOption)* | tablesOption)
    ;

flushOption
    : BINARY LOGS | ENGINE LOGS | ERROR LOGS | GENERAL LOGS | HOSTS | LOGS | PRIVILEGES | OPTIMIZER_COSTS
    | RELAY LOGS (FOR CHANNEL channelName)? | SLOW LOGS | STATUS | USER_RESOURCES
    ;

tablesOption
    : (TABLES | TABLE)
    | (TABLES | TABLE) tableName (COMMA_ tableName)*
    | (TABLES | TABLE) WITH READ LOCK
    | (TABLES | TABLE) tableName (COMMA_ tableName)* WITH READ LOCK
    | (TABLES | TABLE) tableName (COMMA_ tableName)* FOR EXPORT
    ;

// DORIS CHANGED BEGIN
kill
    : KILL (CONNECTION | QUERY)? (AT_? IDENTIFIER_ | NUMBER_)
    ;
// DORIS CHANGED END

loadIndexInfo
    : LOAD INDEX INTO CACHE loadTableIndexList (COMMA_ loadTableIndexList)*
    ;

loadTableIndexList
    : tableName (PARTITION LP_ partitionList RP_)? ((INDEX | KEY) LP_ indexName (COMMA_ indexName)* RP_)? (IGNORE LEAVES)?
    ;

resetStatement
    : RESET resetOption (COMMA_ resetOption)*
    | resetPersist
    ;

resetOption
    : MASTER (TO binaryLogFileIndexNumber)?
    | SLAVE ALL? channelOption?
    | REPLICA
    | QUERY CACHE
    ;

resetPersist
    : RESET PERSIST (ifExists? identifier)?
    ;

restart
    : RESTART
    ;

shutdown
    : SHUTDOWN
    ;

explainType
    : (FORMAT EQ_ formatName | EXTENDED | PARTITIONS)
    ;

explainableStatement
    : select | delete | insert | replace | update
    ;

formatName
    : TRADITIONAL | JSON | TREE
    ;

delimiter
    : DELIMITER delimiterName
    ;

change
    : changeMasterTo | changeReplicationFilter
    ;

changeMasterTo
    : CHANGE MASTER TO masterDefs  channelOption?
    ;

changeReplicationFilter
    : CHANGE REPLICATION FILTER filterDefs channelOption?
    ;

changeReplicationSourceTo
    : CHANGE REPLICATION SOURCE TO changeReplicationSourceOptionDefs channelOption?
    ;

startSlave
    : START SLAVE threadTypes? utilOption? connectionOptions channelOption?
    ;

stopSlave
    : STOP SLAVE threadTypes channelOption*
    ;

startReplica
    : START REPLICA threadTypes? utilOption? connectionOptions? channelOption?
    ;

groupReplication
    : startGroupReplication | stopGroupReplication
    ;

startGroupReplication
    : START GROUP_REPLICATION
    ;

stopGroupReplication
    : STOP GROUP_REPLICATION
    ;

purgeBinaryLog
    : PURGE (BINARY | MASTER) LOGS (TO logName | BEFORE datetimeExpr)
    ;

threadTypes
    : threadType+
    ;

threadType
    : RELAY_THREAD | SQL_THREAD
    ;

utilOption
    : UNTIL ((SQL_BEFORE_GTIDS | SQL_AFTER_GTIDS) EQ_ identifier
      | MASTER_LOG_FILE EQ_ string COMMA_ MASTER_LOG_POS EQ_ NUMBER_
      | RELAY_LOG_FILE EQ_ string COMMA_ RELAY_LOG_POS  EQ_ NUMBER_
      | SQL_AFTER_MTS_GAPS)
    ;

connectionOptions
    : (USER EQ_ string)? (PASSWORD EQ_ string)? (DEFAULT_AUTH EQ_ string)? (PLUGIN_DIR EQ_ string)?
    ;

masterDefs
    : masterDef (COMMA_ masterDef)*
    ;

masterDef
    : MASTER_BIND EQ_ string
    | MASTER_HOST EQ_ string
    | MASTER_USER EQ_ string
    | MASTER_PASSWORD EQ_ string
    | MASTER_PORT EQ_ NUMBER_
    | PRIVILEGE_CHECKS_USER EQ_ (ACCOUNT | NULL)
    | REQUIRE_ROW_FORMAT EQ_ NUMBER_
    | MASTER_CONNECT_RETRY EQ_ NUMBER_
    | MASTER_RETRY_COUNT EQ_ NUMBER_
    | MASTER_DELAY EQ_ NUMBER_
    | MASTER_HEARTBEAT_PERIOD EQ_ NUMBER_
    | MASTER_LOG_FILE EQ_ string
    | MASTER_LOG_POS EQ_ NUMBER_
    | MASTER_AUTO_POSITION EQ_ NUMBER_
    | RELAY_LOG_FILE EQ_ string
    | RELAY_LOG_POS EQ_ NUMBER_
    | MASTER_COMPRESSION_ALGORITHM EQ_ string
    | MASTER_ZSTD_COMPRESSION_LEVEL EQ_ NUMBER_
    | MASTER_SSL EQ_ NUMBER_
    | MASTER_SSL_CA EQ_ string
    | MASTER_SSL_CAPATH EQ_ string
    | MASTER_SSL_CERT EQ_ string
    | MASTER_SSL_CRL EQ_ string
    | MASTER_SSL_CRLPATH EQ_ string
    | MASTER_SSL_KEY EQ_ string
    | MASTER_SSL_CIPHER EQ_ string
    | MASTER_SSL_VERIFY_SERVER_CERT EQ_ NUMBER_
    | MASTER_TLS_VERSION EQ_ string
    | MASTER_TLS_CIPHERSUITES EQ_ string
    | MASTER_PUBLIC_KEY_PATH EQ_ string
    | GET_MASTER_PUBLIC_KEY EQ_ NUMBER_
    | IGNORE_SERVER_IDS EQ_ LP_ ignoreServerIds? RP_
    ;

ignoreServerIds
    : ignoreServerId (COMMA_ ignoreServerId)
    ;

ignoreServerId
    : NUMBER_
    ;

filterDefs
    : filterDef (COMMA_ filterDef)*
    ;

filterDef
    : REPLICATE_DO_DB EQ_ LP_ databaseNames? RP_
    | REPLICATE_IGNORE_DB EQ_ LP_ databaseNames? RP_
    | REPLICATE_DO_TABLE EQ_ LP_ tableList? RP_
    | REPLICATE_IGNORE_TABLE EQ_ LP_ tableList? RP_
    | REPLICATE_WILD_DO_TABLE EQ_ LP_ wildTables? RP_
    | REPLICATE_WILD_IGNORE_TABLE EQ_ LP_ wildTables? RP_
    | REPLICATE_REWRITE_DB EQ_ LP_ databasePairs? RP_
    ;

wildTables
    : wildTable (COMMA_ wildTable)*
    ;

wildTable
    : string
    ;

changeReplicationSourceOptionDefs
    : changeReplicationSourceOption (COMMA_ changeReplicationSourceOption)*
    ;

changeReplicationSourceOption
    : SOURCE_BIND EQ_ string
    | SOURCE_HOST EQ_ string
    | SOURCE_USER EQ_ string
    | SOURCE_PASSWORD EQ_ string
    | SOURCE_PORT EQ_ NUMBER_
    | PRIVILEGE_CHECKS_USER EQ_ (NULL | ACCOUNT)
    | REQUIRE_ROW_FORMAT EQ_ NUMBER_
    | REQUIRE_TABLE_PRIMARY_KEY_CHECK EQ_ tablePrimaryKeyCheckDef
    | ASSIGN_GTIDS_TO_ANONYMOUS_TRANSACTIONS EQ_ assignGtidsToAnonymousTransactionsDef
    | SOURCE_LOG_FILE EQ_ string
    | SOURCE_LOG_POS EQ_ NUMBER_
    | SOURCE_AUTO_POSITION EQ_ NUMBER_
    | RELAY_LOG_FILE EQ_ string
    | RELAY_LOG_POS EQ_ NUMBER_
    | SOURCE_HEARTBEAT_PERIOD EQ_ NUMBER_
    | SOURCE_CONNECT_RETRY EQ_ NUMBER_
    | SOURCE_RETRY_COUNT EQ_ NUMBER_
    | SOURCE_CONNECTION_AUTO_FAILOVER EQ_ NUMBER_
    | SOURCE_DELAY EQ_ NUMBER_
    | SOURCE_COMPRESSION_ALGORITHMS EQ_ string
    | SOURCE_ZSTD_COMPRESSION_LEVEL EQ_ NUMBER_
    | SOURCE_SSL EQ_ NUMBER_
    | SOURCE_SSL_CA EQ_ string
    | SOURCE_SSL_CAPATH EQ_ string
    | SOURCE_SSL_CERT EQ_ string
    | SOURCE_SSL_CRL EQ_ string
    | SOURCE_SSL_CRLPATH EQ_ string
    | SOURCE_SSL_KEY EQ_ string
    | SOURCE_SSL_CIPHER EQ_ string
    | SOURCE_SSL_VERIFY_SERVER_CERT EQ_ NUMBER_
    | SOURCE_TLS_VERSION EQ_ string
    | SOURCE_TLS_CIPHERSUITES EQ_ string
    | SOURCE_PUBLIC_KEY_PATH EQ_ string
    | GET_SOURCE_PUBLIC_KEY EQ_ NUMBER_
    | NETWORK_NAMESPACE EQ_ string
    | IGNORE_SERVER_IDS EQ_ LP_ ignoreServerIds? RP_
    | GTID_ONLY EQ_ NUMBER_
    ;

tablePrimaryKeyCheckDef
    : (STREAM | ON | OFF | GENERATE)
    ;

assignGtidsToAnonymousTransactionsDef
    : (OFF | LOCAL | string)
    ;

// DORIS ADDED BEGIN
refresh
    : REFRESH (LDAP (ALL | (FOR identifier)?)? | CATALOG identifier | DATABASE (identifier DOT_)? identifier | TABLE ((identifier DOT_)? (identifier DOT_)?)? identifier)
    ;

backup
    : BACKUP GLOBAL? SNAPSHOT (databaseName DOT_)? identifier TO repositoryName backupScope? propertiesClause?
    ;

backupScope
    : (ON | EXCLUDE) LP_ backupTableSpec (COMMA_ backupTableSpec)* RP_
    ;

backupTableSpec
    : tableName (PARTITION LP_ partitionList RP_)?
    ;

cancelBackup
    : CANCEL GLOBAL? BACKUP (FROM databaseName)?
    ;

cancelLoadStatement
    : CANCEL LOAD (FROM databaseName)? (WHERE cancelLoadWhereCondition)?
    ;

cancelLoadWhereCondition
    : LABEL EQ_ string
    | LABEL LIKE string
    | STATE EQ_ string
    ;
// DORIS ADDED END

show
    : showDatabases
    // DORIS ADDED BEGIN
    | showDatabase
    // DORIS ADDED END
    | showTables
    | showTableStatus
    // DORIS ADDED BEGIN
    | showTable
    // DORIS ADDED END
    | showBinaryLogs
    | showColumns
    | showIndex
    // DORIS ADDED BEGIN
    | showBuildIndex
    | showAlterTable
    // DORIS ADDED END
    | showCreateDatabase
    | showCreateTable
    | showBinlogEvents
    | showCharacterSet
    | showCollation
    | showCreateEvent
    | showCreateFunction
    | showCreateProcedure
    // DORIS ADDED BEGIN
    | showCreateRoutineLoad
    | showLoadWarnings
    | showLoad
    | showStreamLoad
    | showCreateLoad
    // DORIS ADDED END
    | showCreateTrigger
    | showCreateUser
    | showCreateView
    | showEngine
    | showEngines
    | showCharset
    | showErrors
    | showEvents
    | showFunctionCode
    // DORIS ADDED BEGIN
    | showFunctions
    // DORIS ADDED END
    | showFunctionStatus
    | showGrants
    | showMasterStatus
    | showPlugins
    | showOpenTables
    | showPrivileges
    | showProcedureCode
    | showProcesslist
    | showProfile
    | showProcedureStatus
    | showProfiles
    // DORIS ADDED BEGIN
    | showQueryStats
    // DORIS ADDED END
    | showSlaveHosts
    | showSlaveStatus
    | showRelaylogEvent
    | showStatus
    | showTriggers
    | showWarnings
    | showVariables
    | showReplicas
    | showReplicaStatus
    // DORIS ADDED BEGIN
    | showSqlBlockRule
    | showRoutineLoadTask
    | showRoutineLoad
    | showProc
    | showSyncJob
    | showDataTypes
    | showData
    | showFile
    | showEncryptKeys
    | showTrash
    | showResources
    | showTransaction
    | showDataSkew
    // DORIS ADDED END
    ;
