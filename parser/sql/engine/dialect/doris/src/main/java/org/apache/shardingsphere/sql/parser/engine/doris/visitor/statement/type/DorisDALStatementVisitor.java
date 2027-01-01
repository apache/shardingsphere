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

package org.apache.shardingsphere.sql.parser.engine.doris.visitor.statement.type;

import org.antlr.v4.runtime.tree.TerminalNode;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.sql.parser.api.ASTNode;
import org.apache.shardingsphere.sql.parser.api.visitor.statement.type.DALStatementVisitor;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AdminCancelRebalanceDiskContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AdminCancelRepairContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AdminCheckTabletContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AdminCleanTrashContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AdminCopyTabletContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AdminRebalanceDiskContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AdminRepairContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AdminSetPartitionVersionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AdminSetReplicaStatusContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AdminSetReplicaVersionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AdminSetTableStatusContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AlterResourceContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AlterResourceGroupContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AlterSqlBlockRuleContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.AnalyzeTableContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.BackupContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.BackupTableSpecContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.BinaryLogFileIndexNumberContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.BinlogContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CacheIndexContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CacheTableIndexListContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CancelBackupContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CancelLoadStatementContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CancelLoadWhereConditionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ChangeMasterToContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ChangeReplicationSourceToContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ChannelOptionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CheckTableContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ChecksumTableContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CleanAllProfileContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CloneActionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CloneContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CloneInstanceContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CreateLoadableFunctionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CreateRepositoryContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CreateResourceContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CreateResourceGroupContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CreateSqlBlockRuleContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.CreateWorkloadGroupContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.DelimiterContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.DescFunctionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.DorisAlterSystemActionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.DorisAlterSystemContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.DropRepositoryContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.DropResourceGroupContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.DropSqlBlockRuleContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ExplainContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ExplainableStatementContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.FlushContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.FromDatabaseContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.FromTableContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.HelpContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.IndexNameContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.InstallComponentContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.InstallPluginContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.KillContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.LoadIndexInfoContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.LoadTableIndexListContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.OptimizeTableContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.OptionTypeContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.OptionValueContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.OptionValueListContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.OptionValueNoOptionTypeContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.PartitionListContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.PartitionNameContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.PlanReplayerPlayContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.PluginPropertiesListContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.PluginPropertyContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.PluginPropertyKeyContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.PluginPropertyValueContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.PluginSourceContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.PropertiesClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.PropertyAssignmentContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.PropertyContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.PropertyKeyContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.PropertyValueContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.QualifiedJobNameContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.RecoverDatabaseContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.RecoverPartitionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.RecoverTableContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.RefreshContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.RepairTableContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.RepositoryNameContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ResetOptionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ResetPersistContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ResetStatementContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ResourceNameContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.RestartContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.RuleNameContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.SetCharacterContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.SetResourceGroupContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.SetVariableContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowAlterTableContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowBinaryLogsContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowBinlogEventsContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowBuildIndexContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowCharacterSetContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowCharsetContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowCollationContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowColumnsContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowCreateDatabaseContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowCreateEventContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowCreateFunctionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowCreateLoadContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowCreateProcedureContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowCreateRoutineLoadContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowCreateTableContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowCreateTriggerContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowCreateUserContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowCreateViewContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowDataContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowDataSkewContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowDataTypesContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowDatabaseContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowDatabasesContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowEncryptKeysContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowEngineContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowEnginesContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowErrorsContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowEventsContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowFileContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowFilterContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowFunctionCodeContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowFunctionStatusContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowFunctionsContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowGrantsContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowIndexContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowLikeContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowLoadContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowLoadWarningsContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowLoadWarningsWhereConditionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowMasterStatusContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowOpenTablesContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowPluginsContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowPrivilegesContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowProcContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowProcedureCodeContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowProcedureStatusContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowProcesslistContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowProfileContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowProfilesContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowQueryStatsContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowRelaylogEventContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowReplicaStatusContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowReplicasContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowResourcesContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowResourcesNameWhereConditionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowResourcesResourceTypeWhereConditionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowResourcesWhereClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowRoutineLoadContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowRoutineLoadTaskContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowSlaveHostsContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowSlaveStatusContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowSqlBlockRuleContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowStatusContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowStreamLoadContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowSyncJobContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowTableContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowTableStatusContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowTablesContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowTransactionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowTrashContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowTriggersContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowVariablesContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowWarningsContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShowWhereClauseContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.ShutdownContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.StartSlaveContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.StopSlaveContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.SwitchCatalogContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.SyncContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.TablesOptionContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.UninstallComponentContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.UninstallPluginContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.UnsetVariableContext;
import org.apache.shardingsphere.sql.parser.autogen.DorisStatementParser.UseContext;
import org.apache.shardingsphere.sql.parser.engine.doris.visitor.statement.DorisStatementVisitor;
import org.apache.shardingsphere.sql.parser.engine.exception.SQLParsingException;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.BackupTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.CacheTableIndexSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.CloneActionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.CloneInstanceSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.FromDatabaseSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.FromTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.JobNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.LoadNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.LoadTableIndexSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.PartitionDefinitionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.PartitionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.RepositoryNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.ResetMasterOptionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.ResetOptionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.ResetSlaveOptionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.RuleNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.ShowFilterSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.ShowLikeSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.ShowResourcesNameConditionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.ShowResourcesResourceTypeConditionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.VariableAssignSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dal.VariableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.index.IndexSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.property.PropertiesSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.property.PropertySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.ddl.routine.FunctionNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.column.ColumnSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.ExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.FunctionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.OrderBySegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.pagination.limit.LimitSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.predicate.WhereSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.DatabaseSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.OwnerSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dal.AnalyzeTableStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dal.ExplainStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dal.RefreshStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dal.SetStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dal.ShowAlterTableStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dal.ShowBuildIndexStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dal.UnsetVariableStatement;
import org.apache.shardingsphere.sql.parser.statement.core.util.SQLUtils;
import org.apache.shardingsphere.sql.parser.statement.core.value.collection.CollectionValue;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.apache.shardingsphere.sql.parser.statement.core.value.literal.LiteralValue;
import org.apache.shardingsphere.sql.parser.statement.core.value.literal.impl.BooleanLiteralValue;
import org.apache.shardingsphere.sql.parser.statement.core.value.literal.impl.DateTimeLiteralValue;
import org.apache.shardingsphere.sql.parser.statement.core.value.literal.impl.NullLiteralValue;
import org.apache.shardingsphere.sql.parser.statement.core.value.literal.impl.NumberLiteralValue;
import org.apache.shardingsphere.sql.parser.statement.core.value.literal.impl.OtherLiteralValue;
import org.apache.shardingsphere.sql.parser.statement.core.value.literal.impl.StringLiteralValue;
import org.apache.shardingsphere.sql.parser.statement.core.value.literal.impl.TemporalLiteralValue;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAdminCancelRebalanceDiskStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAdminCancelRepairStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAdminCheckTabletStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAdminCleanTrashStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAdminCopyTabletStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAdminRebalanceDiskStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAdminRepairStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAdminSetPartitionVersionStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAdminSetReplicaStatusStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAdminSetReplicaVersionStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAdminSetTableStatusStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAlterResourceStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAlterSqlBlockRuleStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisAlterSystemStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisBackupStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisCancelBackupStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisCancelLoadStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisCleanAllProfileStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisCreateRepositoryStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisCreateResourceStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisCreateSqlBlockRuleStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisCreateWorkloadGroupStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisDescFunctionStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisDropRepositoryStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisDropSqlBlockRuleStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisPlanReplayerPlayStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisRecoverStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowCreateLoadStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowCreateRoutineLoadStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowDataStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowDataTypesStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowDatabaseStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowEncryptKeysStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowFileStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowFunctionsStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowLoadStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowLoadWarningsStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowProcStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowResourcesStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowRoutineLoadStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowRoutineLoadTaskStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowSqlBlockRuleStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowStreamLoadStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowSyncJobStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowTableStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowTransactionStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisShowTrashStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisSwitchStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.DorisSyncStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.show.DorisShowDataSkewStatement;
import org.apache.shardingsphere.sql.parser.statement.doris.dal.show.DorisShowQueryStatsStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.MySQLCloneStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.MySQLCreateLoadableFunctionStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.MySQLDelimiterStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.MySQLFlushStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.MySQLHelpStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.MySQLKillStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.MySQLResetPersistStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.MySQLResetStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.MySQLRestartStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.MySQLShutdownStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.MySQLUseStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.component.MySQLInstallComponentStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.component.MySQLUninstallComponentStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.index.MySQLCacheIndexStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.index.MySQLLoadIndexInfoStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.plugin.MySQLInstallPluginStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.plugin.MySQLShowPluginsStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.plugin.MySQLUninstallPluginStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.binlog.MySQLBinlogStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.binlog.MySQLShowBinaryLogsStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.binlog.MySQLShowBinlogEventsStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.opertation.MySQLChangeMasterStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.opertation.MySQLChangeReplicationSourceToStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.opertation.MySQLStartReplicaStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.opertation.MySQLStartSlaveStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.opertation.MySQLStopSlaveStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.show.MySQLShowMasterStatusStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.show.MySQLShowRelayLogEventsStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.show.MySQLShowReplicaStatusStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.show.MySQLShowReplicasStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.show.MySQLShowSlaveHostsStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.show.MySQLShowSlaveStatusStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.replication.show.MySQLShowStatusStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.resource.MySQLAlterResourceGroupStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.resource.MySQLCreateResourceGroupStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.resource.MySQLDropResourceGroupStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.resource.MySQLSetResourceGroupStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.MySQLShowOtherStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.character.MySQLShowCharacterSetStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.character.MySQLShowCollationStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.column.MySQLDescribeStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.column.MySQLShowColumnsStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.database.MySQLShowCreateDatabaseStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.database.MySQLShowDatabasesStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.engine.MySQLShowEngineStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.error.MySQLShowErrorsStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.error.MySQLShowWarningsStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.event.MySQLShowCreateEventStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.event.MySQLShowEventsStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.function.MySQLShowCreateFunctionStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.function.MySQLShowFunctionCodeStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.function.MySQLShowFunctionStatusStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.index.MySQLShowIndexStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.privilege.MySQLShowCreateUserStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.privilege.MySQLShowGrantsStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.privilege.MySQLShowPrivilegesStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.procedure.MySQLShowCreateProcedureStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.procedure.MySQLShowProcedureCodeStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.procedure.MySQLShowProcedureStatusStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.process.MySQLShowProcessListStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.profile.MySQLShowProfileStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.profile.MySQLShowProfilesStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.table.MySQLShowCreateTableStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.table.MySQLShowOpenTablesStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.table.MySQLShowTableStatusStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.table.MySQLShowTablesStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.trigger.MySQLShowCreateTriggerStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.trigger.MySQLShowTriggersStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.variable.MySQLShowVariablesStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.show.view.MySQLShowCreateViewStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.table.MySQLCheckTableStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.table.MySQLChecksumTableStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.table.MySQLOptimizeTableStatement;
import org.apache.shardingsphere.sql.parser.statement.mysql.dal.table.MySQLRepairTableStatement;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Collectors;

