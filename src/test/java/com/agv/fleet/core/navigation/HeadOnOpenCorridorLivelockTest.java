package com.agv.fleet.core.navigation;

import com.agv.fleet.core.AgvNode;
import com.agv.fleet.core.agent.AgvRobot;
import com.agv.fleet.core.map.GridMap;
import com.agv.fleet.core.map.GridPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class HeadOnOpenCorridorLivelockTest {

    private AgvNode node1;
    private AgvNode node2;

    @AfterEach
    void tearDown() {
        if (node1 != null) {
            try { node1.stop(); } catch (Exception ignored) {}
        }
        if (node2 != null) {
            try { node2.stop(); } catch (Exception ignored) {}
        }
    }

    @Test
    @DisplayName("Two robots (ID 1 and 2) facing each other between (3,2) and (6,2) reach destinations within 40 ticks without overlap or swap")
    void testHeadOnBetween3_2And6_2ResolvesWithin40Ticks() throws Exception {
        int multicastPort = ThreadLocalRandom.current().nextInt(20000, 30000);

        node1 = AgvNode.builder()
                .nodeId(1L)
                .tcpPort(0)
                .multicastPort(multicastPort)
                .heartbeatIntervalMs(100)
                .heartbeatTimeoutMs(1000)
                .build();

        node2 = AgvNode.builder()
                .nodeId(2L)
                .tcpPort(0)
                .multicastPort(multicastPort)
                .heartbeatIntervalMs(100)
                .heartbeatTimeoutMs(1000)
                .build();

        node1.start();
        node2.start();

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(node1.getActivePeerCount()).isEqualTo(1);
            assertThat(node2.getActivePeerCount()).isEqualTo(1);
        });

        GridMap map = GridMap.createDefaultWarehouseMap();
        DynamicAStarPathfinder pathfinder = new DynamicAStarPathfinder();

        GridPoint start1 = new GridPoint(3, 2);
        GridPoint target1 = new GridPoint(6, 2);
        GridPoint start2 = new GridPoint(6, 2);
        GridPoint target2 = new GridPoint(3, 2);

        AgvRobot robot1 = new AgvRobot(node1, map, pathfinder, start1);
        AgvRobot robot2 = new AgvRobot(node2, map, pathfinder, start2);

        robot1.setDestination(target1);
        robot2.setDestination(target2);

        int maxTicks = 40;
        int tick = 0;
        boolean bothReached = false;

        while (tick < maxTicks) {
            tick++;
            GridPoint prev1 = robot1.getCurrentGridPos();
            GridPoint prev2 = robot2.getCurrentGridPos();

            robot1.updatePhysicsAndLogic(null);
            robot2.updatePhysicsAndLogic(null);

            GridPoint cur1 = robot1.getCurrentGridPos();
            GridPoint cur2 = robot2.getCurrentGridPos();

            assertThat(cur1)
                    .as("Robots must never occupy the same cell at tick " + tick)
                    .isNotEqualTo(cur2);
            assertThat(cur1.equals(prev2) && cur2.equals(prev1))
                    .as("Robots must never swap cells in one tick at tick " + tick)
                    .isFalse();

            if (cur1.equals(target1) && cur2.equals(target2)) {
                bothReached = true;
                break;
            }

            await().pollDelay(40, TimeUnit.MILLISECONDS).until(() -> true);
        }

        assertThat(bothReached)
                .as("Both robots must reach their destinations within 40 ticks. Final positions: R1="
                        + robot1.getCurrentGridPos() + ", R2=" + robot2.getCurrentGridPos())
                .isTrue();
    }
}
