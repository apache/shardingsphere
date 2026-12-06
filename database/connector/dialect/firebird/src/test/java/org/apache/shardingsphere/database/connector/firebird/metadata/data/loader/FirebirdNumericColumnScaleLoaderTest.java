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

package org.apache.shardingsphere.database.connector.firebird.metadata.data.loader;

import org.apache.shardingsphere.database.connector.core.metadata.data.loader.MetaDataLoaderMaterial;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Collections;
import java.util.Map;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FirebirdNumericColumnScaleLoaderTest {
    
    private final DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "Firebird");
    
    @Mock
    private DataSource dataSource;
    
    @Mock
    private Connection connection;
    
    @Mock
    private DatabaseMetaData databaseMetaData;
    
    @Mock
    private ResultSet columnsResultSet;
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("recordedColumnScaleArguments")
    void assertLoadWithColumnMetadata(final String name, final int dataType, final String columnName, final int scale, final Map<String, Integer> expected) throws SQLException {
        mockLoadPrerequisites();
        when(columnsResultSet.next()).thenReturn(true, false);
        when(columnsResultSet.getString("TABLE_NAME")).thenReturn("FOO_TBL");
        when(columnsResultSet.getInt("DATA_TYPE")).thenReturn(dataType);
        when(columnsResultSet.getString("COLUMN_NAME")).thenReturn(columnName);
        when(columnsResultSet.getInt("DECIMAL_DIGITS")).thenReturn(scale);
        MetaDataLoaderMaterial material = new MetaDataLoaderMaterial(Collections.singleton("FOO_TBL"), "logic_ds", dataSource, databaseType, "schema");
        Map<String, Map<String, Integer>> actual = new FirebirdNumericColumnScaleLoader(material).load();
        assertThat(actual, hasKey("FOO_TBL"));
        assertThat(actual.get("FOO_TBL"), is(expected));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("emptyColumnMetadataArguments")
    void assertLoadWithEmptyColumnMetadata(final String name, final String tableName, final Integer dataType, final boolean stubColumnName, final String columnName,
                                           final boolean stubScale, final boolean wasNull) throws SQLException {
        mockLoadPrerequisites();
        when(columnsResultSet.next()).thenReturn(true, false);
        when(columnsResultSet.getString("TABLE_NAME")).thenReturn(tableName);
        if (null != dataType) {
            when(columnsResultSet.getInt("DATA_TYPE")).thenReturn(dataType);
        }
        if (stubColumnName) {
            when(columnsResultSet.getString("COLUMN_NAME")).thenReturn(columnName);
        }
        if (stubScale) {
            when(columnsResultSet.getInt("DECIMAL_DIGITS")).thenReturn(0);
            when(columnsResultSet.wasNull()).thenReturn(wasNull);
        }
        MetaDataLoaderMaterial material = new MetaDataLoaderMaterial(Collections.singleton("FOO_TBL"), "logic_ds", dataSource, databaseType, "schema");
        Map<String, Map<String, Integer>> actual = new FirebirdNumericColumnScaleLoader(material).load();
        assertThat(actual, hasKey("FOO_TBL"));
        assertTrue(actual.get("FOO_TBL").isEmpty());
    }
    
    @Test
    void assertLoadWithNoTables() throws SQLException {
        MetaDataLoaderMaterial material = new MetaDataLoaderMaterial(Collections.emptyList(), "logic_ds", dataSource, databaseType, "schema");
        assertTrue(new FirebirdNumericColumnScaleLoader(material).load().isEmpty());
    }
    
    private void mockLoadPrerequisites() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(databaseMetaData);
        when(connection.getCatalog()).thenReturn("catalog");
        when(connection.getSchema()).thenReturn("schema");
        when(databaseMetaData.getColumns("catalog", "schema", "FOO_TBL", "%")).thenReturn(columnsResultSet);
    }
    
    private static Stream<Arguments> recordedColumnScaleArguments() {
        return Stream.of(
                Arguments.of("records numeric column scale", Types.NUMERIC, "numeric_col", 2, Collections.singletonMap("NUMERIC_COL", 2)),
                Arguments.of("records decimal column scale", Types.DECIMAL, "decimal_col", 4, Collections.singletonMap("DECIMAL_COL", 4)),
                Arguments.of("records zero scale", Types.NUMERIC, "id_col", 0, Collections.singletonMap("ID_COL", 0)));
    }
    
    private static Stream<Arguments> emptyColumnMetadataArguments() {
        return Stream.of(
                Arguments.of("skips mismatched table metadata", "BAR_TBL", null, false, null, false, false),
                Arguments.of("skips inexact numeric type", "FOO_TBL", Types.DOUBLE, false, null, false, false),
                Arguments.of("skips null column name", "FOO_TBL", Types.NUMERIC, true, null, false, false),
                Arguments.of("skips null scale", "FOO_TBL", Types.NUMERIC, true, "numeric_col", true, true));
    }
}
