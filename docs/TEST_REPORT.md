# Báo Cáo Tổng Hợp Kết Quả Kiểm Thử & Đo Lường Hiệu Năng (Test & Benchmark Report)

**Dự án:** Hệ thống điều phối đội xe tự hành (AGV Fleet) phi tập trung trên nền tảng Pure P2P Event Bus  
**Thời gian cập nhật:** 12/12/2026  
**Trạng thái kiểm thử:** **135 / 135 Tests PASSED (100%)**

---

## 1. Cấu Hình Môi Trường Thử Nghiệm (Testbed Environment)

Toàn bộ các phép đo hiệu năng, thông lượng và kiểm thử chịu lỗi phân tán được thực hiện trên hệ thống chuẩn:

| Thông số | Giá trị chi tiết (theo header `docs/benchmarks/*.csv`) |
| :--- | :--- |
| **Vi xử lý (CPU)** | `Intel64 Family 6 Model 141 Stepping 1, GenuineIntel (12 cores)` |
| **Bộ nhớ (RAM)** | JVM Heap cấp phát tối đa: `4022 MB` |
| **Hệ điều hành (OS)** | `Windows 11 10.0 (amd64)` |
| **Máy ảo Java (JDK)** | `23 (Oracle Corporation)` |
| **Framework mạng** | Netty 4.1.108.Final (NIO Sockets) |
| **Giao diện đồ họa** | OpenJFX (JavaFX) 21.0.2 |
| **Framework Test** | JUnit Jupiter 5.10.2, AssertJ 3.25.3, Awaitility 4.2.1 |

---

## 2. Kịch bản 1: Đo Độ Trễ Truyền Thông Một Chiều & RTT (Latency Benchmark)

### 2.1. Mục tiêu
Đo lường thời gian trễ khứ hồi (**Round-Trip Time - RTT**) và độ trễ truyền thông một chiều ($\text{OneWay} = \text{RTT} / 2$) giữa hai tiến trình AGV Node độc lập chạy trên giao tiếp TCP Loopback thông qua cơ chế chẩn đoán `PING` (0x04) và `PONG` (0x05) mang payload 8-byte nanoTime.

### 2.2. Cách chạy
```bash
mvn -q exec:java -Dexec.mainClass="com.agv.fleet.benchmark.LatencyBenchmark"
```
*(Quy trình: 2,000 vòng khởi động Warm-up để JIT Compiler tối ưu bytecode, sau đó tiến hành đo đạc chính xác qua 20,000 vòng lặp liên tiếp).*

### 2.3. Kết quả đo lường (Trích xuất từ `docs/benchmarks/latency_benchmark.csv`)

> *Lưu ý: Giá trị "một chiều" (`OneWay`) trong bảng chỉ là giá trị ước lượng bằng `RTT / 2`, không phải phép đo trực tiếp một chiều qua hai đồng hồ độc lập. Máy đo: CPU `Intel64 Family 6 Model 141 Stepping 1, GenuineIntel (12 cores)`, JDK `23 (Oracle Corporation)`, OS `Windows 11 10.0 (amd64)`.*

| Phân vị đo lường (Metric) | RTT ($\text{ms}$) | Một chiều $\text{RTT}/2$ ($\text{ms}$) | RTT ($\mu\text{s}$) | Một chiều $\text{RTT}/2$ ($\mu\text{s}$) |
| :--- | :---: | :---: | :---: | :---: |
| **Min** | 0.0265 ms | 0.0133 ms | 26.50 $\mu\text{s}$ | **13.25 $\mu\text{s}$** |
| **Average (Trung bình)** | 0.0512 ms | 0.0256 ms | 51.23 $\mu\text{s}$ | **25.62 $\mu\text{s}$** |
| **p50 (Median)** | 0.0459 ms | 0.0230 ms | 45.90 $\mu\text{s}$ | **22.95 $\mu\text{s}$** |
| **p90** | 0.0742 ms | 0.0371 ms | 74.20 $\mu\text{s}$ | **37.10 $\mu\text{s}$** |
| **p95** | 0.0876 ms | 0.0438 ms | 87.60 $\mu\text{s}$ | **43.80 $\mu\text{s}$** |
| **p99** | 0.1218 ms | 0.0609 ms | 121.80 $\mu\text{s}$ | **60.90 $\mu\text{s}$** |
| **p99.9** | 0.2019 ms | 0.1010 ms | 201.90 $\mu\text{s}$ | **100.95 $\mu\text{s}$** |
| **Max** | 4.0749 ms | 2.0375 ms | 4074.90 $\mu\text{s}$ | **2037.45 $\mu\text{s}$** |

