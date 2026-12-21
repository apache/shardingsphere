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

package org.apache.shardingsphere.database.connector.firebird.metadata.data;

import com.google.common.collect.ImmutableMap;
import org.apache.shardingsphere.database.connector.core.metadata.data.model.TableMetaData;
import org.apache.shardingsphere.database.connector.firebird.metadata.data.FirebirdColumnScaleRegistry.FixedPoint;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FirebirdColumnScaleRegistryTest {
    
    private final FirebirdColumnScaleRegistry<TableMetaData> registry = new FirebirdColumnScaleRegistry<>();
    
    private final TableMetaData table = new TableMetaData("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
    
    @Test
    void assertFindColumns() throws SQLException {
        Map<String, FixedPoint> columns = ImmutableMap.of("D", FixedPoint.of(18, 4), "d", FixedPoint.of(4, 2), "ID", FixedPoint.of(9, 0));
        assertThat(registry.findColumns(table), is(Optional.empty()));
        registry.loadColumns(table, () -> columns);
        assertThat(registry.findColumns(table), is(Optional.of(columns)));
    }
    
    @Test
    @SuppressWarnings("unchecked")
    void assertLoadColumnsInSameTable() throws Exception {
        Callable<Map<String, FixedPoint>> loader = mock(Callable.class);
        FixedPoint column = FixedPoint.of(20, 2);
        Map<String, FixedPoint> columns = Collections.singletonMap("D", column);
        when(loader.call()).thenReturn(columns);
        Map<String, FixedPoint> actual = registry.loadColumns(table, loader);
        assertThat(actual, sameInstance(columns));
        assertThat(actual.get("D"), sameInstance(column));
        assertThat(registry.loadColumns(table, loader), sameInstance(actual));
        verify(loader).call();
    }
    
    @Test
    void assertLoadColumnsAfterTableReplacement() throws SQLException {
        TableMetaData replacement = new TableMetaData("foo_tbl", Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        FixedPoint original = FixedPoint.of(18, 2);
        FixedPoint updated = FixedPoint.of(18, 4);
        registry.loadColumns(table, () -> Collections.singletonMap("D", original));
        assertThat(registry.findColumns(replacement), is(Optional.empty()));
        Map<String, FixedPoint> actual = registry.loadColumns(replacement, () -> Collections.singletonMap("D", updated));
        assertThat(actual.get("D"), sameInstance(updated));
    }
    
    @Test
    void assertLoadColumnsWithLoadFailure() {
        SQLException cause = new SQLException("Metadata unavailable");
        SQLException actual = assertThrows(SQLException.class, () -> registry.loadColumns(table, () -> {
            throw cause;
        }));
        assertThat(actual, sameInstance(cause));
    }
    
    @Test
    void assertLoadColumnsWithCheckedException() {
        IOException cause = new IOException("Metadata unavailable");
        SQLException actual = assertThrows(SQLException.class, () -> registry.loadColumns(table, () -> {
            throw cause;
        }));
        assertThat(actual.getCause(), sameInstance(cause));
    }
}
