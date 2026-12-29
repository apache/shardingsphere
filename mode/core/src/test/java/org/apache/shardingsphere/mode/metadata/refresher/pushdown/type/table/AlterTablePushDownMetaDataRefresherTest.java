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

package org.apache.shardingsphere.mode.metadata.refresher.pushdown.type.table;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.metadata.database.ShardingSphereDatabase;
import org.apache.shardingsphere.infra.metadata.database.resource.ResourceMetaData;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereSchema;
import org.apache.shardingsphere.infra.metadata.database.schema.model.ShardingSphereTable;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.mode.metadata.refresher.pushdown.PushDownMetaDataManagerPersistServiceFixture;
import org.apache.shardingsphere.mode.metadata.refresher.pushdown.PushDownMetaDataRefresher;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.SimpleTableSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.table.TableNameSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.ddl.table.AlterTableStatement;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collections;
import java.util.Properties;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlterTablePushDownMetaDataRefresherTest {
    
    private static final String LOGIC_DATA_SOURCE_NAME = "logic_ds";
    
    private static final String SCHEMA_NAME = "PUBLIC";
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "H2");
    
    private final AlterTablePushDownMetaDataRefresher refresher = (AlterTablePushDownMetaDataRefresher) TypedSPILoader.getService(PushDownMetaDataRefresher.class, AlterTableStatement.class);
    
    @Test
    void assertRefreshRenameTableUsesActualDroppedName() throws SQLException {
        JdbcDataSource dataSource = createDataSource("rename_table");
        executeUpdate(dataSource, "CREATE TABLE \"Foo_New_Tbl\" (id INT)");
        PushDownMetaDataManagerPersistServiceFixture persistService = new PushDownMetaDataManagerPersistServiceFixture();
        ShardingSphereDatabase database = createDatabase(dataSource, "Foo_Old_Tbl");
        AlterTableStatement sqlStatement = AlterTableStatement.builder().databaseType(databaseType)
                .table(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("\"Foo_Old_Tbl\""))))
                .renameTable(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("\"Foo_New_Tbl\"")))).build();
        refresher.refresh(persistService, database, LOGIC_DATA_SOURCE_NAME, SCHEMA_NAME, databaseType, sqlStatement, new ConfigurationProperties(new Properties()));
        assertThat(persistService.getAlteredTableSchemaName(), is(SCHEMA_NAME));
        assertThat(persistService.getAlteredTables().iterator().next().getName(), is("Foo_New_Tbl"));
        assertThat(persistService.getDroppedTableNames(), contains("Foo_Old_Tbl"));
    }
    
    @Test
    void assertRefreshAlterTableWithoutRenameUsesLoadedTable() throws SQLException {
        JdbcDataSource dataSource = createDataSource("alter_table");
        executeUpdate(dataSource, "CREATE TABLE \"Foo_Old_Tbl\" (id INT)");
        PushDownMetaDataManagerPersistServiceFixture persistService = new PushDownMetaDataManagerPersistServiceFixture();
        ShardingSphereDatabase database = createDatabase(dataSource, "Foo_Old_Tbl");
        AlterTableStatement sqlStatement = AlterTableStatement.builder().databaseType(databaseType)
                .table(new SimpleTableSegment(new TableNameSegment(0, 0, new IdentifierValue("\"Foo_Old_Tbl\"")))).build();
        refresher.refresh(persistService, database, LOGIC_DATA_SOURCE_NAME, SCHEMA_NAME, databaseType, sqlStatement, new ConfigurationProperties(new Properties()));
        assertThat(persistService.getAlteredTableSchemaName(), is(SCHEMA_NAME));
        assertThat(persistService.getAlteredTables().iterator().next().getName(), is("Foo_Old_Tbl"));
        assertTrue(persistService.getDroppedTableNames().isEmpty());
    }
    
    private ShardingSphereDatabase createDatabase(final JdbcDataSource dataSource, final String currentTableName) {
        ShardingSphereSchema schema = new ShardingSphereSchema(SCHEMA_NAME, databaseType,
                Collections.singleton(new ShardingSphereTable(currentTableName, Collections.emptyList(), Collections.emptyList(), Collections.emptyList())), Collections.emptyList());
        return new ShardingSphereDatabase("foo_db", databaseType, new ResourceMetaData(Collections.singletonMap(LOGIC_DATA_SOURCE_NAME, dataSource)), new RuleMetaData(Collections.emptyList()),
                Collections.singleton(schema), new ConfigurationProperties(new Properties()));
    }
    
    private JdbcDataSource createDataSource(final String databaseName) {
        JdbcDataSource result = new JdbcDataSource();
        result.setURL("jdbc:h2:mem:" + databaseName + ";DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false");
        result.setUser("sa");
        result.setPassword("");
        return result;
    }
    
    private void executeUpdate(final JdbcDataSource dataSource, final String... sqls) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            for (String each : sqls) {
                statement.execute(each);
            }
        }
    }
}
