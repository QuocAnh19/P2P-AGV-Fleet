package com.agv.fleet.ui.scenario;

import com.agv.fleet.core.AgvNode;
import com.agv.fleet.core.agent.AgentState;
import com.agv.fleet.core.agent.AgvRobot;
import com.agv.fleet.core.agent.Task;
import com.agv.fleet.core.map.GridMap;
import com.agv.fleet.core.map.GridPoint;
import com.agv.fleet.core.navigation.DynamicAStarPathfinder;
import com.agv.fleet.ui.metrics.FleetMetricsCollector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class S3EvaluationAndReallocationTest {

    private final List<AgvNode> nodes = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (AgvNode node : nodes) {
            try {
                node.stop();
            } catch (Exception ignored) {
            }
        }
        nodes.clear();
    }

    @Test
    @DisplayName("Proof: CnpEngine automatically re-announces task when contractor crashes, and backup AGV 3 receives it")
    void testCnpEngineAutoReannouncesTaskOnContractorCrashWithoutManualReannounce() throws Exception {
        int multicastPort = ThreadLocalRandom.current().nextInt(21000, 30000);
        GridMap map = GridMap.createDefaultWarehouseMap();
        DynamicAStarPathfinder pathfinder = new DynamicAStarPathfinder();

        AgvNode n1 = AgvNode.builder()
                .nodeId(1L).host("127.0.0.1").tcpPort(0).multicastPort(multicastPort)
                .discoveryIntervalMs(150).heartbeatIntervalMs(200).heartbeatTimeoutMs(1000)
                .auctionTimeoutMs(300).initialBattery(100.0).initialPosition(2, 2).build();
        AgvNode n2 = AgvNode.builder()
                .nodeId(2L).host("127.0.0.1").tcpPort(0).multicastPort(multicastPort)
                .discoveryIntervalMs(150).heartbeatIntervalMs(200).heartbeatTimeoutMs(1000)
                .auctionTimeoutMs(300).initialBattery(90.0).initialPosition(7, 2).build();
        AgvNode n3 = AgvNode.builder()
                .nodeId(3L).host("127.0.0.1").tcpPort(0).multicastPort(multicastPort)
                .discoveryIntervalMs(150).heartbeatIntervalMs(200).heartbeatTimeoutMs(1000)
                .auctionTimeoutMs(300).initialBattery(90.0).initialPosition(12, 2).build();

        nodes.add(n1);
        nodes.add(n2);
        nodes.add(n3);

        AgvRobot r1 = new AgvRobot(n1, map, pathfinder, new GridPoint(2, 2));
        AgvRobot r2 = new AgvRobot(n2, map, pathfinder, new GridPoint(7, 2));
        AgvRobot r3 = new AgvRobot(n3, map, pathfinder, new GridPoint(12, 2));

        n1.start();
        n2.start();
        n3.start();

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(n1.getActivePeerCount()).isEqualTo(2);
            assertThat(n2.getActivePeerCount()).isEqualTo(2);
            assertThat(n3.getActivePeerCount()).isEqualTo(2);
        });

        Task task = new Task("TASK-REALLOC-S3", 7, 6, 17, 6);
        n1.announceTask(task);

        await().atMost(3, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(r2.getCurrentTask()).isNotNull();
            assertThat(r2.getCurrentTask().getTaskId()).isEqualTo("TASK-REALLOC-S3");
        });

        r2.crash();

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(r3.getCurrentTask()).isNotNull();
            assertThat(r3.getCurrentTask().getTaskId()).isEqualTo("TASK-REALLOC-S3");
        });
    }

    @Test
    @DisplayName("Freeze Network: PASS only when monitor AGV 1 drops AGV 2 from active peers, FAIL on timeout")
    void testEvaluateFreezeNetworkRealPeerRemovalAndTimeout() throws Exception {
        int multicastPort = ThreadLocalRandom.current().nextInt(21000, 30000);
        GridMap map = GridMap.createDefaultWarehouseMap();
        DynamicAStarPathfinder pathfinder = new DynamicAStarPathfinder();

        AgvNode n1 = AgvNode.builder()
                .nodeId(1L).host("127.0.0.1").tcpPort(0).multicastPort(multicastPort)
                .discoveryIntervalMs(150).heartbeatIntervalMs(200).heartbeatTimeoutMs(900)
                .initialPosition(2, 2).build();
        AgvNode n2 = AgvNode.builder()
                .nodeId(2L).host("127.0.0.1").tcpPort(0).multicastPort(multicastPort)
                .discoveryIntervalMs(150).heartbeatIntervalMs(200).heartbeatTimeoutMs(900)
                .initialPosition(7, 2).build();
        nodes.add(n1);
        nodes.add(n2);

        AgvRobot r1 = new AgvRobot(n1, map, pathfinder, new GridPoint(2, 2));
        AgvRobot r2 = new AgvRobot(n2, map, pathfinder, new GridPoint(7, 2));
        n1.start();
        n2.start();

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(n1.getActivePeerCount()).isEqualTo(1);
            assertThat(n2.getActivePeerCount()).isEqualTo(1);
        });

        UiScenarioController controller = new UiScenarioController(new FleetMetricsCollector());
        controller.startS3Scenario("Freeze Network");
        controller.notifyStep(2, 2, "Step 2");

        long freezeStartMs = System.currentTimeMillis();
        // Before freezing, AGV 2 is still in AGV 1's peer list -> must NOT pass
        assertThat(controller.evaluateFreezeNetwork(List.of(r1, r2), 1L, 2L, freezeStartMs)).isEmpty();
        assertThat(controller.isRunning()).isTrue();

        // Freeze AGV 2 -> AGV 1 detects heartbeat timeout and drops AGV 2 -> must PASS
        n2.freezeNetwork();
        await().atMost(4, TimeUnit.SECONDS).untilAsserted(() -> {
            Optional<UiScenarioResult> res = controller.evaluateFreezeNetwork(List.of(r1, r2), 1L, 2L, freezeStartMs);
            assertThat(res).isPresent();
            assertThat(res.get().passed()).isTrue();
            assertThat(n1.getActivePeerCount()).isEqualTo(0);
        });

        // Timeout check when peer is NOT dropped
        UiScenarioController timeoutController = new UiScenarioController(new FleetMetricsCollector());
        timeoutController.startS3Scenario("Freeze Network");
        timeoutController.notifyStep(2, 2, "Step 2");
        timeoutController.setScenarioStartTimeMsForTest(System.currentTimeMillis() - UiScenarioController.SCENARIO_TIMEOUT_MS - 100);
        Optional<UiScenarioResult> failRes = timeoutController.evaluateFreezeNetwork(List.of(r1), 1L, 2L, freezeStartMs);
        assertThat(failRes).isPresent();
        assertThat(failRes.get().passed()).isFalse();
    }

    @Test
    @DisplayName("Hard Crash: PASS only when AGV 3 receives exact expected task, FAIL on timeout")
    void testEvaluateHardCrashChecksExactTaskAndTimeout() {
        GridMap map = GridMap.createDefaultWarehouseMap();
        DynamicAStarPathfinder pathfinder = new DynamicAStarPathfinder();
        AgvNode n3 = AgvNode.builder().nodeId(3L).initialPosition(12, 2).build();
        AgvRobot r3 = new AgvRobot(n3, map, pathfinder, new GridPoint(12, 2));

        UiScenarioController controller = new UiScenarioController(new FleetMetricsCollector());
        controller.startS3Scenario("Hard Crash");
        controller.notifyStep(2, 2, "Step 2");
        long crashTs = System.currentTimeMillis();

        // No task -> must NOT pass even if state is MOVING
        n3.setAgentState(AgentState.MOVING);
        assertThat(controller.evaluateHardCrash(List.of(r3), 3L, "TASK-REALLOC-S3", crashTs)).isEmpty();

        // Different task -> must NOT pass
        n3.getCnpEngine().onTaskAwardReceived(createAwardMsg(1L, "OTHER-TASK", 3L));
        assertThat(controller.evaluateHardCrash(List.of(r3), 3L, "TASK-REALLOC-S3", crashTs)).isEmpty();

        // Timeout -> FAIL
        UiScenarioController timeoutCtrl = new UiScenarioController(new FleetMetricsCollector());
        timeoutCtrl.startS3Scenario("Hard Crash");
        timeoutCtrl.notifyStep(2, 2, "Step 2");
        timeoutCtrl.setScenarioStartTimeMsForTest(System.currentTimeMillis() - UiScenarioController.SCENARIO_TIMEOUT_MS - 100);
        Optional<UiScenarioResult> failRes = timeoutCtrl.evaluateHardCrash(List.of(r3), 3L, "TASK-REALLOC-S3", crashTs);
        assertThat(failRes).isPresent();
        assertThat(failRes.get().passed()).isFalse();
    }

    @Test
    @DisplayName("S1: PASS when all robots idle and free of mutex, FAIL on timeout when stuck")
    void testEvaluateS1PassAndTimeoutFail() {
        GridMap map = GridMap.createDefaultWarehouseMap();
        DynamicAStarPathfinder pathfinder = new DynamicAStarPathfinder();
        AgvNode n1 = AgvNode.builder().nodeId(1L).initialPosition(2, 2).build();
        AgvRobot r1 = new AgvRobot(n1, map, pathfinder, new GridPoint(2, 2));

        UiScenarioController controller = new UiScenarioController(new FleetMetricsCollector());
        controller.startS1Scenario(2);
        controller.updateS1Step2();

        // Stuck in WAITING_MUTEX past timeout -> FAIL
        n1.setAgentState(AgentState.WAITING_MUTEX);
        controller.setScenarioStartTimeMsForTest(System.currentTimeMillis() - UiScenarioController.SCENARIO_TIMEOUT_MS - 100);
        Optional<UiScenarioResult> failRes = controller.evaluateS1(List.of(r1));
        assertThat(failRes).isPresent();
        assertThat(failRes.get().passed()).isFalse();
        assertThat(failRes.get().summary()).contains("WAITING_MUTEX");

        // All IDLE and no mutex before timeout -> PASS
        UiScenarioController passCtrl = new UiScenarioController(new FleetMetricsCollector());
        passCtrl.startS1Scenario(2);
        passCtrl.updateS1Step2();
        n1.setAgentState(AgentState.IDLE);
        Optional<UiScenarioResult> passRes = passCtrl.evaluateS1(List.of(r1));
        assertThat(passRes).isPresent();
        assertThat(passRes.get().passed()).isTrue();
    }

    private static com.agv.fleet.common.protocol.AgvMessage createAwardMsg(long senderId, String taskId, long winnerId) {
        var payload = new com.agv.fleet.common.protocol.payload.TaskAwardPayload(taskId, winnerId);
        return com.agv.fleet.common.protocol.AgvMessage.create(
                com.agv.fleet.common.protocol.Opcode.TASK_AWARD, 1L, 1L, senderId, payload.toBytes());
    }
}
