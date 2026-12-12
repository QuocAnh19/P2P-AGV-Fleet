package com.agv.fleet.cli;

import com.agv.fleet.core.agent.AgentState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class NodeCliTaskExecutionTest {

    private NodeCli nodeCli1;
    private NodeCli nodeCli2;

    @AfterEach
    void tearDown() {
        if (nodeCli1 != null) {
            nodeCli1.stop();
        }
        if (nodeCli2 != null) {
            nodeCli2.stop();
        }
    }

    @Test
    @DisplayName("NodeCli completes won task after ~5s, notifies announcer, returns to IDLE, and can win a second auction")
    void testNodeCliCompletesTaskAndBidsAgain() throws Exception {
        int mPort = ThreadLocalRandom.current().nextInt(22000, 29000);
        nodeCli1 = new NodeCli(1, 0, null, "239.255.0.1", mPort, "127.0.0.1", 90.0, 0.0, 0.0);
        nodeCli2 = new NodeCli(2, 0, null, "239.255.0.1", mPort, "127.0.0.1", 80.0, 5.0, 5.0);

        nodeCli1.start();
        nodeCli2.start();

        AtomicInteger completedOnAnnouncer = new AtomicInteger(0);
        nodeCli1.getAgvNode().addCnpEventListener(new com.agv.fleet.distributed.auction.CnpEngine.CnpEventListener() {
            @Override
            public void onTaskCompleted(String taskId, long contractorNodeId) {
                completedOnAnnouncer.incrementAndGet();
            }
        });

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(nodeCli1.getAgvNode().getActivePeerCount()).isEqualTo(1);
            assertThat(nodeCli2.getAgvNode().getActivePeerCount()).isEqualTo(1);
        });

        // 1st auction
        nodeCli1.handleCommand("announce TASK-CLI-FIRST 2.0 2.0 8.0 8.0");
        await().atMost(3, TimeUnit.SECONDS)
                .until(() -> nodeCli2.getAgvNode().getAgentState() == AgentState.BUSY);

        // Must return to IDLE after ~5s and notify announcer
        await().atMost(8, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(nodeCli2.getAgvNode().getAgentState()).isEqualTo(AgentState.IDLE);
            assertThat(completedOnAnnouncer.get()).isEqualTo(1);
        });

        // 2nd auction must succeed as well
        nodeCli1.handleCommand("announce TASK-CLI-SECOND 1.0 1.0 6.0 6.0");
        await().atMost(3, TimeUnit.SECONDS)
                .until(() -> nodeCli2.getAgvNode().getAgentState() == AgentState.BUSY);
        await().atMost(8, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(nodeCli2.getAgvNode().getAgentState()).isEqualTo(AgentState.IDLE);
            assertThat(completedOnAnnouncer.get()).isEqualTo(2);
        });
    }
}
