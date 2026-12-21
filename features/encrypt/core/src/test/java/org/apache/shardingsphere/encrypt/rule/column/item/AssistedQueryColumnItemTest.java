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

package org.apache.shardingsphere.encrypt.rule.column.item;

import org.apache.shardingsphere.encrypt.spi.EncryptAlgorithm;
import org.apache.shardingsphere.encrypt.spi.EncryptAlgorithmMetaData;
import org.apache.shardingsphere.infra.algorithm.core.config.AlgorithmConfiguration;
import org.apache.shardingsphere.infra.algorithm.core.context.AlgorithmSQLContext;
import org.apache.shardingsphere.infra.parameter.NationalCharacterString;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Properties;

import static org.apache.shardingsphere.test.infra.framework.matcher.ShardingSphereArgumentVerifyMatchers.deepEq;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AssistedQueryColumnItemTest {
    
    @Test
    void assertEncryptNullNationalCharacterStringValue() {
        EncryptAlgorithm encryptAlgorithm = mockEncryptAlgorithm();
        assertNull(new AssistedQueryColumnItem("foo_col", encryptAlgorithm).encrypt("foo_db", "foo_schema", "foo_tbl", "foo_col", new NationalCharacterString(null)));
        verify(encryptAlgorithm, never()).encrypt(any(), any());
    }
    
    @Test
    void assertEncryptNationalCharacterStringValue() {
        EncryptAlgorithm encryptAlgorithm = mockEncryptAlgorithm();
        when(encryptAlgorithm.encrypt(eq("foo_value"), deepEq(new AlgorithmSQLContext("foo_db", "foo_schema", "foo_tbl", "foo_col")))).thenReturn("encrypted_foo_value");
        AssistedQueryColumnItem item = new AssistedQueryColumnItem("foo_col", encryptAlgorithm);
        assertThat(item.encrypt("foo_db", "foo_schema", "foo_tbl", "foo_col", new NationalCharacterString("foo_value")), is("encrypted_foo_value"));
    }
    
    private EncryptAlgorithm mockEncryptAlgorithm() {
        EncryptAlgorithm result = mock(EncryptAlgorithm.class);
        when(result.getMetaData()).thenReturn(new EncryptAlgorithmMetaData(true, true, false, String.class));
        when(result.getEncoder()).thenReturn(Optional.empty());
        when(result.toConfiguration()).thenReturn(new AlgorithmConfiguration("FIXTURE", new Properties()));
        return result;
    }
}