/**
 * DAL statement visitor for Doris.
 */
public final class DorisDALStatementVisitor extends DorisStatementVisitor implements DALStatementVisitor {
    
    public DorisDALStatementVisitor(final DatabaseType databaseType) {
        super(databaseType);
    }
    
    @Override
    public ASTNode visitUninstallPlugin(final UninstallPluginContext ctx) {
        return new MySQLUninstallPluginStatement(getDatabaseType(), ((IdentifierValue) visit(ctx.pluginName())).getValue());
    }
    
    @Override
    public ASTNode visitShowCreateDatabase(final ShowCreateDatabaseContext ctx) {
        return new MySQLShowCreateDatabaseStatement(getDatabaseType(), ((DatabaseSegment) visit(ctx.databaseName())).getIdentifier().getValue());
    }
    
    @Override
    public ASTNode visitShowBinaryLogs(final ShowBinaryLogsContext ctx) {
        return new MySQLShowBinaryLogsStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitShowStatus(final ShowStatusContext ctx) {
        MySQLShowStatusStatement result = new MySQLShowStatusStatement(getDatabaseType(), null == ctx.showFilter() ? null : (ShowFilterSegment) visit(ctx.showFilter()));
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowCreateView(final ShowCreateViewContext ctx) {
        // DORIS CHANGED BEGIN
        return new MySQLShowCreateViewStatement(getDatabaseType(), null);
        // DORIS CHANGED END
    }
    
    @Override
    public ASTNode visitShowEngines(final ShowEnginesContext ctx) {
        return new MySQLShowOtherStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitShowEngine(final ShowEngineContext ctx) {
        return new MySQLShowEngineStatement(getDatabaseType(), ctx.engineRef().getText());
    }
    
    @Override
    public ASTNode visitShowCharset(final ShowCharsetContext ctx) {
        return new MySQLShowOtherStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitShowCreateEvent(final ShowCreateEventContext ctx) {
        return new MySQLShowCreateEventStatement(getDatabaseType(), ((IdentifierValue) visit(ctx.eventName())).getValue());
    }
    
    @Override
    public ASTNode visitShowCreateFunction(final ShowCreateFunctionContext ctx) {
        return new MySQLShowCreateFunctionStatement(getDatabaseType(), ((FunctionSegment) visit(ctx.functionName())).getFunctionName());
    }
    
    @Override
    public ASTNode visitShowCreateProcedure(final ShowCreateProcedureContext ctx) {
        return new MySQLShowCreateProcedureStatement(getDatabaseType(), ((IdentifierValue) visit(ctx.procedureName())).getValue());
    }
    
    @Override
    public ASTNode visitShowBinlogEvents(final ShowBinlogEventsContext ctx) {
        return new MySQLShowBinlogEventsStatement(getDatabaseType(), null == ctx.logName() ? null : ctx.logName().getText(),
                null == ctx.limitClause() ? null : (LimitSegment) visit(ctx.limitClause()));
    }
    
    @Override
    public ASTNode visitShowErrors(final ShowErrorsContext ctx) {
        return new MySQLShowErrorsStatement(getDatabaseType(), null == ctx.limitClause() ? null : (LimitSegment) visit(ctx.limitClause()));
    }
    
    @Override
    public ASTNode visitShowWarnings(final ShowWarningsContext ctx) {
        return new MySQLShowWarningsStatement(getDatabaseType(), null == ctx.limitClause() ? null : (LimitSegment) visit(ctx.limitClause()));
    }
    
    @Override
    public ASTNode visitResetStatement(final ResetStatementContext ctx) {
        ResetPersistContext persistContext = ctx.resetPersist();
        return null == persistContext
                ? new MySQLResetStatement(getDatabaseType(),
                        ctx.resetOption().stream().filter(each -> null != each.MASTER() || null != each.SLAVE()).map(each -> (ResetOptionSegment) visit(each)).collect(Collectors.toList()))
                : visit(persistContext);
    }
    
    @Override
    public ASTNode visitResetPersist(final ResetPersistContext ctx) {
        return new MySQLResetPersistStatement(getDatabaseType(), null != ctx.ifExists(), null == ctx.identifier() ? null : new IdentifierValue(ctx.identifier().getText()));
    }
    
    @Override
    public ASTNode visitResetOption(final ResetOptionContext ctx) {
        if (null != ctx.MASTER()) {
            ResetMasterOptionSegment result = new ResetMasterOptionSegment();
            if (null != ctx.binaryLogFileIndexNumber()) {
                result.setBinaryLogFileIndexNumber(((NumberLiteralValue) visit(ctx.binaryLogFileIndexNumber())).getValue().longValue());
            }
            result.setStartIndex(ctx.start.getStartIndex());
            result.setStopIndex(ctx.stop.getStopIndex());
            return result;
        }
        ResetSlaveOptionSegment result = new ResetSlaveOptionSegment();
        if (null != ctx.ALL()) {
            result.setAll(true);
        }
        if (null != ctx.channelOption()) {
            result.setChannelOption(((StringLiteralValue) visit(ctx.channelOption())).getValue());
        }
        result.setStartIndex(ctx.start.getStartIndex());
        result.setStopIndex(ctx.stop.getStopIndex());
        return result;
    }
    
    @Override
    public ASTNode visitChannelOption(final ChannelOptionContext ctx) {
        return visit(ctx.string());
    }
    
    @Override
    public ASTNode visitBinaryLogFileIndexNumber(final BinaryLogFileIndexNumberContext ctx) {
        return new NumberLiteralValue(ctx.getText());
    }
    
    @Override
    public ASTNode visitShowReplicas(final ShowReplicasContext ctx) {
        return new MySQLShowReplicasStatement(getDatabaseType());
    }
    
    @SuppressWarnings("unchecked")
    @Override
    public ASTNode visitRepairTable(final RepairTableContext ctx) {
        return new MySQLRepairTableStatement(getDatabaseType(), ((CollectionValue<SimpleTableSegment>) visit(ctx.tableList())).getValue());
    }
    
    @SuppressWarnings("unchecked")
    @Override
    public ASTNode visitAnalyzeTable(final AnalyzeTableContext ctx) {
        return new AnalyzeTableStatement(getDatabaseType(), ((CollectionValue<SimpleTableSegment>) visit(ctx.tableList())).getValue());
    }
    
    @SuppressWarnings("unchecked")
    @Override
    public ASTNode visitCacheIndex(final CacheIndexContext ctx) {
        IdentifierValue name = null == ctx.DEFAULT() ? (IdentifierValue) visit(ctx.identifier()) : new IdentifierValue(ctx.DEFAULT().getText());
        Collection<CacheTableIndexSegment> tableIndexes = null == ctx.cacheTableIndexList()
                ? Collections.emptyList()
                : ctx.cacheTableIndexList().stream().map(each -> (CacheTableIndexSegment) visit(each)).collect(Collectors.toList());
        PartitionDefinitionSegment partitionDefinition = null == ctx.partitionList()
                ? null
                : new PartitionDefinitionSegment(ctx.tableName().getStart().getStartIndex(), ctx.partitionList().getStop().getStopIndex(), (SimpleTableSegment) visit(ctx.tableName()),
                        ((CollectionValue<PartitionSegment>) visit(ctx.partitionList())).getValue());
        return new MySQLCacheIndexStatement(getDatabaseType(), name, tableIndexes, partitionDefinition);
    }
    
    @Override
    public ASTNode visitCacheTableIndexList(final CacheTableIndexListContext ctx) {
        CacheTableIndexSegment result = new CacheTableIndexSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), (SimpleTableSegment) visit(ctx.tableName()));
        for (IndexNameContext each : ctx.indexName()) {
            result.getIndexes().add((IndexSegment) visitIndexName(each));
        }
        return result;
    }
    
    @Override
    public ASTNode visitPartitionList(final PartitionListContext ctx) {
        CollectionValue<PartitionSegment> result = new CollectionValue<>();
        for (PartitionNameContext each : ctx.partitionName()) {
            result.getValue().add((PartitionSegment) visit(each));
        }
        return result;
    }
    
    @Override
    public ASTNode visitPartitionName(final PartitionNameContext ctx) {
        return new PartitionSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), (IdentifierValue) visit(ctx.identifier()));
    }
    
    @SuppressWarnings("unchecked")
    @Override
    public ASTNode visitChecksumTable(final ChecksumTableContext ctx) {
        return new MySQLChecksumTableStatement(getDatabaseType(), ((CollectionValue<SimpleTableSegment>) visit(ctx.tableList())).getValue());
    }
    
    @Override
    public ASTNode visitFlush(final FlushContext ctx) {
        if (null != ctx.tablesOption()) {
            return visit(ctx.tablesOption());
        }
        return new MySQLFlushStatement(getDatabaseType(), Collections.emptyList(), false);
    }
    
