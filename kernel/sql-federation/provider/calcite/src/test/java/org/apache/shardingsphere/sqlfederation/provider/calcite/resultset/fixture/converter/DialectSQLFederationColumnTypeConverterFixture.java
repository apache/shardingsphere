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

package org.apache.shardingsphere.sqlfederation.provider.calcite.resultset.fixture.converter;

import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.shardingsphere.sqlfederation.resultset.converter.DialectSQLFederationColumnTypeConverter;

/**
 * Dialect SQL federation column type converter fixture.
 */
public final class DialectSQLFederationColumnTypeConverterFixture implements DialectSQLFederationColumnTypeConverter {
    
    @Override
    public Object convertColumnValue(final Object columnValue) {
        return columnValue;
    }
    
    @Override
    public int convertColumnType(final SqlTypeName sqlTypeName) {
        return sqlTypeName.getJdbcOrdinal();
    }
    
    @Override
    public String getDatabaseType() {
        return "FIXTURE";
    }
}
