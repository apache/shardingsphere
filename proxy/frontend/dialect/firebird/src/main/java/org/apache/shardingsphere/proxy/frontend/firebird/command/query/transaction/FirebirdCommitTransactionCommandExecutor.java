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

package org.apache.shardingsphere.proxy.frontend.firebird.command.query.transaction;

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidTransactionHandleException;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.transaction.FirebirdCommitTransactionPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;
import org.apache.shardingsphere.proxy.backend.connector.jdbc.transaction.ProxyBackendTransactionManager;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.command.executor.CommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.cache.FirebirdBlobWriteCache;
import org.apache.shardingsphere.proxy.frontend.firebird.command.query.blob.generator.FirebirdBlobHandleGenerator;

import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;

/**
 * Firebird start transaction command executor.
 */
@RequiredArgsConstructor
public final class FirebirdCommitTransactionCommandExecutor implements CommandExecutor {
    
    private final FirebirdCommitTransactionPacket packet;
    
    private final ConnectionSession connectionSession;
    
    @Override
    public Collection<DatabasePacket> execute() throws SQLException {
        int transactionHandle = FirebirdTransactionIdGenerator.getInstance().resolveTransactionId(connectionSession.getConnectionId(), packet.getTransactionId());
        validateTransactionHandle(transactionHandle);
        if (!connectionSession.isAutoCommit()) {
            // TODO add rollback and return exception
            new ProxyBackendTransactionManager(connectionSession.getDatabaseConnectionManager()).commit();
        }
        FirebirdTransactionIdGenerator.getInstance().closeTransaction(connectionSession.getConnectionId(), transactionHandle);
        for (int each : FirebirdBlobWriteCache.getInstance().removeTransaction(connectionSession.getConnectionId(), transactionHandle)) {
            FirebirdBlobHandleGenerator.getInstance().releaseBlobHandle(connectionSession.getConnectionId(), each);
        }
        return Collections.singleton(new FirebirdGenericResponsePacket());
    }
    
    private void validateTransactionHandle(final int transactionHandle) {
        ShardingSpherePreconditions.checkState(FirebirdTransactionIdGenerator.getInstance().isTransactionActive(connectionSession.getConnectionId(), transactionHandle),
                () -> new InvalidTransactionHandleException(transactionHandle));
    }
}
