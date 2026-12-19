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

package org.apache.shardingsphere.proxy.frontend.firebird.command.databases.end;

import lombok.RequiredArgsConstructor;
import org.apache.shardingsphere.database.exception.firebird.exception.FirebirdSQLException;
import org.apache.shardingsphere.database.exception.firebird.vendor.FirebirdVendorError;
import org.apache.shardingsphere.database.protocol.firebird.constant.FirebirdConstant;
import org.apache.shardingsphere.database.protocol.firebird.packet.commonresponses.generic.FirebirdErrorPacketFactory;
import org.apache.shardingsphere.database.protocol.firebird.packet.commonresponses.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.proxy.backend.exception.BackendConnectionException;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.command.executor.CommandExecutor;
import org.apache.shardingsphere.proxy.frontend.firebird.command.transactions.FirebirdTransactionIdGenerator;
import org.apache.shardingsphere.proxy.frontend.firebird.establishingconnection.FirebirdConnectionResourceManager;

import java.util.Collection;
import java.util.Collections;

/**
 * DETACH - end database command executor for Firebird.
 */
@RequiredArgsConstructor
public final class FirebirdEndDatabaseCommandExecutor implements CommandExecutor {
    
    private final ConnectionSession connectionSession;
    
    @Override
    public Collection<DatabasePacket> execute() {
        int connectionId = connectionSession.getConnectionId();
        if (FirebirdTransactionIdGenerator.getInstance().hasActiveTransaction(connectionId) || connectionSession.getTransactionStatus().isInTransaction()) {
            return Collections.singleton(new FirebirdGenericResponsePacket().setErrorStatusVector(new FirebirdSQLException(FirebirdVendorError.OPEN_TRANSACTIONS, 1)));
        }
        connectionSession.getAttributeMap().attr(FirebirdConstant.DATABASE_DETACHED).set(true);
        try {
            connectionSession.getDatabaseConnectionManager().closeExecutionResources();
        } catch (final BackendConnectionException ex) {
            return Collections.singleton(FirebirdErrorPacketFactory.newInstance(ex.getExceptions().iterator().next()));
        } finally {
            FirebirdConnectionResourceManager.getInstance().releaseAttachmentResources(connectionId);
            connectionSession.getServerPreparedStatementRegistry().clear();
            connectionSession.getConnectionContext().close();
        }
        return Collections.singleton(new FirebirdGenericResponsePacket());
    }
}