    @Override
    public ASTNode visitTablesOption(final TablesOptionContext ctx) {
        return new MySQLFlushStatement(getDatabaseType(), ctx.tableName().stream().map(each -> (SimpleTableSegment) visit(each)).collect(Collectors.toList()), true);
    }
    
    // DORIS ADDED BEGIN
    @Override
    public ASTNode visitSync(final SyncContext ctx) {
        return new DorisSyncStatement(getDatabaseType());
    }
    // DORIS ADDED END
    
    @Override
    public ASTNode visitKill(final KillContext ctx) {
        // DORIS CHANGED BEGIN
        String processId = getProcessId(ctx);
        return new MySQLKillStatement(getDatabaseType(), processId, null);
        // DORIS CHANGED END
    }
    
    // DORIS ADDED BEGIN
    private String getProcessId(final KillContext ctx) {
        if (null != ctx.NUMBER_()) {
            return ctx.NUMBER_().getText();
        }
        return null == ctx.AT_() ? ctx.IDENTIFIER_().getText() : ctx.AT_().getText() + ctx.IDENTIFIER_().getText();
    }
    // DORIS ADDED END
    
    @Override
    public ASTNode visitLoadIndexInfo(final LoadIndexInfoContext ctx) {
        return new MySQLLoadIndexInfoStatement(getDatabaseType(), ctx.loadTableIndexList().stream().map(each -> (LoadTableIndexSegment) visit(each)).collect(Collectors.toList()));
    }
    
