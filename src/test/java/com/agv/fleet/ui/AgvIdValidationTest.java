package com.agv.fleet.ui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AgvIdValidationTest {

    @Test
    @DisplayName("validateAgvId rejects non-numeric, empty, zero, negative, and duplicate IDs, and accepts valid ID")
    void testValidateAgvIdCases() {
        List<Long> existing = List.of(1L, 2L, 5L);

        assertThat(AgvFleetSimulatorApp.validateAgvId("abc", existing)).isNotNull();
        assertThat(AgvFleetSimulatorApp.validateAgvId("", existing)).isNotNull();
        assertThat(AgvFleetSimulatorApp.validateAgvId("0", existing)).isNotNull();
        assertThat(AgvFleetSimulatorApp.validateAgvId("-3", existing)).isNotNull();
        assertThat(AgvFleetSimulatorApp.validateAgvId("2", existing)).isNotNull();
        assertThat(AgvFleetSimulatorApp.validateAgvId("7", existing)).isNull();
    }
}
