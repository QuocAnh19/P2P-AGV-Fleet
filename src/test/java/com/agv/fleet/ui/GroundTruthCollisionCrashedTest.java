package com.agv.fleet.ui;

import com.agv.fleet.core.AgvNode;
import com.agv.fleet.core.agent.AgvRobot;
import com.agv.fleet.core.map.GridMap;
import com.agv.fleet.core.map.GridPoint;
import com.agv.fleet.core.navigation.DynamicAStarPathfinder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GroundTruthCollisionCrashedTest {

    private static AgvRobot createRobot(long id, GridPoint pos) {
        GridMap map = GridMap.createDefaultWarehouseMap();
        DynamicAStarPathfinder pathfinder = new DynamicAStarPathfinder();
        AgvNode node = AgvNode.builder()
                .nodeId(id)
                .initialPosition(pos.toPosition2D())
                .build();
        return new AgvRobot(node, map, pathfinder, pos);
    }

    @Test
    @DisplayName("Ground-truth detector counts alive vs crashed within 0.70, ignores crashed vs crashed")
    void testGroundTruthCollisionWithCrashedRobots() {
        AgvRobot alive = createRobot(1L, new GridPoint(7, 6));
        AgvRobot crashedSameCell = createRobot(2L, new GridPoint(7, 6));
        crashedSameCell.crash();

        AgvRobot crashedFar = createRobot(3L, new GridPoint(7, 8));
        crashedFar.crash();

        assertThat(AgvFleetSimulatorApp.isGroundTruthCollision(alive, crashedSameCell)).isTrue();
        assertThat(AgvFleetSimulatorApp.isGroundTruthCollision(alive, crashedFar)).isFalse();

        alive.crash();
        assertThat(AgvFleetSimulatorApp.isGroundTruthCollision(alive, crashedSameCell)).isFalse();
    }
}
