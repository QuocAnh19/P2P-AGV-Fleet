package com.agv.fleet.ui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class PendingScenarioStarterTest {

    @Test
    @DisplayName("start() executes prepared Runnable exactly once and ignores subsequent calls")
    void testStartRunsOnceThenClears() {
        PendingScenarioStarter starter = new PendingScenarioStarter();
        AtomicInteger runs = new AtomicInteger(0);

        starter.prepare(runs::incrementAndGet);
        assertThat(starter.hasPending()).isTrue();

        assertThat(starter.start()).isTrue();
        assertThat(runs.get()).isEqualTo(1);
        assertThat(starter.hasPending()).isFalse();

        assertThat(starter.start()).isFalse();
        assertThat(runs.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("prepare() replaces previously prepared action")
    void testPrepareReplacesOldAction() {
        PendingScenarioStarter starter = new PendingScenarioStarter();
        AtomicInteger firstCount = new AtomicInteger(0);
        AtomicInteger secondCount = new AtomicInteger(0);

        starter.prepare(firstCount::incrementAndGet);
        starter.prepare(secondCount::incrementAndGet);

        assertThat(starter.start()).isTrue();
        assertThat(firstCount.get()).isZero();
        assertThat(secondCount.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("cancel() prevents prepared action from running")
    void testCancelPreventsRun() {
        PendingScenarioStarter starter = new PendingScenarioStarter();
        AtomicInteger runs = new AtomicInteger(0);

        starter.prepare(runs::incrementAndGet);
        starter.cancel();

        assertThat(starter.hasPending()).isFalse();
        assertThat(starter.start()).isFalse();
        assertThat(runs.get()).isZero();
    }

    @Test
    @DisplayName("start() when nothing is prepared does nothing safely")
    void testStartWithoutPrepareDoesNothing() {
        PendingScenarioStarter starter = new PendingScenarioStarter();

        assertThat(starter.hasPending()).isFalse();
        assertThat(starter.start()).isFalse();
    }

    @Test
    @DisplayName("start() clears hasPending() before executing Runnable")
    void testStartClearsHasPendingBeforeRunningAction() {
        PendingScenarioStarter starter = new PendingScenarioStarter();
        AtomicInteger pendingDuringRun = new AtomicInteger(-1);

        starter.prepare(() -> pendingDuringRun.set(starter.hasPending() ? 1 : 0));
        assertThat(starter.start()).isTrue();
        assertThat(pendingDuringRun.get()).isZero();
        assertThat(starter.hasPending()).isFalse();
    }

    @Test
    @DisplayName("shouldSkipPhysicsTick returns true when paused or pending scenario exists")
    void testShouldSkipPhysicsTickCombinations() {
        assertThat(AgvFleetSimulatorApp.shouldSkipPhysicsTick(false, false)).isFalse();
        assertThat(AgvFleetSimulatorApp.shouldSkipPhysicsTick(true, false)).isTrue();
        assertThat(AgvFleetSimulatorApp.shouldSkipPhysicsTick(false, true)).isTrue();
        assertThat(AgvFleetSimulatorApp.shouldSkipPhysicsTick(true, true)).isTrue();
    }
}
