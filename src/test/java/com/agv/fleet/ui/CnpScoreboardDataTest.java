package com.agv.fleet.ui;

import com.agv.fleet.core.AgvNode;
import com.agv.fleet.core.agent.AgvRobot;
import com.agv.fleet.core.map.GridMap;
import com.agv.fleet.core.map.GridPoint;
import com.agv.fleet.core.navigation.DynamicAStarPathfinder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CnpScoreboardDataTest {

    private static AgvRobot createRobot(long id, double battery) {
        GridMap map = GridMap.createDefaultWarehouseMap();
        DynamicAStarPathfinder pathfinder = new DynamicAStarPathfinder();
        AgvNode node = AgvNode.builder()
                .nodeId(id)
                .initialBattery(battery)
                .initialPosition(2, 2)
                .build();
        return new AgvRobot(node, map, pathfinder, new GridPoint(2, 2));
    }

    @Test
    @DisplayName("Auto demo scoreboard uses real taskId, real announcer, and never marks 76% battery as rejected")
    void testRealTaskIdAnnouncerAndBattery76NotRejected() {
        AgvRobot r1 = createRobot(1L, 95.0);
        AgvRobot r2 = createRobot(2L, 76.0);
        AgvRobot r3 = createRobot(3L, 65.0);

        AgvFleetSimulatorApp.CnpScoreboardData data = AgvFleetSimulatorApp.buildCnpScoreboardData(
                "AUTO-5001",
                3L,
                List.of(r3, r1, r2),
                Map.of(1L, 0.25),
                null
        );

        assertThat(data.subtitle()).contains("AUTO-5001").contains("AGV #3").contains("65%");
        assertThat(data.rows()).hasSize(3);

        String row1 = data.rows().get(0).text();
        String row2 = data.rows().get(1).text();
        String row3 = data.rows().get(2).text();

        assertThat(row1).contains("AGV #1").contains("95%").contains("Đã nộp thầu");
        assertThat(row2).contains("AGV #2").contains("76%")
                .doesNotContainIgnoringCase("Từ chối")
                .contains("Đang tính toán");
        assertThat(row3).contains("AGV #3").contains("65%").contains("Phát thầu");
    }

    @Test
    @DisplayName("Low battery <= 15% without bid shows rejected, and winner/loser states match bids")
    void testLowBattery10RejectedAndWinnerLoserStates() {
        AgvRobot r1 = createRobot(1L, 90.0);
        AgvRobot r2 = createRobot(2L, 10.0);
        AgvRobot r3 = createRobot(3L, 85.0);
        AgvRobot r4 = createRobot(4L, 50.0);

        AgvFleetSimulatorApp.CnpScoreboardData data = AgvFleetSimulatorApp.buildCnpScoreboardData(
                "TASK-CNP-DEMO",
                1L,
                List.of(r1, r2, r3, r4),
                Map.of(3L, 0.22, 4L, 0.45),
                3L
        );

        assertThat(data.subtitle()).contains("TASK-CNP-DEMO").contains("AGV #1").contains("90%");
        assertThat(data.rows()).hasSize(4);
        assertThat(data.rows().get(0).text()).contains("AGV #1 (90%)").contains("Phát thầu");
        assertThat(data.rows().get(1).text()).contains("AGV #2 (10%)").containsIgnoringCase("Từ chối");
        assertThat(data.rows().get(2).text()).contains("AGV #3 (85%)").contains("TRÚNG THẦU");
        assertThat(data.rows().get(3).text()).contains("AGV #4 (50%)").contains("Thua thầu");
    }

    @Test
    @DisplayName("Floating low-battery badge and post-winner no-bid row reflect real battery and auction state")
    void testFloatingRejectBadgeAndNoBidAfterWinner() {
        assertThat(AgvFleetSimulatorApp.formatLowBatteryRejectBadge(79.0, false)).isNull();
        assertThat(AgvFleetSimulatorApp.formatLowBatteryRejectBadge(10.0, true)).isNull();
        assertThat(AgvFleetSimulatorApp.formatLowBatteryRejectBadge(10.0, false)).isEqualTo("❌ PIN 10% TỪ CHỐI");
        assertThat(AgvFleetSimulatorApp.formatLowBatteryRejectBadge(12.0, false)).isEqualTo("❌ PIN 12% TỪ CHỐI");

        AgvRobot r1 = createRobot(1L, 90.0);
        AgvRobot r2 = createRobot(2L, 79.0);
        AgvRobot r3 = createRobot(3L, 85.0);

        AgvFleetSimulatorApp.CnpScoreboardData data = AgvFleetSimulatorApp.buildCnpScoreboardData(
                "AUTO-5002",
                1L,
                List.of(r1, r2, r3),
                Map.of(3L, 0.25),
                3L
        );

        assertThat(data.rows().get(1).text())
                .contains("AGV #2 (79%)")
                .contains("Không nộp thầu")
                .doesNotContain("Đang tính toán");
    }
}
