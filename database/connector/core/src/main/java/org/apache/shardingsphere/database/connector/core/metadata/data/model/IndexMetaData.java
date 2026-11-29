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

package org.apache.shardingsphere.database.connector.core.metadata.data.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;

/**
 * Index meta data.
 */
@RequiredArgsConstructor
@Getter
@Setter
@ToString
public final class IndexMetaData {
    
    private final String name;
    
    private Collection<String> columns = new LinkedList<>();
    
    private boolean unique;
    
    public IndexMetaData(final String name, final Collection<String> columns) {
        this.name = name;
        this.columns = columns;
    }
    
    @Override
    public boolean equals(final Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof IndexMetaData)) {
            return false;
        }
        IndexMetaData other = (IndexMetaData) obj;
        return unique == other.unique && Objects.equals(name, other.name) && Objects.equals(toOrderedList(columns), toOrderedList(other.columns));
    }
    
    @Override
    public int hashCode() {
        return Objects.hash(name, toOrderedList(columns), unique);
    }
    
    private static List<String> toOrderedList(final Collection<String> columns) {
        return null == columns ? null : new ArrayList<>(columns);
    }
}
