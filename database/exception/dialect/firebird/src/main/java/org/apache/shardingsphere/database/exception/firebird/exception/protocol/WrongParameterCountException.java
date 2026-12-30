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

package org.apache.shardingsphere.database.exception.firebird.exception.protocol;

import lombok.Getter;
import org.apache.shardingsphere.database.exception.core.exception.SQLDialectException;

/**
 * Wrong parameter count exception for Firebird.
 */
@Getter
public final class WrongParameterCountException extends SQLDialectException {
    
    private static final long serialVersionUID = 7421903856103782951L;
    
    private final int expectedParameterCount;
    
    private final int actualFieldCount;
    
    public WrongParameterCountException(final int expectedParameterCount, final int actualFieldCount) {
        super(String.format("Wrong number of parameters (expected %d, got %d)", expectedParameterCount, actualFieldCount));
        this.expectedParameterCount = expectedParameterCount;
        this.actualFieldCount = actualFieldCount;
    }
}
