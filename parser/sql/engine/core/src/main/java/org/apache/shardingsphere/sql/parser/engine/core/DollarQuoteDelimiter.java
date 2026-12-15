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

package org.apache.shardingsphere.sql.parser.engine.core;

/**
 * Opening delimiter of a dollar-quoted string.
 */
public final class DollarQuoteDelimiter {
    
    private String openingDelimiter;
    
    /**
     * Record the opening delimiter.
     *
     * @param text opening delimiter text
     */
    public void record(final String text) {
        openingDelimiter = text;
    }
    
    /**
     * Check whether the candidate matches the opening delimiter.
     *
     * @param text candidate delimiter text
     * @return whether the candidate matches the opening delimiter
     */
    public boolean matches(final String text) {
        return text.equals(openingDelimiter);
    }
    
    /**
     * Clear the opening delimiter.
     */
    public void clear() {
        openingDelimiter = null;
    }
}
