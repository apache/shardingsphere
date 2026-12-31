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

package org.apache.shardingsphere.infra.metadata.database.schema;

import com.cedarsoftware.util.CaseInsensitiveMap.CaseInsensitiveString;

import javax.annotation.Nullable;
import java.util.Objects;

/**
 * Qualified table.
 */
public final class QualifiedTable {
    
    private final CaseInsensitiveString schemaName;
    
    private final CaseInsensitiveString tableName;
    
    public QualifiedTable(@Nullable final String schemaName, @Nullable final String tableName) {
        this.schemaName = null == schemaName ? null : CaseInsensitiveString.of(schemaName);
        this.tableName = null == tableName ? null : CaseInsensitiveString.of(tableName);
    }
    
    /**
     * Get schema name.
     *
     * @return schema name
     */
    @Nullable
    public String getSchemaName() {
        return Objects.toString(schemaName, null);
    }
    
    /**
     * Get table name.
     *
     * @return table name
     */
    @Nullable
    public String getTableName() {
        return Objects.toString(tableName, null);
    }
    
    /**
     * Get qualified table name.
     *
     * @return qualified table name
     */
    public String format() {
        return null == getSchemaName() ? getTableName() : String.join(".", getSchemaName(), getTableName());
    }
    
    @Override
    public boolean equals(final Object o) {
        if (null == o || getClass() != o.getClass()) {
            return false;
        }
        QualifiedTable that = (QualifiedTable) o;
        return Objects.equals(schemaName, that.schemaName) && Objects.equals(tableName, that.tableName);
    }
    
    @Override
    public int hashCode() {
        return Objects.hash(schemaName, tableName);
    }
    
    @Override
    public String toString() {
        return format();
    }
}
