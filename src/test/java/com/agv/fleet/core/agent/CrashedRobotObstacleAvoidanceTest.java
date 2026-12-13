package com.agv.fleet.core.agent;

import com.agv.fleet.core.AgvNode;
import com.agv.fleet.core.map.GridMap;
import com.agv.fleet.core.map.GridPoint;
import com.agv.fleet.core.navigation.DynamicAStarPathfinder;
import com.agv.fleet.distributed.mutex.MutexState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class CrashedRobotObstacleAvoidanceTest {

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

    private static Set<GridPoint> collectCrashedObstacles(List<AgvRobot> robots) {
        Set<GridPoint> obstacles = new HashSet<>();
        for (AgvRobot r : robots) {
            if (r.isCrashed()) {
                obstacles.add(r.getCurrentGridPos());
            }
        }
        return obstacles;
    }

    @Test
    @DisplayName("Detour around crashed robot at intersection (7,6), release mutex, and allow passage after reboot")
    void testDetourAroundCrashedRobotAndReleaseMutex() throws Exception {
        int mPort = ThreadLocalRandom.current().nextInt(21000, 30000);
        GridMap map = GridMap.createDefaultWarehouseMap();
        DynamicAStarPathfinder pathfinder = new DynamicAStarPathfinder();

        node1 = AgvNode.builder()
                .nodeId(1L).host("127.0.0.1").tcpPort(0).multicastPort(mPort)
                .heartbeatIntervalMs(150).heartbeatTimeoutMs(700)
                .initialPosition(7, 6).build();
        node2 = AgvNode.builder()
                .nodeId(2L).host("127.0.0.1").tcpPort(0).multicastPort(mPort)
                .heartbeatIntervalMs(150).heartbeatTimeoutMs(700)
                .initialPosition(7, 2).build();

        node1.start();
        node2.start();

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(node1.getActivePeerCount()).isEqualTo(1);
            assertThat(node2.getActivePeerCount()).isEqualTo(1);
        });

        AgvRobot r1 = new AgvRobot(node1, map, pathfinder, new GridPoint(7, 6));
        AgvRobot r2 = new AgvRobot(node2, map, pathfinder, new GridPoint(7, 2));
        List<AgvRobot> fleet = List.of(r1, r2);

        String cellId = map.getIntersectionCellId(7, 6);
        node1.acquireIntersection(cellId).get(3, TimeUnit.SECONDS);
        assertThat(node1.getMutexState(cellId)).isEqualTo(MutexState.HELD);

        r2.setDestination(new GridPoint(7, 10));

        // Advance r2 closer to (7,6) while r1 holds mutex
        for (int i = 0; i < 4; i++) {
            Set<GridPoint> crashed = collectCrashedObstacles(fleet);
            r1.updatePhysicsAndLogic(crashed);
            r2.updatePhysicsAndLogic(crashed);
        }

        // Crash r1 at (7,6)
        r1.crash();
        assertThat(r1.isCrashed()).isTrue();

        GridPoint crashedCell = new GridPoint(7, 6);
        GridPoint dest = new GridPoint(7, 10);
        AtomicBoolean enteredCrashedCell = new AtomicBoolean(false);

        await().atMost(10, TimeUnit.SECONDS).pollInterval(30, TimeUnit.MILLISECONDS).untilAsserted(() -> {
            Set<GridPoint> crashed = collectCrashedObstacles(fleet);
            r1.updatePhysicsAndLogic(crashed);
            r2.updatePhysicsAndLogic(crashed);

            if (r2.getCurrentGridPos().equals(crashedCell)) {
                enteredCrashedCell.set(true);
            }
            assertThat(r2.getCurrentGridPos()).isEqualTo(dest);
        });

        assertThat(enteredCrashedCell.get())
                .as("AGV 2 must never enter crashed AGV 1's cell (7,6)")
                .isFalse();
        assertThat(node2.getMutexState(cellId))
                .as("Mutex for bypassed intersection (7,6) must be RELEASED on AGV 2")
                .isEqualTo(MutexState.RELEASED);
        assertThat(r2.getHeldIntersection()).isNotEqualTo(cellId);
        assertThat(r2.getWaitingIntersection()).isNull();

        // Reboot r1 -> (7,6) is no longer a static obstacle; move r1 away and verify r2 can pass through (7,6)
        r1.recover();
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(node1.getActivePeerCount()).isEqualTo(1);
            assertThat(node2.getActivePeerCount()).isEqualTo(1);
        });

        r1.setDestination(new GridPoint(3, 2));
        await().atMost(5, TimeUnit.SECONDS).pollInterval(30, TimeUnit.MILLISECONDS).untilAsserted(() -> {
            Set<GridPoint> crashed = collectCrashedObstacles(fleet);
            r1.updatePhysicsAndLogic(crashed);
            r2.updatePhysicsAndLogic(crashed);
            assertThat(r1.getCurrentGridPos()).isEqualTo(new GridPoint(3, 2));
        });

        r2.setDestination(new GridPoint(7, 2));
        AtomicBoolean passedThrough76 = new AtomicBoolean(false);
        await().atMost(8, TimeUnit.SECONDS).pollInterval(30, TimeUnit.MILLISECONDS).untilAsserted(() -> {
            Set<GridPoint> crashed = collectCrashedObstacles(fleet);
            r1.updatePhysicsAndLogic(crashed);
            r2.updatePhysicsAndLogic(crashed);
            if (r2.getCurrentGridPos().equals(crashedCell)) {
                passedThrough76.set(true);
            }
            assertThat(r2.getCurrentGridPos()).isEqualTo(new GridPoint(7, 2));
        });
        assertThat(passedThrough76.get())
                .as("After AGV 1 reboots and vacates (7,6), AGV 2 should pass through (7,6)")
                .isTrue();
    }
}
