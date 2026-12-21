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

package org.apache.shardingsphere.proxy.frontend.firebird.command.transactions.end;

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidTransactionHandleException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdSingleHandleCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.commonresponses.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction.ProxyBackendTransactionManager;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.command.executor.CommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.FirebirdBlobHandleGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.command.blobs.FirebirdBlobWriteCache;
import org.apache.shardingsphere.proxy.frontend.firebird.command.transactions.FirebirdTransactionIdGenerator;

import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;

/**
 * End transaction command executor for Firebird.
 */
@RequiredArgsConstructor
public final class FirebirdEndTransactionCommandExecutor implements CommandExecutor {
    
    private final FirebirdSingleHandleCommandPacket packet;
    
    private final ConnectionSession connectionSession;
    
    private final FirebirdCommandPacketType commandPacketType;
    
    @Override
    @HighFrequencyInvocation
    public Collection<DatabasePacket> execute() throws SQLException {
        int transactionHandle = FirebirdTransactionIdGenerator.getInstance().resolveTransactionId(connectionSession.getConnectionId(), packet.getObjectHandle());
        validateTransactionHandle(transactionHandle);
        if (!connectionSession.isAutoCommit()) {
            ProxyBackendTransactionManager transactionManager = new ProxyBackendTransactionManager(connectionSession.getDatabaseConnectionManager());
            if (FirebirdCommandPacketType.COMMIT == commandPacketType) {
                transactionManager.commit();
            } else {
                transactionManager.rollback();
            }
        }
        FirebirdTransactionIdGenerator.getInstance().closeTransaction(connectionSession.getConnectionId(), transactionHandle);
        for (int each : FirebirdBlobWriteCache.getInstance().removeWrites(connectionSession.getConnectionId(), transactionHandle)) {
            FirebirdBlobHandleGenerator.getInstance().releaseBlobHandle(connectionSession.getConnectionId(), each);
        }
        return Collections.singleton(new FirebirdGenericResponsePacket());
    }
    
    private void validateTransactionHandle(final int transactionHandle) {
        ShardingSpherePreconditions.checkState(FirebirdTransactionIdGenerator.getInstance().isTransactionActive(connectionSession.getConnectionId(), transactionHandle),
                () -> new InvalidTransactionHandleException(transactionHandle));
    }
}
