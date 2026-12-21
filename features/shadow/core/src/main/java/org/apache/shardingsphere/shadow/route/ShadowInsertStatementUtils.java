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

package org.apache.shardingsphere.shadow.route;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.expr.complex.CommonTableExpressionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.generic.WithSegment;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;

/**
 * Shadow insert statement utility.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ShadowInsertStatementUtils {
    
    /**
     * Whether the insert statement contains a data-modifying WITH clause.
     *
     * @param insertStatement insert statement
     * @return true if the insert statement contains a data-modifying WITH clause
     */
    public static boolean hasDataModifyingWith(final InsertStatement insertStatement) {
        return insertStatement.getWith().isPresent() && hasDataModifyingWith(insertStatement.getWith().get());
    }
    
    private static boolean hasDataModifyingWith(final WithSegment withSegment) {
        for (CommonTableExpressionSegment each : withSegment.getCommonTableExpressions()) {
            if (null != each.getDataModification()) {
                return true;
            }
            if (null != each.getSubquery() && null != each.getSubquery().getSelect() && hasDataModifyingWith(each.getSubquery().getSelect())) {
                return true;
            }
        }
        return false;
    }
    
    private static boolean hasDataModifyingWith(final SelectStatement selectStatement) {
        return selectStatement.getWith().isPresent() && hasDataModifyingWith(selectStatement.getWith().get());
    }
}