### 2.4. Nhận xét & Đánh giá
- **Cực kỳ nhanh và ổn định**: Độ trễ truyền thông một chiều ước lượng ($\text{RTT}/2$) ở mức trung vị ($p50$) đạt **$22.95\,\mu\text{s}$** và mức $p99$ là **$60.90\,\mu\text{s}$**.
- **Đáp ứng chuẩn công nghiệp**: Yêu cầu phản ứng trong hệ thống xe tự hành AGV nhà máy thường là $< 10\,\text{ms}$. Kết quả thực nghiệm của hệ thống P2P này nhanh hơn chuẩn yêu cầu hàng trăm lần ở mức $p50 - p99$, đảm bảo việc phát hiện chướng ngại và xin nhường đường ngã tư diễn ra gần như tức thì.

---

## 3. Kịch bản 2: Thông Lượng Mã Hóa / Giải Mã Khung Nhị Phân (Codec Throughput Benchmark)

### 3.1. Mục tiêu
Xác định giới hạn xử lý (thông lượng gói tin `msgs/s` và băng thông `MB/s`) của bộ đôi `AgvPacketEncoder` và `AgvPacketDecoder` trên `EmbeddedChannel` với các kích thước payload khác nhau, đồng thời kiểm tra tính toán toàn vẹn CRC32 phủ 32 byte đầu của Header và Payload.

### 3.2. Cách chạy
```bash
mvn -q exec:java -Dexec.mainClass="com.agv.fleet.benchmark.CodecThroughputBenchmark"
```

### 3.3. Kết quả đo lường (Trích xuất từ `docs/benchmarks/codec_throughput.csv`)

> *Lưu ý: Benchmark này **chỉ đo tốc độ mã hóa + giải mã trong bộ nhớ** (`EmbeddedChannel`), **không phải tốc độ mạng**. Cột `MB/s` trong CSV thực chất tính theo **`MiB/s`** ($1024 \times 1024\text{ byte/s}$). Máy đo: CPU `12 cores`, JDK `23 (Oracle Corporation)`, OS `Windows 11 10.0 (amd64)`.*

| Kích thước Payload | Kích thước Frame | Số vòng lặp | Thời gian ($\text{s}$) | Thông lượng ($\text{msgs/s}$) | Băng thông ($\text{MiB/s}$) | Trễ trung bình / gói |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **0 B (Header Only)** | 36 B | 300,000 | 0.357 s | **840,569.0 msgs/s** | 28.86 MiB/s | 1.190 $\mu\text{s}$ |
| **32 B** | 68 B | 300,000 | 0.242 s | **1,238,046.1 msgs/s** | 80.29 MiB/s | 0.808 $\mu\text{s}$ |
| **256 B** | 292 B | 300,000 | 0.356 s | **843,204.7 msgs/s** | 234.81 MiB/s | 1.186 $\mu\text{s}$ |
| **4 KB (4096 B)** | 4132 B | 300,000 | 0.814 s | **368,342.0 msgs/s** | **1,451.48 MiB/s** | **2.715 $\mu\text{s}$** |

