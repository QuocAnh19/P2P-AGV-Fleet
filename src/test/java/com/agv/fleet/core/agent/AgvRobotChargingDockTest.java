package com.agv.fleet.core.agent;

import com.agv.fleet.core.AgvNode;
import com.agv.fleet.core.map.GridMap;
import com.agv.fleet.core.map.GridPoint;
import com.agv.fleet.core.navigation.DynamicAStarPathfinder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;

class AgvRobotChargingDockTest {

    private AgvRobot createRobot(long id, GridPoint start, double battery) {
        GridMap map = GridMap.createDefaultWarehouseMap();
        DynamicAStarPathfinder pathfinder = new DynamicAStarPathfinder();
        AgvNode node = AgvNode.builder()
                .nodeId(id)
                .tcpPort(19100 + (int) id)
                .initialBattery(battery)
                .initialPosition(start.toPosition2D())
                .build();
        return new AgvRobot(node, map, pathfinder, start);
    }

    private void runTicks(AgvRobot robot, int ticks) {
        for (int i = 0; i < ticks; i++) {
            robot.updatePhysicsAndLogic(Collections.emptySet());
        }
    }

    @Test
    @DisplayName("(a) Robot starting at charging station (0,1) with destination (2,2) must leave and reach destination")
    void testRobotStartingOnChargingStationLeavesToDestination() {
        AgvRobot robot = createRobot(1L, new GridPoint(0, 1), 80.0);
        GridPoint dest = new GridPoint(2, 2);
        robot.setDestination(dest);

        runTicks(robot, 20);

        assertThat(robot.getCurrentGridPos()).isEqualTo(dest);
    }

    @Test
    @DisplayName("(b) Robot routing from (0,0) to (0,5) across charging stations must not get stuck and must reach (0,5)")
    void testRobotPassingThroughChargingStationReachesDestination() {
        AgvRobot robot = createRobot(2L, new GridPoint(0, 0), 80.0);
        GridPoint dest = new GridPoint(0, 5);
        robot.setDestination(dest);

        runTicks(robot, 20);

        assertThat(robot.getCurrentGridPos()).isEqualTo(dest);
    }

    @Test
    @DisplayName("(c) Robot at (7,5) with 60% battery recalled to (0,1) must reach station and recharge >= 95%")
    void testRecalledRobotReachesStationAndRechargesTo95() {
        AgvRobot robot = createRobot(3L, new GridPoint(7, 5), 60.0);
        GridPoint dock = new GridPoint(0, 1);
        robot.setDestination(dock);
        robot.getNode().setAgentState(AgentState.LOW_BATTERY_CHARGING);

        runTicks(robot, 40);

        assertThat(robot.getCurrentGridPos()).isEqualTo(dock);
        assertThat(robot.getBatteryLevel()).isGreaterThanOrEqualTo(95.0);
    }

    @Test
    @DisplayName("(d) Robot with 10% battery and no task must auto-navigate to charging station and recharge >= 95%")
    void testLowBatteryRobotAutoNavigatesToStationAndRecharges() {
        AgvRobot robot = createRobot(4L, new GridPoint(7, 5), 10.0);

        runTicks(robot, 60);

        assertThat(robot.getCurrentGridPos())
                .satisfies(pos -> assertThat(GridMap.createDefaultWarehouseMap().isChargingStation(pos)).isTrue());
        assertThat(robot.getBatteryLevel()).isGreaterThanOrEqualTo(95.0);
    }

    @Test
    @DisplayName("(e) Robot already parked at charging station (0,1) with 60% battery must recharge >= 95%")
    void testParkedRobotAtChargingStationRecharges() {
        AgvRobot robot = createRobot(5L, new GridPoint(0, 1), 60.0);

        runTicks(robot, 20);

        assertThat(robot.getCurrentGridPos()).isEqualTo(new GridPoint(0, 1));
        assertThat(robot.getBatteryLevel()).isGreaterThanOrEqualTo(95.0);
    }
}
