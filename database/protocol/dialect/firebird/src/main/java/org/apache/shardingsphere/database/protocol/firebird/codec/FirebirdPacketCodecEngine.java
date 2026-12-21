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
import io.netty.buffer.CompositeByteBuf;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.util.ReferenceCountUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.shardingsphere.database.protocol.codec.DatabasePacketCodecEngine;
import org.apache.shardingsphere.database.protocol.constant.CommonConstants;
import org.apache.shardingsphere.database.protocol.firebird.constant.FirebirdConstant;
import org.apache.shardingsphere.database.protocol.firebird.packet.batches.create.FirebirdBatchCreateCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.batches.messages.FirebirdBatchColumnDescriptor;
import org.apache.shardingsphere.database.protocol.firebird.packet.batches.messages.FirebirdBatchMessageCommandPacket;
import org.apache.shardingsphere.database.protocol.firebird.packet.batches.messages.FirebirdParseBatchBlr;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketFactory;
import org.apache.shardingsphere.database.protocol.firebird.packet.command.FirebirdCommandPacketType;
import org.apache.shardingsphere.database.protocol.firebird.packet.commonresponses.generic.FirebirdErrorPacketFactory;
import org.apache.shardingsphere.database.protocol.firebird.packet.statements.free.FirebirdFreeStatementPacket;
import org.apache.shardingsphere.database.protocol.firebird.payload.FirebirdPacketPayload;
import org.apache.shardingsphere.database.protocol.packet.DatabasePacket;
import org.apache.shardingsphere.infra.annotation.HighFrequencyInvocation;
import org.apache.shardingsphere.infra.exception.ShardingSpherePreconditions;

import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

/**
 * Database packet codec for Firebird.
 */
@Slf4j
public final class FirebirdPacketCodecEngine implements DatabasePacketCodecEngine {
    
    private static final int MESSAGE_TYPE_LENGTH = 4;
    
    private final List<ByteBuf> pendingMessages = new LinkedList<>();
    
    private final Map<Integer, List<FirebirdBatchColumnDescriptor>> deferredBatchFormats = new HashMap<>(1, 1F);
    
    private FirebirdCommandPacketType pendingPacketType;
    
    private boolean closeListenerRegistered;
    
    @Override
    public boolean isValidHeader(final int readableBytes) {
        return !pendingMessages.isEmpty() || readableBytes >= MESSAGE_TYPE_LENGTH;
    }
    
    @Override
    @HighFrequencyInvocation
    public void decode(final ChannelHandlerContext context, final ByteBuf in, final List<Object> out) {
        try {
            addToBuffer(context, in, out);
            // CHECKSTYLE:OFF
        } catch (final RuntimeException ex) {
            // CHECKSTYLE:ON
            log.debug("Firebird decode failed: connectionId={}, protocolVersion={}, pendingPacketType={}, pendingMessages={}, readerIndex={}, readableBytes={}",
                    context.channel().attr(FirebirdConstant.CURRENT_CONNECTION).get(), context.channel().attr(FirebirdConstant.CONNECTION_PROTOCOL_VERSION).get(), pendingPacketType,
                    pendingMessages.size(), in.readerIndex(), in.readableBytes(), ex);
            out.forEach(ReferenceCountUtil::release);
            out.clear();
            resetState();
            in.skipBytes(in.readableBytes());
            context.channel().writeAndFlush(FirebirdErrorPacketFactory.newInstance(ex)).addListener(ChannelFutureListener.CLOSE);
        }
    }
    
    private void addToBuffer(final ChannelHandlerContext context, final ByteBuf in, final List<Object> out) {
        ByteBuf buffer = mergePendingMessages(context, in);
        try {
            processPackets(context, buffer, out);
        } finally {
            if (buffer != in) {
                buffer.release();
            }
        }
    }
    
    private ByteBuf mergePendingMessages(final ChannelHandlerContext context, final ByteBuf in) {
        if (pendingMessages.isEmpty()) {
            return in;
        }
        CompositeByteBuf result = context.alloc().compositeBuffer(pendingMessages.size() + 1);
        result.addComponents(true, pendingMessages);
        pendingMessages.clear();
        result.addComponent(true, in.readRetainedSlice(in.readableBytes()));
        return result;
    }
    
