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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob;

import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidSegstrIdException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.execute.protocol.FirebirdBlobBinaryProtocolValue;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.cache.FirebirdBlobWriteCache;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({FirebirdBlobWriteCache.class, FirebirdBlobBinaryProtocolValue.class})
class FirebirdBlobContentResolverTest {
    
    @Test
    void assertResolveEmptyBlob() {
        assertThat(FirebirdBlobContentResolver.resolve(1, 2, 0L), is(new byte[0]));
    }
    
    @Test
    void assertResolveResultBlob() {
        byte[] expected = {1, 2};
        when(FirebirdBlobBinaryProtocolValue.getBlobContent(1, -3L)).thenReturn(expected);
        assertThat(FirebirdBlobContentResolver.resolve(1, 2, -3L), is(expected));
    }
    
    @Test
    void assertResolveUnknownResultBlob() {
        assertThrows(InvalidSegstrIdException.class, () -> FirebirdBlobContentResolver.resolve(1, 2, -3L));
    }
    
    @Test
    void assertResolveClosedBlob() {
        byte[] expected = {3, 4};
        when(FirebirdBlobWriteCache.getInstance().isClosedInTransaction(1, 2, 3L)).thenReturn(true);
        when(FirebirdBlobWriteCache.getInstance().getBlobData(1, 3L)).thenReturn(Optional.of(expected));
        assertThat(FirebirdBlobContentResolver.resolve(1, 2, 3L), is(expected));
    }
    
    @Test
    void assertResolveUnavailableBlob() {
        assertThrows(InvalidSegstrIdException.class, () -> FirebirdBlobContentResolver.resolve(1, 2, 3L));
    }
}
