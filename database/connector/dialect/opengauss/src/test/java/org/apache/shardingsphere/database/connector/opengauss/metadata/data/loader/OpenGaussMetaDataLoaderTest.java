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

package org.apache.shardingsphere.database.connector.opengauss.metadata.data.loader;

import org.apache.shardingsphere.database.connector.core.metadata.data.loader.DialectMetaDataLoader;
import org.apache.shardingsphere.database.connector.core.metadata.data.loader.MetaDataLoaderMaterial;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.ColumnMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.IndexMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.SchemaMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.TableMetaData;
import org.apache.shardingsphere.database.connector.core.metadata.database.datatype.DataTypeRegistry;
import org.apache.shardingsphere.database.connector.core.metadata.database.enums.TableType;
import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.concurrent.Callable;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OpenGaussMetaDataLoaderTest {
    
    private static final String BASIC_TABLE_META_DATA_SQL =
            "SELECT table_name, column_name, ordinal_position, data_type, udt_name, column_default, table_schema, is_nullable, collation_schema, collation_name"
                    + " FROM information_schema.columns WHERE table_schema IN ('public')";
    
    private static final String TABLE_META_DATA_SQL_WITHOUT_TABLES = BASIC_TABLE_META_DATA_SQL + " ORDER BY ordinal_position";
    
    private static final String TABLE_META_DATA_SQL_WITH_TABLES = BASIC_TABLE_META_DATA_SQL + " AND table_name IN ('tbl') ORDER BY ordinal_position";
    
    private static final String PRIMARY_KEY_META_DATA_SQL = "SELECT tc.table_name, kc.column_name, kc.table_schema FROM information_schema.table_constraints tc"
            + " JOIN information_schema.key_column_usage kc ON kc.table_schema = tc.table_schema AND kc.table_name = tc.table_name AND kc.constraint_name = tc.constraint_name"
            + " WHERE tc.constraint_type = 'PRIMARY KEY' AND kc.ordinal_position IS NOT NULL AND kc.table_schema IN ('public')";
    
    private static final String BASIC_INDEX_META_DATA_SQL = "SELECT tablename, indexname, schemaname FROM pg_indexes WHERE schemaname IN ('public')";
    
    private static final String ADVANCE_INDEX_META_DATA_SQL =
            "SELECT idx.relname as index_name, insp.nspname as index_schema, tbl.relname as table_name, att.attname AS column_name, pgi.indisunique as is_unique, pgi.indisprimary as is_primary"
                    + " FROM (SELECT indexrelid, indrelid, indisunique, indisprimary, indkey, generate_subscripts(indkey, 1) AS position FROM pg_index) pgi"
                    + " JOIN pg_class idx ON idx.oid = pgi.indexrelid JOIN pg_namespace insp ON insp.oid = idx.relnamespace JOIN pg_class tbl ON tbl.oid = pgi.indrelid"
                    + " JOIN pg_namespace tnsp ON tnsp.oid = tbl.relnamespace"
                    + " JOIN pg_attribute att ON att.attrelid = tbl.oid AND att.attnum = pgi.indkey[pgi.position] WHERE tnsp.nspname IN ('public')"
                    + " ORDER BY insp.nspname, idx.relname, pgi.position";
    
    private static final String VIEW_META_DATA_SQL_WITHOUT_TABLES = "SELECT table_schema, table_name FROM information_schema.views WHERE table_schema IN ('public')";
    
    private static final String VIEW_META_DATA_SQL_WITH_TABLES = "SELECT table_schema, table_name FROM information_schema.views WHERE table_schema IN ('public') AND table_name IN ('tbl')";
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "openGauss");
    
    private final DialectMetaDataLoader dialectMetaDataLoader = DatabaseTypedSPILoader.getService(DialectMetaDataLoader.class, databaseType);
    
    @SuppressWarnings({"JDBCResourceOpenedButNotSafelyClosed", "resource"})
    @ParameterizedTest(name = "{0}")
    @MethodSource("loadArguments")
    void assertLoad(final String name, final Collection<String> actualTableNames, final String tableMetaDataSQL,
                    final Callable<ResultSet> tableMetaDataResultSetFactory, final Callable<ResultSet> advanceIndexMetaDataResultSetFactory,
                    final String viewMetaDataSQL, final boolean hasView, final TableType expectedTableType, final boolean expectedNameColumnCaseSensitive) throws Exception {
        DataSource dataSource = mockDataSource();
        ResultSet schemaResultSet = mockSchemaMetaDataResultSet();
        when(dataSource.getConnection().getMetaData().getSchemas()).thenReturn(schemaResultSet);
        ResultSet tableResultSet = tableMetaDataResultSetFactory.call();
        when(dataSource.getConnection().prepareStatement(tableMetaDataSQL).executeQuery()).thenReturn(tableResultSet);
        ResultSet primaryKeyResultSet = mockPrimaryKeyMetaDataResultSet();
        when(dataSource.getConnection().prepareStatement(PRIMARY_KEY_META_DATA_SQL).executeQuery()).thenReturn(primaryKeyResultSet);
        ResultSet indexResultSet = mockIndexMetaDataResultSet();
        when(dataSource.getConnection().prepareStatement(BASIC_INDEX_META_DATA_SQL).executeQuery()).thenReturn(indexResultSet);
        ResultSet advanceIndexResultSet = advanceIndexMetaDataResultSetFactory.call();
        when(dataSource.getConnection().prepareStatement(ADVANCE_INDEX_META_DATA_SQL).executeQuery()).thenReturn(advanceIndexResultSet);
        ResultSet viewResultSet = mockViewMetaDataResultSet(hasView);
        when(dataSource.getConnection().prepareStatement(viewMetaDataSQL).executeQuery()).thenReturn(viewResultSet);
        DataTypeRegistry.load(dataSource, "openGauss");
        Collection<SchemaMetaData> schemaMetaData = dialectMetaDataLoader.load(new MetaDataLoaderMaterial(actualTableNames, "foo_ds", dataSource, databaseType, "sharding_db"));
        assertTableMetaDataMap(schemaMetaData, expectedTableType, expectedNameColumnCaseSensitive);
    }
    
    private ResultSet mockSchemaMetaDataResultSet() throws SQLException {
        ResultSet result = mock(ResultSet.class);
        when(result.next()).thenReturn(true, false);
        when(result.getString("TABLE_SCHEM")).thenReturn("public");
        return result;
    }
    
    @SuppressWarnings("JDBCResourceOpenedButNotSafelyClosed")
    private DataSource mockDataSource() throws SQLException {
        DataSource result = mock(DataSource.class, RETURNS_DEEP_STUBS);
        ResultSet typeInfoResultSet = mockTypeInfoResultSet();
        when(result.getConnection().getMetaData().getTypeInfo()).thenReturn(typeInfoResultSet);
        return result;
    }
    
    private ResultSet mockTypeInfoResultSet() throws SQLException {
        ResultSet result = mock(ResultSet.class);
        when(result.next()).thenReturn(true, true, false);
        when(result.getString("TYPE_NAME")).thenReturn("int4", "varchar");
        when(result.getInt("DATA_TYPE")).thenReturn(Types.INTEGER, Types.VARCHAR);
        return result;
    }
    
    private ResultSet mockPrimaryKeyMetaDataResultSet() throws SQLException {
        ResultSet result = mock(ResultSet.class);
        when(result.next()).thenReturn(true, false);
        when(result.getString("table_name")).thenReturn("tbl");
        when(result.getString("column_name")).thenReturn("id");
        when(result.getString("table_schema")).thenReturn("public");
        return result;
    }
    
    private static ResultSet mockIndexMetaDataResultSet() throws SQLException {
        ResultSet result = mock(ResultSet.class);
        when(result.next()).thenReturn(true, false);
        when(result.getString("tablename")).thenReturn("tbl");
        when(result.getString("indexname")).thenReturn("tbl_pkey");
        when(result.getString("schemaname")).thenReturn("public");
        return result;
    }
    
    private static ResultSet mockAdvanceIndexMetaDataResultSet() throws SQLException {
        ResultSet result = mock(ResultSet.class);
        when(result.next()).thenReturn(true, true, false);
        when(result.getString("table_name")).thenReturn("tbl", "tbl");
        when(result.getString("column_name")).thenReturn("name", "id");
        when(result.getString("index_name")).thenReturn("tbl_pkey", "tbl_pkey");
        when(result.getString("index_schema")).thenReturn("public", "public");
        when(result.getBoolean("is_unique")).thenReturn(true, true);
        when(result.getBoolean("is_primary")).thenReturn(true);
        return result;
    }
    
    private static ResultSet mockAdvanceIndexMetaDataResultSetWithUnmatchedRows() throws SQLException {
        ResultSet result = mock(ResultSet.class);
        when(result.next()).thenReturn(true, true, true, true, false);
        when(result.getString("table_name")).thenReturn("tbl", "tbl", "tbl", "tbl");
        when(result.getString("column_name")).thenReturn("id", "id", "name", "id");
        when(result.getString("index_name")).thenReturn("missing_index", "not_matched", "tbl_pkey", "tbl_pkey");
        when(result.getString("index_schema")).thenReturn("ignored_schema", "public", "public", "public");
        when(result.getBoolean("is_unique")).thenReturn(false, true, true, true);
        when(result.getBoolean("is_primary")).thenReturn(true);
        return result;
    }
    
    private static ResultSet mockViewMetaDataResultSet(final boolean hasView) throws SQLException {
        ResultSet result = mock(ResultSet.class);
        when(result.next()).thenReturn(hasView, false);
        when(result.getString("table_schema")).thenReturn("public");
        when(result.getString("table_name")).thenReturn("tbl");
        return result;
    }
    
    private void assertTableMetaDataMap(final Collection<SchemaMetaData> schemaMetaDataList, final TableType expectedTableType, final boolean expectedNameColumnCaseSensitive) {
        assertThat(schemaMetaDataList.size(), is(1));
        TableMetaData actualTableMetaData = schemaMetaDataList.iterator().next().getTables().iterator().next();
        assertThat(actualTableMetaData.getType(), is(expectedTableType));
        assertThat(actualTableMetaData.getColumns().size(), is(2));
        Iterator<ColumnMetaData> columnsIterator = actualTableMetaData.getColumns().iterator();
        assertColumnMetaData(columnsIterator.next(), new ColumnMetaData("id", Types.INTEGER, true, true, true, true, false, false));
        assertColumnMetaData(columnsIterator.next(), new ColumnMetaData("name", Types.VARCHAR, false, false, expectedNameColumnCaseSensitive, true, false, true));
        assertThat(actualTableMetaData.getIndexes().size(), is(1));
        Iterator<IndexMetaData> indexesIterator = actualTableMetaData.getIndexes().iterator();
        IndexMetaData indexMetaData = new IndexMetaData("tbl_pkey", Arrays.asList("name", "id"));
        indexMetaData.setUnique(true);
        assertIndexMetaData(indexesIterator.next(), indexMetaData);
    }
    
    private void assertColumnMetaData(final ColumnMetaData actual, final ColumnMetaData expected) {
        assertThat(actual.getName(), is(expected.getName()));
        assertThat(actual.getDataType(), is(expected.getDataType()));
        assertThat(actual.isPrimaryKey(), is(expected.isPrimaryKey()));
        assertThat(actual.isGenerated(), is(expected.isGenerated()));
        assertThat(actual.isCaseSensitive(), is(expected.isCaseSensitive()));
        assertThat(actual.isVisible(), is(expected.isVisible()));
        assertThat(actual.isUnsigned(), is(expected.isUnsigned()));
        assertThat(actual.isNullable(), is(expected.isNullable()));
    }
    
    private void assertIndexMetaData(final IndexMetaData actual, final IndexMetaData expected) {
        assertThat(actual.getName(), is(expected.getName()));
        assertThat(actual.getColumns(), is(expected.getColumns()));
        assertThat(actual.isUnique(), is(expected.isUnique()));
        assertTrue(actual.isDefaultPrimaryKey());
    }
    
    private static Stream<Arguments> loadArguments() {
        Stream<Arguments> officialCaseInsensitiveCollationArguments = Stream.of(
                "utf8mb4_general_ci", "utf8mb4_unicode_ci", "utf8_general_ci", "utf8_unicode_ci", "gbk_chinese_ci", "gb18030_chinese_ci")
                .map(each -> Arguments.of("with official case-insensitive collation " + each, Collections.singletonList("tbl"), TABLE_META_DATA_SQL_WITH_TABLES,
                        (Callable<ResultSet>) () -> mockTableMetaDataResultSet("", "pg_catalog", each),
                        (Callable<ResultSet>) OpenGaussMetaDataLoaderTest::mockAdvanceIndexMetaDataResultSet,
                        VIEW_META_DATA_SQL_WITH_TABLES, false, TableType.TABLE, false));
        return Stream.concat(officialCaseInsensitiveCollationArguments, Stream.of(
                Arguments.of("without tables and binary collation", Collections.emptyList(), TABLE_META_DATA_SQL_WITHOUT_TABLES,
                        (Callable<ResultSet>) () -> mockTableMetaDataResultSet("", "pg_catalog", "utf8mb4_bin"),
                        (Callable<ResultSet>) OpenGaussMetaDataLoaderTest::mockAdvanceIndexMetaDataResultSet,
                        VIEW_META_DATA_SQL_WITHOUT_TABLES, true, TableType.VIEW, true),
                Arguments.of("with view table", Collections.singletonList("tbl"), TABLE_META_DATA_SQL_WITH_TABLES,
                        (Callable<ResultSet>) () -> mockTableMetaDataResultSet("", "pg_catalog", "utf8mb4_bin"),
                        (Callable<ResultSet>) OpenGaussMetaDataLoaderTest::mockAdvanceIndexMetaDataResultSet,
                        VIEW_META_DATA_SQL_WITH_TABLES, true, TableType.VIEW, true),
                Arguments.of("with unknown case-insensitive collation", Collections.singletonList("tbl"), TABLE_META_DATA_SQL_WITH_TABLES,
                        (Callable<ResultSet>) () -> mockTableMetaDataResultSet("", "pg_catalog", "custom_ci"),
                        (Callable<ResultSet>) OpenGaussMetaDataLoaderTest::mockAdvanceIndexMetaDataResultSet,
                        VIEW_META_DATA_SQL_WITH_TABLES, false, TableType.TABLE, true),
                Arguments.of("with user-defined collation", Collections.singletonList("tbl"), TABLE_META_DATA_SQL_WITH_TABLES,
                        (Callable<ResultSet>) () -> mockTableMetaDataResultSet("", "foo_schema", "utf8mb4_general_ci"),
                        (Callable<ResultSet>) OpenGaussMetaDataLoaderTest::mockAdvanceIndexMetaDataResultSet,
                        VIEW_META_DATA_SQL_WITH_TABLES, false, TableType.TABLE, true),
                Arguments.of("with unmatched advance index rows and null default", Collections.singletonList("tbl"), TABLE_META_DATA_SQL_WITH_TABLES,
                        (Callable<ResultSet>) () -> mockTableMetaDataResultSet(null, null, null),
                        (Callable<ResultSet>) OpenGaussMetaDataLoaderTest::mockAdvanceIndexMetaDataResultSetWithUnmatchedRows,
                        VIEW_META_DATA_SQL_WITH_TABLES, false, TableType.TABLE, true)));
    }
    
    private static ResultSet mockTableMetaDataResultSet(final String nameColumnDefault, final String nameColumnCollationSchema, final String nameColumnCollationName) throws SQLException {
        ResultSet result = mock(ResultSet.class);
        when(result.next()).thenReturn(true, true, false);
        when(result.getString("table_name")).thenReturn("tbl");
        when(result.getString("column_name")).thenReturn("id", "name");
        when(result.getInt("ordinal_position")).thenReturn(1, 2);
        when(result.getString("data_type")).thenReturn("integer", "character varying");
        when(result.getString("udt_name")).thenReturn("int4", "varchar");
        when(result.getString("column_default")).thenReturn("nextval('id_seq'::regclass)", nameColumnDefault);
        when(result.getString("table_schema")).thenReturn("public", "public");
        when(result.getString("is_nullable")).thenReturn("NO", "YES");
        when(result.getString("collation_schema")).thenReturn(null, nameColumnCollationSchema);
        when(result.getString("collation_name")).thenReturn(nameColumnCollationName);
        return result;
    }
}