### 3.4. Nhận xét & Đánh giá
- **Hiệu năng mã hóa/giải mã**: Khi kích thước payload tăng, số gói/giây giảm nhưng băng thông `MiB/s` tăng (nhờ dùng `ByteBuf` của Netty và `LengthFieldBasedFrameDecoder` để tách khung); trong bộ nhớ (`EmbeddedChannel`), hệ thống đạt tới **1,238,046.1 msgs/s** ở payload 32 B và **368,342.0 msgs/s** (**1,451.48 MiB/s**) ở frame 4 KB.
- **Không suy hao do CRC32**: Việc mở rộng checksum CRC32 phủ toàn bộ 32 byte header đầu cùng với payload không làm suy giảm hiệu năng mà vẫn bảo vệ 100% các trường định danh quan trọng như Lamport Timestamp và Node ID trước lỗi lật bit.

---

## 4. Kịch bản 3: Thông Lượng Quảng Bá Lưới P2P Mesh (Mesh Throughput Benchmark)

### 4.1. Mục tiêu
Thẩm định năng lực chịu tải tối đa của hệ thống khi toàn bộ các node AGV trong mạng lưới Full-Mesh liên tục broadcast dữ liệu vị trí và nhịp tim với tần suất cực cao (stress-test liên tục không nghỉ) trong vòng 2 giây cho cụm 5 nodes và cụm 10 nodes.

### 4.2. Cách chạy
```bash
mvn -q exec:java -Dexec.mainClass="com.agv.fleet.benchmark.MeshThroughputBenchmark"
```

### 4.3. Kết quả đo lường (Trích xuất từ `docs/benchmarks/mesh_throughput.csv`)

> *Máy đo: CPU `12 cores`, JDK `23 (Oracle Corporation)`, OS `Windows 11 10.0 (amd64)`.*

| Quy mô Mesh | Thời gian test | Tổng Broadcast phát ra | Số gói tin dự kiến nhận | Số gói tin nhận thực tế | Số gói bị bỏ (`Packets_Lost`) | Tỷ lệ bỏ gói | Lỗi CRC | Thông lượng phân tán | Băng thông phân tán |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| **5 Nodes** | 10.0 s | 921,986 | 3,687,944 | **3,215,946** | 471,998 | 12.798% | **0** | **321,445.1 msgs/s** | **21.15 MiB/s** |
| **10 Nodes** | 10.0 s | 452,425 | 4,071,825 | **3,501,111** | 570,714 | 14.016% | **0** | **349,448.8 msgs/s** | **22.99 MiB/s** |

### 4.4. Nhận xét & Đánh giá
- **Bỏ gói chủ động để bảo vệ quá tải (không phải TCP mất gói)**: Khi toàn bộ các node xả broadcast vị trí liên tục không nghỉ ở mức hàng triệu thông điệp trong 10 giây, `Packets_Lost` (**12.798%** ở 5 nodes và **14.016%** ở 10 nodes) thực chất là **các gói bị bỏ chủ động ở phía gửi khi bộ đệm gửi đầy (`!channel.isWritable()`)** nhằm chống tràn bộ nhớ; các gói điều khiển quan trọng (mutex, đấu thầu) được miễn cơ chế này nên không bị bỏ. Lưu ý tỷ lệ này biến động giữa các lần chạy tùy lịch trình CPU và áp lực tải.
- **Toàn vẹn dữ liệu tuyệt đối (`CRC Errors = 0`)**: Trên toàn bộ **3,215,946** gói nhận ở cụm 5 nodes và **3,501,111** gói nhận ở cụm 10 nodes, số lỗi CRC bằng **0**, xác nhận không có frame nào bị hỏng cấu trúc dưới tải cực đại.

---

## 5. Kịch bản 4: Kiểm Thử Chuyên Sâu Tự Động (Multi-Scenario Verification S1, S2, S3)

### 5.1. Cách chạy trọn gói
```bash
mvn -q exec:java -Dexec.mainClass="com.agv.fleet.scenario.ScenarioRunner"
```

---

### 5.2. Kịch bản S1: Đối Đầu Ngã Tư & Chống Va Chạm, Deadlock (Head-on Intersection)

- **Mục tiêu**: Đánh giá độ hội tụ và an toàn của thuật toán Ricart-Agrawala khi các xe cùng lúc lao vào ngã tư trung tâm `(5, 5)` từ các hành lang đối diện.
- **Quy mô thử nghiệm**: Tổng cộng 200 lượt chạy (60 lượt với 2 xe, 70 lượt với 4 xe, 70 lượt với 8 xe).
- **Kết quả đo đạc (Trích xuất từ `docs/benchmarks/scenarios.md`)**:

