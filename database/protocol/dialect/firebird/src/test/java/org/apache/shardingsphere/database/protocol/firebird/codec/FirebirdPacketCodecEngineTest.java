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

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.embedded.EmbeddedChannel;
import lombok.SneakyThrows;
import org.apache.shardingsphere.database.protocol.codec.PacketCodec;
import org.apache.shardingsphere.database.protocol.constant.CommonConstants;
import org.apache.shardingsphere.database.protocol.firebird.constant.FirebirdConstant;
import org.apache.shardingsphere.database.protocol.firebird.constant.protocol.FirebirdProtocolVersion;
import org.apache.shardingsphere.database.protocol.firebird.packet.batches.FirebirdBatchRegistry;
import org.apache.shardingsphere.database.protocol.firebird.packet.batches.FirebirdBatchStatement;
import org.apache.shardingsphere.database.protocol.firebird.packet.batches.create.FirebirdBatchCreateCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.batches.messages.FirebirdBatchColumnDescriptor;
import org.apache.shardingsphere.database.protocol.firebird.packet.batches.messages.FirebirdBatchMessageCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketFactory;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.commonresponses.generic.FirebirdGenericResponsePacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.databases.FirebirdDatabaseParameterBufferType;
import org.apache.shardingsphere.database.protocol.firebird.packet.establishingconnection.FirebirdArchType;
import org.apache.shardingsphere.database.protocol.firebird.packet.statements.rowdata.FirebirdBinaryColumnType;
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
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
    void setUp() {
        when(context.channel().attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).get()).thenReturn(StandardCharsets.UTF_8);
        when(context.channel().attr(FirebirdConstant.CONNECTION_PROTOCOL_VERSION).get()).thenReturn(FirebirdProtocolVersion.PROTOCOL_VERSION10);
        when(context.channel().attr(FirebirdConstant.CURRENT_CONNECTION).get()).thenReturn(1);
        when(context.alloc().compositeBuffer(anyInt())).thenAnswer(invocation -> Unpooled.compositeBuffer(invocation.getArgument(0)));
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
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("incompleteCommandTypes")
    void assertDecodeReleasesIncompleteCommandOnClose(final FirebirdCommandPacketType commandType) {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketCodec(codecEngine));
        ByteBuf input = Unpooled.buffer().writeInt(commandType.getValue());
        try {
            channel.attr(FirebirdConstant.CURRENT_CONNECTION).set(1);
            assertFalse(channel.writeInbound(input));
            assertTrue(channel.isActive());
        } finally {
            channel.finishAndReleaseAll();
        }
        assertThat(input.refCnt(), is(0));
    }
    
    private static Stream<FirebirdCommandPacketType> incompleteCommandTypes() {
        return Stream.of(FirebirdCommandPacketType.ALLOCATE_STATEMENT, FirebirdCommandPacketType.FREE_STATEMENT, FirebirdCommandPacketType.CANCEL, FirebirdCommandPacketType.DETACH);
    }
    
    @Test
    void assertDecodeFragmentedAllocateStatementWithPartialNextHeader() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketCodec(codecEngine));
        ByteBuf first = Unpooled.buffer().writeInt(FirebirdCommandPacketType.ALLOCATE_STATEMENT.getValue());
        ByteBuf second = Unpooled.buffer().writeInt(1).writeByte(0);
        try {
            assertFalse(channel.writeInbound(first));
            assertTrue(channel.writeInbound(second));
            ByteBuf actual = (ByteBuf) channel.inboundMessages().element();
            assertThat(actual.readableBytes(), is(8));
            assertThat(actual.readInt(), is(FirebirdCommandPacketType.ALLOCATE_STATEMENT.getValue()));
            assertThat(actual.readInt(), is(1));
        } finally {
            channel.finishAndReleaseAll();
        }
        assertThat(first.refCnt(), is(0));
        assertThat(second.refCnt(), is(0));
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
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("unsupportedCommandArguments")
    void assertDecodeUnsupportedCommandBetweenRequests(final String name, final FirebirdCommandPacketType commandType, final int[] body, final int splitIndex, final int expectedLength) {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketCodec(codecEngine));
        try {
            channel.attr(FirebirdConstant.CURRENT_CONNECTION).set(1);
            ByteBuf input = Unpooled.buffer().writeInt(FirebirdCommandPacketType.FREE_STATEMENT.getValue()).writeInt(1).writeInt(1);
            input.writeInt(commandType.getValue());
            for (int each : body) {
                input.writeInt(each);
            }
            input.writeInt(FirebirdCommandPacketType.PING.getValue());
            channel.writeInbound(input.readRetainedSlice(splitIndex));
            channel.writeInbound(input);
            ByteBuf[] actual = channel.inboundMessages().toArray(new ByteBuf[0]);
            assertThat(actual.length, is(3));
            assertThat(actual[0].readInt(), is(FirebirdCommandPacketType.FREE_STATEMENT.getValue()));
            assertThat(actual[1].readableBytes(), is(expectedLength));
            assertThat(actual[1].readInt(), is(commandType.getValue()));
            assertThat(actual[2].readInt(), is(FirebirdCommandPacketType.PING.getValue()));
            assertNull(channel.readOutbound());
            assertTrue(channel.isActive());
        } finally {
            channel.finishAndReleaseAll();
        }
    }
    
    private static Stream<Arguments> unsupportedCommandArguments() {
        int[] cursor = {2, 2, 0x43000000, 0};
        int[] compile = {0, 4, 0x0502FF4C};
        return Stream.of(
                Arguments.of("fragmented free statement", FirebirdCommandPacketType.SET_CURSOR, cursor, 8, 20),
                Arguments.of("cursor before name length", FirebirdCommandPacketType.SET_CURSOR, cursor, 20, 20),
                Arguments.of("partial cursor name", FirebirdCommandPacketType.SET_CURSOR, cursor, 25, 20),
                Arguments.of("partial cursor type", FirebirdCommandPacketType.SET_CURSOR, cursor, 30, 20),
                Arguments.of("coalesced cursor", FirebirdCommandPacketType.SET_CURSOR, cursor, 36, 20),
                Arguments.of("coalesced compile", FirebirdCommandPacketType.COMPILE, compile, 32, 16),
                Arguments.of("separate compile after free statement", FirebirdCommandPacketType.COMPILE, compile, 12, 16),
                Arguments.of("partial compile BLR", FirebirdCommandPacketType.COMPILE, compile, 25, 16),
                Arguments.of("execute immediate", FirebirdCommandPacketType.EXEC_IMMEDIATE, new int[]{1, 0, 3, 3, 0x53514C00, 0, 0}, 33, 32),
                Arguments.of("scroll fetch", FirebirdCommandPacketType.FETCH_SCROLL, new int[]{2, 0, 0, 1, 0, 1}, 37, 28),
                Arguments.of("reconnect", FirebirdCommandPacketType.RECONNECT, new int[]{0, 4, 1}, 25, 16),
                Arguments.of("prepare transaction", FirebirdCommandPacketType.PREPARE2, new int[]{1, 4, 1}, 25, 16));
    }
    
    @Test
    void assertDecodeDummyKeepsConnectionOpen() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketCodec(codecEngine));
        try {
            channel.attr(FirebirdConstant.CURRENT_CONNECTION).set(1);
            assertFalse(channel.writeInbound(Unpooled.buffer().writeInt(FirebirdCommandPacketType.DUMMY.getValue())));
            channel.writeInbound(
                    Unpooled.buffer().writeInt(FirebirdCommandPacketType.PING.getValue()).writeInt(FirebirdCommandPacketType.DUMMY.getValue()).writeInt(FirebirdCommandPacketType.PING.getValue()));
            ByteBuf[] actual = channel.inboundMessages().toArray(new ByteBuf[0]);
            assertThat(actual.length, is(2));
            assertThat(actual[0].readInt(), is(FirebirdCommandPacketType.PING.getValue()));
            assertThat(actual[1].readInt(), is(FirebirdCommandPacketType.PING.getValue()));
            assertNull(channel.readOutbound());
            assertTrue(channel.isActive());
        } finally {
            channel.finishAndReleaseAll();
        }
    }
    
    @Test
    void assertDecodeFragmentedCancelBeforePing() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketCodec(codecEngine));
        try {
            channel.attr(FirebirdConstant.CURRENT_CONNECTION).set(1);
            assertFalse(channel.writeInbound(Unpooled.buffer(Integer.BYTES).writeInt(FirebirdCommandPacketType.CANCEL.getValue())));
            assertFalse(channel.writeInbound(Unpooled.buffer(Integer.BYTES).writeInt(ISCConstants.fb_cancel_raise)));
            assertNull(channel.readOutbound());
            assertTrue(channel.writeInbound(Unpooled.buffer(Integer.BYTES).writeInt(FirebirdCommandPacketType.PING.getValue())));
        } finally {
            channel.finishAndReleaseAll();
        }
    }
    
    @Test
    void assertDecodeAbortAuxConnectionBeforePing() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketCodec(codecEngine));
        try {
            channel.attr(FirebirdConstant.CURRENT_CONNECTION).set(1);
            channel.writeInbound(Unpooled.buffer().writeInt(FirebirdCommandPacketType.ABORT_AUX_CONNECTION.getValue()).writeInt(FirebirdCommandPacketType.PING.getValue()));
            ByteBuf[] actual = channel.inboundMessages().toArray(new ByteBuf[0]);
            assertThat(actual.length, is(1));
            assertThat(actual[0].readInt(), is(FirebirdCommandPacketType.PING.getValue()));
            assertNull(channel.readOutbound());
            assertTrue(channel.isActive());
        } finally {
            channel.finishAndReleaseAll();
        }
    }
    
    @Test
    void assertDecodeDisconnect() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketCodec(codecEngine));
        try {
            channel.attr(FirebirdConstant.CURRENT_CONNECTION).set(1);
            channel.writeInbound(Unpooled.buffer(Integer.BYTES).writeInt(FirebirdCommandPacketType.DISCONNECT.getValue()));
            ByteBuf actual = channel.readInbound();
            assertNotNull(actual);
            try {
                assertThat(actual.readableBytes(), is(Integer.BYTES));
                assertThat(actual.readInt(), is(FirebirdCommandPacketType.DISCONNECT.getValue()));
                assertTrue(channel.isActive());
            } finally {
                actual.release();
            }
        } finally {
            channel.finishAndReleaseAll();
        }
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("completeAuthenticationMessages")
    void assertDecodeCompleteAuthenticationMessage(final FirebirdCommandPacketType commandType, final ByteBuf in) {
        int expectedLength = in.readableBytes();
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertThat(out.size(), is(1));
        assertThat(((ByteBuf) out.get(0)).readableBytes(), is(expectedLength));
    }
    
    private static Stream<Arguments> completeAuthenticationMessages() {
        return Stream.of(
                Arguments.of(FirebirdCommandPacketType.CONNECT, createConnectPacket()),
                Arguments.of(FirebirdCommandPacketType.ATTACH, createAttachPacket()),
                Arguments.of(FirebirdCommandPacketType.CONT_AUTH, Unpooled.buffer().writeInt(FirebirdCommandPacketType.CONT_AUTH.getValue()).writeInt(0).writeZero(8)));
    }
    
    private static ByteBuf createConnectPacket() {
        ByteBuf result = Unpooled.buffer();
        result.writeInt(FirebirdCommandPacketType.CONNECT.getValue()).writeInt(FirebirdCommandPacketType.ATTACH.getValue()).writeInt(3).writeInt(FirebirdArchType.ARCH_GENERIC.getCode());
        result.writeInt(6).writeBytes("foo_db".getBytes(StandardCharsets.US_ASCII)).writeZero(2);
        result.writeInt(1).writeInt(0);
        result.writeInt(FirebirdProtocolVersion.PROTOCOL_VERSION13.getCode()).writeInt(FirebirdArchType.ARCH_GENERIC.getCode()).writeInt(0).writeInt(5).writeInt(2);
        return result;
    }
    
    private static ByteBuf createAttachPacket() {
        ByteBuf result = Unpooled.buffer();
        result.writeInt(FirebirdCommandPacketType.ATTACH.getValue()).writeInt(0);
        result.writeInt(6).writeBytes("foo_db".getBytes(StandardCharsets.US_ASCII)).writeZero(2);
        result.writeInt(5).writeByte(1).writeByte(FirebirdDatabaseParameterBufferType.LC_CTYPE.getCode()).writeByte(2).writeBytes("ok".getBytes(StandardCharsets.US_ASCII)).writeZero(3);
        return result;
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
    void assertDecodeWithZeroExpectedLength() {
        ByteBuf in = createCommandPacket(FirebirdCommandPacketType.PREPARE_STATEMENT, 8);
        List<Object> out = new LinkedList<>();
        ChannelFuture errorResponseFuture = mock(ChannelFuture.class);
        when(context.channel().writeAndFlush(any())).thenReturn(errorResponseFuture);
        try (MockedStatic<FirebirdCommandPacketFactory> ignored = mockExpectedLength(0)) {
            codecEngine.decode(context, in, out);
        }
        assertTrue(out.isEmpty());
        assertThat(captureErrorResponse().getErrorCode(), is(335544382));
        verify(errorResponseFuture).addListener(ChannelFutureListener.CLOSE);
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
        List<Object> actual = new LinkedList<>();
        ByteBuf create = buildBatchCreate();
        codecEngine.decode(context, create, actual);
        registerRejectedBatchFormat(create);
        ((ByteBuf) actual.remove(0)).release();
        ByteBuf message = buildBatchMessage(BATCH_STATEMENT_HANDLE, 100);
        codecEngine.decode(context, message, actual);
        assertThat(actual.size(), is(1));
        assertThat(createBatchSendMessagePacket((ByteBuf) actual.get(0)).getMessageCount(), is(1L));
        assertNull(FirebirdBatchRegistry.getInstance().getBatchStatement(BATCH_CONNECTION_ID, BATCH_STATEMENT_HANDLE));
        verify(context.channel(), never()).writeAndFlush(any());
        ((ByteBuf) actual.get(0)).release();
        create.release();
        message.release();
    }
    
    private void registerRejectedBatchFormat(final ByteBuf create) {
        FirebirdBatchRegistry.getInstance().registerConnection(BATCH_CONNECTION_ID);
        FirebirdBatchCreateCommandPacket packet = new FirebirdBatchCreateCommandPacket(new FirebirdPacketPayload(create.duplicate().readerIndex(0), StandardCharsets.UTF_8));
        FirebirdBatchRegistry.getInstance().registerRejectedBatchFormat(BATCH_CONNECTION_ID, BATCH_STATEMENT_HANDLE, packet.getBatchBlr());
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("batchMessageSplitArguments")
    void assertDecodeSeparateBatchCreateAndSplitMessage(final String name, final int splitPosition) {
        List<Object> actual = new LinkedList<>();
        ByteBuf create = buildBatchCreate();
        codecEngine.decode(context, create, actual);
        registerRejectedBatchFormat(create);
        ((ByteBuf) actual.remove(0)).release();
        ByteBuf message = buildBatchMessage(BATCH_STATEMENT_HANDLE, 100);
        ByteBuf firstFrame = message.readRetainedSlice(splitPosition);
        codecEngine.decode(context, firstFrame, actual);
        assertTrue(actual.isEmpty());
        ByteBuf secondFrame = message.readRetainedSlice(message.readableBytes());
        codecEngine.decode(context, secondFrame, actual);
        assertThat(actual.size(), is(1));
        assertThat(createBatchSendMessagePacket((ByteBuf) actual.get(0)).getMessageCount(), is(1L));
        verify(context.channel(), never()).writeAndFlush(any());
        ((ByteBuf) actual.get(0)).release();
        create.release();
        firstFrame.release();
        secondFrame.release();
        message.release();
    }
    
    @ParameterizedTest(name = "{0}")
    @MethodSource("unsupportedBatchCommandCases")
    void assertDecodeUnsupportedBatchCommandBeforeSync(final String name, final FirebirdCommandPacketType commandType, final int[] body, final int lastFragmentLength) {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketCodec(codecEngine));
        try {
            channel.attr(FirebirdConstant.CURRENT_CONNECTION).set(BATCH_CONNECTION_ID);
            channel.attr(FirebirdConstant.CONNECTION_PROTOCOL_VERSION).set(FirebirdProtocolVersion.PROTOCOL_VERSION17);
            ByteBuf input = buildBatchCreate().writeInt(commandType.getValue()).writeInt(BATCH_STATEMENT_HANDLE);
            for (int each : body) {
                input.writeInt(each);
            }
            input.writeInt(FirebirdCommandPacketType.BATCH_SYNC.getValue());
            if (lastFragmentLength > 0) {
                channel.writeInbound(input.readRetainedSlice(input.readableBytes() - lastFragmentLength));
            }
            channel.writeInbound(input);
            ByteBuf[] actual = channel.inboundMessages().toArray(new ByteBuf[0]);
            assertThat(actual.length, is(3));
            assertThat(actual[0].readInt(), is(FirebirdCommandPacketType.BATCH_CREATE.getValue()));
            assertThat(actual[1].readInt(), is(commandType.getValue()));
            assertThat(actual[2].readInt(), is(FirebirdCommandPacketType.BATCH_SYNC.getValue()));
            assertNull(channel.readOutbound());
            assertTrue(channel.isActive());
        } finally {
            channel.finishAndReleaseAll();
        }
    }
    
    private static Stream<Arguments> unsupportedBatchCommandCases() {
        int[] bpb = {5, 0x01030201, 0};
        int[] blobIds = {0, 1, 0, 2};
        return Stream.of(
                Arguments.of("coalesced batch BPB", FirebirdCommandPacketType.BATCH_SET_BPB, bpb, 0),
                Arguments.of("split inside batch BPB", FirebirdCommandPacketType.BATCH_SET_BPB, bpb, 9),
                Arguments.of("coalesced BLOB registration", FirebirdCommandPacketType.BATCH_REGBLOB, blobIds, 0),
                Arguments.of("split inside BLOB ID", FirebirdCommandPacketType.BATCH_REGBLOB, blobIds, 7));
    }
    
    @Test
    void assertDecodeCoalescedBatchCreateAndMixedMessage() {
        ByteBuf in = Unpooled.wrappedUnmodifiableBuffer(buildMixedBatchCreate(), buildMixedBatchMessage());
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertThat(out.size(), is(2));
        assertThat(((ByteBuf) out.get(0)).getInt(0), is(FirebirdCommandPacketType.BATCH_CREATE.getValue()));
        ByteBuf batchMessage = (ByteBuf) out.get(1);
        assertThat(batchMessage.readableBytes(), is(32));
        assertThat(createBatchSendMessagePacket(batchMessage).getMessageCount(), is(1L));
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
    }
    
    @Test
    void assertDecodeCoalescedBatchCreateAndSplitMessage() {
        ByteBuf batchMessage = buildBatchMessage(BATCH_STATEMENT_HANDLE, 100);
        ByteBuf firstFrame = Unpooled.wrappedUnmodifiableBuffer(buildBatchCreate(), batchMessage.readRetainedSlice(18));
        List<Object> firstOut = new LinkedList<>();
        codecEngine.decode(context, firstFrame, firstOut);
        assertThat(firstOut.size(), is(1));
        assertThat(getPendingPacketType(), is(FirebirdCommandPacketType.BATCH_MSG));
        List<Object> secondOut = new LinkedList<>();
        codecEngine.decode(context, batchMessage.readRetainedSlice(batchMessage.readableBytes()), secondOut);
        assertThat(secondOut.size(), is(1));
        assertThat(createBatchSendMessagePacket((ByteBuf) secondOut.get(0)).getMessageCount(), is(1L));
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
    }
    
    @Test
    void assertDecodeStandaloneBatchCreateWithBlobBlrDefersToCommandPath() {
        ByteBuf in = buildBlobBatchCreate();
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        verify(context, never()).close();
        assertThat(out.size(), is(1));
        assertThat(((ByteBuf) out.get(0)).getInt(0), is(FirebirdCommandPacketType.BATCH_CREATE.getValue()));
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
    }
    
    @Test
    void assertDecodeCoalescedBatchCreateWithBlobAndMessageDefersToCommandPath() {
        ByteBuf in = Unpooled.wrappedUnmodifiableBuffer(buildBlobBatchCreate(), buildBlobBatchMessage());
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        verify(context, never()).close();
        assertThat(out.size(), is(2));
        assertThat(((ByteBuf) out.get(0)).getInt(0), is(FirebirdCommandPacketType.BATCH_CREATE.getValue()));
        assertThat(((ByteBuf) out.get(1)).getInt(0), is(FirebirdCommandPacketType.BATCH_MSG.getValue()));
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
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
        ByteBuf in = buildInvalidBatchCreate();
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        verify(context, never()).close();
        assertThat(out.size(), is(1));
        assertThat(((ByteBuf) out.get(0)).getInt(0), is(FirebirdCommandPacketType.BATCH_CREATE.getValue()));
        assertNull(getPendingPacketType());
        assertTrue(getPendingMessages().isEmpty());
    }
    
    @Test
    void assertDecodeCoalescedBatchCreateWithMalformedBlrWritesErrorResponseAndClosesChannel() {
        ChannelFuture errorResponseFuture = mock(ChannelFuture.class);
        when(context.channel().writeAndFlush(any())).thenReturn(errorResponseFuture);
        ByteBuf in = Unpooled.wrappedUnmodifiableBuffer(buildInvalidBatchCreate(), buildBatchMessage(BATCH_STATEMENT_HANDLE, 100));
        List<Object> out = new LinkedList<>();
        codecEngine.decode(context, in, out);
        assertTrue(out.isEmpty());
        assertThat(in.readableBytes(), is(0));
        assertThat(captureErrorResponse().getErrorCode(), is(335544382));
        verify(errorResponseFuture).addListener(ChannelFutureListener.CLOSE);
    }
    
    private ByteBuf buildInvalidBatchCreate() {
        ByteBuf blr = Unpooled.buffer()
                .writeByte(99).writeByte(BlrConstants.blr_begin).writeByte(BlrConstants.blr_message).writeByte(0)
                .writeShortLE(0).writeByte(BlrConstants.blr_end).writeByte(BlrConstants.blr_eoc);
        return buildBatchCreate(blr, 0);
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
    
    private static Stream<Arguments> fixedLengthCommandCases() {
        return Stream.of(
                Arguments.of("decode allocate statement", FirebirdCommandPacketType.ALLOCATE_STATEMENT, 8, 1),
                Arguments.of("decode free statement", FirebirdCommandPacketType.FREE_STATEMENT, 12, 1),
                Arguments.of("decode consecutive free statements", FirebirdCommandPacketType.FREE_STATEMENT, 12, 2));
    }
}
