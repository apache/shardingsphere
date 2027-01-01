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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.free;

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.exception.core.exception.protocol.DatabaseProtocolException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidRequestHandleException;
import org.apache.shardingsphere.database.protocol.firebird.err.FirebirdErrorPacketFactory;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.FirebirdFreeStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.command.executor.CommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.batch.FirebirdBatchStatementManager;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.FirebirdStatementIdGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.statement.FirebirdStatementResourceCleaner;

import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;

/**
 * Firebird free statement command executor.
 */
@RequiredArgsConstructor
public final class FirebirdFreeStatementCommandExecutor implements CommandExecutor {
    
    private final FirebirdFreeStatementPacket packet;
    
    private final ConnectionSession connectionSession;
    
    @HighFrequencyInvocation
    @Override
    public Collection<DatabasePacket> execute() throws SQLException {
        int statementId = FirebirdStatementIdGenerator.getInstance().resolveStatementId(connectionSession.getConnectionId(), packet.getStatementId());
        // TODO throw InvalidRequestHandleException when FirebirdFrontendEngine stops marking the transaction as failed for it
        if (!FirebirdStatementIdGenerator.getInstance().isStatementAllocated(connectionSession.getConnectionId(), statementId)) {
            return Collections.singleton(FirebirdErrorPacketFactory.newInstance(new InvalidRequestHandleException(statementId)));
        }
        switch (packet.getOption()) {
            case FirebirdFreeStatementPacket.DROP:
                unprepareStatement(statementId);
                FirebirdStatementIdGenerator.getInstance().releaseStatementId(connectionSession.getConnectionId(), statementId);
                break;
            case FirebirdFreeStatementPacket.UNPREPARE:
                unprepareStatement(statementId);
                break;
            case FirebirdFreeStatementPacket.CLOSE:
                FirebirdBatchStatementManager.getInstance().unregisterBatchStatement(connectionSession.getConnectionId(), statementId);
                FirebirdStatementResourceCleaner.clean(connectionSession, statementId, false);
                break;
            default:
                throw new DatabaseProtocolException("Unknown DSQL option type %d", packet.getOption());
        }
        return Collections.singleton(new FirebirdGenericResponsePacket());
    }
    
    private void unprepareStatement(final int statementId) throws SQLException {
        connectionSession.getServerPreparedStatementRegistry().removePreparedStatement(statementId);
        FirebirdBatchStatementManager.getInstance().unregisterBatchStatement(connectionSession.getConnectionId(), statementId);
        FirebirdStatementResourceCleaner.clean(connectionSession, statementId, true);
    }
}