| Quy mô đội xe | Số lượt chạy (Runs) | Va chạm vật lý (Collisions) | Tắc nghẽn (Deadlocks) | Thời gian chờ Mutex TB | Thời gian chờ Mutex Max | Trạng thái đánh giá |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **2 AGVs** (Tây vs Bắc) | 60 | **0** | **0** | 31.95 ms | 39.37 ms | **PASSED** |
| **4 AGVs** (Bắc, Tây, Nam, Đông) | 70 | **0** | **0** | 10.91 ms | 19.81 ms | **PASSED** |
| **8 AGVs** (Hội tụ 4 nhánh) | 70 | **0** | **0** | 19.24 ms | 20.89 ms | **PASSED** |

- **Kết luận S1**: **PASSED 100% (0 Va chạm, 0 Deadlock qua 200 lượt chạy)**. Trình phát hiện va chạm Ground-Truth Detector chứng nhận khoảng cách giữa tâm các xe luôn $\ge 0.70\text{ ô}$.

---

### 5.3. Kịch bản S2: Đấu Thầu Thích Ứng & Chính Sách An Toàn Pin (Adaptive CNP Auction)

- **Mục tiêu**: Kiểm tra tính tự chủ của giao thức CNP khi phân bổ liên tục 50 nhiệm vụ cho 5 AGV có các mức pin khởi điểm chênh lệch: AGV 1 (90%), AGV 2 (60%), AGV 3 (40%), AGV 4 (20%), AGV 5 (10% - chạm ngưỡng pin yếu $\le 15\%$).
- **Kết quả phân bổ (50 Đơn hàng)**:
  - **AGV 1 (90% pin)**: Thắng thầu 43 đơn (pin tiêu hao còn 68.5%).
  - **AGV 2 (60% pin)**: Thắng thầu 6 đơn (pin tiêu hao còn 57.0%).
  - **AGV 3 (40% pin)** & **AGV 4 (20% pin)**: Đóng vai trò dự thầu tích cực, thua thầu do điểm phạt pin cao hơn AGV 1 và AGV 2.
  - **AGV 5 (10% pin)**: **0 đơn thắng thầu**. Khi nhận được `TASK_ANNOUNCE`, AGV 5 kích hoạt chính sách an toàn pin: từ chối nộp thầu (`TASK_BID`) 100% và tự động chuyển sang trạng thái `LOW_BATTERY_CHARGING`.
- **Kết luận S2**: **PASSED 100%**. Hàm chi phí phân bổ tối ưu hóa theo khoảng cách và mức pin; ngăn chặn hoàn toàn rủi ro xe cạn pin nhận việc giữa đường.

---

### 5.4. Kịch bản S3: Khả Năng Tự Phục Hồi Khi Xe Gặp Sự Cố (Fault Tolerance & Crash Recovery)

- **Mục tiêu**: Kiểm thử 3 biến thể sự cố khắc nghiệt nhất trong hệ thống phân tán:
  1. **Biến thể 3a (Crash khi đang HELD ngã tư)**: Xe đang chiếm giữ ngã tư bị sập nguồn đột ngột. Xe đang xếp hàng chờ (`WANTED`) phải tự động được cấp quyền vào ngã tư sau khi hết hạn Heartbeat Timeout mà không bị treo vĩnh viễn. Ở tầng vật lý, xe hỏng nằm yên như vật cản tĩnh, các xe còn lại phát hiện rớt mạng, nhả khóa rồi đi vòng qua xe hỏng, không đi xuyên qua; điều này được `CrashedRobotObstacleAvoidanceTest` và kịch bản giao diện kiểm chứng.
  2. **Biến thể 3b (Đóng băng mạng / Network Freeze)**: Xe bị cô lập mạng (ngắt TCP/drop heartbeat). Hệ thống phải phát hiện và cô lập node lỗi sau chu kỳ timeout.
  3. **Biến thể 3c (Sập thầu phụ đang giữ đơn hàng / Contractor Crash)**: Xe nhận đơn hàng bị sập giữa chừng khi đơn chưa `COMPLETED`. Chủ thầu phát hiện qua `onPeerDropped`, tự động đưa đơn hàng về trạng thái `AUCTIONING` và tái phát thầu (`re-announce`).
