package com.agv.fleet.network.mesh;

import com.agv.fleet.common.protocol.AgvMessage;
import com.agv.fleet.common.protocol.Opcode;
import com.agv.fleet.common.protocol.payload.MutexReplyPayload;
import com.agv.fleet.common.protocol.payload.PositionUpdatePayload;
import com.agv.fleet.core.agent.AgentState;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFuture;
import io.netty.channel.WriteBufferWaterMark;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PeerSessionControlPriorityTest {

    @Test
    @DisplayName("When channel is not writable, MUTEX_REPLY is still written while POSITION_UPDATE is dropped")
    void testUnwritableChannelWritesControlAndDropsPositionUpdate() {
        EmbeddedChannel ch = new EmbeddedChannel();
        ch.config().setWriteBufferWaterMark(new WriteBufferWaterMark(1, 2));
        // Fill outbound buffer without flushing so isActive() == true and isWritable() == false
        ch.write(Unpooled.buffer(16).writeZero(16));
        assertThat(ch.isActive()).isTrue();
        assertThat(ch.isWritable()).isFalse();

        PeerSession session = new PeerSession(2L, ch);

        AgvMessage posMsg = AgvMessage.create(
                Opcode.POSITION_UPDATE, 1L, 1L, 1L,
                new PositionUpdatePayload(1.0, 2.0, 3.0, 4.0, AgentState.MOVING).toBytes()
        );
        ChannelFuture posFuture = session.send(posMsg);
        assertThat(posFuture.isSuccess()).isFalse();
        assertThat(ch.outboundMessages()).isEmpty();

        AgvMessage replyMsg = AgvMessage.create(
                Opcode.MUTEX_REPLY, 2L, 2L, 1L,
                new MutexReplyPayload("INTERSECTION_7_6", 1L).toBytes()
        );
        ChannelFuture replyFuture = session.send(replyMsg);
        assertThat(replyFuture.isSuccess()).isTrue();
        assertThat(ch.outboundMessages()).contains(replyMsg);

        ch.close();
    }
}