    private void processPackets(final ChannelHandlerContext context, final ByteBuf buffer, final List<Object> out) {
        Charset charset = context.channel().attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).get();
        while (buffer.isReadable()) {
            if (buffer.readableBytes() < MESSAGE_TYPE_LENGTH) {
                retainFragment(context, buffer);
                return;
            }
            FirebirdCommandPacketType commandType = null == pendingPacketType ? FirebirdCommandPacketType.valueOf(buffer.getInt(buffer.readerIndex())) : pendingPacketType;
            if (FirebirdCommandPacketType.VOID == commandType) {
                buffer.skipBytes(MESSAGE_TYPE_LENGTH);
                continue;
            }
            int packetLength = findPacketLength(context, buffer, commandType, charset);
            if (packetLength < 0) {
                pendingPacketType = commandType;
                retainFragment(context, buffer);
                if (FirebirdCommandPacketType.BATCH_MSG != commandType) {
                    deferredBatchFormats.clear();
                }
                return;
            }
            if (FirebirdCommandPacketType.BATCH_CREATE == commandType && buffer.readableBytes() > packetLength) {
                rememberBatchFormat(buffer, packetLength, charset);
            }
            pendingPacketType = null;
            if (isOneWayCommand(commandType)) {
                buffer.skipBytes(packetLength);
                continue;
            }
            out.add(buffer.readRetainedSlice(packetLength));
        }
        deferredBatchFormats.clear();
    }
    
    private void retainFragment(final ChannelHandlerContext context, final ByteBuf buffer) {
        pendingMessages.add(buffer.readRetainedSlice(buffer.readableBytes()));
        if (!closeListenerRegistered) {
            context.channel().closeFuture().addListener(future -> resetState());
            closeListenerRegistered = true;
        }
    }
    
    private int findPacketLength(final ChannelHandlerContext context, final ByteBuf buffer, final FirebirdCommandPacketType commandType, final Charset charset) {
        int readableBytes = buffer.readableBytes();
        if (FirebirdCommandPacketType.ALLOCATE_STATEMENT == commandType || FirebirdCommandPacketType.FREE_STATEMENT == commandType) {
            int length = FirebirdCommandPacketType.ALLOCATE_STATEMENT == commandType ? 8 : FirebirdFreeStatementPacket.getLength();
            return readableBytes >= length ? length : -1;
        }
        if (isAuthenticationMessage(commandType)) {
            return readableBytes;
        }
        ByteBuf slice = buffer.retainedSlice();
        try {
            FirebirdPacketPayload payload = new FirebirdPacketPayload(slice, charset);
            List<FirebirdBatchColumnDescriptor> columnDescriptors = getDeferredBatchFormat(buffer, commandType);
            int expectedLength = null == columnDescriptors
                    ? FirebirdCommandPacketFactory.getExpectedLength(commandType, payload,
                            context.channel().attr(FirebirdConstant.CONNECTION_PROTOCOL_VERSION).get(), context.channel().attr(FirebirdConstant.CURRENT_CONNECTION).get())
                    : FirebirdBatchMessageCommandPacket.getLength(payload, columnDescriptors);
            if (expectedLength < 0) {
                return -1;
            }
            ShardingSpherePreconditions.checkState(0 != expectedLength, () -> new IllegalStateException(String.format("Expected length of command packet must be positive: %s", commandType)));
            return readableBytes >= expectedLength ? expectedLength : -1;
        } catch (final IndexOutOfBoundsException ex) {
            return -1;
        } finally {
            slice.release();
        }
    }
    
    private static boolean isAuthenticationMessage(final FirebirdCommandPacketType commandType) {
        return FirebirdCommandPacketType.CONT_AUTH == commandType;
    }
    
    private List<FirebirdBatchColumnDescriptor> getDeferredBatchFormat(final ByteBuf buffer, final FirebirdCommandPacketType commandType) {
        return FirebirdCommandPacketType.BATCH_MSG == commandType && buffer.readableBytes() >= 8
                ? deferredBatchFormats.get(buffer.getInt(buffer.readerIndex() + MESSAGE_TYPE_LENGTH))
                : null;
    }
    
    private void rememberBatchFormat(final ByteBuf buffer, final int packetLength, final Charset charset) {
        FirebirdBatchCreateCommandPacket packet = new FirebirdBatchCreateCommandPacket(new FirebirdPacketPayload(buffer.slice(buffer.readerIndex(), packetLength), charset));
        ByteBuf batchBlr = packet.getBatchBlr();
        deferredBatchFormats.put(packet.getStatementHandle(), FirebirdParseBatchBlr.parseForFraming(batchBlr, batchBlr.readableBytes()).getFields());
    }
    
    private static boolean isOneWayCommand(final FirebirdCommandPacketType commandType) {
        return FirebirdCommandPacketType.CANCEL == commandType || FirebirdCommandPacketType.DUMMY == commandType || FirebirdCommandPacketType.ABORT_AUX_CONNECTION == commandType;
    }
    
    private void resetState() {
        pendingMessages.forEach(ByteBuf::release);
        pendingMessages.clear();
        pendingPacketType = null;
    }
    
    @Override
    @HighFrequencyInvocation
    public void encode(final ChannelHandlerContext context, final DatabasePacket message, final ByteBuf out) {
        FirebirdPacketPayload payload = new FirebirdPacketPayload(out, context.channel().attr(CommonConstants.CHARSET_ATTRIBUTE_KEY).get());
        Integer connectionId = context.channel().attr(FirebirdConstant.CURRENT_CONNECTION).get();
        if (null != connectionId) {
            payload.setConnectionId(connectionId);
        }
        try {
            message.write(payload);
            // CHECKSTYLE:OFF
        } catch (final RuntimeException ex) {
            // CHECKSTYLE:ON
            log.debug("Firebird encode failed: connectionId={}, protocolVersion={}, packetClass={}, writerIndex={}", connectionId,
                    context.channel().attr(FirebirdConstant.CONNECTION_PROTOCOL_VERSION).get(), message.getClass().getName(), out.writerIndex(), ex);
            out.resetWriterIndex();
            FirebirdErrorPacketFactory.newInstance(ex).write(payload);
        }
    }
    
    @Override
    public FirebirdPacketPayload createPacketPayload(final ByteBuf message, final Charset charset) {
        return new FirebirdPacketPayload(message, charset);
    }
}