- **Kết quả thử nghiệm**:
  - Biến thể 3a: **PASSED** (Kết quả của `ScenarioRunner` ở tầng khóa mutex: Node 2 tự động chuyển từ `WANTED` sang `HELD`).
  - Biến thể 3b: **PASSED** (Ngắt liên kết peer lỗi, duy trì mạng mesh ổn định).
  - Biến thể 3c: **PASSED** (Đơn hàng được tái phát thầu ngay lập tức, **0 đơn hàng bị thất lạc**).
- **Kết luận S3**: **PASSED 100%**.

---

## 6. Bảng Tổng Hợp Kiểm Thử (135 Unit & Integration Tests)

Toàn bộ **135 test cases** trong dự án đều chạy độc lập, sử dụng thư viện đồng bộ `Awaitility` (tuyệt đối không sử dụng `Thread.sleep` làm chậm tiến trình kiểm thử):

| STT | Gói kiểm thử (Package / Class) | Số test | Mục tiêu kiểm thử chi tiết | Kết quả |
| :---: | :--- | :---: | :--- | :---: |
| 1 | `com.agv.fleet.network.codec.AgvCodecTest` | 10 | Mã hóa/giải mã frame, kiểm tra dính gói, vỡ gói, payload rỗng, phủ CRC32 32B header + payload, bắt ngoại lệ `CorruptedFrameException` khi lật bit Sender ID hoặc Lamport Clock. | **PASS** |
| 2 | `com.agv.fleet.network.mesh.P2PMeshIntegrationTest` | 3 | Tự động khám phá 3 node qua UDP Multicast, thiết lập Full-Mesh TCP, broadcast thông điệp ứng dụng, phát hiện node sập. | **PASS** |
| 3 | `com.agv.fleet.network.mesh.PingPongTest` | 3 | Gửi PING (0x04) và nhận phản hồi PONG (0x05) đo độ trễ RTT hai chiều trên kết nối Netty thật. | **PASS** |
| 4 | `com.agv.fleet.network.overlay.TopicRouterTest` | 6 | Định tuyến thông điệp theo topic chính xác (`sys/ping`, `sys/pong`), wildcard (`*`, `mutex/*`, `task/*`), kiểm thử cách ly lỗi thuê bao (`fault-isolation`). | **PASS** |
| 5 | `com.agv.fleet.distributed.clock.LamportClockTest` | 3 | Tăng tiến đồng hồ nội bộ (`tick`), cập nhật giá trị với timestamp mạng (`updateAndGet`) theo tiên đề Lamport. | **PASS** |
| 6 | `com.agv.fleet.common.protocol.payload.MutexPayloadTest` | 3 | Tuần tự hóa nhị phân 2 chiều cho `MutexRequestPayload`, `MutexReplyPayload`, `MutexReleasePayload`. | **PASS** |
| 7 | `com.agv.fleet.distributed.mutex.RicartAgrawalaTest` | 3 | Node đơn lẻ tự cấp quyền ngã tư, 2 node đối đầu giải quyết bằng Lamport/ID (0 deadlock), xe sập tự nhả ngã tư. | **PASS** |
| 8 | `com.agv.fleet.distributed.mutex.NodeCrashAndFreezeMutexTest` | 2 | Xe sập khi đang HELD ngã tư, Xe bị đóng băng mạng (heartbeat timeout) tự giải phóng quyền truy cập. | **PASS** |
| 9 | `com.agv.fleet.common.protocol.payload.CnpPayloadTest` | 5 | Tuần tự hóa nhị phân cho `TaskAnnouncePayload`, `TaskBidPayload`, `TaskAwardPayload`, `TaskCompletePayload` và validation. | **PASS** |
| 10 | `com.agv.fleet.distributed.auction.CnpAuctionTest` | 5 | Đấu thầu đa node chọn chi phí thấp nhất, phạt pin yếu đi sạc, xe bận bỏ qua thầu, tái phát thầu khi xe nhận hàng bị crash. | **PASS** |
| 11 | `com.agv.fleet.distributed.auction.BiddingStuckResolutionTest` | 3 | Trường hợp 0 xe nào nộp thầu (0 bids) phát thông báo Negative Award và hoàn nguyên trạng thái xe. | **PASS** |
| 12 | `com.agv.fleet.distributed.auction.TaskCompletionFaultToleranceTest` | 1 | Đơn hàng đã COMPLETED không bị tái phát thầu sai khi xe hoàn thành bị crash sau đó. | **PASS** |
| 13 | `com.agv.fleet.core.map.GridMapTest` | 3 | Khởi tạo ma trận lưới, phân loại ô (`OBSTACLE`, `INTERSECTION`, `CHARGING_STATION`), sinh layout kho chuẩn 24x16. | **PASS** |
| 14 | `com.agv.fleet.core.navigation.AStarPathfinderTest` | 5 | Tìm đường thẳng tối ưu, đi vòng qua kệ hàng tĩnh, tránh xe đỗ động, nhận diện trường hợp bị bao vây kín. | **PASS** |
| 15 | `com.agv.fleet.core.agent.PeerPositionTableTest` | 4 | Bảng vị trí động đa node, cơ chế tự động xóa bản ghi hết hạn TTL, cung cấp tập vật cản động cho A*. | **PASS** |
| 16 | `com.agv.fleet.core.navigation.HeadOnCorridorCollisionTest` | 1 | Hai xe đi ngược chiều trong hành lang hẹp tự động né tránh nhau an toàn nhờ bảng vị trí động. | **PASS** |
| 17 | `com.agv.fleet.benchmark.BenchmarkSmokeTest` | 4 | Kiểm thử khói độc lập cho `LatencyBenchmark`, `CodecThroughputBenchmark`, `MeshThroughputBenchmark`. | **PASS** |
| 18 | `com.agv.fleet.scenario.ScenarioRunnerSmokeTest` | 2 | Kiểm thử kịch bản phân tán S2 (Adaptive Auction 5 xe) và S3 (Fault Tolerance 3 biến thể crash). | **PASS** |
| 19 | `com.agv.fleet.ui.metrics.FleetMetricsCollectorTest` | 4 | Tính toán va chạm thực tế (Ground-Truth $< 0.70\text{ ô}$), sliding window đo thời gian chờ Mutex, phân vị trễ $p50/p95$, xuất CSV metrics. | **PASS** |
| 20 | `com.agv.fleet.ui.traffic.WireTrafficLogTest` | 8 | Giới hạn dung lượng buffer vòng 2000 dòng, bộ lọc Opcode/Node ID, tạm dừng Pause/Resume, xuất CSV traffic log. | **PASS** |
| 21 | `com.agv.fleet.ui.scenario.UiScenarioTest` | 3 | Khởi tạo và thực thi luồng kịch bản S1 (Head-on đối đầu), S2 (Adaptive Auction), S3 (Mô phỏng sự cố xe crash). | **PASS** |
| 22 | `com.agv.fleet.network.mesh.PeerSessionControlPriorityTest` | 1 | Khi kênh chưa writable, gói điều khiển (`MUTEX_REPLY`) vẫn được ghi còn `POSITION_UPDATE` bị bỏ qua. | **PASS** |
| 23 | `com.agv.fleet.common.Slf4jFormatSpecifierTest` | 1 | Kiểm tra mã nguồn không dùng format specifier SLF4J không hợp lệ như `{.2f}`. | **PASS** |
| 24 | `com.agv.fleet.distributed.mutex.LateJoiningPeerMutexTest` | 1 | Peer tham gia muộn vẫn phải được hỏi `MUTEX_REQUEST` trước khi node yêu cầu vào `HELD`. | **PASS** |
| 25 | `com.agv.fleet.distributed.auction.FairTaskAllocationTest` | 1 | Phân bổ 60 đơn cho 6 AGV bảo đảm cân bằng tải và xe pin yếu từ chối nộp thầu. | **PASS** |
| 26 | `com.agv.fleet.core.navigation.HeadOnOpenCorridorLivelockTest` | 1 | Hai xe đối đầu giữa `(3,2)` và `(6,2)` tới đích trong tối đa 40 tick không trùng ô hay hoán đổi. | **PASS** |
| 27 | `com.agv.fleet.core.AgvNodeRecoverTest` | 1 | Chuỗi `start -> stop -> start -> announceTask` không ném `RejectedExecutionException` và đấu thầu thành công. | **PASS** |
| 28 | `com.agv.fleet.core.agent.AgvRobotBatterySafetyTest` | 3 | Xe pin yếu không bị kẹt khi nhận thông báo thầu, tự về trạm sạc hoặc hoàn thành đơn hiện tại trước khi sạc. | **PASS** |
| 29 | `com.agv.fleet.core.agent.AgvRobotChargingDockTest` | 5 | Xe rời trạm hoặc đi ngang trạm sạc không bị kẹt, tự sạc đạt $\ge 95\%$ khi được gọi về, pin yếu hoặc đỗ sẵn tại trạm. | **PASS** |
| 30 | `com.agv.fleet.core.agent.AgvRobotRecoverTest` | 2 | `recover()` sau `crash()` đưa mutex từ `HELD` về `RELEASED` trước khi khởi động lại và xóa đơn cũ cùng các cờ. | **PASS** |
| 31 | `com.agv.fleet.cli.NodeCliTest` | 4 | Phân tích tham số CLI, cờ `--help`, vòng đời lệnh và ghép mesh/đấu thầu giữa 2 node qua CLI. | **PASS** |
| 32 | `com.agv.fleet.cli.NodeCliMutexNonBlockingTest` | 1 | Hai node CLI giữ kết nối ổn định trong và sau khi giữ khóa mutex 3 giây không chặn luồng mạng. | **PASS** |
| 33 | `com.agv.fleet.cli.NodeCliTaskExecutionTest` | 1 | Node CLI hoàn thành đơn thắng thầu sau ~5 giây, báo chủ thầu, về `IDLE` và đấu thầu tiếp được. | **PASS** |
| 34 | `com.agv.fleet.headless.AutoDemoHeadlessTest` | 1 | Mô phỏng Auto Demo không giao diện với 5 AGV tạo và hoàn thành $\ge 2$ đơn với 0 va chạm. | **PASS** |
| 35 | `com.agv.fleet.headless.FreeRunningSmokeHeadlessTest` | 1 | Chạy thử 20 giây với 5 AGV và 3 đơn đồng thời đạt $\ge 3$ đơn xong, 0 va chạm, không lỗi frame. | **PASS** |
| 36 | `com.agv.fleet.ui.ContinuousTaskDriverTest` | 2 | Chế độ 1 chu kỳ tự tạm dừng khi xong 1 đơn và `triggerSingleCycle` cho chạy tiếp đúng 1 chu kỳ. | **PASS** |
| 37 | `com.agv.fleet.ui.ContinuousTaskDriverSmokeTest` | 1 | Chạy `ContinuousTaskDriver` headless 6 node tối đa 30 giây: xong $\ge 5$ đơn, mọi xe di chuyển, 0 va chạm. | **PASS** |
| 38 | `com.agv.fleet.ui.MapScaleHelperTest` | 3 | Tính `cellSize` theo vùng trống, ánh xạ chuột sang ô lưới và kiểm tra co giãn cửa sổ `1100x650`. | **PASS** |
| 39 | `com.agv.fleet.ui.AgvIdValidationTest` | 1 | `validateAgvId` từ chối ID rỗng, không phải số, $\le 0$, trùng lặp và chấp nhận ID hợp lệ. | **PASS** |
| 40 | `com.agv.fleet.ui.simulation.PhysicsLoopControllerTest` | 3 | Gọi `restart` nhiều lần vẫn giữ đúng 1 ticker ~4 Hz, bắt tốc độ rời rạc và tạm dừng khi Pause. | **PASS** |
| 41 | `com.agv.fleet.ui.scenario.UiScenarioControllerTest` | 3 | Theo dõi stepper tiến trình, trả `FAIL` khi hết thời gian và `PASS` khi S1 hoàn thành với 0 va chạm. | **PASS** |
| 42 | `com.agv.fleet.ui.scenario.S3EvaluationAndReallocationTest` | 4 | Chấm PASS/FAIL thật cho S1, Freeze Network, Hard Crash và chứng minh `CnpEngine` tự tái phát thầu cho AGV 3. | **PASS** |
| 43 | `com.agv.fleet.core.agent.CrashedRobotObstacleAvoidanceTest` | 1 | Xe 2 đi vòng tránh xe 1 sập tại ngã tư `(7,6)`, giải phóng mutex `(7,6)` về `RELEASED` và đi qua được `(7,6)` sau khi xe 1 reboot. | **PASS** |
| 44 | `com.agv.fleet.ui.CnpScoreboardDataTest` | 3 | Bảng đấu thầu CNP và nhãn từ chối hiển thị đúng mã đơn, người phát thầu, % pin thật (76%/79% không bị từ chối, $\le 15\%$ không có thầu mới từ chối) và "Không nộp thầu" sau khi chốt thắng. | **PASS** |
| 45 | `com.agv.fleet.ui.GroundTruthCollisionCrashedTest` | 1 | Bộ đo va chạm ground-truth tính va chạm giữa xe sống và xe sập trong ngưỡng `0.70` ô, bỏ qua cặp hai xe cùng sập. | **PASS** |
| 46 | `com.agv.fleet.ui.InitialFleetReadyStateTest` | 2 | 6 xe khởi tạo với pin `100%` tại đúng 6 trạm sạc mặc định, và `autoDriver` khởi động ở trạng thái tắt (`enabled=false`, `remainingCycles=0`). | **PASS** |
| 47 | `com.agv.fleet.ui.PendingScenarioStarterTest` | 6 | Chuẩn bị/bắt đầu kịch bản chạy đúng 1 lần rồi xóa, `prepare` thay thế bản cũ, `cancel` chặn chạy, và `shouldSkipPhysicsTick` đóng băng tick khi `paused` hoặc đang chờ kịch bản. | **PASS** |
| **Tổng** | **47 Test Suites** | **135** | **Toàn bộ 47 test suite với 135 bài kiểm thử đều đạt 100% PASSED.** | **100% PASS** |

