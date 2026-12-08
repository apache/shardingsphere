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

package org.apache.shardingsphere.database.protocol.firebird.codec;

import io.netty.buffer.AbstractByteBufAllocator;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.embedded.EmbeddedChannel;
import lombok.SneakyThrows;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.BatchAlreadyOpenedException;
import org.apache.shardingsphere.database.exception.firebird.exception.protocol.InvalidBatchStatementTypeException;
import org.apache.shardingsphere.database.protocol.codec.PacketCodec;
import org.apache.shardingsphere.database.protocol.constant.CommonConstants;
import org.apache.shardingsphere.database.protocol.firebird.constant.FirebirdArchType;
import org.apache.shardingsphere.database.protocol.firebird.constant.FirebirdConstant;
import org.apache.shardingsphere.database.protocol.firebird.constant.buffer.type.FirebirdDatabaseParameterBufferType;
import org.apache.shardingsphere.database.protocol.firebird.constant.protocol.FirebirdProtocolVersion;
import org.apache.shardingsphere.database.protocol.firebird.err.FirebirdErrorPacketFactory;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketFactory;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.FirebirdBinaryColumnType;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchColumnDescriptor;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchCreateCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchMessageCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchRegistry;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.batch.FirebirdBatchStatement;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.query.statement.FirebirdFreeStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.firebirdsql.gds.BlrConstants;
import org.firebirdsql.gds.ISCConstants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.internal.configuration.plugins.Plugins;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FirebirdPacketCodecEngineTest {
    
    private static final int BATCH_CONNECTION_ID = 1;
    
    private static final int BATCH_STATEMENT_HANDLE = 42;
    
    private static final int UNKNOWN_COMMAND_TYPE = 99999;
    
    private final FirebirdPacketCodecEngine codecEngine = new FirebirdPacketCodecEngine();
    
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ChannelHandlerContext context;
    
    @BeforeEach
    void setUp() throws Exception {
        when(context.channel().attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).get()).thenReturn(StandardCharsets.UTF_8);
        when(context.channel().attr(FirebirdConstant.CONNECTION_PROTOCOL_VERSION).get()).thenReturn(FirebirdProtocolVersion.PROTOCOL_VERSION10);
        when(context.channel().attr(FirebirdConstant.CURRENT_CONNECTION).get()).thenReturn(1);
        when(context.alloc().compositeBuffer(anyInt())).thenAnswer(invocation -> Unpooled.compositeBuffer(invocation.getArgument(0)));
        when(context.channel().isActive()).thenReturn(true);
        ChannelDuplexHandler handler = (ChannelDuplexHandler) codecEngine.createBatchCreateHandler();
        ByteBuf allocate = Unpooled.buffer().writeInt(FirebirdCommandPacketType.ALLOCATE_STATEMENT.getValue()).writeInt(0);
        handler.channelRead(context, allocate);
        handler.write(context, new FirebirdGenericResponsePacket().setHandle(BATCH_STATEMENT_HANDLE), context.newPromise());
        allocate.release();
    }
    
    @AfterEach
    void tearDown() {
        FirebirdBatchRegistry.getInstance().unregisterConnection(BATCH_CONNECTION_ID);
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("validHeaderCases")
    void assertIsValidHeader(final String name, final int readableBytes, final boolean expectedValid) {
        assertThat(codecEngine.isValidHeader(readableBytes), is(expectedValid));
    }
    
    @Test
    void assertIsValidHeaderWithPendingMessages() {
        getPendingMessages().add(Unpooled.wrappedBuffer(new byte[]{1, 2}));
        assertTrue(codecEngine.isValidHeader(1));
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("fixedLengthCommandCases")
    void assertDecodeFixedLengthCommand(final String name, final FirebirdCommandPacketType commandType, final int packetLength, final int packetCount) {
        ByteBuf in = createCommandPackets(commandType, packetLength, packetCount);
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertThat(out.size(), is(packetCount));
        assertThat(((ByteBuf) out.get(0)).readableBytes(), is(packetLength));
    }
    
    @Test
    void assertDecodeWithIncompleteHeader() {
        ByteBuf pendingMessage = Unpooled.wrappedBuffer(new byte[]{1, 2});
        getPendingMessages().add(pendingMessage);
        ByteBuf in = Unpooled.wrappedBuffer(new byte[]{3});
        List<Object> out = new LinkedList<>();
        assertThat(in.capacity(), is(1));
        codecEngine.decode(context, in, out);
        assertTrue(out.isEmpty());
        assertThat(getPendingMessages().size(), is(1));
        assertThat(getPendingMessages().get(0).readableBytes(), is(3));
    }
    
    @Test
    void assertDecodeWithVoidCommandType() {
        ByteBuf in = createCommandPacket(FirebirdCommandPacketType.VOID, 4);
        List<Object> out = new LinkedList<>();
        assertThat(in.readerIndex(), is(0));
        codecEngine.decode(context, in, out);
        assertTrue(out.isEmpty());
        assertTrue(getPendingMessages().isEmpty());
    }
    
    @Test
    void assertDecodeCoalescedSeekBlobAndFollowingPacket() {
        ByteBuf seekBlob = Unpooled.buffer().writeInt(FirebirdCommandPacketType.SEEK_BLOB.getValue()).writeInt(5).writeInt(0).writeInt(100);
        ByteBuf commit = Unpooled.buffer().writeInt(FirebirdCommandPacketType.COMMIT.getValue()).writeInt(1);
        ByteBuf in = Unpooled.wrappedUnmodifiableBuffer(seekBlob, commit);
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertThat(out.size(), is(2));
        assertThat(((ByteBuf) out.get(0)).readableBytes(), is(16));
        assertThat(((ByteBuf) out.get(0)).getInt(0), is(FirebirdCommandPacketType.SEEK_BLOB.getValue()));
        assertThat(((ByteBuf) out.get(1)).readableBytes(), is(8));
        assertThat(((ByteBuf) out.get(1)).getInt(0), is(FirebirdCommandPacketType.COMMIT.getValue()));
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
    }
    
    @Test
    void assertDecodeWithExpectedLength() {
        ByteBuf in = createCommandPacket(FirebirdCommandPacketType.PREPARE_STATEMENT, 8);
        List<Object> out = new LinkedList<>();
        assertThat(in.writerIndex(), is(8));
        try (MockedStatic<FirebirdCommandPacketFactory> ignored = mockExpectedLength(8)) {
            codecEngine.decode(context, in, out);
        }
        assertThat(out.size(), is(1));
        assertThat(((ByteBuf) out.get(0)).readableBytes(), is(8));
        assertNull(getPendingPacketType());
    }
    
    @Test
    void assertDecodeWithNonPositiveExpectedLength() {
        ByteBuf in = createCommandPacket(FirebirdCommandPacketType.PREPARE_STATEMENT, 8);
        List<Object> out = new LinkedList<>();
        assertTrue(in.maxCapacity() >= 8);
        try (MockedStatic<FirebirdCommandPacketFactory> ignored = mockExpectedLength(0)) {
            codecEngine.decode(context, in, out);
        }
        assertThat(out.size(), is(1));
        assertThat(((ByteBuf) out.get(0)).readableBytes(), is(8));
    }
    
    @Test
    void assertDecodeWithExpectedLengthOverflow() {
        ByteBuf in = createCommandPacket(FirebirdCommandPacketType.PREPARE_STATEMENT, 8);
        List<Object> out = new LinkedList<>();
        assertThat(in.refCnt(), is(1));
        try (MockedStatic<FirebirdCommandPacketFactory> ignored = mockExpectedLength(12)) {
            codecEngine.decode(context, in, out);
        }
        assertTrue(out.isEmpty());
        assertThat(getPendingPacketType(), is(FirebirdCommandPacketType.PREPARE_STATEMENT));
        assertThat(getPendingMessages().size(), is(1));
        assertThat(getPendingMessages().get(0).readableBytes(), is(8));
    }
    
    @Test
    void assertDecodeWithExpectedLengthException() {
        ByteBuf in = createCommandPacket(FirebirdCommandPacketType.PREPARE_STATEMENT, 8);
        List<Object> out = new LinkedList<>();
        assertThat(in.readableBytes(), is(8));
        try (MockedStatic<FirebirdCommandPacketFactory> ignored = mockExpectedLengthException()) {
            codecEngine.decode(context, in, out);
        }
        assertTrue(out.isEmpty());
        assertThat(getPendingPacketType(), is(FirebirdCommandPacketType.PREPARE_STATEMENT));
        assertThat(getPendingMessages().size(), is(1));
    }
    
    @Test
    void assertDecodeConnectSplitAcrossReads() {
        ByteBuf connect = createConnectPacket();
        int expectedLength = connect.readableBytes();
        List<Object> firstOut = new LinkedList<>();
        codecEngine.decode(context, connect.readRetainedSlice(16), firstOut);
        assertTrue(firstOut.isEmpty());
        assertThat(getPendingPacketType(), is(FirebirdCommandPacketType.CONNECT));
        List<Object> secondOut = new LinkedList<>();
        codecEngine.decode(context, connect.readRetainedSlice(connect.readableBytes()), secondOut);
        assertThat(secondOut.size(), is(1));
        assertThat(((ByteBuf) secondOut.get(0)).readableBytes(), is(expectedLength));
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
    }
    
    @Test
    void assertDecodeWithProcessPacketsExceptionAndNoPendingMessages() {
        when(context.channel().attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).get()).thenThrow(IllegalStateException.class);
        ChannelFuture errorResponseFuture = mock(ChannelFuture.class);
        when(context.channel().writeAndFlush(any())).thenReturn(errorResponseFuture);
        ByteBuf in = createCommandPacket(FirebirdCommandPacketType.INFO_REQUEST, 8);
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertTrue(out.isEmpty());
        assertThat(in.readableBytes(), is(0));
        assertThat(captureErrorResponse().getErrorCode(), is(335544382));
        verify(errorResponseFuture).addListener(ChannelFutureListener.CLOSE);
    }
    
    @Test
    void assertDecodeWithProcessPacketsExceptionAndPendingMessages() {
        when(context.channel().attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).get()).thenThrow(IllegalStateException.class);
        ByteBuf pendingMessage = Unpooled.wrappedBuffer(new byte[]{1, 2, 3, 4});
        getPendingMessages().add(pendingMessage);
        ByteBuf in = createCommandPacket(FirebirdCommandPacketType.INFO_REQUEST, 8);
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertTrue(out.isEmpty());
        assertTrue(getPendingMessages().isEmpty());
        assertThat(pendingMessage.refCnt(), is(0));
        assertThat(captureErrorResponse().getErrorCode(), is(335544382));
    }
    
    private FirebirdGenericResponsePacket captureErrorResponse() {
        ArgumentCaptor<DatabasePacket> captor = ArgumentCaptor.forClass(DatabasePacket.class);
        verify(context.channel()).writeAndFlush(captor.capture());
        return (FirebirdGenericResponsePacket) captor.getValue();
    }
    
    @Test
    void assertEncode() {
        DatabasePacket packet = mock(DatabasePacket.class);
        ByteBuf byteBuf = mock(ByteBuf.class);
        codecEngine.encode(context, packet, byteBuf);
        verify(packet).write(any(FirebirdPacketPayload.class));
    }
    
    @Test
    void assertEncodeWritesErrorResponseOnException() {
        DatabasePacket packet = mock(DatabasePacket.class);
        ByteBuf byteBuf = Unpooled.buffer();
        doThrow(RuntimeException.class).when(packet).write(any(FirebirdPacketPayload.class));
        codecEngine.encode(context, packet, byteBuf);
        assertThat(byteBuf.getInt(0), is(FirebirdCommandPacketType.RESPONSE.getValue()));
        verify(context, never()).close();
    }
    
    @Test
    void assertDecodeUnknownCommandWritesEncodedErrorAndClosesChannel() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketCodec(new FirebirdPacketCodecEngine()));
        channel.attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).set(StandardCharsets.UTF_8);
        channel.writeInbound(Unpooled.buffer().writeInt(UNKNOWN_COMMAND_TYPE).writeInt(0));
        channel.runPendingTasks();
        assertNull(channel.readInbound());
        ByteBuf encodedError = channel.readOutbound();
        assertThat(encodedError.getInt(0), is(FirebirdCommandPacketType.RESPONSE.getValue()));
        assertFalse(channel.isOpen());
        encodedError.release();
    }
    
    @Test
    void assertDecodeValidPacketFollowedByInvalidDiscardsValidPacket() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketCodec(new FirebirdPacketCodecEngine()));
        channel.attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).set(StandardCharsets.UTF_8);
        ByteBuf in = Unpooled.buffer().writeInt(FirebirdCommandPacketType.ALLOCATE_STATEMENT.getValue()).writeInt(0).writeInt(UNKNOWN_COMMAND_TYPE).writeInt(0);
        channel.writeInbound(in);
        channel.runPendingTasks();
        assertNull(channel.readInbound());
        ByteBuf encodedError = channel.readOutbound();
        assertThat(encodedError.getInt(0), is(FirebirdCommandPacketType.RESPONSE.getValue()));
        assertFalse(channel.isOpen());
        encodedError.release();
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("shortLastFragmentCases")
    void assertDecodeHandshakeWithShortLastFragmentThroughPacketCodec(final String name, final ByteBuf packet, final int lastFragmentLength) {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketCodec(new FirebirdPacketCodecEngine()));
        channel.attr(FirebirdConstant.CURRENT_CONNECTION).set(BATCH_CONNECTION_ID);
        int expectedLength = packet.readableBytes();
        channel.writeInbound(packet.readRetainedSlice(expectedLength - lastFragmentLength));
        assertNull(channel.readInbound());
        channel.writeInbound(packet.readRetainedSlice(lastFragmentLength));
        ByteBuf actual = channel.readInbound();
        assertThat(actual.readableBytes(), is(expectedLength));
        assertThat(actual.getInt(0), is(packet.getInt(0)));
        assertNull(channel.readInbound());
        actual.release();
    }
    
    @Test
    void assertCreatePacketPayload() {
        ByteBuf byteBuf = mock(ByteBuf.class);
        assertThat(codecEngine.createPacketPayload(byteBuf, StandardCharsets.UTF_8).getByteBuf(), is(byteBuf));
    }
    
    @Test
    void assertDecodeBatchMessageWithMultipleRowsInSingleFrame() {
        setUpBatchContext();
        ByteBuf in = buildBatchMessage(BATCH_STATEMENT_HANDLE, 100, 200);
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertThat(out.size(), is(1));
        FirebirdBatchMessageCommandPacket actualPacket = createBatchSendMessagePacket((ByteBuf) out.iterator().next());
        assertThat(actualPacket.getStatementHandle(), is(BATCH_STATEMENT_HANDLE));
        assertThat(actualPacket.getMessageCount(), is(2L));
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
    }
    
    @Test
    void assertDecodeBatchMessageSplitInsideRow() {
        setUpBatchContext();
        ByteBuf batchMessage = buildBatchMessage(BATCH_STATEMENT_HANDLE, 100, 200);
        ByteBuf firstFrame = batchMessage.readRetainedSlice(24);
        ByteBuf secondFrame = batchMessage.readRetainedSlice(batchMessage.readableBytes());
        List<Object> firstOut = new LinkedList<>();
        codecEngine.decode(context, firstFrame, firstOut);
        assertTrue(firstOut.isEmpty());
        assertThat(getPendingPacketType(), is(FirebirdCommandPacketType.BATCH_MSG));
        FirebirdBatchStatement batchStatement = FirebirdBatchRegistry.getInstance().getBatchStatement(BATCH_CONNECTION_ID, BATCH_STATEMENT_HANDLE);
        assertTrue(batchStatement.getParameterValues().isEmpty());
        List<Object> secondOut = new LinkedList<>();
        codecEngine.decode(context, secondFrame, secondOut);
        assertThat(secondOut.size(), is(1));
        assertThat(createBatchSendMessagePacket((ByteBuf) secondOut.iterator().next()).getMessageCount(), is(2L));
        assertTrue(batchStatement.getParameterValues().isEmpty());
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
    }
    
    @Test
    void assertDecodeBatchMessageWithoutRegisteredBatchStatementSendsErrorResponse() {
        FirebirdBatchRegistry.getInstance().registerConnection(BATCH_CONNECTION_ID);
        ByteBuf in = buildBatchMessage(999, 100);
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertTrue(out.isEmpty());
        assertThat(captureErrorResponse().getErrorCode(), is(335545159));
    }
    
    @Test
    void assertDecodeBatchMessageOverBufferSizeIsStillFramedWithoutCodecError() {
        FirebirdBatchRegistry.getInstance().registerConnection(BATCH_CONNECTION_ID);
        FirebirdBatchStatement batchStatement = new FirebirdBatchStatement(BATCH_STATEMENT_HANDLE,
                Collections.singletonList(new FirebirdBatchColumnDescriptor(FirebirdBinaryColumnType.LONG, Integer.BYTES, 0, 0)), 8L);
        batchStatement.addSize(1L);
        FirebirdBatchRegistry.getInstance().registerBatchStatement(BATCH_CONNECTION_ID, BATCH_STATEMENT_HANDLE, batchStatement);
        ByteBuf in = buildBatchMessage(BATCH_STATEMENT_HANDLE, 100);
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertThat(out.size(), is(1));
        assertThat(createBatchSendMessagePacket((ByteBuf) out.iterator().next()).getStatementHandle(), is(BATCH_STATEMENT_HANDLE));
        verify(context.channel(), never()).writeAndFlush(any());
    }
    
    @Test
    void assertDecodeBatchMessageWithIncompleteHeaderDefersOutput() {
        setUpBatchContext();
        ByteBuf in = Unpooled.buffer().writeInt(FirebirdCommandPacketType.BATCH_MSG.getValue()).writeInt(BATCH_STATEMENT_HANDLE);
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertTrue(out.isEmpty());
        assertThat(getPendingPacketType(), is(FirebirdCommandPacketType.BATCH_MSG));
        assertThat(getPendingMessages().size(), is(1));
    }
    
    @Test
    void assertDecodeBatchMessageAfterResetReadsFreshHeader() {
        setUpBatchContext();
        List<Object> firstOut = new LinkedList<>();
        codecEngine.decode(context, buildBatchMessage(BATCH_STATEMENT_HANDLE, 100), firstOut);
        assertThat(createBatchSendMessagePacket((ByteBuf) firstOut.iterator().next()).getStatementHandle(), is(BATCH_STATEMENT_HANDLE));
        List<Object> secondOut = new LinkedList<>();
        codecEngine.decode(context, buildBatchMessage(BATCH_STATEMENT_HANDLE, 300), secondOut);
        assertThat(createBatchSendMessagePacket((ByteBuf) secondOut.iterator().next()).getStatementHandle(), is(BATCH_STATEMENT_HANDLE));
    }
    
    @Test
    void assertDecodeSeparateBatchCreateAndMessageWithoutRegisteredBatch() {
        EmbeddedChannel channel = createBatchChannel();
        channel.writeInbound(buildBatchCreate());
        ByteBuf actualCreate = channel.readInbound();
        registerRejectedBatchFormat(actualCreate);
        actualCreate.release();
        channel.writeOutbound(FirebirdErrorPacketFactory.newInstance(new InvalidBatchStatementTypeException()));
        channel.runPendingTasks();
        ByteBuf actualResponse = channel.readOutbound();
        actualResponse.release();
        channel.writeInbound(buildBatchMessage(BATCH_STATEMENT_HANDLE, 100));
        ByteBuf actualMessage = channel.readInbound();
        assertThat(createBatchSendMessagePacket(actualMessage).getMessageCount(), is(1L));
        assertNull(FirebirdBatchRegistry.getInstance().getBatchStatement(BATCH_CONNECTION_ID, BATCH_STATEMENT_HANDLE));
        assertNull(channel.readInbound());
        assertNull(channel.readOutbound());
        actualMessage.release();
        channel.finishAndReleaseAll();
    }
    
    private void registerRejectedBatchFormat(final ByteBuf create) {
        FirebirdBatchRegistry.getInstance().registerConnection(BATCH_CONNECTION_ID);
        FirebirdBatchCreateCommandPacket packet = new FirebirdBatchCreateCommandPacket(new FirebirdPacketPayload(create.duplicate().readerIndex(0), StandardCharsets.UTF_8));
        FirebirdBatchRegistry.getInstance().registerRejectedBatchFormat(BATCH_CONNECTION_ID, BATCH_STATEMENT_HANDLE, packet.getBatchBlr());
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("batchMessageSplitArguments")
    void assertDecodeSeparateBatchCreateAndSplitMessage(final String name, final int splitPosition) {
        EmbeddedChannel channel = createBatchChannel();
        channel.writeInbound(buildBatchCreate());
        ByteBuf actualCreate = channel.readInbound();
        registerRejectedBatchFormat(actualCreate);
        actualCreate.release();
        channel.writeOutbound(FirebirdErrorPacketFactory.newInstance(new InvalidBatchStatementTypeException()));
        channel.runPendingTasks();
        ByteBuf actualResponse = channel.readOutbound();
        actualResponse.release();
        ByteBuf message = buildBatchMessage(BATCH_STATEMENT_HANDLE, 100);
        channel.writeInbound(message.readRetainedSlice(splitPosition));
        assertNull(channel.readInbound());
        channel.writeInbound(message.readRetainedSlice(message.readableBytes()));
        ByteBuf actualMessage = channel.readInbound();
        assertThat(createBatchSendMessagePacket(actualMessage).getMessageCount(), is(1L));
        assertNull(channel.readInbound());
        assertNull(channel.readOutbound());
        actualMessage.release();
        message.release();
        channel.finishAndReleaseAll();
    }
    
    @Test
    void assertDecodeCoalescedBatchCreateAndMixedMessage() {
        EmbeddedChannel channel = createBatchChannel();
        channel.writeInbound(Unpooled.wrappedUnmodifiableBuffer(buildMixedBatchCreate(), buildMixedBatchMessage()));
        ByteBuf actualCreate = channel.readInbound();
        assertThat(actualCreate.getInt(0), is(FirebirdCommandPacketType.BATCH_CREATE.getValue()));
        assertNull(channel.readInbound());
        channel.writeOutbound(new FirebirdGenericResponsePacket());
        channel.runPendingTasks();
        ByteBuf actualMessage = channel.readInbound();
        assertThat(actualMessage.readableBytes(), is(32));
        assertThat(createBatchSendMessagePacket(actualMessage).getMessageCount(), is(1L));
        assertNull(channel.readInbound());
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
        actualCreate.release();
        actualMessage.release();
        channel.finishAndReleaseAll();
    }
    
    private EmbeddedChannel createBatchChannel() {
        FirebirdBatchRegistry.getInstance().registerConnection(BATCH_CONNECTION_ID);
        EmbeddedChannel result = new EmbeddedChannel(new PacketCodec(codecEngine), codecEngine.createBatchCreateHandler());
        result.attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).set(StandardCharsets.UTF_8);
        result.attr(FirebirdConstant.CONNECTION_PROTOCOL_VERSION).set(FirebirdProtocolVersion.PROTOCOL_VERSION16);
        result.attr(FirebirdConstant.CURRENT_CONNECTION).set(BATCH_CONNECTION_ID);
        return result;
    }
    
    @Test
    void assertCreateHandlerTracksCoalescedAllocateAndLazyPrepare() throws ReflectiveOperationException {
        EmbeddedChannel channel = createBatchChannel();
        ByteBuf prepare = Unpooled.buffer().writeInt(FirebirdCommandPacketType.PREPARE_STATEMENT.getValue()).writeInt(1).writeInt(0xFFFF).writeInt(3).writeInt(8)
                .writeBytes("SELECT 1".getBytes(StandardCharsets.US_ASCII)).writeInt(0).writeInt(64);
        channel.writeInbound(Unpooled.wrappedUnmodifiableBuffer(Unpooled.buffer().writeInt(FirebirdCommandPacketType.ALLOCATE_STATEMENT.getValue()).writeInt(0), prepare));
        ByteBuf actualAllocate = channel.readInbound();
        ByteBuf actualPrepare = channel.readInbound();
        assertThat(actualAllocate.getInt(0), is(FirebirdCommandPacketType.ALLOCATE_STATEMENT.getValue()));
        assertThat(actualPrepare.getInt(8), is(0xFFFF));
        channel.writeOutbound(new FirebirdGenericResponsePacket().setHandle(BATCH_STATEMENT_HANDLE + 1));
        channel.writeOutbound(new FirebirdGenericResponsePacket());
        Map<?, ?> actualStreams = getBatchBlobStreams();
        assertTrue(actualStreams.containsKey(BATCH_STATEMENT_HANDLE + 1));
        assertFalse(actualStreams.containsKey(0));
        actualAllocate.release();
        actualPrepare.release();
        channel.finishAndReleaseAll();
    }
    
    private Map<?, ?> getBatchBlobStreams() throws ReflectiveOperationException {
        return (Map<?, ?>) Plugins.getMemberAccessor().get(FirebirdPacketCodecEngine.class.getDeclaredField("batchBlobStreams"), codecEngine);
    }
    
    @Test
    void assertCreateHandlerKeepsStateAfterRejectedAllocate() throws ReflectiveOperationException {
        EmbeddedChannel channel = createBatchChannel();
        channel.writeInbound(Unpooled.buffer().writeInt(FirebirdCommandPacketType.ALLOCATE_STATEMENT.getValue()).writeInt(0));
        ByteBuf actualAllocate = channel.readInbound();
        actualAllocate.release();
        channel.writeOutbound(FirebirdErrorPacketFactory.newInstance(new SQLException("allocate failed", "HY000", ISCConstants.isc_random)));
        Map<?, ?> actualStreams = getBatchBlobStreams();
        assertThat(actualStreams.size(), is(1));
        assertTrue(actualStreams.containsKey(BATCH_STATEMENT_HANDLE));
        channel.finishAndReleaseAll();
    }
    
    @Test
    void assertCreateHandlerKeepsStateAfterRejectedDrop() throws ReflectiveOperationException {
        EmbeddedChannel channel = createBatchChannel();
        Map<?, ?> actualStreams = getBatchBlobStreams();
        Object expectedStream = actualStreams.get(BATCH_STATEMENT_HANDLE);
        channel.writeInbound(Unpooled.buffer().writeInt(FirebirdCommandPacketType.FREE_STATEMENT.getValue()).writeInt(BATCH_STATEMENT_HANDLE).writeInt(FirebirdFreeStatementPacket.DROP));
        ByteBuf actualFree = channel.readInbound();
        actualFree.release();
        channel.writeOutbound(FirebirdErrorPacketFactory.newInstance(new SQLException("drop failed", "HY000", -1)));
        assertThat(actualStreams.get(BATCH_STATEMENT_HANDLE), sameInstance(expectedStream));
        channel.finishAndReleaseAll();
    }
    
    @Test
    void assertCreateHandlerRestoresPipelineAfterResponse() {
        EmbeddedChannel channel = createBatchChannel();
        ChannelHandler[] expectedHandlers = channel.pipeline().toMap().values().toArray(new ChannelHandler[0]);
        channel.writeInbound(buildBatchCreate());
        ByteBuf actualCreate = channel.readInbound();
        actualCreate.release();
        channel.writeOutbound(new FirebirdGenericResponsePacket());
        channel.runPendingTasks();
        assertThat(channel.pipeline().toMap().values(), contains(expectedHandlers));
        ByteBuf actualCreateResponse = channel.readOutbound();
        actualCreateResponse.release();
        channel.writeInbound(createCommandPacket(FirebirdCommandPacketType.BATCH_SYNC, 4));
        ByteBuf actualSync = channel.readInbound();
        assertThat(actualSync.getInt(0), is(FirebirdCommandPacketType.BATCH_SYNC.getValue()));
        actualSync.release();
        channel.writeOutbound(new FirebirdGenericResponsePacket());
        ByteBuf actualSyncResponse = channel.readOutbound();
        assertThat(actualSyncResponse.getInt(0), is(FirebirdCommandPacketType.RESPONSE.getValue()));
        assertThat(actualSyncResponse.getInt(20), is(0));
        actualSyncResponse.release();
        assertThat(channel.pipeline().toMap().values(), contains(expectedHandlers));
        assertNull(channel.readInbound());
        assertNull(channel.readOutbound());
        channel.finishAndReleaseAll();
    }
    
    @Test
    void assertCreateHandlerReplaysCoalescedCreatesWithoutBufferCopies() {
        setUpBatchContext();
        EmbeddedChannel channel = createBatchChannel();
        CountingByteBufAllocator allocator = new CountingByteBufAllocator();
        channel.config().setAllocator(allocator);
        int[] actualPacketCount = {0};
        channel.pipeline().addLast(new SimpleChannelInboundHandler<ByteBuf>() {
            
            @Override
            protected void channelRead0(final ChannelHandlerContext handlerContext, final ByteBuf message) {
                FirebirdBatchCreateCommandPacket packet = new FirebirdBatchCreateCommandPacket(new FirebirdPacketPayload(message, StandardCharsets.UTF_8));
                assertThat(packet.getStatementHandle(), is(BATCH_STATEMENT_HANDLE));
                actualPacketCount[0]++;
                allocator.writingResponse = true;
                try {
                    handlerContext.writeAndFlush(FirebirdErrorPacketFactory.newInstance(new BatchAlreadyOpenedException(BATCH_STATEMENT_HANDLE)));
                } finally {
                    allocator.writingResponse = false;
                }
            }
        });
        int packetCount = 4096;
        ByteBuf create = buildBatchCreate();
        ByteBuf in = Unpooled.buffer(create.readableBytes() * packetCount);
        for (int i = 0; i < packetCount; i++) {
            in.writeBytes(create, create.readerIndex(), create.readableBytes());
        }
        create.release();
        try {
            channel.writeInbound(in);
            channel.runPendingTasks();
            assertThat(actualPacketCount[0], is(packetCount));
            assertThat(allocator.decodedBufferBytes, is(0L));
            for (int i = 0; i < packetCount; i++) {
                ByteBuf actualResponse = channel.readOutbound();
                assertThat(actualResponse.getInt(0), is(FirebirdCommandPacketType.RESPONSE.getValue()));
                assertThat(actualResponse.getInt(24), is(ISCConstants.isc_batch_open));
                actualResponse.release();
            }
            assertNull(channel.readOutbound());
            assertThat(in.refCnt(), is(0));
        } finally {
            channel.finishAndReleaseAll();
        }
    }
    
    @Test
    void assertDecodeCoalescedBatchCreateAndSplitMessage() {
        EmbeddedChannel channel = createBatchChannel();
        ByteBuf batchMessage = buildBatchMessage(BATCH_STATEMENT_HANDLE, 100);
        channel.writeInbound(Unpooled.wrappedUnmodifiableBuffer(buildBatchCreate(), batchMessage.readRetainedSlice(18)));
        ByteBuf actualCreate = channel.readInbound();
        assertThat(actualCreate.getInt(0), is(FirebirdCommandPacketType.BATCH_CREATE.getValue()));
        assertNull(channel.readInbound());
        channel.writeOutbound(new FirebirdGenericResponsePacket());
        channel.runPendingTasks();
        assertThat(getPendingPacketType(), is(FirebirdCommandPacketType.BATCH_MSG));
        channel.writeInbound(batchMessage);
        ByteBuf actualMessage = channel.readInbound();
        assertThat(createBatchSendMessagePacket(actualMessage).getMessageCount(), is(1L));
        assertNull(channel.readInbound());
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
        actualCreate.release();
        actualMessage.release();
        channel.finishAndReleaseAll();
    }
    
    @Test
    void assertDecodeStandaloneBatchCreateWithBlobBlrDefersToCommandPath() {
        EmbeddedChannel channel = createBatchChannel();
        channel.writeInbound(buildBlobBatchCreate());
        ByteBuf actual = channel.readInbound();
        assertThat(actual.getInt(0), is(FirebirdCommandPacketType.BATCH_CREATE.getValue()));
        assertNull(channel.readInbound());
        assertTrue(channel.isOpen());
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
        actual.release();
        channel.finishAndReleaseAll();
    }
    
    @Test
    void assertDecodeCoalescedBatchCreateWithBlobAndMessageDefersToCommandPath() {
        EmbeddedChannel channel = createBatchChannel();
        channel.writeInbound(Unpooled.wrappedUnmodifiableBuffer(buildBlobBatchCreate(), buildBlobBatchMessage()));
        ByteBuf actualCreate = channel.readInbound();
        assertThat(actualCreate.getInt(0), is(FirebirdCommandPacketType.BATCH_CREATE.getValue()));
        channel.writeOutbound(new FirebirdGenericResponsePacket());
        channel.runPendingTasks();
        ByteBuf actualMessage = channel.readInbound();
        assertThat(actualMessage.getInt(0), is(FirebirdCommandPacketType.BATCH_MSG.getValue()));
        assertNull(channel.readInbound());
        assertTrue(channel.isOpen());
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
        actualCreate.release();
        actualMessage.release();
        channel.finishAndReleaseAll();
    }
    
    private ByteBuf buildBlobBatchCreate() {
        ByteBuf blr = Unpooled.buffer()
                .writeByte(BlrConstants.blr_version5).writeByte(BlrConstants.blr_begin).writeByte(BlrConstants.blr_message).writeByte(0)
                .writeShortLE(2).writeByte(BlrConstants.blr_blob2).writeZero(4).writeByte(BlrConstants.blr_short).writeByte(0)
                .writeByte(BlrConstants.blr_end).writeByte(BlrConstants.blr_eoc);
        return buildBatchCreate(blr, 8);
    }
    
    private ByteBuf buildBlobBatchMessage() {
        return Unpooled.buffer().writeInt(FirebirdCommandPacketType.BATCH_MSG.getValue()).writeInt(BATCH_STATEMENT_HANDLE).writeInt(1).writeByte(0).writeZero(3).writeLong(123L);
    }
    
    @Test
    void assertDecodeStandaloneBatchCreateWithInvalidBlrDefersToCommandPath() {
        EmbeddedChannel channel = createBatchChannel();
        channel.writeInbound(buildInvalidBatchCreate());
        ByteBuf actual = channel.readInbound();
        assertThat(actual.getInt(0), is(FirebirdCommandPacketType.BATCH_CREATE.getValue()));
        assertNull(channel.readInbound());
        assertTrue(channel.isOpen());
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
        actual.release();
        channel.finishAndReleaseAll();
    }
    
    @Test
    void assertDecodeCoalescedBatchCreateWithMalformedBlrWritesErrorResponseAndClosesChannel() {
        EmbeddedChannel channel = createBatchChannel();
        ByteBuf in = Unpooled.wrappedUnmodifiableBuffer(buildInvalidBatchCreate(), buildBatchMessage(BATCH_STATEMENT_HANDLE, 100));
        channel.writeInbound(in);
        channel.runPendingTasks();
        assertNull(channel.readInbound());
        ByteBuf actual = channel.readOutbound();
        assertThat(actual.getInt(0), is(FirebirdCommandPacketType.RESPONSE.getValue()));
        assertThat(actual.getInt(24), is(335544382));
        assertFalse(channel.isOpen());
        assertThat(in.refCnt(), is(0));
        actual.release();
        channel.finishAndReleaseAll();
    }
    
    @Test
    void assertDecodeOneByteFragmentsWhileCreateAwaitsResponse() {
        EmbeddedChannel channel = createBatchChannel();
        channel.writeInbound(buildBatchCreate());
        ByteBuf actualCreate = channel.readInbound();
        ByteBuf sync = createCommandPacket(FirebirdCommandPacketType.BATCH_SYNC, 4);
        while (sync.isReadable()) {
            channel.writeInbound(sync.readRetainedSlice(1));
        }
        assertNull(channel.readInbound());
        channel.writeOutbound(new FirebirdGenericResponsePacket());
        channel.runPendingTasks();
        ByteBuf actualSync = channel.readInbound();
        assertThat(actualSync.readableBytes(), is(4));
        assertThat(actualSync.getInt(0), is(FirebirdCommandPacketType.BATCH_SYNC.getValue()));
        actualCreate.release();
        actualSync.release();
        sync.release();
        channel.finishAndReleaseAll();
    }
    
    @Test
    void assertCreateHandlerReleasesPendingFramesOnClose() {
        EmbeddedChannel channel = createBatchChannel();
        ByteBuf in = Unpooled.wrappedUnmodifiableBuffer(buildBatchCreate(), createCommandPacket(FirebirdCommandPacketType.BATCH_SYNC, 4));
        channel.writeInbound(in);
        ByteBuf actualCreate = channel.readInbound();
        actualCreate.release();
        ByteBuf actualPending = getPendingMessages().get(0);
        assertTrue(actualPending.refCnt() > 0);
        channel.close();
        channel.runPendingTasks();
        assertThat(actualPending.refCnt(), is(0));
        assertThat(in.refCnt(), is(0));
        assertTrue(getPendingMessages().isEmpty());
        channel.finishAndReleaseAll();
    }
    
    @Test
    void assertCreateHandlerDropsResumeAfterClose() {
        EmbeddedChannel channel = createBatchChannel();
        channel.pipeline().addBefore(channel.pipeline().lastContext().name(), "closeAfterResponse", new ChannelOutboundHandlerAdapter() {
            
            @Override
            public void write(final ChannelHandlerContext handlerContext, final Object message, final ChannelPromise promise) {
                handlerContext.write(message, promise);
                handlerContext.executor().execute(handlerContext::close);
            }
        });
        channel.writeInbound(Unpooled.wrappedUnmodifiableBuffer(buildBatchCreate(), createCommandPacket(FirebirdCommandPacketType.BATCH_SYNC, 4)));
        ByteBuf actualCreate = channel.readInbound();
        actualCreate.release();
        ByteBuf actualPending = getPendingMessages().get(0);
        channel.writeAndFlush(new FirebirdGenericResponsePacket());
        channel.runPendingTasks();
        assertFalse(channel.isOpen());
        assertNull(channel.readInbound());
        assertThat(actualPending.refCnt(), is(0));
        assertTrue(getPendingMessages().isEmpty());
        channel.finishAndReleaseAll();
    }
    
    @Test
    void assertCreateHandlerReleasesFollowingChunksOnDecodeError() {
        EmbeddedChannel channel = createBatchChannel();
        channel.writeInbound(buildBatchCreate());
        ByteBuf actualCreate = channel.readInbound();
        actualCreate.release();
        ByteBuf invalid = Unpooled.buffer().writeInt(UNKNOWN_COMMAND_TYPE);
        ByteBuf following = createCommandPacket(FirebirdCommandPacketType.BATCH_SYNC, 4);
        channel.writeInbound(invalid);
        channel.writeInbound(following);
        channel.writeAndFlush(new FirebirdGenericResponsePacket());
        channel.runPendingTasks();
        assertFalse(channel.isOpen());
        assertNull(channel.readInbound());
        ByteBuf actualCreateResponse = channel.readOutbound();
        actualCreateResponse.release();
        ByteBuf actualErrorResponse = channel.readOutbound();
        assertThat(actualErrorResponse.getInt(0), is(FirebirdCommandPacketType.RESPONSE.getValue()));
        assertThat(actualErrorResponse.getInt(24), is(ISCConstants.isc_random));
        actualErrorResponse.release();
        assertNull(channel.readOutbound());
        assertThat(invalid.refCnt(), is(0));
        assertThat(following.refCnt(), is(0));
        channel.finishAndReleaseAll();
    }
    
    private ByteBuf buildInvalidBatchCreate() {
        ByteBuf blr = Unpooled.buffer()
                .writeByte(99).writeByte(BlrConstants.blr_begin).writeByte(BlrConstants.blr_message).writeByte(0)
                .writeShortLE(0).writeByte(BlrConstants.blr_end).writeByte(BlrConstants.blr_eoc);
        return buildBatchCreate(blr, 0);
    }
    
    @Test
    void assertDecodeBlobStreamFollowedByPacket() {
        ByteBuf in = Unpooled.wrappedUnmodifiableBuffer(buildBlobStream(24, buildBlobHeader(1L, 5, 0).writeZero(5)), createCommandPacket(FirebirdCommandPacketType.BATCH_EXEC, 12));
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertThat(out.size(), is(2));
        assertThat(((ByteBuf) out.get(0)).readableBytes(), is(33));
        assertThat(((ByteBuf) out.get(1)).readableBytes(), is(12));
    }
    
    @Test
    void assertDecodeBlobStreamContinuedByNextPacket() {
        ByteBuf in = Unpooled.wrappedUnmodifiableBuffer(buildBlobStream(32, buildBlobHeader(1L, 20, 0).writeZero(16)), buildBlobStream(4, Unpooled.buffer().writeZero(4)),
                createCommandPacket(FirebirdCommandPacketType.BATCH_EXEC, 12));
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertThat(out.size(), is(3));
        assertThat(((ByteBuf) out.get(0)).readableBytes(), is(44));
        assertThat(((ByteBuf) out.get(1)).readableBytes(), is(16));
        assertThat(((ByteBuf) out.get(2)).readableBytes(), is(12));
    }
    
    @Test
    void assertDecodeSplitBlobStream() {
        ByteBuf blobStream = buildBlobStream(32, buildBlobHeader(1L, 20, 0).writeZero(16));
        List<Object> firstOut = new LinkedList<>();
        codecEngine.decode(context, blobStream.readRetainedSlice(30), firstOut);
        assertTrue(firstOut.isEmpty());
        assertThat(getPendingPacketType(), is(FirebirdCommandPacketType.BATCH_BLOB_STREAM));
        List<Object> secondOut = new LinkedList<>();
        codecEngine.decode(context, Unpooled.wrappedUnmodifiableBuffer(blobStream.readRetainedSlice(blobStream.readableBytes()), buildBlobStream(4, Unpooled.buffer().writeZero(4))), secondOut);
        assertThat(secondOut.size(), is(2));
        assertThat(((ByteBuf) secondOut.get(0)).readableBytes(), is(44));
        assertThat(((ByteBuf) secondOut.get(1)).readableBytes(), is(16));
    }
    
    @Test
    void assertDecodeBlobStreamWithSegmentedDefaultBpb() {
        ByteBuf setBpb = Unpooled.buffer().writeInt(FirebirdCommandPacketType.BATCH_SET_BPB.getValue()).writeInt(BATCH_STATEMENT_HANDLE).writeInt(4).writeBytes(new byte[]{1, 3, 1, 0});
        ByteBuf in = Unpooled.wrappedUnmodifiableBuffer(setBpb, buildBlobStream(20, buildBlobHeader(1L, 4, 0).writeInt(2).writeZero(2)), createCommandPacket(FirebirdCommandPacketType.BATCH_EXEC, 12));
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertThat(out.size(), is(3));
        assertThat(((ByteBuf) out.get(1)).readableBytes(), is(34));
        assertThat(((ByteBuf) out.get(2)).readableBytes(), is(12));
    }
    
    @Test
    void assertDecodeBlobStreamAfterBatchCreate() {
        EmbeddedChannel channel = createBatchChannel();
        channel.writeInbound(Unpooled.wrappedUnmodifiableBuffer(buildBlobStream(32, buildBlobHeader(1L, 20, 0).writeZero(16)), buildBatchCreate(), buildBlobStream(16, buildBlobHeader(2L, 0, 0))));
        ((ByteBuf) channel.readInbound()).release();
        ((ByteBuf) channel.readInbound()).release();
        setUpBatchContext();
        FirebirdBatchRegistry.getInstance().markBatchCreationAttempt(BATCH_CONNECTION_ID);
        channel.writeOutbound(new FirebirdGenericResponsePacket());
        channel.runPendingTasks();
        ByteBuf actualSecondStream = channel.readInbound();
        assertThat(actualSecondStream.readableBytes(), is(28));
        assertNull(channel.readInbound());
        actualSecondStream.release();
        channel.finishAndReleaseAll();
    }
    
    @Test
    void assertDecodeWithInvalidSetBpb() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketCodec(new FirebirdPacketCodecEngine()));
        channel.attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).set(StandardCharsets.UTF_8);
        channel.writeInbound(Unpooled.buffer().writeInt(FirebirdCommandPacketType.BATCH_SET_BPB.getValue()).writeInt(BATCH_STATEMENT_HANDLE).writeInt(0));
        channel.runPendingTasks();
        assertNull(channel.readInbound());
        ByteBuf actual = channel.readOutbound();
        assertThat(actual.getInt(0), is(FirebirdCommandPacketType.RESPONSE.getValue()));
        assertFalse(channel.isOpen());
        actual.release();
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBlobStreamArguments")
    void assertDecodeWithInvalidBlobStream(final String name, final ByteBuf blobStream) {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketCodec(new FirebirdPacketCodecEngine()));
        channel.attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).set(StandardCharsets.UTF_8);
        channel.writeInbound(blobStream);
        channel.runPendingTasks();
        assertNull(channel.readInbound());
        assertNull(channel.readOutbound());
        assertFalse(channel.isOpen());
    }
    
    private static Stream<Arguments> invalidBlobStreamArguments() {
        return Stream.of(
                Arguments.of("unaligned_length", buildBlobStream(6, Unpooled.buffer().writeZero(8))),
                Arguments.of("wrong_bpb_version", buildBlobStream(24, buildBlobHeader(1L, 4, 4).writeBytes(new byte[]{2, 3, 1, 1}).writeZero(4))),
                Arguments.of("incomplete_bpb_clumplet", buildBlobStream(20, buildBlobHeader(1L, 2, 2).writeBytes(new byte[]{1, 3}))));
    }
    
    private static ByteBuf buildBlobStream(final int length, final ByteBuf data) {
        return Unpooled.buffer().writeInt(FirebirdCommandPacketType.BATCH_BLOB_STREAM.getValue()).writeInt(BATCH_STATEMENT_HANDLE).writeInt(length).writeBytes(data);
    }
    
    private static ByteBuf buildBlobHeader(final long batchBlobId, final int blobLength, final int bpbLength) {
        return Unpooled.buffer().writeLong(batchBlobId).writeInt(blobLength).writeInt(bpbLength);
    }
    
    private void setUpBatchContext() {
        FirebirdBatchRegistry.getInstance().registerConnection(BATCH_CONNECTION_ID);
        FirebirdBatchRegistry.getInstance().registerBatchStatement(BATCH_CONNECTION_ID, BATCH_STATEMENT_HANDLE,
                new FirebirdBatchStatement(BATCH_STATEMENT_HANDLE,
                        Collections.singletonList(new FirebirdBatchColumnDescriptor(FirebirdBinaryColumnType.LONG, Integer.BYTES, 0, 0)), 256L * 1024 * 1024));
    }
    
    private FirebirdBatchMessageCommandPacket createBatchSendMessagePacket(final ByteBuf byteBuf) {
        return new FirebirdBatchMessageCommandPacket(new FirebirdPacketPayload(byteBuf, StandardCharsets.UTF_8));
    }
    
    private ByteBuf buildBatchMessage(final int statementHandle, final int... values) {
        ByteBuf result = Unpooled.buffer();
        result.writeInt(FirebirdCommandPacketType.BATCH_MSG.getValue());
        result.writeInt(statementHandle);
        result.writeInt(values.length);
        for (int value : values) {
            result.writeByte(0);
            result.writeZero(3);
            result.writeInt(value);
        }
        return result;
    }
    
    private ByteBuf buildMixedBatchCreate() {
        ByteBuf blr = Unpooled.buffer()
                .writeByte(BlrConstants.blr_version5).writeByte(BlrConstants.blr_begin).writeByte(BlrConstants.blr_message).writeByte(0).writeShortLE(6)
                .writeByte(BlrConstants.blr_text).writeShortLE(3).writeByte(BlrConstants.blr_short).writeByte(0)
                .writeByte(BlrConstants.blr_varying2).writeShortLE(4).writeShortLE(5).writeByte(BlrConstants.blr_short).writeByte(0)
                .writeByte(BlrConstants.blr_long).writeByte(0).writeByte(BlrConstants.blr_short).writeByte(0)
                .writeByte(BlrConstants.blr_end).writeByte(BlrConstants.blr_eoc);
        return buildBatchCreate(blr, 22);
    }
    
    private ByteBuf buildBatchCreate() {
        ByteBuf blr = Unpooled.buffer()
                .writeByte(BlrConstants.blr_version5).writeByte(BlrConstants.blr_begin).writeByte(BlrConstants.blr_message).writeByte(0)
                .writeShortLE(2).writeByte(BlrConstants.blr_long).writeByte(0).writeByte(BlrConstants.blr_short).writeByte(0)
                .writeByte(BlrConstants.blr_end).writeByte(BlrConstants.blr_eoc);
        return buildBatchCreate(blr, 6);
    }
    
    private ByteBuf buildBatchCreate(final ByteBuf blr, final int messageLength) {
        int blrLength = blr.readableBytes();
        return Unpooled.buffer().writeInt(FirebirdCommandPacketType.BATCH_CREATE.getValue()).writeInt(BATCH_STATEMENT_HANDLE)
                .writeInt(blrLength).writeBytes(blr).writeZero((4 - blrLength % 4) % 4).writeInt(messageLength).writeInt(0);
    }
    
    private ByteBuf buildMixedBatchMessage() {
        ByteBuf result = Unpooled.buffer().writeInt(FirebirdCommandPacketType.BATCH_MSG.getValue()).writeInt(BATCH_STATEMENT_HANDLE).writeInt(1).writeByte(0).writeZero(3);
        result.writeCharSequence("abc", StandardCharsets.UTF_8);
        result.writeByte(0).writeInt(3);
        result.writeCharSequence("def", StandardCharsets.UTF_8);
        result.writeByte(0).writeInt(42);
        return result;
    }
    
    private ByteBuf createCommandPackets(final FirebirdCommandPacketType commandType, final int packetLength, final int packetCount) {
        ByteBuf result = Unpooled.buffer(packetLength * packetCount);
        for (int i = 0; i < packetCount; i++) {
            result.writeBytes(createCommandPacket(commandType, packetLength));
        }
        return result;
    }
    
    private ByteBuf createCommandPacket(final FirebirdCommandPacketType commandType, final int packetLength) {
        ByteBuf result = Unpooled.buffer(packetLength);
        result.writeInt(commandType.getValue());
        result.writeZero(packetLength - Integer.BYTES);
        return result;
    }
    
    private static ByteBuf createConnectPacket() {
        ByteBuf result = Unpooled.buffer();
        result.writeInt(FirebirdCommandPacketType.CONNECT.getValue()).writeInt(FirebirdCommandPacketType.ATTACH.getValue()).writeInt(3).writeInt(FirebirdArchType.ARCH_GENERIC.getCode());
        result.writeInt(6).writeBytes("foo_db".getBytes(StandardCharsets.US_ASCII)).writeZero(2);
        result.writeInt(1).writeInt(0);
        result.writeInt(FirebirdProtocolVersion.PROTOCOL_VERSION13.getCode()).writeInt(FirebirdArchType.ARCH_GENERIC.getCode()).writeInt(0).writeInt(5).writeInt(2);
        return result;
    }
    
    private MockedStatic<FirebirdCommandPacketFactory> mockExpectedLength(final int expectedLength) {
        MockedStatic<FirebirdCommandPacketFactory> result = mockStatic(FirebirdCommandPacketFactory.class);
        result.when(() -> FirebirdCommandPacketFactory.getExpectedLength(any(), any(), any(), anyInt())).thenReturn(expectedLength);
        return result;
    }
    
    private MockedStatic<FirebirdCommandPacketFactory> mockExpectedLengthException() {
        MockedStatic<FirebirdCommandPacketFactory> result = mockStatic(FirebirdCommandPacketFactory.class);
        result.when(() -> FirebirdCommandPacketFactory.getExpectedLength(any(), any(), any(), anyInt())).thenThrow(IndexOutOfBoundsException.class);
        return result;
    }
    
    @SuppressWarnings("unchecked")
    @SneakyThrows(ReflectiveOperationException.class)
    private List<ByteBuf> getPendingMessages() {
        return (List<ByteBuf>) Plugins.getMemberAccessor().get(FirebirdPacketCodecEngine.class.getDeclaredField("pendingMessages"), codecEngine);
    }
    
    @SneakyThrows(ReflectiveOperationException.class)
    private FirebirdCommandPacketType getPendingPacketType() {
        return (FirebirdCommandPacketType) Plugins.getMemberAccessor().get(FirebirdPacketCodecEngine.class.getDeclaredField("pendingPacketType"), codecEngine);
    }
    
    private static Stream<Arguments> batchMessageSplitArguments() {
        return Stream.of(Arguments.of("message_header", 4), Arguments.of("message_count", 10), Arguments.of("message_value", 18));
    }
    
    private static Stream<Arguments> validHeaderCases() {
        return Stream.of(
                Arguments.of("readable bytes greater than header", 5, true),
                Arguments.of("readable bytes equal to header", 4, true),
                Arguments.of("readable bytes less than header", 3, false));
    }
    
    private static Stream<Arguments> shortLastFragmentCases() {
        return Stream.of(
                Arguments.of("connect with 1 byte last fragment", createConnectPacket(), 1),
                Arguments.of("connect with 3 bytes last fragment", createConnectPacket(), 3),
                Arguments.of("attach with 1 byte last fragment", createAttachPacket(), 1),
                Arguments.of("attach with 3 bytes last fragment", createAttachPacket(), 3));
    }
    
    private static ByteBuf createAttachPacket() {
        ByteBuf result = Unpooled.buffer();
        result.writeInt(FirebirdCommandPacketType.ATTACH.getValue()).writeInt(0);
        result.writeInt(6).writeBytes("foo_db".getBytes(StandardCharsets.US_ASCII)).writeZero(2);
        result.writeInt(5).writeByte(1).writeByte(FirebirdDatabaseParameterBufferType.LC_CTYPE.getCode()).writeByte(2).writeBytes("ok".getBytes(StandardCharsets.US_ASCII)).writeZero(3);
        return result;
    }
    
    private static Stream<Arguments> fixedLengthCommandCases() {
        return Stream.of(
                Arguments.of("decode allocate statement", FirebirdCommandPacketType.ALLOCATE_STATEMENT, 8, 1),
                Arguments.of("decode free statement", FirebirdCommandPacketType.FREE_STATEMENT, 12, 1),
                Arguments.of("decode consecutive free statements", FirebirdCommandPacketType.FREE_STATEMENT, 12, 2));
    }
    
    private static final class CountingByteBufAllocator extends AbstractByteBufAllocator {
        
        private boolean writingResponse;
        
        private long decodedBufferBytes;
        
        private CountingByteBufAllocator() {
            super(false);
        }
        
        @Override
        protected ByteBuf newHeapBuffer(final int initialCapacity, final int maxCapacity) {
            if (!writingResponse) {
                decodedBufferBytes += initialCapacity;
            }
            return Unpooled.buffer(initialCapacity, maxCapacity);
        }
        
        @Override
        protected ByteBuf newDirectBuffer(final int initialCapacity, final int maxCapacity) {
            if (!writingResponse) {
                decodedBufferBytes += initialCapacity;
            }
            return Unpooled.directBuffer(initialCapacity, maxCapacity);
        }
        
        @Override
        public boolean isDirectBufferPooled() {
            return false;
        }
    }
}
