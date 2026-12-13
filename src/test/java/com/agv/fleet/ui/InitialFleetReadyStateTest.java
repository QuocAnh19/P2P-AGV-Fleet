package com.agv.fleet.ui;

import com.agv.fleet.core.map.GridMap;
import com.agv.fleet.core.map.GridPoint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InitialFleetReadyStateTest {

    @Test
    @DisplayName("Default fleet places 6 AGVs with 100% battery on the 6 charging stations")
    void testDefaultInitialFleetSpecsAtChargingStationsWithFullBattery() {
        GridMap map = GridMap.createDefaultWarehouseMap();
        List<AgvFleetSimulatorApp.InitialRobotSpec> specs = AgvFleetSimulatorApp.defaultInitialFleetSpecs();

        assertThat(specs).hasSize(6);
        List<GridPoint> expectedPositions = List.of(
                new GridPoint(0, 1),
                new GridPoint(0, 2),
                new GridPoint(0, 13),
                new GridPoint(0, 14),
                new GridPoint(23, 1),
                new GridPoint(23, 2)
        );
        assertThat(specs).extracting(AgvFleetSimulatorApp.InitialRobotSpec::position)
                .containsExactlyElementsOf(expectedPositions);
        for (AgvFleetSimulatorApp.InitialRobotSpec spec : specs) {
            assertThat(spec.battery()).isEqualTo(100.0);
            assertThat(map.isChargingStation(spec.position())).isTrue();
        }
    }

    @Test
    @DisplayName("Auto driver starts disabled with 0 remaining cycles in READY state")
    void testAutoDriverStartsDisabled() {
        GridMap map = GridMap.createDefaultWarehouseMap();
        ContinuousTaskDriver driver = new ContinuousTaskDriver(
                List::of,
                () -> map,
                t -> {},
                null,
                t -> {},
                2000,
                42L
        );
        AgvFleetSimulatorApp.configureReadyAutoDriver(driver);

        assertThat(driver.isEnabled()).isFalse();
        assertThat(driver.getRemainingCycles()).isZero();
        driver.stop();
    }
}
