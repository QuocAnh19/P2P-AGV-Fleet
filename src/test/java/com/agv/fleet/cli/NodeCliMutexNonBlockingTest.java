package com.agv.fleet.cli;

import com.agv.fleet.distributed.mutex.MutexState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class NodeCliMutexNonBlockingTest {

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
    @DisplayName("Two CLI nodes stay connected during and after 3s mutex hold")
    void testTwoNodesRemainConnectedDuringAndAfterMutexHold() throws Exception {
        int mPort = ThreadLocalRandom.current().nextInt(22000, 29000);
        nodeCli1 = new NodeCli(1, 0, null, "239.255.0.1", mPort, "127.0.0.1", 90.0, 0.0, 0.0);
        nodeCli2 = new NodeCli(2, 0, null, "239.255.0.1", mPort, "127.0.0.1", 80.0, 5.0, 5.0);

        nodeCli1.start();
        nodeCli2.start();

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(nodeCli1.getAgvNode().getActivePeerCount()).isEqualTo(1);
            assertThat(nodeCli2.getAgvNode().getActivePeerCount()).isEqualTo(1);
        });

        nodeCli1.handleCommand("mutex 5 5");

        // Wait until Node 1 acquires the lock
        await().atMost(3, TimeUnit.SECONDS).untilAsserted(() ->
                assertThat(nodeCli1.getAgvNode().getMutexState("(5, 5)")).isEqualTo(MutexState.HELD)
        );

        // During the 3s hold, both nodes must remain connected to each other
        await().during(2500, TimeUnit.MILLISECONDS)
                .atMost(8, TimeUnit.SECONDS)
                .untilAsserted(() -> {
                    assertThat(nodeCli1.getAgvNode().getActivePeerCount())
                            .as("Node 1 must keep peer connection during mutex hold")
                            .isEqualTo(1);
                    assertThat(nodeCli2.getAgvNode().getActivePeerCount())
                            .as("Node 2 must keep peer connection during mutex hold")
                            .isEqualTo(1);
                });

        // After 3s, Node 1 must auto-release and both peers must still see each other
        await().atMost(3, TimeUnit.SECONDS).untilAsserted(() ->
                assertThat(nodeCli1.getAgvNode().getMutexState("(5, 5)")).isEqualTo(MutexState.RELEASED)
        );

        assertThat(nodeCli1.getAgvNode().getActivePeerCount()).isEqualTo(1);
        assertThat(nodeCli2.getAgvNode().getActivePeerCount()).isEqualTo(1);
    }
}
