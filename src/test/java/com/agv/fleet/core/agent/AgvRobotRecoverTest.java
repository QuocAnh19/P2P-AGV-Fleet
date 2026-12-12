package com.agv.fleet.core.agent;

import com.agv.fleet.core.AgvNode;
import com.agv.fleet.core.map.GridMap;
import com.agv.fleet.core.map.GridPoint;
import com.agv.fleet.core.navigation.DynamicAStarPathfinder;
import com.agv.fleet.distributed.mutex.MutexState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

class AgvRobotRecoverTest {

    private AgvNode node;

    @AfterEach
    void tearDown() {
        if (node != null) {
            try {
                node.stop();
            } catch (Exception ignored) {
            }
        }
    }

    @Test
    @DisplayName("(a) crash() then recover() must reset RicartAgrawalaEngine HELD state to RELEASED before restart")
    void testRecoverResetsMutexEngineFromHeldToReleased() throws Exception {
        int multicastPort = ThreadLocalRandom.current().nextInt(21000, 30000);
        GridMap map = GridMap.createDefaultWarehouseMap();
        DynamicAStarPathfinder pathfinder = new DynamicAStarPathfinder();

        node = AgvNode.builder()
                .nodeId(201L)
                .host("127.0.0.1")
                .tcpPort(0)
                .multicastPort(multicastPort)
                .initialPosition(new Position2D(7, 6))
                .build();
        node.start();

        AgvRobot robot = new AgvRobot(node, map, pathfinder, new GridPoint(7, 6));
        String cellId = map.getIntersectionCellId(7, 6);

        // Acquire intersection so RicartAgrawalaEngine holds HELD state
        node.acquireIntersection(cellId).get();
        assertThat(node.getMutexEngine().getOrCreateCellMutex(cellId).getState())
                .isEqualTo(MutexState.HELD);

        // Crash while holding mutex, then recover
        robot.crash();
        robot.recover();

        assertThat(node.getMutexEngine().getOrCreateCellMutex(cellId).getState())
                .as("RicartAgrawalaEngine must be reset to RELEASED after recover()")
                .isEqualTo(MutexState.RELEASED);
        assertThat(robot.getHeldIntersection()).isNull();
        assertThat(robot.getWaitingIntersection()).isNull();
    }

    @Test
    @DisplayName("(b) crash() then recover() must discard old currentTask, cargo, yielding and backoff flags")
    void testRecoverClearsOldTaskAndFlagsSoRobotDoesNotFakePickup() throws Exception {
        int multicastPort = ThreadLocalRandom.current().nextInt(21000, 30000);
        GridMap map = GridMap.createDefaultWarehouseMap();
        DynamicAStarPathfinder pathfinder = new DynamicAStarPathfinder();

        node = AgvNode.builder()
                .nodeId(202L)
                .host("127.0.0.1")
                .tcpPort(0)
                .multicastPort(multicastPort)
                .initialPosition(new Position2D(2, 2))
                .build();
        node.start();

        AgvRobot robot = new AgvRobot(node, map, pathfinder, new GridPoint(2, 2));

        // Simulate an active task en route to pickup (12, 6), with cargo/yielding/backoff state
        Task task = new Task("TASK-CRASH-REC", 12.0, 6.0, 17.0, 6.0);
        task.setStatus(Task.Status.ASSIGNED);
        setField(robot, "currentTask", task);
        setField(robot, "carryingCargo", false);
        setField(robot, "yieldingToSiding", true);
        setField(robot, "originalTargetPos", new GridPoint(12, 6));
        setField(robot, "sidingEntryCell", new GridPoint(2, 3));
        setField(robot, "yieldingForPeerId", 99L);
        setField(robot, "backoffTicks", 3);
        setField(robot, "consecutiveBlockedTicks", 5);
        setField(robot, "lastBlockedCell", new GridPoint(3, 2));
        robot.setDestination(new GridPoint(12, 6));

        robot.crash();
        robot.recover();

        // Run a physics tick right after recover: robot must stay IDLE at (2, 2) without faking pickup
        robot.updatePhysicsAndLogic(Collections.emptySet());

        assertThat(robot.getCurrentTask()).isNull();
        assertThat(robot.isCarryingCargo()).isFalse();
        assertThat(robot.getRemainingPath()).isEmpty();
        assertThat(robot.getState()).isEqualTo(AgentState.IDLE);
        assertThat(robot.getCurrentGridPos()).isEqualTo(new GridPoint(2, 2));

        assertThat(getField(robot, "yieldingToSiding")).isEqualTo(false);
        assertThat(getField(robot, "originalTargetPos")).isNull();
        assertThat(getField(robot, "sidingEntryCell")).isNull();
        assertThat(getField(robot, "yieldingForPeerId")).isNull();
        assertThat(getField(robot, "backoffTicks")).isEqualTo(0);
        assertThat(getField(robot, "consecutiveBlockedTicks")).isEqualTo(0);
        assertThat(getField(robot, "lastBlockedCell")).isNull();
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static Object getField(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }
}
