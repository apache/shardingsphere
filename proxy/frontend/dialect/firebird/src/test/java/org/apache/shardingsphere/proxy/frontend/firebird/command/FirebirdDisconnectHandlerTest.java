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

package org.apache.shardingsphere.proxy.frontend.firebird.command;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.embedded.EmbeddedChannel;
import org.apache.shardingsphere.authentication.result.AuthenticationResultBuilder;
import org.apache.shardingsphere.database.connector.core.spi.DatabaseTypedSPILoader;
import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.database.protocol.codec.PacketCodec;
import org.apache.shardingsphere.database.protocol.constant.CommonConstants;
import org.apache.shardingsphere.database.protocol.firebird.constant.FirebirdConstant;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.commonresponses.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.infra.config.props.ConfigurationProperties;
import org.apache.shardingsphere.infra.metadata.database.rule.RuleMetaData;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.apache.shardingsphere.infra.state.instance.InstanceState;
import org.apache.shardingsphere.infra.util.props.PropertiesBuilder;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.apache.shardingsphere.proxy.backend.context.ProxyContext;
import org.apache.shardingsphere.proxy.backend.handler.ProxyBackendHandler;
import org.apache.shardingsphere.proxy.backend.session.ConnectionSession;
import org.apache.shardingsphere.proxy.frontend.authentication.AuthenticationEngine;
import org.apache.shardingsphere.proxy.frontend.event.WriteCompleteEvent;
import org.apache.shardingsphere.proxy.frontend.executor.UserExecutorGroup;
import org.apache.shardingsphere.proxy.frontend.firebird.command.statements.fetch.FirebirdFetchStatementCache;
import org.apache.shardingsphere.proxy.frontend.netty.FrontendChannelInboundHandler;
import org.apache.shardingsphere.proxy.frontend.netty.ProxyFlowControlHandler;
import org.apache.shardingsphere.proxy.frontend.spi.DatabaseProtocolFrontendEngine;
import org.apache.shardingsphere.test.infra.framework.extension.mock.AutoMockExtension;
import org.apache.shardingsphere.test.infra.framework.extension.mock.StaticMockSettings;
import org.apache.shardingsphere.transaction.api.TransactionType;
import org.apache.shardingsphere.transaction.rule.TransactionRule;
import org.firebirdsql.gds.ISCConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.internal.configuration.plugins.Plugins;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Queue;
import java.util.concurrent.ExecutorService;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(AutoMockExtension.class)
@StaticMockSettings({ProxyContext.class, UserExecutorGroup.class})
class FirebirdDisconnectHandlerTest {
    