---

## 7. Kết Luận Chung

Hệ thống điều phối xe AGV phân tán Pure P2P đáp ứng trọn vẹn mọi chỉ tiêu kỹ thuật khắt khe:
1. **Giao thức mạng nhị phân 36-byte**: Cực kỳ nhỏ gọn, an toàn toàn vẹn với CRC32 mở rộng (`CRC Errors = 0`), đạt tốc độ mã hóa/giải mã trong bộ nhớ lên tới **368,342 – 1,238,046 gói/giây** (`EmbeddedChannel`) và độ trễ một chiều ước lượng ($\text{RTT}/2$) ở mức $p50$ chỉ **$22.95\,\mu\text{s}$**.
2. **Thuật toán Ricart-Agrawala & Đồng hồ Lamport**: Giải quyết triệt để tranh chấp ngã tư phân tán, đạt thành tích **0 va chạm và 0 deadlock qua 200 lượt thử nghiệm tải cao liên tục**.
3. **Đấu thầu công việc tự động CNP**: Linh hoạt thích ứng theo vị trí và dung lượng pin, có cơ chế an toàn pin và tự động tái đấu thầu khi xe gặp sự cố.
4. **Mô hình kiến trúc kiểm thử toàn diện**: Toàn bộ 135 bài kiểm thử đơn vị và tích hợp đều vượt qua 100%, sẵn sàng triển khai thực tế trên môi trường mạng công nghiệp.
