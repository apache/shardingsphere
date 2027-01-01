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

package org.apache.shardingsphere.data.pipeline.core.preparer.inventory.splitter;

import org.apache.shardingsphere.data.pipeline.core.context.TransmissionJobItemContext;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.DumperCommonContext;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.inventory.InventoryDumperContext;
import org.apache.shardingsphere.data.pipeline.core.ingest.dumper.mapper.ActualAndLogicTableNameMapper;
import org.apache.shardingsphere.data.pipeline.core.ingest.position.type.placeholder.IngestPlaceholderPosition;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InventoryDumperContextSplitterTest {
    
    @Test
    void assertSplit() {
        Map<String, String> tables = new LinkedHashMap<>(2, 1F);
        tables.put("orders", "sales");
        tables.put("Orders", "returns");
        DumperCommonContext commonContext = new DumperCommonContext("ds_0", mock(), new ActualAndLogicTableNameMapper(tables), mock());
        InventoryDumperContext dumperContext = new InventoryDumperContext(commonContext);
        dumperContext.setUniqueKeyColumns(Collections.emptyList());
        TransmissionJobItemContext jobItemContext = mock(TransmissionJobItemContext.class, RETURNS_DEEP_STUBS);
        when(jobItemContext.getInitProgress().getInventory().getInventoryPosition(anyString())).thenReturn(Collections.singletonMap("0", new IngestPlaceholderPosition()));
        Iterator<InventoryDumperContext> actual = new InventoryDumperContextSplitter(mock(), dumperContext).split(jobItemContext).iterator();
        InventoryDumperContext actualFirst = actual.next();
        assertThat(actualFirst.getActualTableName(), is("orders"));
        assertThat(actualFirst.getLogicTableName(), is("sales"));
        InventoryDumperContext actualSecond = actual.next();
        assertThat(actualSecond.getActualTableName(), is("Orders"));
        assertThat(actualSecond.getLogicTableName(), is("returns"));
        assertFalse(actual.hasNext());
    }
}