    @Test
    void assertChannelRead() {
        DatabaseProtocolFrontendEngine frontendEngine = DatabaseTypedSPILoader.getService(DatabaseProtocolFrontendEngine.class, TypedSPILoader.getService(DatabaseType.class, "Firebird"));
        ChannelOutboundHandlerAdapter delayedFlush = new ChannelOutboundHandlerAdapter() {
            
            @Override
            public void flush(final ChannelHandlerContext context) {
            }
        };
        EmbeddedChannel channel = new EmbeddedChannel(delayedFlush, new PacketCodec(frontendEngine.getCodecEngine()));
        try {
            channel.attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).set(StandardCharsets.UTF_8);
            channel.attr(FirebirdConstant.CURRENT_CONNECTION).set(1);
            channel.pipeline().addLast(ProxyFlowControlHandler.class.getSimpleName(), new ProxyFlowControlHandler());
            channel.pipeline().addLast(new SimpleChannelInboundHandler<ByteBuf>() {
                
                @Override
                protected void channelRead0(final ChannelHandlerContext context, final ByteBuf packet) {
                    assertThat(packet.getInt(packet.readerIndex()), is(FirebirdCommandPacketType.DETACH.getValue()));
                    context.channel().config().setAutoRead(false);
                    context.writeAndFlush(new FirebirdGenericResponsePacket());
                }
            });
            frontendEngine.initChannel(channel);
            channel.writeInbound(Unpooled.buffer(12).writeInt(FirebirdCommandPacketType.DETACH.getValue()).writeInt(1).writeInt(FirebirdCommandPacketType.DISCONNECT.getValue()));
            assertTrue(channel.isActive());
            channel.pipeline().fireUserEventTriggered(new WriteCompleteEvent());
            assertFalse(channel.config().isAutoRead());
            assertTrue(channel.isActive());
            channel.pipeline().context(delayedFlush).flush();
            ByteBuf actualResponse = channel.readOutbound();
            assertNotNull(actualResponse);
            try {
                assertThat(actualResponse.readInt(), is(FirebirdCommandPacketType.RESPONSE.getValue()));
                assertThat(ByteBufUtil.hexDump(actualResponse), is("0000000000000000000000000000000000000000"));
                assertThat(channel.outboundMessages().stream().mapToInt(each -> ((ByteBuf) each).readableBytes()).sum(), is(0));
                assertFalse(channel.isActive());
            } finally {
                actualResponse.release();
            }
        } finally {
            channel.finishAndReleaseAll();
        }
    }
    
    @Test
    void assertChannelReadWithCancelPingDetachAndDisconnect() throws Exception {
        ContextManager contextManager = ProxyContext.getInstance().getContextManager();
        when(contextManager.getMetaDataContexts().getMetaData().containsDatabase("foo_db")).thenReturn(true);
        TransactionRule transactionRule = mock(TransactionRule.class);
        when(transactionRule.getDefaultType()).thenReturn(TransactionType.LOCAL);
        when(contextManager.getMetaDataContexts().getMetaData().getGlobalRuleMetaData()).thenReturn(new RuleMetaData(Collections.singletonList(transactionRule)));
        when(contextManager.getMetaDataContexts().getMetaData().getProps()).thenReturn(new ConfigurationProperties(PropertiesBuilder.build()));
        when(contextManager.getComputeNodeInstanceContext().getInstance().getState().getCurrentState()).thenReturn(InstanceState.OK);
        Queue<Runnable> pendingTasks = new ArrayDeque<>(3);
        UserExecutorGroup executorGroup = mock(UserExecutorGroup.class);
        ExecutorService executorService = mock(ExecutorService.class);
        when(UserExecutorGroup.getInstance()).thenReturn(executorGroup);
        when(executorGroup.getExecutorService()).thenReturn(executorService);
        doAnswer(invocation -> {
            pendingTasks.add(invocation.getArgument(0));
            return null;
        }).when(executorService).execute(any(Runnable.class));
        DatabaseType databaseType = TypedSPILoader.getService(DatabaseType.class, "Firebird");
        DatabaseProtocolFrontendEngine frontendEngine = spy(DatabaseTypedSPILoader.getService(DatabaseProtocolFrontendEngine.class, databaseType));
        AuthenticationEngine authenticationEngine = spy(frontendEngine.getAuthenticationEngine());
        doReturn(AuthenticationResultBuilder.finished("foo_user", "foo_host", "foo_db", Collections.emptyMap())).when(authenticationEngine).authenticate(any(), any());
        doReturn(authenticationEngine).when(frontendEngine).getAuthenticationEngine();
        ProxyBackendHandler fetchHandler = mock(ProxyBackendHandler.class);
        EmbeddedChannel channel = new EmbeddedChannel(false, true);
        try {
            channel.attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).set(StandardCharsets.UTF_8);
            channel.pipeline().addLast(new PacketCodec(frontendEngine.getCodecEngine()));
            channel.pipeline().addLast(ProxyFlowControlHandler.class.getSimpleName(), new ProxyFlowControlHandler());
            FrontendChannelInboundHandler inboundHandler = new FrontendChannelInboundHandler(frontendEngine, channel);
            channel.pipeline().addLast(inboundHandler);
            frontendEngine.initChannel(channel);
            channel.register();
            channel.writeInbound(Unpooled.buffer(Integer.BYTES).writeInt(FirebirdCommandPacketType.CONT_AUTH.getValue()));
            ConnectionSession connectionSession = (ConnectionSession) Plugins.getMemberAccessor().get(FrontendChannelInboundHandler.class.getDeclaredField("connectionSession"), inboundHandler);
            connectionSession.getDatabaseConnectionManager().add(fetchHandler);
            connectionSession.getDatabaseConnectionManager().markResourceInUse(fetchHandler);
            FirebirdFetchStatementCache.getInstance().registerStatement(connectionSession.getConnectionId(), 1, fetchHandler);
            channel.writeInbound(Unpooled.buffer(24).writeInt(FirebirdCommandPacketType.CANCEL.getValue()).writeInt(ISCConstants.fb_cancel_raise).writeInt(FirebirdCommandPacketType.PING.getValue())
                    .writeInt(FirebirdCommandPacketType.DETACH.getValue()).writeInt(1).writeInt(FirebirdCommandPacketType.DISCONNECT.getValue()));
            assertThat(pendingTasks.size(), is(1));
            pendingTasks.remove().run();
            assertSuccessfulResponse(channel);
            assertTrue(channel.isActive());
            assertThat(pendingTasks.size(), is(1));
            pendingTasks.remove().run();
            assertSuccessfulResponse(channel);
            assertFalse(channel.isActive());
            verify(fetchHandler).close();
            assertThat(channel.outboundMessages().stream().mapToInt(each -> ((ByteBuf) each).readableBytes()).sum(), is(0));
        } finally {
            try {
                channel.finishAndReleaseAll();
            } finally {
                while (!pendingTasks.isEmpty()) {
                    pendingTasks.remove().run();
                }
            }
        }
        verify(fetchHandler).close();
    }
    
    private void assertSuccessfulResponse(final EmbeddedChannel channel) {
        ByteBuf actual = channel.readOutbound();
        assertNotNull(actual);
        try {
            assertThat(actual.readInt(), is(FirebirdCommandPacketType.RESPONSE.getValue()));
            assertThat(ByteBufUtil.hexDump(actual), is("0000000000000000000000000000000000000000"));
        } finally {
            actual.release();
        }
    }
}