    @SuppressWarnings("unchecked")
    @Override
    public ASTNode visitLoadTableIndexList(final LoadTableIndexListContext ctx) {
        LoadTableIndexSegment result = new LoadTableIndexSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), (SimpleTableSegment) visit(ctx.tableName()));
        if (null != ctx.indexName()) {
            for (IndexNameContext each : ctx.indexName()) {
                result.getIndexes().add((IndexSegment) visitIndexName(each));
            }
        }
        if (null != ctx.partitionList()) {
            result.getPartitions().addAll(((CollectionValue<PartitionSegment>) visit(ctx.partitionList())).getValue());
        }
        return result;
    }
    
    @Override
    public ASTNode visitInstallPlugin(final InstallPluginContext ctx) {
        // DORIS CHANGED BEGIN
        if (null != ctx.pluginName()) {
            return new MySQLInstallPluginStatement(getDatabaseType(), ((IdentifierValue) visit(ctx.pluginName())).getValue());
        }
        String source = getPluginSource(ctx.pluginSource());
        Map<String, String> props = null == ctx.pluginPropertiesList() ? null : extractPluginProperties(ctx.pluginPropertiesList());
        return new MySQLInstallPluginStatement(getDatabaseType(), source, props);
        // DORIS CHANGED END
    }
    
    // DORIS ADDED BEGIN
    private String getPluginSource(final PluginSourceContext ctx) {
        if (null != ctx.identifier()) {
            return ((IdentifierValue) visit(ctx.identifier())).getValue();
        }
        return ((StringLiteralValue) visit(ctx.string())).getValue();
    }
    
    private Map<String, String> extractPluginProperties(final PluginPropertiesListContext ctx) {
        Map<String, String> result = new LinkedHashMap<>();
        for (PluginPropertyContext each : ctx.pluginProperty()) {
            String key = getPluginPropertyKey(each.pluginPropertyKey());
            String value = getPluginPropertyValue(each.pluginPropertyValue());
            result.put(key, value);
        }
        return result;
    }
    
    private String getPluginPropertyKey(final PluginPropertyKeyContext ctx) {
        if (null != ctx.identifier()) {
            return ((IdentifierValue) visit(ctx.identifier())).getValue();
        }
        return ((StringLiteralValue) visit(ctx.string())).getValue();
    }
    
    private String getPluginPropertyValue(final PluginPropertyValueContext ctx) {
        if (null != ctx.identifier()) {
            return ((IdentifierValue) visit(ctx.identifier())).getValue();
        }
        ASTNode result = visit(ctx.literals());
        if (result instanceof LiteralValue) {
            return getLiteralValueAsString((LiteralValue<?>) result);
        }
        return result.toString();
    }
    // DORIS ADDED END
    
    @Override
    public ASTNode visitClone(final CloneContext ctx) {
        return new MySQLCloneStatement(getDatabaseType(), (CloneActionSegment) visit(ctx.cloneAction()));
    }
    
    @Override
    public ASTNode visitCloneAction(final CloneActionContext ctx) {
        CloneActionSegment result = new CloneActionSegment(ctx.start.getStartIndex(), ctx.stop.getStopIndex());
        if (null != ctx.cloneInstance()) {
            CloneInstanceContext cloneInstance = ctx.cloneInstance();
            CloneInstanceSegment cloneInstanceSegment = new CloneInstanceSegment(cloneInstance.start.getStartIndex(), cloneInstance.stop.getStopIndex());
            cloneInstanceSegment.setUsername(((StringLiteralValue) visitUsername(cloneInstance.username())).getValue());
            cloneInstanceSegment.setHostname(((StringLiteralValue) visit(cloneInstance.hostname())).getValue());
            cloneInstanceSegment.setPort(new NumberLiteralValue(cloneInstance.port().NUMBER_().getText()).getValue().intValue());
            cloneInstanceSegment.setPassword(((StringLiteralValue) visit(ctx.string())).getValue());
            if (null != ctx.SSL() && null == ctx.NO()) {
                cloneInstanceSegment.setSslRequired(true);
            }
            result.setCloneInstance(cloneInstanceSegment);
        }
        if (null != ctx.cloneDir()) {
            result.setCloneDir(((StringLiteralValue) visit(ctx.cloneDir())).getValue());
        }
        return result;
    }
    
    @SuppressWarnings("unchecked")
    @Override
    public ASTNode visitOptimizeTable(final OptimizeTableContext ctx) {
        return new MySQLOptimizeTableStatement(getDatabaseType(), ((CollectionValue<SimpleTableSegment>) visit(ctx.tableList())).getValue());
    }
    
    @Override
    public ASTNode visitUse(final UseContext ctx) {
        return new MySQLUseStatement(getDatabaseType(), ((DatabaseSegment) visit(ctx.databaseName())).getIdentifier().getValue());
    }
    
    // DORIS ADDED BEGIN
    @Override
    public ASTNode visitSwitchCatalog(final SwitchCatalogContext ctx) {
        return new DorisSwitchStatement(getDatabaseType(), ((IdentifierValue) visit(ctx.catalogName())).getValue());
    }
    // DORIS ADDED END
    
    @Override
    public ASTNode visitExplain(final ExplainContext ctx) {
        // DORIS CHANGED BEGIN
        if (null == ctx.tableName()) {
            return new ExplainStatement(getDatabaseType(), getExplainableSQLStatement(ctx).orElse(null));
        }
        boolean showAll = null != ctx.ALL();
        return new MySQLDescribeStatement(getDatabaseType(), (SimpleTableSegment) visit(ctx.tableName()), getColumnWildcard(ctx), showAll);
        // DORIS CHANGED END
    }
    
    private Optional<SQLStatement> getExplainableSQLStatement(final ExplainContext ctx) {
        if (null != ctx.explainableStatement()) {
            return Optional.of((SQLStatement) visit(ctx.explainableStatement()));
        }
        if (null != ctx.select()) {
            return Optional.of((SQLStatement) visit(ctx.select()));
        }
        if (null != ctx.delete()) {
            return Optional.of((SQLStatement) visit(ctx.delete()));
        }
        if (null != ctx.update()) {
            return Optional.of((SQLStatement) visit(ctx.update()));
        }
        if (null != ctx.insert()) {
            return Optional.of((SQLStatement) visit(ctx.insert()));
        }
        return Optional.empty();
    }
    
    @Nullable
    private ColumnSegment getColumnWildcard(final ExplainContext ctx) {
        if (null != ctx.columnRef()) {
            return (ColumnSegment) visit(ctx.columnRef());
        }
        if (null != ctx.textString()) {
            return (ColumnSegment) visit(ctx.textString());
        }
        return null;
    }
    
    @Override
    public ASTNode visitExplainableStatement(final ExplainableStatementContext ctx) {
        if (null != ctx.select()) {
            return visit(ctx.select());
        }
        if (null != ctx.delete()) {
            return visit(ctx.delete());
        }
        if (null != ctx.insert()) {
            return visit(ctx.insert());
        }
        if (null != ctx.replace()) {
            return visit(ctx.replace());
        }
        return visit(ctx.update());
    }
    
    @Override
    public ASTNode visitShowProcedureCode(final ShowProcedureCodeContext ctx) {
        return new MySQLShowProcedureCodeStatement(getDatabaseType(), (FunctionSegment) visit(ctx.functionName()));
    }
    
    @Override
    public ASTNode visitShowProfile(final ShowProfileContext ctx) {
        return new MySQLShowProfileStatement(getDatabaseType(), null == ctx.limitClause() ? null : (LimitSegment) visit(ctx.limitClause()));
    }
    
    @Override
    public ASTNode visitShowProfiles(final ShowProfilesContext ctx) {
        return new MySQLShowProfilesStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitShowDatabases(final ShowDatabasesContext ctx) {
        // DORIS CHANGED BEGIN
        ShowFilterSegment filter = null == ctx.showFilter() ? null : (ShowFilterSegment) visit(ctx.showFilter());
        String catalogName = null == ctx.catalogName() ? null : ((IdentifierValue) visit(ctx.catalogName())).getValue();
        MySQLShowDatabasesStatement result = new MySQLShowDatabasesStatement(getDatabaseType(), filter, catalogName);
        // DORIS CHANGED END
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    // DORIS ADDED BEGIN
    @Override
    public ASTNode visitShowDatabase(final ShowDatabaseContext ctx) {
        return new DorisShowDatabaseStatement(getDatabaseType(), parseIntegerToken(ctx.NUMBER_()));
    }
    
    @Override
    public ASTNode visitShowTable(final ShowTableContext ctx) {
        return new DorisShowTableStatement(getDatabaseType(), parseIntegerToken(ctx.NUMBER_()));
    }
    
    private long parseIntegerToken(final TerminalNode token) {
        String text = token.getText();
        if (!text.chars().allMatch(Character::isDigit)) {
            throw new SQLParsingException(String.format("Expected integer ID, got: %s", text), text, token.getSymbol().getLine());
        }
        return Long.parseLong(text);
    }
    // DORIS ADDED END
    
    @Override
    public ASTNode visitShowEvents(final ShowEventsContext ctx) {
        MySQLShowEventsStatement result = new MySQLShowEventsStatement(getDatabaseType(), null == ctx.fromDatabase() ? null : (FromDatabaseSegment) visit(ctx.fromDatabase()),
                null == ctx.showFilter() ? null : (ShowFilterSegment) visit(ctx.showFilter()));
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowTables(final ShowTablesContext ctx) {
        MySQLShowTablesStatement result = new MySQLShowTablesStatement(getDatabaseType(), null == ctx.fromDatabase() ? null : (FromDatabaseSegment) visit(ctx.fromDatabase()),
                null == ctx.showFilter() ? null : (ShowFilterSegment) visit(ctx.showFilter()), null != ctx.FULL());
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowTriggers(final ShowTriggersContext ctx) {
        MySQLShowTriggersStatement result = new MySQLShowTriggersStatement(getDatabaseType(), null == ctx.fromDatabase() ? null : (FromDatabaseSegment) visit(ctx.fromDatabase()),
                null == ctx.showFilter() ? null : (ShowFilterSegment) visit(ctx.showFilter()));
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowWhereClause(final ShowWhereClauseContext ctx) {
        return new WhereSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), (ExpressionSegment) visit(ctx.expr()));
    }
    
    @Override
    public ASTNode visitShowTableStatus(final ShowTableStatusContext ctx) {
        MySQLShowTableStatusStatement result = new MySQLShowTableStatusStatement(getDatabaseType(), null == ctx.fromDatabase() ? null : (FromDatabaseSegment) visit(ctx.fromDatabase()),
                null == ctx.showFilter() ? null : (ShowFilterSegment) visit(ctx.showFilter()));
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowColumns(final ShowColumnsContext ctx) {
        MySQLShowColumnsStatement result = new MySQLShowColumnsStatement(getDatabaseType(), null == ctx.fromTable() ? null : ((FromTableSegment) visit(ctx.fromTable())).getTable(),
                null == ctx.fromDatabase() ? null : (FromDatabaseSegment) visit(ctx.fromDatabase()), null == ctx.showFilter() ? null : (ShowFilterSegment) visit(ctx.showFilter()));
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowFilter(final ShowFilterContext ctx) {
        ShowFilterSegment result = new ShowFilterSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex());
        if (null != ctx.showLike()) {
            result.setLike((ShowLikeSegment) visit(ctx.showLike()));
        }
        if (null != ctx.showWhereClause()) {
            result.setWhere((WhereSegment) visit(ctx.showWhereClause()));
        }
        return result;
    }
    
    @Override
    public ASTNode visitShowIndex(final ShowIndexContext ctx) {
        return new MySQLShowIndexStatement(getDatabaseType(), null == ctx.fromTable() ? null : ((FromTableSegment) visitFromTable(ctx.fromTable())).getTable(),
                null == ctx.fromDatabase() ? null : (FromDatabaseSegment) visit(ctx.fromDatabase()));
    }
    
    @Override
    public ASTNode visitShowCreateTable(final ShowCreateTableContext ctx) {
        return new MySQLShowCreateTableStatement(getDatabaseType(), (SimpleTableSegment) visit(ctx.tableName()));
    }
    
    @Override
    public ASTNode visitShowCreateTrigger(final ShowCreateTriggerContext ctx) {
        return new MySQLShowCreateTriggerStatement(getDatabaseType(), ((IdentifierValue) visit(ctx.triggerName())).getValue());
    }
    
    @Override
    public ASTNode visitShowRelaylogEvent(final ShowRelaylogEventContext ctx) {
        // DORIS CHANGED BEGIN
        return new MySQLShowRelayLogEventsStatement(getDatabaseType(), null == ctx.logName() ? null : ((StringLiteralValue) visit(ctx.logName().stringLiterals().string())).getValue(),
                null == ctx.limitClause() ? null : (LimitSegment) visit(ctx.limitClause()), null == ctx.channelName() ? null : ((IdentifierValue) visit(ctx.channelName())).getValue());
        // DORIS CHANGED END
    }
    
    @Override
    public ASTNode visitShowFunctionCode(final ShowFunctionCodeContext ctx) {
        return new MySQLShowFunctionCodeStatement(getDatabaseType(), ((FunctionSegment) visit(ctx.functionName())).getFunctionName());
    }
    
    @Override
    public ASTNode visitShowGrants(final ShowGrantsContext ctx) {
        return new MySQLShowGrantsStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitShowMasterStatus(final ShowMasterStatusContext ctx) {
        return new MySQLShowMasterStatusStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitShowSlaveHosts(final ShowSlaveHostsContext ctx) {
        return new MySQLShowSlaveHostsStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitShowReplicaStatus(final ShowReplicaStatusContext ctx) {
        return new MySQLShowReplicaStatusStatement(getDatabaseType(), null == ctx.channelName() ? null : ((IdentifierValue) visit(ctx.channelName())).getValue());
    }
    
    @Override
    public ASTNode visitShowSlaveStatus(final ShowSlaveStatusContext ctx) {
        return new MySQLShowSlaveStatusStatement(getDatabaseType(), null == ctx.channelName() ? null : ((IdentifierValue) visit(ctx.channelName())).getValue());
    }
    
    @Override
    public ASTNode visitCreateResourceGroup(final CreateResourceGroupContext ctx) {
        return new MySQLCreateResourceGroupStatement(getDatabaseType(), ((IdentifierValue) visit(ctx.groupName())).getValue());
    }
    
    @Override
    public ASTNode visitBinlog(final BinlogContext ctx) {
        return new MySQLBinlogStatement(getDatabaseType(), ((StringLiteralValue) visit(ctx.stringLiterals())).getValue());
    }
    
    @Override
    public ASTNode visitFromTable(final FromTableContext ctx) {
        FromTableSegment result = new FromTableSegment();
        // DORIS CHANGED BEGIN
        result.setStartIndex(ctx.getStart().getStartIndex());
        result.setStopIndex(ctx.getStop().getStopIndex());
        // DORIS CHANGED END
        result.setTable((SimpleTableSegment) visit(ctx.tableName()));
        return result;
    }
    
    @Override
    public ASTNode visitShowVariables(final ShowVariablesContext ctx) {
        MySQLShowVariablesStatement result = new MySQLShowVariablesStatement(getDatabaseType(), null == ctx.showFilter() ? null : (ShowFilterSegment) visit(ctx.showFilter()));
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowCharacterSet(final ShowCharacterSetContext ctx) {
        MySQLShowCharacterSetStatement result = new MySQLShowCharacterSetStatement(getDatabaseType(), null == ctx.showFilter() ? null : (ShowFilterSegment) visit(ctx.showFilter()));
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowCollation(final ShowCollationContext ctx) {
        MySQLShowCollationStatement result = new MySQLShowCollationStatement(getDatabaseType(), null == ctx.showFilter() ? null : (ShowFilterSegment) visit(ctx.showFilter()));
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowFunctionStatus(final ShowFunctionStatusContext ctx) {
        MySQLShowFunctionStatusStatement result = new MySQLShowFunctionStatusStatement(getDatabaseType(), null == ctx.showFilter() ? null : (ShowFilterSegment) visit(ctx.showFilter()));
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    // DORIS ADDED BEGIN
    @Override
    public ASTNode visitDescFunction(final DescFunctionContext ctx) {
        DorisDescFunctionStatement result = new DorisDescFunctionStatement(getDatabaseType());
        FunctionNameSegment functionName =
                new FunctionNameSegment(ctx.functionName().start.getStartIndex(), ctx.functionName().stop.getStopIndex(), (IdentifierValue) visit(ctx.functionName().identifier()));
        if (null != ctx.functionName().owner()) {
            functionName.setOwner((OwnerSegment) visit(ctx.functionName().owner()));
        }
        result.setFunctionName(functionName);
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowFunctions(final ShowFunctionsContext ctx) {
        DorisShowFunctionsStatement result = new DorisShowFunctionsStatement(getDatabaseType());
        result.setGlobal(null != ctx.GLOBAL());
        result.setFull(null != ctx.FULL());
        result.setBuiltin(null != ctx.BUILTIN());
        if (null != ctx.fromDatabase()) {
            result.setFromDatabase((FromDatabaseSegment) visit(ctx.fromDatabase()));
        }
        if (null != ctx.showLike()) {
            result.setLikeSegment((ShowLikeSegment) visit(ctx.showLike()));
        }
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    // DORIS ADDED END
    
    @Override
    public ASTNode visitShowProcedureStatus(final ShowProcedureStatusContext ctx) {
        MySQLShowProcedureStatusStatement result = new MySQLShowProcedureStatusStatement(getDatabaseType(), null == ctx.showFilter() ? null : (ShowFilterSegment) visit(ctx.showFilter()));
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowOpenTables(final ShowOpenTablesContext ctx) {
        MySQLShowOpenTablesStatement result = new MySQLShowOpenTablesStatement(getDatabaseType(), null == ctx.fromDatabase() ? null : (FromDatabaseSegment) visit(ctx.fromDatabase()),
                null == ctx.showFilter() ? null : (ShowFilterSegment) visit(ctx.showFilter()));
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowPlugins(final ShowPluginsContext ctx) {
        return new MySQLShowPluginsStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitShowPrivileges(final ShowPrivilegesContext ctx) {
        return new MySQLShowPrivilegesStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitShutdown(final ShutdownContext ctx) {
        return new MySQLShutdownStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitShowProcesslist(final ShowProcesslistContext ctx) {
        return new MySQLShowProcessListStatement(getDatabaseType(), null != ctx.FULL());
    }
    
    @Override
    public ASTNode visitShowCreateUser(final ShowCreateUserContext ctx) {
        return new MySQLShowCreateUserStatement(getDatabaseType(), ((IdentifierValue) visit(ctx.username())).getValue());
    }
    
    @Override
    public ASTNode visitSetVariable(final SetVariableContext ctx) {
        return new SetStatement(getDatabaseType(), getVariableAssigns(ctx.optionValueList()));
    }
    
    private List<VariableAssignSegment> getVariableAssigns(final OptionValueListContext ctx) {
        List<VariableAssignSegment> result = new LinkedList<>();
        if (null == ctx.optionValueNoOptionType()) {
            result.add(getVariableAssignSegment(ctx));
        } else {
            result.addAll(getVariableAssignSegments(ctx.optionValueNoOptionType()));
        }
        for (OptionValueContext each : ctx.optionValue()) {
            if (null == each.optionValueNoOptionType()) {
                result.add(getVariableAssignSegment(each));
            } else {
                result.addAll(getVariableAssignSegments(each.optionValueNoOptionType()));
            }
        }
        return result;
    }
    
    private List<VariableAssignSegment> getVariableAssignSegments(final OptionValueNoOptionTypeContext ctx) {
        if (null == ctx.NAMES()) {
            return Collections.singletonList(getVariableAssignSegment(ctx));
        }
        int startIndex = ctx.start.getStartIndex();
        int stopIndex = ctx.stop.getStopIndex();
        // DORIS CHANGED BEGIN
        String assignValue = ctx.charsetName().getText();
        List<VariableAssignSegment> result = new LinkedList<>();
        result.add(new VariableAssignSegment(startIndex, stopIndex, new VariableSegment(startIndex, stopIndex, "character_set_client"), assignValue));
        result.add(new VariableAssignSegment(startIndex, stopIndex, new VariableSegment(startIndex, stopIndex, "character_set_results"), assignValue));
        result.add(new VariableAssignSegment(startIndex, stopIndex, new VariableSegment(startIndex, stopIndex, "character_set_connection"), assignValue));
        // DORIS CHANGED END
        return result;
    }
    
    private VariableAssignSegment getVariableAssignSegment(final OptionValueContext ctx) {
        if (null != ctx.optionValueNoOptionType()) {
            return getVariableAssignSegment(ctx.optionValueNoOptionType());
        }
        // DORIS CHANGED BEGIN
        VariableSegment variable = new VariableSegment(ctx.internalVariableName().start.getStartIndex(), ctx.internalVariableName().stop.getStopIndex(), ctx.internalVariableName().getText(),
                ctx.optionType().getText());
        // DORIS CHANGED END
        return new VariableAssignSegment(ctx.start.getStartIndex(), ctx.stop.getStopIndex(), variable, ctx.setExprOrDefault().getText());
    }
    
    private VariableAssignSegment getVariableAssignSegment(final OptionValueListContext ctx) {
        // DORIS CHANGED BEGIN
        VariableSegment variable = new VariableSegment(ctx.internalVariableName().start.getStartIndex(), ctx.internalVariableName().stop.getStopIndex(), ctx.internalVariableName().getText(),
                ctx.optionType().getText());
        // DORIS CHANGED END
        return new VariableAssignSegment(ctx.start.getStartIndex(), ctx.setExprOrDefault().stop.getStopIndex(), variable, ctx.setExprOrDefault().getText());
    }
    
    private VariableAssignSegment getVariableAssignSegment(final OptionValueNoOptionTypeContext ctx) {
        return new VariableAssignSegment(ctx.start.getStartIndex(), ctx.stop.getStopIndex(), getVariableSegment(ctx), getAssignValue(ctx));
    }
    
    @Nullable
    private VariableSegment getVariableSegment(final OptionValueNoOptionTypeContext ctx) {
        // DORIS CHANGED BEGIN
        if (null != ctx.internalVariableName()) {
            return new VariableSegment(ctx.internalVariableName().start.getStartIndex(), ctx.internalVariableName().stop.getStopIndex(), ctx.internalVariableName().getText());
        }
        if (null != ctx.userVariable()) {
            return new VariableSegment(ctx.userVariable().start.getStartIndex(), ctx.userVariable().stop.getStopIndex(), ctx.userVariable().getText());
        }
        // DORIS CHANGED END
        if (null != ctx.setSystemVariable()) {
            VariableSegment result = new VariableSegment(ctx.setSystemVariable().start.getStartIndex(), ctx.setSystemVariable().stop.getStopIndex(),
                    ctx.setSystemVariable().internalVariableName().getText());
            OptionTypeContext optionType = ctx.setSystemVariable().optionType();
            result.setScope(null == optionType ? "SESSION" : optionType.getText());
            return result;
        }
        return null;
    }
    
    // DORIS ADDED BEGIN
    @Override
    public ASTNode visitUnsetVariable(final UnsetVariableContext ctx) {
        String scope = null == ctx.optionType() ? "SESSION" : ctx.optionType().getText();
        String variableName = ctx.unsetVariableName().getText();
        return new UnsetVariableStatement(getDatabaseType(), scope, variableName);
    }
    // DORIS ADDED END
    
    @Nullable
    private String getAssignValue(final OptionValueNoOptionTypeContext ctx) {
        if (null != ctx.NAMES()) {
            return ctx.charsetName().getText();
        }
        if (null != ctx.internalVariableName()) {
            return ctx.setExprOrDefault().getText();
        }
        if (null != ctx.userVariable()) {
            return ctx.expr().getText();
        }
        if (null != ctx.setSystemVariable()) {
            return ctx.setExprOrDefault().getText();
        }
        return null;
    }
    
    @Override
    public ASTNode visitSetCharacter(final SetCharacterContext ctx) {
        int startIndex = null == ctx.CHARSET() ? ctx.CHARACTER().getSymbol().getStartIndex() : ctx.CHARSET().getSymbol().getStartIndex();
        int stopIndex = null == ctx.CHARSET() ? ctx.SET(1).getSymbol().getStopIndex() : ctx.CHARSET().getSymbol().getStopIndex();
        // DORIS CHANGED BEGIN
        // TODO Consider setting all three system variables: character_set_client, character_set_results, character_set_connection
        VariableSegment variable = new VariableSegment(startIndex, stopIndex, (null == ctx.CHARSET()) ? "character_set_client" : ctx.CHARSET().getText());
        String assignValue = null == ctx.DEFAULT() ? ctx.charsetName().getText() : ctx.DEFAULT().getText();
        return new SetStatement(getDatabaseType(), Collections.singletonList(new VariableAssignSegment(startIndex, stopIndex, variable, assignValue)));
        // DORIS CHANGED END
    }
    
    @Override
    public ASTNode visitFromDatabase(final FromDatabaseContext ctx) {
        return new FromDatabaseSegment(ctx.getStart().getStartIndex(), (DatabaseSegment) visit(ctx.databaseName()));
    }
    
    @Override
    public ASTNode visitShowLike(final ShowLikeContext ctx) {
        StringLiteralValue literalValue = (StringLiteralValue) visit(ctx.stringLiterals());
        return new ShowLikeSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex(), literalValue.getValue());
    }
    
    // DORIS ADDED BEGIN
    @Override
    public ASTNode visitShowQueryStats(final ShowQueryStatsContext ctx) {
        DatabaseSegment database = null;
        FromTableSegment fromTable = null;
        if (null != ctx.databaseName()) {
            database = (DatabaseSegment) visit(ctx.databaseName());
        }
        if (null != ctx.fromTable()) {
            fromTable = (FromTableSegment) visit(ctx.fromTable());
        }
        boolean all = null != ctx.ALL();
        boolean verbose = null != ctx.VERBOSE();
        DorisShowQueryStatsStatement result = new DorisShowQueryStatsStatement(getDatabaseType(), database, fromTable, all, verbose);
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowDataSkew(final ShowDataSkewContext ctx) {
        SimpleTableSegment table = ((FromTableSegment) visit(ctx.fromTable())).getTable();
        Collection<PartitionSegment> partitions = ctx.partitionName().isEmpty()
                ? Collections.emptyList()
                : ctx.partitionName().stream().map(each -> (PartitionSegment) visit(each)).collect(Collectors.toList());
        DorisShowDataSkewStatement result = new DorisShowDataSkewStatement(getDatabaseType(), table, partitions);
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    // DORIS ADDED END
    
    @Override
    public ASTNode visitCreateLoadableFunction(final CreateLoadableFunctionContext ctx) {
        return new MySQLCreateLoadableFunctionStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitInstallComponent(final InstallComponentContext ctx) {
        return new MySQLInstallComponentStatement(getDatabaseType(), ctx.componentName().stream().map(each -> ((StringLiteralValue) visit(each.string())).getValue()).collect(Collectors.toList()));
    }
    
    @Override
    public ASTNode visitUninstallComponent(final UninstallComponentContext ctx) {
        return new MySQLUninstallComponentStatement(getDatabaseType(), ctx.componentName().stream().map(each -> ((StringLiteralValue) visit(each.string())).getValue()).collect(Collectors.toList()));
    }
    
    @Override
    public ASTNode visitRestart(final RestartContext ctx) {
        return new MySQLRestartStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitSetResourceGroup(final SetResourceGroupContext ctx) {
        return new MySQLSetResourceGroupStatement(getDatabaseType(), ((IdentifierValue) visit(ctx.groupName())).getValue());
    }
    
    @SuppressWarnings("unchecked")
    @Override
    public ASTNode visitCheckTable(final CheckTableContext ctx) {
        return new MySQLCheckTableStatement(getDatabaseType(), ((CollectionValue<SimpleTableSegment>) visit(ctx.tableList())).getValue());
    }
    
    @Override
    public ASTNode visitDropResourceGroup(final DropResourceGroupContext ctx) {
        return new MySQLDropResourceGroupStatement(getDatabaseType(), ((IdentifierValue) visit(ctx.groupName())).getValue());
    }
    
    // DORIS ADDED BEGIN
    @Override
    public ASTNode visitDropRepository(final DropRepositoryContext ctx) {
        DorisDropRepositoryStatement result = new DorisDropRepositoryStatement(getDatabaseType());
        RepositoryNameContext repositoryNameCtx = ctx.repositoryName();
        IdentifierValue identifierValue = (IdentifierValue) visit(repositoryNameCtx);
        result.setRepositoryName(new RepositoryNameSegment(repositoryNameCtx.start.getStartIndex(), repositoryNameCtx.stop.getStopIndex(), identifierValue));
        return result;
    }
    
    @Override
    public ASTNode visitCreateRepository(final CreateRepositoryContext ctx) {
        DorisCreateRepositoryStatement result = new DorisCreateRepositoryStatement(getDatabaseType());
        result.setReadOnly(null != ctx.READ() && null != ctx.ONLY());
        RepositoryNameContext repositoryNameCtx = ctx.repositoryName();
        IdentifierValue identifierValue = (IdentifierValue) visit(repositoryNameCtx);
        result.setRepositoryName(new RepositoryNameSegment(repositoryNameCtx.start.getStartIndex(), repositoryNameCtx.stop.getStopIndex(), identifierValue));
        result.setStorageType(null == ctx.S3() ? "HDFS" : "S3");
        result.setLocation(((StringLiteralValue) visit(ctx.string())).getValue());
        result.setProperties(extractPropertiesSegment(ctx.propertiesClause()));
        return result;
    }
    // DORIS ADDED END
    
    @Override
    public ASTNode visitAlterResourceGroup(final AlterResourceGroupContext ctx) {
        return new MySQLAlterResourceGroupStatement(getDatabaseType(), ((IdentifierValue) visit(ctx.groupName())).getValue());
    }
    
    // DORIS ADDED BEGIN
    @Override
    public ASTNode visitAlterResource(final AlterResourceContext ctx) {
        String resourceName = getResourceName(ctx.resourceName());
        Properties props = new Properties();
        for (PropertyAssignmentContext each : ctx.propertyAssignments().propertyAssignment()) {
            String key = getPropertyKey(each.propertyKey());
            String value = getPropertyValue(each.propertyValue());
            props.setProperty(key, value);
        }
        return new DorisAlterResourceStatement(getDatabaseType(), resourceName, props);
    }
    
    @Override
    public ASTNode visitCreateResource(final CreateResourceContext ctx) {
        String resourceName = getResourceName(ctx.resourceName());
        Properties props = new Properties();
        for (PropertyAssignmentContext each : ctx.propertyAssignments().propertyAssignment()) {
            String key = getPropertyKey(each.propertyKey());
            String value = getPropertyValue(each.propertyValue());
            props.setProperty(key, value);
        }
        return new DorisCreateResourceStatement(getDatabaseType(), resourceName, props);
    }
    
    private String getResourceName(final ResourceNameContext ctx) {
        if (null != ctx.identifier()) {
            return ((IdentifierValue) visit(ctx.identifier())).getValue();
        }
        return ((StringLiteralValue) visit(ctx.string())).getValue();
    }
    
    private String getPropertyKey(final PropertyKeyContext ctx) {
        if (null != ctx.identifier()) {
            return ((IdentifierValue) visit(ctx.identifier())).getValue();
        }
        return ((StringLiteralValue) visit(ctx.string())).getValue();
    }
    
    private String getPropertyValue(final PropertyValueContext ctx) {
        if (null != ctx.identifier()) {
            return ((IdentifierValue) visit(ctx.identifier())).getValue();
        }
        ASTNode result = visit(ctx.literals());
        if (result instanceof LiteralValue) {
            return getLiteralValueAsString((LiteralValue<?>) result);
        }
        return result.toString();
    }
    
    private String getLiteralValueAsString(final LiteralValue<?> literalValue) {
        if (literalValue instanceof StringLiteralValue) {
            return ((StringLiteralValue) literalValue).getValue();
        }
        if (literalValue instanceof NumberLiteralValue) {
            return ((NumberLiteralValue) literalValue).getValue().toString();
        }
        if (literalValue instanceof BooleanLiteralValue) {
            return String.valueOf(((BooleanLiteralValue) literalValue).getValue());
        }
        if (literalValue instanceof NullLiteralValue) {
            return "NULL";
        }
        if (literalValue instanceof DateTimeLiteralValue) {
            return ((DateTimeLiteralValue) literalValue).getValue();
        }
        if (literalValue instanceof TemporalLiteralValue) {
            return ((TemporalLiteralValue) literalValue).getValue();
        }
        if (literalValue instanceof OtherLiteralValue) {
            return String.valueOf(((OtherLiteralValue) literalValue).getValue());
        }
        return String.valueOf(literalValue.getValue());
    }
    
    @Override
    public ASTNode visitAdminCleanTrash(final AdminCleanTrashContext ctx) {
        DorisAdminCleanTrashStatement result = new DorisAdminCleanTrashStatement(getDatabaseType());
        if (null != ctx.string()) {
            ctx.string().forEach(each -> result.getBackends().add(SQLUtils.getExactlyValue(each.getText())));
        }
        return result;
    }
    
    @Override
    public ASTNode visitAdminRebalanceDisk(final AdminRebalanceDiskContext ctx) {
        DorisAdminRebalanceDiskStatement result = new DorisAdminRebalanceDiskStatement(getDatabaseType());
        if (null != ctx.string()) {
            ctx.string().forEach(each -> result.getBackends().add(SQLUtils.getExactlyValue(each.getText())));
        }
        return result;
    }
    
    @Override
    public ASTNode visitAdminCancelRebalanceDisk(final AdminCancelRebalanceDiskContext ctx) {
        DorisAdminCancelRebalanceDiskStatement result = new DorisAdminCancelRebalanceDiskStatement(getDatabaseType());
        if (null != ctx.string()) {
            ctx.string().forEach(each -> result.getBackends().add(SQLUtils.getExactlyValue(each.getText())));
        }
        return result;
    }
    
    @Override
    public ASTNode visitAdminRepair(final AdminRepairContext ctx) {
        return new DorisAdminRepairStatement(getDatabaseType(), (SimpleTableSegment) visit(ctx.tableName()),
                ctx.partitionName().isEmpty() ? Collections.emptyList() : ctx.partitionName().stream().map(each -> (PartitionSegment) visit(each)).collect(Collectors.toList()));
    }
    
    @Override
    public ASTNode visitAdminCancelRepair(final AdminCancelRepairContext ctx) {
        return new DorisAdminCancelRepairStatement(getDatabaseType(), (SimpleTableSegment) visit(ctx.tableName()),
                ctx.partitionName().isEmpty() ? Collections.emptyList() : ctx.partitionName().stream().map(each -> (PartitionSegment) visit(each)).collect(Collectors.toList()));
    }
    
    @Override
    public ASTNode visitCleanAllProfile(final CleanAllProfileContext ctx) {
        return new DorisCleanAllProfileStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitPlanReplayerPlay(final PlanReplayerPlayContext ctx) {
        return new DorisPlanReplayerPlayStatement(getDatabaseType(), SQLUtils.getExactlyValue(ctx.DOUBLE_QUOTED_TEXT().getText()));
    }
    
    @Override
    public ASTNode visitDorisAlterSystem(final DorisAlterSystemContext ctx) {
        return visit(ctx.dorisAlterSystemAction());
    }
    
    @Override
    public ASTNode visitDorisAlterSystemAction(final DorisAlterSystemActionContext ctx) {
        String action = getDorisAlterSystemAction(ctx);
        String target = SQLUtils.getExactlyValue(ctx.string().getText());
        return new DorisAlterSystemStatement(getDatabaseType(), action, target);
    }
    
    private String getDorisAlterSystemAction(final DorisAlterSystemActionContext ctx) {
        if (null != ctx.FOLLOWER()) {
            return null == ctx.ADD() ? "DROP FOLLOWER" : "ADD FOLLOWER";
        }
        if (null != ctx.OBSERVER()) {
            return null == ctx.ADD() ? "DROP OBSERVER" : "ADD OBSERVER";
        }
        return "";
    }
    
    @Override
    public ASTNode visitAdminSetReplicaStatus(final AdminSetReplicaStatusContext ctx) {
        DorisAdminSetReplicaStatusStatement result = new DorisAdminSetReplicaStatusStatement(getDatabaseType());
        result.setProperties(extractPropertiesSegment(ctx.propertiesClause()));
        return result;
    }
    
    @Override
    public ASTNode visitAdminSetReplicaVersion(final AdminSetReplicaVersionContext ctx) {
        DorisAdminSetReplicaVersionStatement result = new DorisAdminSetReplicaVersionStatement(getDatabaseType());
        result.setProperties(extractPropertiesSegment(ctx.propertiesClause()));
        return result;
    }
    
    @Override
    public ASTNode visitAdminCopyTablet(final AdminCopyTabletContext ctx) {
        long tabletId = Long.parseLong(ctx.NUMBER_().getText());
        DorisAdminCopyTabletStatement result = new DorisAdminCopyTabletStatement(getDatabaseType(), tabletId);
        if (null != ctx.propertiesClause()) {
            result.setProperties(extractPropertiesSegment(ctx.propertiesClause()));
        }
        return result;
    }
    
    @Override
    public ASTNode visitAdminCheckTablet(final AdminCheckTabletContext ctx) {
        List<Long> tabletIds = ctx.NUMBER_().stream().map(each -> Long.parseLong(each.getText())).collect(Collectors.toList());
        DorisAdminCheckTabletStatement result = new DorisAdminCheckTabletStatement(getDatabaseType(), tabletIds);
        result.setProperties(extractPropertiesSegment(ctx.propertiesClause()));
        return result;
    }
    
    @Override
    public ASTNode visitAdminSetPartitionVersion(final AdminSetPartitionVersionContext ctx) {
        DorisAdminSetPartitionVersionStatement result = new DorisAdminSetPartitionVersionStatement(getDatabaseType(), (SimpleTableSegment) visit(ctx.tableName()));
        result.setProperties(extractPropertiesSegment(ctx.propertiesClause()));
        return result;
    }
    // DORIS ADDED END
    
    // DORIS ADDED BEGIN
    @Override
    public ASTNode visitAdminSetTableStatus(final AdminSetTableStatusContext ctx) {
        DorisAdminSetTableStatusStatement result = new DorisAdminSetTableStatusStatement(getDatabaseType(), (SimpleTableSegment) visit(ctx.tableName()));
        result.setProperties(extractPropertiesSegment(ctx.propertiesClause()));
        return result;
    }
    // DORIS ADDED END
    
    // DORIS ADDED BEGIN
    @Override
    public ASTNode visitCreateSqlBlockRule(final CreateSqlBlockRuleContext ctx) {
        DorisCreateSqlBlockRuleStatement result = new DorisCreateSqlBlockRuleStatement(getDatabaseType());
        result.setRuleName(((IdentifierValue) visit(ctx.ruleName())).getValue());
        result.setProperties(extractPropertiesSegment(ctx.propertiesClause()));
        return result;
    }
    
    @Override
    public ASTNode visitCreateWorkloadGroup(final CreateWorkloadGroupContext ctx) {
        DorisCreateWorkloadGroupStatement result = new DorisCreateWorkloadGroupStatement(getDatabaseType());
        result.setGroupName(((IdentifierValue) visit(ctx.groupName())).getValue());
        result.setProperties(extractPropertiesSegment(ctx.propertiesClause()));
        return result;
    }
    
    @Override
    public ASTNode visitAlterSqlBlockRule(final AlterSqlBlockRuleContext ctx) {
        DorisAlterSqlBlockRuleStatement result = new DorisAlterSqlBlockRuleStatement(getDatabaseType());
        result.setRuleName(((IdentifierValue) visit(ctx.ruleName())).getValue());
        result.setProperties(extractPropertiesSegment(ctx.propertiesClause()));
        return result;
    }
    
    @Override
    public ASTNode visitDropSqlBlockRule(final DropSqlBlockRuleContext ctx) {
        DorisDropSqlBlockRuleStatement result = new DorisDropSqlBlockRuleStatement(getDatabaseType());
        for (RuleNameContext each : ctx.ruleNames().ruleName()) {
            IdentifierValue identifier = (IdentifierValue) visit(each);
            result.getRuleNames().add(new RuleNameSegment(each.start.getStartIndex(), each.stop.getStopIndex(), identifier));
        }
        return result;
    }
    
    @Override
    public ASTNode visitShowSqlBlockRule(final ShowSqlBlockRuleContext ctx) {
        DorisShowSqlBlockRuleStatement result = new DorisShowSqlBlockRuleStatement(getDatabaseType());
        if (null != ctx.ruleName()) {
            RuleNameContext ruleNameCtx = ctx.ruleName();
            IdentifierValue identifier = (IdentifierValue) visit(ruleNameCtx);
            result.setRuleName(new RuleNameSegment(ruleNameCtx.start.getStartIndex(), ruleNameCtx.stop.getStopIndex(), identifier));
        }
        return result;
    }
    
    @Override
    public ASTNode visitShowRoutineLoadTask(final ShowRoutineLoadTaskContext ctx) {
        DorisShowRoutineLoadTaskStatement result = new DorisShowRoutineLoadTaskStatement(getDatabaseType());
        result.setWhere((WhereSegment) visit(ctx.showWhereClause()));
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowRoutineLoad(final ShowRoutineLoadContext ctx) {
        DorisShowRoutineLoadStatement result = new DorisShowRoutineLoadStatement(getDatabaseType());
        result.setShowAll(null != ctx.ALL());
        if (null != ctx.qualifiedJobName()) {
            result.setJobName((JobNameSegment) visit(ctx.qualifiedJobName()));
        }
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowCreateRoutineLoad(final ShowCreateRoutineLoadContext ctx) {
        DorisShowCreateRoutineLoadStatement result = new DorisShowCreateRoutineLoadStatement(getDatabaseType());
        result.setAll(null != ctx.ALL());
        if (null != ctx.qualifiedJobName()) {
            result.setJobName((JobNameSegment) visit(ctx.qualifiedJobName()));
        }
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowCreateLoad(final ShowCreateLoadContext ctx) {
        DorisShowCreateLoadStatement result = new DorisShowCreateLoadStatement(getDatabaseType());
        IdentifierValue identifierValue = (IdentifierValue) visit(ctx.identifier());
        result.setLoadName(new LoadNameSegment(ctx.identifier().start.getStartIndex(), ctx.identifier().stop.getStopIndex(), identifierValue));
        return result;
    }
    
    @Override
    public ASTNode visitShowResources(final ShowResourcesContext ctx) {
        DorisShowResourcesStatement result = new DorisShowResourcesStatement(getDatabaseType());
        if (null != ctx.showResourcesWhereClause()) {
            setShowResourcesWhereClause(result, ctx.showResourcesWhereClause());
        }
        if (null != ctx.showLike()) {
            result.setLike((ShowLikeSegment) visit(ctx.showLike()));
        }
        if (null != ctx.orderByClause()) {
            result.setOrderBy((OrderBySegment) visit(ctx.orderByClause()));
        }
        if (null != ctx.limitClause()) {
            result.setLimit((LimitSegment) visit(ctx.limitClause()));
        }
        return result;
    }
    
    private void setShowResourcesWhereClause(final DorisShowResourcesStatement statement, final ShowResourcesWhereClauseContext ctx) {
        ShowResourcesNameWhereConditionContext nameWhereCondition = ctx.showResourcesWhereCondition().showResourcesNameWhereCondition();
        if (null != nameWhereCondition) {
            String type = null == nameWhereCondition.LIKE() ? "=" : "LIKE";
            String value = SQLUtils.getExactlyValue(nameWhereCondition.string().getText());
            statement.setNameCondition(new ShowResourcesNameConditionSegment(nameWhereCondition.start.getStartIndex(), nameWhereCondition.stop.getStopIndex(), type, value));
        }
        ShowResourcesResourceTypeWhereConditionContext resourceTypeWhereCondition = ctx.showResourcesWhereCondition().showResourcesResourceTypeWhereCondition();
        if (null != resourceTypeWhereCondition) {
            String value = SQLUtils.getExactlyValue(resourceTypeWhereCondition.string().getText());
            statement.setResourceTypeCondition(new ShowResourcesResourceTypeConditionSegment(resourceTypeWhereCondition.start.getStartIndex(), resourceTypeWhereCondition.stop.getStopIndex(), value));
        }
    }
    
    @Override
    public ASTNode visitShowLoad(final ShowLoadContext ctx) {
        DorisShowLoadStatement result = new DorisShowLoadStatement(getDatabaseType());
        if (null != ctx.databaseName()) {
            result.setDatabase((DatabaseSegment) visit(ctx.databaseName()));
        }
        if (null != ctx.showWhereClause()) {
            result.setWhere((WhereSegment) visit(ctx.showWhereClause()));
        }
        if (null != ctx.orderByClause()) {
            result.setOrderBy((OrderBySegment) visit(ctx.orderByClause()));
        }
        if (null != ctx.limitClause()) {
            result.setLimit((LimitSegment) visit(ctx.limitClause()));
        }
        return result;
    }
    
    @Override
    public ASTNode visitShowStreamLoad(final ShowStreamLoadContext ctx) {
        DorisShowStreamLoadStatement result = new DorisShowStreamLoadStatement(getDatabaseType());
        if (null != ctx.databaseName()) {
            result.setDatabase((DatabaseSegment) visit(ctx.databaseName()));
        }
        if (null != ctx.showWhereClause()) {
            result.setWhere((WhereSegment) visit(ctx.showWhereClause()));
        }
        if (null != ctx.orderByClause()) {
            result.setOrderBy((OrderBySegment) visit(ctx.orderByClause()));
        }
        if (null != ctx.limitClause()) {
            result.setLimit((LimitSegment) visit(ctx.limitClause()));
        }
        return result;
    }
    
    @Override
    public ASTNode visitQualifiedJobName(final QualifiedJobNameContext ctx) {
        int startIndex = ctx.start.getStartIndex();
        int stopIndex = ctx.stop.getStopIndex();
        IdentifierValue identifier = new IdentifierValue(ctx.name().identifier().getText());
        DatabaseSegment database = null;
        DorisStatementParser.OwnerContext owner = ctx.owner();
        if (null != owner) {
            IdentifierValue databaseName = new IdentifierValue(owner.identifier().getText());
            database = new DatabaseSegment(owner.getStart().getStartIndex(), owner.getStop().getStopIndex(), databaseName);
        }
        return new JobNameSegment(startIndex, stopIndex, identifier, database);
    }
    
    @Override
    public ASTNode visitShowBuildIndex(final ShowBuildIndexContext ctx) {
        ShowBuildIndexStatement result = new ShowBuildIndexStatement(getDatabaseType());
        if (null != ctx.fromDatabase()) {
            FromDatabaseSegment fromDatabaseSegment = (FromDatabaseSegment) visit(ctx.fromDatabase());
            result.setDatabase(fromDatabaseSegment.getDatabase());
        }
        if (null != ctx.showWhereClause()) {
            result.setWhere((WhereSegment) visit(ctx.showWhereClause()));
        }
        if (null != ctx.orderByClause()) {
            result.setOrderBy((OrderBySegment) visit(ctx.orderByClause()));
        }
        if (null != ctx.limitClause()) {
            result.setLimit((LimitSegment) visit(ctx.limitClause()));
        }
        return result;
    }
    
    @Override
    public ASTNode visitShowAlterTable(final ShowAlterTableContext ctx) {
        ShowAlterTableStatement result = new ShowAlterTableStatement(getDatabaseType());
        if (null != ctx.COLUMN()) {
            result.setAlterType("COLUMN");
        } else if (null != ctx.ROLLUP()) {
            result.setAlterType("ROLLUP");
        }
        if (null != ctx.fromDatabase()) {
            FromDatabaseSegment fromDatabaseSegment = (FromDatabaseSegment) visit(ctx.fromDatabase());
            result.setDatabase(fromDatabaseSegment.getDatabase());
        }
        if (null != ctx.showWhereClause()) {
            result.setWhere((WhereSegment) visit(ctx.showWhereClause()));
        }
        if (null != ctx.orderByClause()) {
            result.setOrderBy((OrderBySegment) visit(ctx.orderByClause()));
        }
        if (null != ctx.limitClause()) {
            result.setLimit((LimitSegment) visit(ctx.limitClause()));
        }
        return result;
    }
    
    private PropertiesSegment extractPropertiesSegment(final PropertiesClauseContext ctx) {
        PropertiesSegment result = new PropertiesSegment(ctx.getStart().getStartIndex(), ctx.getStop().getStopIndex());
        for (PropertyContext each : ctx.properties().property()) {
            String key = getPropertyKeyFromProperty(each);
            String value = getPropertyValueFromProperty(each);
            PropertySegment propertySegment = new PropertySegment(each.getStart().getStartIndex(), each.getStop().getStopIndex(), key, value);
            result.getProperties().add(propertySegment);
        }
        return result;
    }
    
    private String getPropertyKeyFromProperty(final PropertyContext ctx) {
        if (null != ctx.identifier()) {
            return ((IdentifierValue) visit(ctx.identifier())).getValue();
        }
        if (null != ctx.SINGLE_QUOTED_TEXT()) {
            return SQLUtils.getExactlyValue(ctx.SINGLE_QUOTED_TEXT().getText());
        }
        return SQLUtils.getExactlyValue(ctx.DOUBLE_QUOTED_TEXT().getText());
    }
    
    private String getPropertyValueFromProperty(final PropertyContext ctx) {
        String exactValue = SQLUtils.getExactlyValue(ctx.literals().getText());
        return exactValue.replace("\\\\", "\\").replace("\\\"", "\"").replace("\\'", "'");
    }
    // DORIS ADDED END
    
    @Override
    public ASTNode visitChangeMasterTo(final ChangeMasterToContext ctx) {
        return new MySQLChangeMasterStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitStartSlave(final StartSlaveContext ctx) {
        return new MySQLStartSlaveStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitStopSlave(final StopSlaveContext ctx) {
        return new MySQLStopSlaveStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitChangeReplicationSourceTo(final ChangeReplicationSourceToContext ctx) {
        return new MySQLChangeReplicationSourceToStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitStartReplica(final DorisStatementParser.StartReplicaContext ctx) {
        return new MySQLStartReplicaStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitDelimiter(final DelimiterContext ctx) {
        return new MySQLDelimiterStatement(getDatabaseType(), ctx.delimiterName().getText());
    }
    
    @Override
    public ASTNode visitHelp(final HelpContext ctx) {
        return new MySQLHelpStatement(getDatabaseType(), ctx.textOrIdentifier().getText());
    }
    
    // DORIS ADDED BEGIN
    @Override
    public ASTNode visitRefresh(final RefreshContext ctx) {
        return new RefreshStatement(getDatabaseType());
    }
    
    @Override
    public ASTNode visitShowProc(final ShowProcContext ctx) {
        String procPath = SQLUtils.getExactlyValue(ctx.string().getText());
        DorisShowProcStatement result = new DorisShowProcStatement(getDatabaseType(), procPath);
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowSyncJob(final ShowSyncJobContext ctx) {
        DorisShowSyncJobStatement result = new DorisShowSyncJobStatement(getDatabaseType());
        if (null != ctx.databaseName()) {
            result.setFromDatabase((DatabaseSegment) visit(ctx.databaseName()));
        }
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowDataTypes(final ShowDataTypesContext ctx) {
        DorisShowDataTypesStatement result = new DorisShowDataTypesStatement(getDatabaseType());
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowData(final ShowDataContext ctx) {
        DorisShowDataStatement result = new DorisShowDataStatement(getDatabaseType());
        if (null != ctx.tableName()) {
            result.setTable((SimpleTableSegment) visit(ctx.tableName()));
        }
        if (null != ctx.orderByClause()) {
            result.setOrderBy((OrderBySegment) visit(ctx.orderByClause()));
        }
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitShowFile(final ShowFileContext ctx) {
        DorisShowFileStatement result = new DorisShowFileStatement(getDatabaseType());
        if (null != ctx.fromDatabase()) {
            result.setFromDatabase(((FromDatabaseSegment) visit(ctx.fromDatabase())).getDatabase());
        }
        return result;
    }
    
    @Override
    public ASTNode visitShowTrash(final ShowTrashContext ctx) {
        DorisShowTrashStatement result = new DorisShowTrashStatement(getDatabaseType());
        if (null != ctx.string()) {
            ctx.string().forEach(each -> result.getBackends().add(SQLUtils.getExactlyValue(each.getText())));
        }
        return result;
    }
    
    @Override
    public ASTNode visitShowEncryptKeys(final ShowEncryptKeysContext ctx) {
        DorisShowEncryptKeysStatement result = new DorisShowEncryptKeysStatement(getDatabaseType());
        if (null != ctx.fromDatabase()) {
            result.setFromDatabase((FromDatabaseSegment) visit(ctx.fromDatabase()));
        }
        if (null != ctx.showLike()) {
            result.setLikeSegment((ShowLikeSegment) visit(ctx.showLike()));
        }
        result.addParameterMarkers(getParameterMarkerSegments());
        return result;
    }
    
    @Override
    public ASTNode visitBackup(final BackupContext ctx) {
        DorisBackupStatement result = new DorisBackupStatement(getDatabaseType());
        result.setGlobal(null != ctx.GLOBAL());
        if (null != ctx.databaseName()) {
            result.setDatabase((DatabaseSegment) visit(ctx.databaseName()));
        }
        result.setSnapshotName(((IdentifierValue) visit(ctx.identifier())).getValue());
        RepositoryNameContext repositoryNameCtx = ctx.repositoryName();
        IdentifierValue identifierValue = (IdentifierValue) visit(repositoryNameCtx);
        result.setRepositoryName(new RepositoryNameSegment(repositoryNameCtx.start.getStartIndex(), repositoryNameCtx.stop.getStopIndex(), identifierValue));
        if (null != ctx.backupScope()) {
            result.setExcludeMode(null != ctx.backupScope().EXCLUDE());
            for (BackupTableSpecContext each : ctx.backupScope().backupTableSpec()) {
                SimpleTableSegment table = (SimpleTableSegment) visit(each.tableName());
                BackupTableSegment backupTable = new BackupTableSegment(each.start.getStartIndex(), each.stop.getStopIndex(), table);
                if (null != each.partitionList()) {
                    backupTable.getPartitions().addAll(((CollectionValue<PartitionSegment>) visit(each.partitionList())).getValue());
                }
                result.getTables().add(backupTable);
            }
        }
        if (null != ctx.propertiesClause()) {
            result.setProperties(extractPropertiesSegment(ctx.propertiesClause()));
        }
        return result;
    }
    
    @Override
    public ASTNode visitCancelBackup(final CancelBackupContext ctx) {
        DorisCancelBackupStatement result = new DorisCancelBackupStatement(getDatabaseType());
        result.setGlobal(null != ctx.GLOBAL());
        if (null != ctx.databaseName()) {
            result.setDatabase((DatabaseSegment) visit(ctx.databaseName()));
        }
        return result;
    }
    
    @Override
    public ASTNode visitShowLoadWarnings(final ShowLoadWarningsContext ctx) {
        DorisShowLoadWarningsStatement result = new DorisShowLoadWarningsStatement(getDatabaseType());
        if (null != ctx.databaseName()) {
            result.setDatabase((DatabaseSegment) visit(ctx.databaseName()));
        }
        if (null != ctx.showLoadWarningsWhereCondition()) {
            ShowLoadWarningsWhereConditionContext condCtx = ctx.showLoadWarningsWhereCondition();
            if (null != condCtx.LOAD_JOB_ID()) {
                result.setConditionType("LOAD_JOB_ID");
            } else {
                result.setConditionType("LABEL");
            }
            result.setConditionValue(SQLUtils.getExactlyValue(condCtx.string().getText()));
        }
        return result;
    }
    
    @Override
    public ASTNode visitCancelLoadStatement(final CancelLoadStatementContext ctx) {
        DorisCancelLoadStatement result = new DorisCancelLoadStatement(getDatabaseType());
        if (null != ctx.databaseName()) {
            result.setDatabase((DatabaseSegment) visit(ctx.databaseName()));
        }
        if (null != ctx.cancelLoadWhereCondition()) {
            CancelLoadWhereConditionContext condCtx = ctx.cancelLoadWhereCondition();
            if (null != condCtx.STATE()) {
                result.setConditionType("STATE");
            } else if (null != condCtx.LIKE()) {
                result.setConditionType("LABEL_LIKE");
            } else {
                result.setConditionType("LABEL");
            }
            result.setConditionValue(SQLUtils.getExactlyValue(condCtx.string().getText()));
        }
        return result;
    }
    
    @Override
    public ASTNode visitShowTransaction(final ShowTransactionContext ctx) {
        DorisShowTransactionStatement result = new DorisShowTransactionStatement(getDatabaseType());
        if (null != ctx.fromDatabase()) {
            result.setFromDatabase(((FromDatabaseSegment) visit(ctx.fromDatabase())).getDatabase());
        }
        if (null != ctx.showWhereClause()) {
            result.setWhere((WhereSegment) visit(ctx.showWhereClause()));
        }
        return result;
    }
    
    @Override
    public ASTNode visitRecoverDatabase(final RecoverDatabaseContext ctx) {
        DorisRecoverStatement result = new DorisRecoverStatement(getDatabaseType());
        result.setDatabase((DatabaseSegment) visit(ctx.databaseName()));
        if (null != ctx.NUMBER_()) {
            result.setObjectId(Long.valueOf(ctx.NUMBER_().getText()));
        }
        if (null != ctx.identifier()) {
            result.setNewName(((IdentifierValue) visit(ctx.identifier())).getValue());
        }
        return result;
    }
    
    @Override
    public ASTNode visitRecoverTable(final RecoverTableContext ctx) {
        DorisRecoverStatement result = new DorisRecoverStatement(getDatabaseType());
        result.setTable((SimpleTableSegment) visit(ctx.tableName()));
        if (null != ctx.NUMBER_()) {
            result.setObjectId(Long.valueOf(ctx.NUMBER_().getText()));
        }
        if (null != ctx.identifier()) {
            result.setNewName(((IdentifierValue) visit(ctx.identifier())).getValue());
        }
        return result;
    }
    
    @Override
    public ASTNode visitRecoverPartition(final RecoverPartitionContext ctx) {
        DorisRecoverStatement result = new DorisRecoverStatement(getDatabaseType());
        result.setPartitionName(((IdentifierValue) visit(ctx.partitionName().identifier())).getValue());
        result.setTable((SimpleTableSegment) visit(ctx.tableName()));
        if (null != ctx.NUMBER_()) {
            result.setObjectId(Long.valueOf(ctx.NUMBER_().getText()));
        }
        if (!ctx.identifier().isEmpty()) {
            result.setNewName(((IdentifierValue) visit(ctx.identifier().get(0))).getValue());
        }
        return result;
    }
    // DORIS ADDED END
}
