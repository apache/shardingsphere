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

package org.apache.shardingsphere.proxy.frontend.firebird.command.arrays;

import org.apache.shardingsphere.database.protocol.firebird.packet.arrays.FirebirdGetSliceCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.arrays.FirebirdPutSliceCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.commonresponses.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.database.protocol.packet.command.CommandPacket;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.command.executor.CommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.FirebirdCommandExecutorFactory;
import org.firebirdsql.gds.ISCConstants;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;

import java.sql.SQLException;
import java.util.Collection;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isA;
import static org.mockito.Mockito.mock;

class FirebirdUnsupportedSliceCommandExecutorTest {
    
    @Test
    void assertExecuteGetSlice() throws SQLException {
        assertExecute(FirebirdCommandPacketType.GET_SLICE, FirebirdGetSliceCommandPacket.class);
    }
    
    private void assertExecute(final FirebirdCommandPacketType commandPacketType, final Class<? extends CommandPacket> commandPacketClass) throws SQLException {
        CommandExecutor actualExecutor = FirebirdCommandExecutorFactory.newInstance(commandPacketType, mock(commandPacketClass), mock(ConnectionSession.class, Answers.RETURNS_DEEP_STUBS));
        assertThat(actualExecutor, isA(FirebirdUnsupportedSliceCommandExecutor.class));
        Collection<DatabasePacket> actual = actualExecutor.execute();
        assertThat(actual.size(), is(1));
        assertThat(((FirebirdGenericResponsePacket) actual.iterator().next()).getErrorCode(), is(ISCConstants.isc_wish_list));
    }
    
    @Test
    void assertExecutePutSlice() throws SQLException {
        assertExecute(FirebirdCommandPacketType.PUT_SLICE, FirebirdPutSliceCommandPacket.class);
    }
}
