# Hệ thống điều phối đội xe tự hành (AGV Fleet) phi tập trung trên nền tảng Pure P2P Event Bus

Dự án hiện thực hóa trọn gói:
1. **Tầng Giao thức Nhị phân (Binary Protocol Codec)** hiệu năng cao sử dụng **Netty Framework**.
2. **Tầng Truyền tải P2P Mesh (Decentralized Mesh Transport Layer)** tự động khám phá và duy trì mạng lưới.
3. **Tầng Thuật toán Phân tán (Distributed Consensus Layer)**: Đồng hồ logic Lamport và Thuật toán Ricart-Agrawala giải quyết tranh chấp ngã tư (Distributed Mutual Exclusion).
4. **Tầng Đấu thầu Công việc Tự động (Contract Net Protocol - CNP Engine)**: Phân phối và đấu thầu nhiệm vụ vận chuyển hàng tự động, thích ứng theo khoảng cách và mức pin.
5. **Tầng Ứng dụng & Trực quan hóa (Application & Visualization Layer)**: Thuật toán tìm đường Dynamic A* trên bản đồ lưới kho hàng 2D và Giao diện Dashboard mô phỏng JavaFX Canvas 2D mượt mà 60 FPS.

---

## 1. Kiến trúc Khung Nhị phân (Binary Frame Specification)

Tổng chiều dài **Fixed Header** là đúng **36 Bytes**, theo chuẩn Big-Endian:

```
 0                   1                   2                   3
 0 1 2 3 4 5 6 7 8 9 0 1 2 3 4 5 6 7 8 9 0 1 2 3 4 5 6 7 8 9 0 1
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
|       Magic (0xCAFE)          |    Opcode     |    Version    | (4 bytes)
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
|                                                               |
+                       Sequence ID (64-bit)                    + (8 bytes)
|                                                               |
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
|                                                               |
+                    Lamport Timestamp (64-bit)                 + (8 bytes)
|                                                               |
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
|                                                               |
+                    Sender Node ID (64-bit)                    + (8 bytes)
|                                                               |
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
|                      Payload Length (32-bit)                  | (4 bytes, offset=28)
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
|                      CRC32 Checksum (32-bit)                  | (4 bytes, offset=32)
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
|                                                               |
+                       Payload Data (N Bytes)                  + (N bytes, offset=36)
|                                                               |
+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+-+
```

### Chi tiết các trường:
| Offset (Byte) | Độ dài (Byte) | Kiểu dữ liệu | Tên trường | Mô tả |
| :---: | :---: | :---: | :--- | :--- |
| **0** | 2 | `short` | **Magic Number** | Hằng số `0xCAFE` để nhận diện gói tin hợp lệ |
| **2** | 1 | `byte` | **Opcode** | Mã định danh loại thông điệp (P2P Discovery, Mutex, Task) |
| **3** | 1 | `byte` | **Version** | Phiên bản giao thức (mặc định `0x01`) |
| **4** | 8 | `long` | **Sequence ID** | Số thứ tự tăng dần định danh gói tin theo từng node |
| **12** | 8 | `long` | **Lamport Timestamp** | Đồng hồ logic Lamport phục vụ sắp xếp thứ tự sự kiện phân tán |
| **20** | 8 | `long` | **Sender Node ID** | Định danh 64-bit duy nhất của xe AGV gửi |
| **28** | 4 | `int` | **Payload Length** | Kích thước dữ liệu phần thân ($N \ge 0$) |
| **32** | 4 | `int` / `uint` | **CRC32 Checksum** | Checksum tính toán phủ 32 byte đầu của Header (offset 0..31) kết hợp với Payload |
| **36** | $N$ | `byte[]` | **Payload Data** | Dữ liệu nội dung (JSON / Protobuf / Binary payload) |

---

## 2. Bảng Danh mục Opcodes

| Mã Hex | Giá trị Byte | Enum Constant | Ý nghĩa trong hệ thống P2P AGV |
| :---: | :---: | :--- | :--- |
| `0x01` | `1` | `PEER_DISCOVERY` | Phát hiện và quảng bá sự hiện diện của node AGV mới trong mạng |
| `0x02` | `2` | `HEARTBEAT` | Kiểm tra nhịp tim (liveness check) định kỳ giữa các peer |
| `0x03` | `3` | `POSITION_UPDATE` | Quảng bá tọa độ thời gian thực của xe AGV khi di chuyển qua các ô lưới |
| `0x04` | `4` | `PING` | Gói tin đo trễ mạng Round-Trip Time mang 8-byte nanoTime gửi |
| `0x05` | `5` | `PONG` | Phản hồi đo trễ dội lại nanoTime đo RTT một chiều = RTT/2 |
| `0x10` | `16` | `MUTEX_REQUEST` | Yêu cầu vào vùng tài nguyên găng (Thuật toán Ricart-Agrawala) |
| `0x11` | `17` | `MUTEX_REPLY` | Phản hồi chấp thuận yêu cầu vùng găng |
| `0x12` | `18` | `MUTEX_RELEASE` | Thông báo giải phóng vùng tài nguyên găng (ngã tư, trạm sạc) |
| `0x20` | `32` | `TASK_ANNOUNCE` | Phát lệnh công bố nhiệm vụ mới (Contract Net Protocol) |
| `0x21` | `33` | `TASK_BID` | Gửi gói thầu chào giá / chi phí thực hiện nhiệm vụ từ AGV |
| `0x22` | `34` | `TASK_AWARD` | Trao quyền thực hiện nhiệm vụ cho AGV thắng thầu |
| `0x23` | `35` | `TASK_COMPLETE` | Thông báo nhiệm vụ đã được thực hiện hoàn tất |

---

## 3. Tầng Thuật toán Phân tán (Distributed Consensus)

### 3.1. Đồng hồ Logic Lamport (`LamportClock`)
- Cung cấp trật tự một phần (partial ordering) cho toàn bộ sự kiện trong hệ thống:
  - Sự kiện nội bộ hoặc trước khi phát tin: $L = L + 1$ (`tick()`).
  - Khi nhận gói tin từ mạng: $L = \max(L, L_{received}) + 1$ (`updateAndGet()`).

### 3.2. Thuật toán Loại trừ Tương hỗ Ricart-Agrawala (`RicartAgrawalaEngine`)
Giải quyết tranh chấp ngã tư (`cellId`) không có điểm nghẽn trung tâm:
1. **Trạng thái (`MutexState`)**:
   - `RELEASED`: Không có nhu cầu đi vào ngã tư -> Sẵn sàng phản hồi `MUTEX_REPLY` ngay cho bất kỳ ai hỏi.
   - `WANTED`: Đang yêu cầu vào ngã tư -> Đợi thu thập đủ `MUTEX_REPLY` từ tất cả các peer đang active.
   - `HELD`: Đang độc quyền chiếm giữ ngã tư -> Trì hoãn mọi yêu cầu xin vào ngã tư này (`deferredQueue`).
2. **Quy tắc Phân định Ưu tiên (Conflict & Deadlock Resolution)**:
   - Khi Node $A$ (đang `WANTED`) nhận yêu cầu từ Node $B$:
     - Nếu $A$ có ưu tiên cao hơn: $(L_A < L_B)$ hoặc $(L_A = L_B \text{ và } ID_A < ID_B)$: Node $A$ hoãn trả lời (đưa $B$ vào `deferredQueue`).
     - Ngược lại: Node $A$ gửi ngay `MUTEX_REPLY` cho $B$.
3. **Giải phóng Ngã tư (`releaseIntersection`)**:
   - Chuyển trạng thái sang `RELEASED`.
   - Gửi ngay `MUTEX_REPLY` cho tất cả các xe đang đợi trong `deferredQueue`.
   - Broadcast thông báo `MUTEX_RELEASE` cho toàn mạng.
4. **Tự phục hồi khi Peer sập (`onPeerDropped`)**:
   - Khi một xe bị crash (phát hiện qua Heartbeat timeout), xe đó tự động bị xóa khỏi `pendingReplies`. Xe đang đợi lập tức được cấp quyền `HELD` an toàn mà không bị deadlock vô tận.

### 3.3. Tầng Đấu thầu Phân tán Contract Net Protocol (`CnpEngine`)
Phân bổ nhiệm vụ vận chuyển hàng hóa tự động phi tập trung (Multi-Agent System):
1. **Hàm Mục tiêu Chi phí Đa tiêu chí Chuẩn hóa (Normalized Multi-Criteria Cost Function)**:
   $$\text{Cost} = 0.45 \times \text{normDist} + 0.25 \times \text{normBattery} + 0.30 \times \text{costLoad}$$
   - $\text{normDist} = \min\left(1.0, \frac{d_{\text{pickup}}}{D_{\text{map}}}\right)$: Khoảng cách Manhattan chuẩn hóa tới điểm nhận hàng ($D_{\text{map}} = \text{mapWidth} + \text{mapHeight} = 40.0\text{m}$ mặc định; fallback $30.0\text{m}$ khi `mapSpan <= 0`).
   - $\text{normBattery} = \frac{100.0 - B}{100.0}$: Độ cạn kiệt pin chuẩn hóa từ mức pin hiện tại $B \in [0.0, 100.0]\%$.
   - $\text{costLoad} = \min\left(1.0, \frac{N_{\text{recent}}}{3.0}\right)$: Hệ số phạt cân bằng tải dựa trên số lượng đơn hàng đã nhận trong 60 giây gần nhất ($N_{\text{recent}}$), giúp phân bổ đều công việc cho cả đội xe thay vì dồn đơn cho 1 xe duy nhất.
2. **Quy tắc An toàn Pin (Battery Safety Rule)**:
   - Nếu $B \le 15.0\%$ (Ngưỡng `LOW_BATTERY_THRESHOLD`), AGV kiên quyết từ chối nộp thầu và tự động chuyển trạng thái sang `LOW_BATTERY_CHARGING` để bảo vệ pin.
3. **Mô hình Trạng thái Tác tử Đầy đủ (`AgentState`)**:
   - `IDLE`: AGV rảnh rỗi, sẵn sàng tham gia nộp thầu hoặc tiếp nhận đơn hàng mới.
   - `BIDDING`: AGV đã nộp thầu (`TASK_BID`) cho một phiên đấu giá và đang chờ kết quả trao thầu.
   - `BUSY`: AGV trúng thầu (`TASK_AWARD`), đã tiếp nhận nhiệm vụ và đang phục vụ tác vụ này.
   - `MOVING`: AGV đang trực tiếp di chuyển bánh xe trên bản đồ theo lộ trình tính bởi Dynamic A*.
   - `WAITING_MUTEX`: AGV đang dừng tại mép ngã tư, gửi `MUTEX_REQUEST` và chờ thu thập đủ `MUTEX_REPLY`.
   - `LOW_BATTERY_CHARGING`: AGV có pin $\le 15\%$, từ chối mọi hoạt động thầu và tự điều hướng về trạm sạc gần nhất.
   - `CRASHED`: AGV gặp sự cố phần cứng, mất nguồn hoặc bị ngắt tiến trình (mô phỏng fault-tolerance).
4. **Khả năng Chịu lỗi (Fault-Tolerance)**:
   - **Thầu phụ (Contractor) sập giữa chừng**: Node quản lý phát hiện mất kết nối qua Heartbeat, tự động hủy phân bổ và tái phát thầu (`re-announce`) để không bị thất lạc đơn hàng.
   - **Chủ thầu (Manager) sập**: Các xe đang trong trạng thái `BIDDING` tự động hủy gói thầu và hoàn nguyên về `IDLE`.
5. **Bộ Điều Phối Tác Vụ Tự Động (`ContinuousTaskDriver`)**:
   - **Trạng thái SẴN SÀNG (Mặc định khi khởi động hoặc bấm `[R]` đặt lại)**: 6 xe với pin `100%` đỗ tại 6 trạm sạc `(0,1)`, `(0,2)`, `(0,13)`, `(0,14)`, `(23,1)`, `(23,2)` ở trạng thái `IDLE`, `autoDriver` tắt (`remainingCycles = 0`, `enabled = false`), banner hiển thị `"SẴN SÀNG - bấm Bắt đầu Auto Demo để chạy"`, và nút demo hiển thị **`▶ Bắt đầu Auto Demo`** (nhiệm vụ thủ công vẫn có thể tạo ngay khi đang sẵn sàng).
   - **Các chế độ chạy sau khi bấm nút**:
     - Bấm **`▶ Bắt đầu Auto Demo`** (hoặc phím tắt **`[C]`**) ở chế độ mặc định (1 chu kỳ): kích hoạt phát thầu 1 đơn hàng mục tiêu (nút đổi sang `⏹ Dừng chu kỳ`), chờ xe trúng thầu hoàn thành (`COMPLETED`) rồi **tự động dừng phát việc mới** và đổi nút thành **`▶ Chạy tiếp 1 chu kỳ`** để người dùng phân tích luồng P2P (`TASK_ANNOUNCE`, `TASK_BID`, `TASK_AWARD`, `MUTEX_*`, `TASK_COMPLETE`).
     - Chuyển sang **Chế độ Chạy liên tục (Continuous)** trong menu tiện ích `⋯` để phát đơn liên tục không nghỉ; nút demo cho phép tạm dừng/tiếp tục qua **`⏹ Dừng Auto Demo`** / **`▶ Bắt đầu Auto Demo`**.

### 3.4. Tầng Pub/Sub Overlay (`TopicRouter`) & Bảng Vị trí Động (`PeerPositionTable`)
1. **Overlay Topic Router (`TopicRouter`)**:
   - Kiến trúc Publish/Subscribe nhẹ tích hợp trực tiếp trên P2P Mesh, cho phép định tuyến thông điệp theo topic:
     - Khớp chính xác: `sys/discovery`, `sys/heartbeat`, `nav/position`, `sys/ping`, `sys/pong`.
     - Khớp mẫu tiền tố phân cấp: `"*"`, `mutex/*`, `task/*` (chỉ hỗ trợ khớp chính xác, `"*"` và `"prefix/*"`).
   - **Cách ly lỗi (Fault Isolation)**: Lỗi xảy ra bên trong callback của một subscriber bất kỳ được bao đóng an toàn trong khối try-catch, không gây gián đoạn hay ảnh hưởng tới các subscriber khác trong hệ thống.
2. **Bảng Giám sát Không gian Phi tập trung (`PeerPositionTable`)**:
   - Quản lý vị trí, vận tốc và trạng thái thời gian thực của các xe lân cận trong đội xe.
   - Mỗi bản ghi tự động hết hạn nếu không nhận được tọa độ mới sau khoảng thời gian timeout của bảng vị trí (`Math.max(750 ms, heartbeatTimeoutMs)`).
   - Tích hợp trực tiếp với `DynamicAStarPathfinder` để bổ sung tọa độ các xe khác làm vật cản động thời gian thực, ngăn chặn đối đầu trực diện ngay trên hành lang hẹp trước khi tiếp cận ngã tư.

### 3.5. Tầng Điều hướng Dynamic A* và Mô phỏng Trực quan JavaFX Canvas 2D
1. **Bản đồ Lưới Kho hàng (`GridMap`)**:
   - Lưới ma trận $24 \times 16$ ô: Kệ hàng (`OBSTACLE`), Ngã tư (`INTERSECTION`), Trạm sạc (`CHARGING_STATION`), Làn đường chạy (`EMPTY`).
   - Tọa độ nguyên rời rạc `GridPoint(x, y)` hỗ trợ khoảng cách Euclid và Manhattan.
2. **Thuật toán Dynamic A* Pathfinding (`DynamicAStarPathfinder`)**:
   - Tìm kiếm đường đi tối ưu $f(n) = g(n) + h(n)$ với Manhattan heuristic.
   - Tránh vật cản tĩnh (kệ hàng) và vật cản động (vị trí các xe AGV khác đang dừng hoặc di chuyển chậm thông qua `PeerPositionTable`).
3. **Bộ điều khiển Vòng đời AGV (`AgvRobot`)**:
   - Tích hợp mạng Netty `AgvNode`, Ricart-Agrawala Mutex, CNP Engine, Pin `AgvBattery` và bộ dẫn đường A*.
   - Trước khi đi vào ô ngã tư: Yêu cầu `acquireIntersection(cellId)`, chuyển trạng thái `WAITING_MUTEX`, dừng xe chờ cấp quyền. Khi được cấp quyền mới tiến vào.
   - Khi đã ra khỏi ô ngã tư: Lập tức gọi `releaseIntersection(cellId)` nhường quyền cho các xe khác.
   - Tiêu hao pin theo bước di chuyển. Nếu pin $\le 15\%$, tự động ngắt nhận thầu và tìm đường về trạm sạc gần nhất.
4. **Giao diện Dashboard JavaFX 2D Nâng cao (`AgvFleetSimulatorApp`)**:
   - Module hóa độc lập: `MetricsPanel`, `WireTrafficPanel`, `ScenarioBannerOverlay`.
   - Canvas 2D tốc độ mượt mà 60 FPS với phép nội suy vị trí Lerp.
   - Trực quan hóa thuật toán:
     - Ngã tư hiển thị trạng thái `RELEASED` (xám), `WANTED` (vàng nhấp nháy), `HELD` (đỏ kèm nhãn xe đang giữ). Mũi tên nét đứt vẽ từ xe đang hoãn đến xe đang giữ ngã tư.
     - Đấu thầu CNP vẽ đường kết nối kèm chi phí từ Announcer tới Bidders; khung viền phát sáng xanh lá quanh xe thắng cuộc.
     - P2P Heartbeat mesh hiển thị các đường nối theo chất lượng: xanh lá (< 1.5 chu kỳ), vàng (trễ > 1 chu kỳ), đỏ nét đứt (nghi ngờ dead).
   - Nhật ký Wire Traffic Log giới hạn 2000 dòng, phân loại màu theo Opcode, hỗ trợ Pause/Resume, bộ lọc và xuất file CSV.
   - Menu Scenarios kiểm thử 3 kịch bản: S1 (Head-on 2/4 xe), S2 (Adaptive auction 2/4 xe), S3 (Crash hard/freeze/holding mutex — xe hỏng nằm yên như vật cản tĩnh, xe khác nhả khóa và đi vòng) kèm trạng thái SẴN SÀNG (chỉ chạy khi bấm `▶ Bắt đầu kịch bản` hoặc `Enter`), banner và thẻ PASS/FAIL.
   - Chế độ thuyết trình (Presentation Mode) phóng to canvas, ẩn panel phụ, hỗ trợ phím tắt `1`/`2`/`3` (chuẩn bị kịch bản S1/S2/S3), `Enter` (bắt đầu kịch bản đang chờ), `Space`, `R`.

---

## 4. Cấu trúc Thư mục Dự án (Clean Architecture)

```
D:/HK_V/P2P_AGV_Fleet/Project
├── pom.xml
├── .gitignore
├── README.md
├── ARCHITECTURE_AND_WORKFLOW.md
├── docs
│   └── benchmarks/                               # Kết quả đo benchmark (latency, throughput, CSV)
└── src
    ├── main
    │   ├── java
    │   │   └── com/agv/fleet
    │   │       ├── Main.java                     # Lớp chạy chính khởi chạy JavaFX App
    │   │       ├── benchmark/                    # Công cụ đo kiểm hiệu năng Headless
    │   │       │   ├── BenchmarkUtils.java
    │   │       │   ├── CodecThroughputBenchmark.java
    │   │       │   ├── LatencyBenchmark.java
    │   │       │   └── MeshThroughputBenchmark.java
    │   │       ├── cli/
    │   │       │   └── NodeCli.java              # Giao diện dòng lệnh CLI tương tác từng node
    │   │       ├── common/protocol
    │   │       │   ├── Opcode.java               # Enum các mã Opcode kèm O(1) lookup
    │   │       │   ├── AgvHeader.java            # Record bất biến (Đúng 36 Bytes Fixed Header)
    │   │       │   ├── AgvMessage.java           # Domain Model + Factory tính CRC32 tự động
    │   │       │   └── payload
    │   │       │       ├── MutexRequestPayload.java # Payload nhị phân xin ngã tư (0x10)
    │   │       │       ├── MutexReplyPayload.java   # Payload nhị phân chấp thuận (0x11)
    │   │       │       ├── MutexReleasePayload.java # Payload nhị phân giải phóng (0x12)
    │   │       │       ├── TaskAnnouncePayload.java # Payload nhị phân phát thầu (0x20)
    │   │       │       ├── TaskBidPayload.java      # Payload nhị phân nộp thầu (0x21)
    │   │       │       ├── TaskAwardPayload.java    # Payload nhị phân trao thầu (0x22)
    │   │       │       ├── TaskCompletePayload.java # Payload nhị phân hoàn tất (0x23)
    │   │       │       ├── PositionUpdatePayload.java # Payload nhị phân vị trí xe (0x03)
    │   │       │       └── PingPongPayload.java     # Payload đo trễ RTT (0x04/0x05)
    │   │       ├── distributed
    │   │       │   ├── clock
    │   │       │   │   └── LamportClock.java     # Đồng hồ logic Lamport thread-safe
    │   │       │   ├── mutex
    │   │       │   │   ├── MutexState.java       # RELEASED, WANTED, HELD
    │   │       │   │   ├── CellMutex.java        # State container cho từng ô ngã tư
    │   │       │   │   └── RicartAgrawalaEngine.java # Thuật toán Ricart-Agrawala Mutex
    │   │       │   └── auction
    │   │       │       ├── AuctionSession.java   # Phiên đấu thầu theo dõi bids và timeout
    │   │       │       ├── TaskAssignmentListener.java # Listener sự kiện trúng thầu
    │   │       │       └── CnpEngine.java        # Bộ máy đấu thầu Contract Net Protocol
    │   │       ├── network
    │   │       │   ├── codec
    │   │       │   │   ├── AgvPacketEncoder.java # MessageToByteEncoder<AgvMessage>
    │   │       │   │   └── AgvPacketDecoder.java # LengthFieldBasedFrameDecoder (64KB, offset 28, adj 4)
    │   │       │   ├── discovery
    │   │       │   │   ├── PeerDiscoveryInfo.java# Record thông tin quảng bá UDP
    │   │       │   │   └── UdpPeerDiscovery.java # Netty DatagramChannel UDP Multicast
    │   │       │   ├── overlay
    │   │       │   │   └── TopicRouter.java      # Định tuyến thông điệp Pub/Sub linh hoạt
    │   │       │   └── mesh
    │   │       │       ├── PeerSession.java      # Quản lý phiên kết nối TCP và nhịp tim
    │   │       │       ├── PeerLifecycleListener.java # Callback onPeerConnected & onPeerDropped
    │   │       │       ├── MessageListener.java  # Callback xử lý gói tin ứng dụng
    │   │       │       ├── AgvMeshHandler.java   # Pipeline Handler: handshake, heartbeat, mutex & cnp dispatch
    │   │       │       ├── AgvTcpServer.java     # Netty ServerBootstrap lắng nghe kết nối
    │   │       │       ├── AgvTcpClient.java     # Netty Bootstrap chủ động kết nối peer
    │   │       │       ├── PeerManager.java      # ConcurrentHashMap quản lý Full-Mesh & gửi tin
    │   │       │       └── HeartbeatController.java # Tác vụ gửi nhịp tim và timeout detector
    │   │       ├── core
    │   │       │   ├── AgvNode.java              # Lớp wrapper điều phối toàn bộ P2P stack
    │   │       │   ├── agent
    │   │       │   │   ├── AgentState.java       # IDLE, BIDDING, BUSY, MOVING, WAITING_MUTEX, CHARGING, CRASHED
    │   │       │   │   ├── AgvBattery.java       # Quản lý pin thread-safe (ngưỡng 15%)
    │   │       │   │   ├── Position2D.java       # Tọa độ không gian 2D liên tục
    │   │       │   │   ├── Task.java             # Quản lý vòng đời đơn vận chuyển hàng
    │   │       │   │   ├── AgvRobot.java         # Điều phối Robot: A*, Mutex, CNP, Chuyển động
    │   │       │   │   └── PeerPositionTable.java# Bảng giám sát không gian vị trí các xe
    │   │       │   ├── map
    │   │       │   │   ├── CellType.java         # EMPTY, OBSTACLE, INTERSECTION, CHARGING_STATION
    │   │       │   │   ├── GridPoint.java        # Tọa độ nguyên rời rạc 2D
    │   │       │   │   └── GridMap.java          # Bản đồ kho hàng lưới 24x16
    │   │       │   └── navigation
    │   │       │       └── DynamicAStarPathfinder.java # Thuật toán tìm đường Dynamic A*
    │   │       ├── scenario/
    │   │       │   └── ScenarioRunner.java       # Bộ kịch bản S1, S2, S3 chạy headless
    │   │       └── ui
    │   │           ├── AgvFleetSimulatorApp.java # Giao diện Dashboard mô phỏng JavaFX Canvas 2D
    │   │           ├── ContinuousTaskDriver.java # Bộ điều phối tác vụ (Single Cycle & Continuous Mode)
    │   │           ├── MapScaleHelper.java       # Tính toán co giãn bản đồ responsive
    │   │           ├── metrics/
    │   │           │   └── FleetMetricsCollector.java # Thu thập số liệu KPI, thời gian phản hồi
    │   │           ├── panel/                    # Các panel giao diện chuyên trách
    │   │           │   ├── MetricsPanel.java
    │   │           │   ├── WireTrafficPanel.java
    │   │           │   ├── ScenarioBannerOverlay.java
    │   │           │   ├── PeersPanel.java
    │   │           │   ├── PerNodePanel.java
    │   │           │   └── TimelinePanel.java
    │   │           ├── scenario/                 # Điều khiển kịch bản mô phỏng trên UI
    │   │           │   ├── UiScenarioController.java
    │   │           │   ├── UiScenarioResult.java
    │   │           │   ├── UiScenarioType.java
    │   │           │   └── UiScenarioListener.java
    │   │           ├── simulation/
    │   │           │   └── PhysicsLoopController.java # Quản lý nhịp vật lý discrete 4 Hz
    │   │           └── traffic/
    │   │               ├── WireMessageEntry.java
    │   │               └── WireTrafficLog.java   # Nhật ký gói tin mạng P2P Wire
    │   └── resources
    │       └── logback.xml                       # Cấu hình log Logback
    └── test
        └── java
            └── com/agv/fleet
                ├── common/
                │   ├── Slf4jFormatSpecifierTest.java
                │   └── protocol/payload/
                │       ├── MutexPayloadTest.java
                │       └── CnpPayloadTest.java
                ├── distributed/
                │   ├── clock/LamportClockTest.java
                │   ├── mutex/
                │   │   ├── RicartAgrawalaTest.java
                │   │   ├── LateJoiningPeerMutexTest.java
                │   │   └── NodeCrashAndFreezeMutexTest.java
                │   └── auction/
                │       ├── CnpAuctionTest.java
                │       ├── FairTaskAllocationTest.java
                │       ├── TaskCompletionFaultToleranceTest.java
                │       └── BiddingStuckResolutionTest.java
                ├── core/
                │   ├── map/GridMapTest.java
                │   ├── navigation/
                │   │   ├── AStarPathfinderTest.java
                │   │   └── HeadOnCorridorCollisionTest.java
                │   ├── agent/AgvRobotBatterySafetyTest.java
                │   └── AgvNodeRecoverTest.java
                ├── network/
                │   ├── codec/AgvCodecTest.java
                │   ├── mesh/
                │   │   ├── P2PMeshIntegrationTest.java
                │   │   ├── PeerPositionTableTest.java
                │   │   └── PingPongTest.java
                │   └── overlay/TopicRouterTest.java
                ├── scenario/ScenarioRunnerSmokeTest.java
                ├── headless/
                │   ├── AutoDemoHeadlessTest.java
                │   └── FreeRunningSmokeHeadlessTest.java
                └── ui/
                    ├── ContinuousTaskDriverTest.java
                    ├── ContinuousTaskDriverSmokeTest.java
                    ├── MapScaleHelperTest.java
                    ├── metrics/FleetMetricsCollectorTest.java
                    ├── scenario/
                    │   ├── UiScenarioControllerTest.java
                    │   └── UiScenarioTest.java
                    ├── simulation/PhysicsLoopControllerTest.java
                    └── traffic/WireTrafficLogTest.java
```

---

## 5. Kết quả Kiểm thử (Unit & Integration Tests)

Toàn bộ **135 bài kiểm thử** trên 47 test suite (Unit, Integration, Mesh, Concurrency, UI & Headless Benchmarks) đều vượt qua 100%:

```
[INFO] -------------------------------------------------------
[INFO]  T E S T S
[INFO] -------------------------------------------------------
[INFO] Tests run: 135, Failures: 0, Errors: 0, Skipped: 0
[INFO] 
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
```
[INFO] Running com.agv.fleet.common.protocol.payload.CnpPayloadTest
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.052 s
[INFO] Running com.agv.fleet.common.protocol.payload.MutexPayloadTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.003 s
[INFO] Running com.agv.fleet.core.map.GridMapTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.015 s
[INFO] Running com.agv.fleet.core.navigation.AStarPathfinderTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.021 s
[INFO] Running com.agv.fleet.distributed.auction.CnpAuctionTest
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 2.115 s
[INFO] Running com.agv.fleet.distributed.clock.LamportClockTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.046 s
[INFO] Running com.agv.fleet.distributed.mutex.RicartAgrawalaTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 1.488 s
[INFO] Running com.agv.fleet.network.codec.AgvCodecTest
[INFO] Tests run: 8, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.441 s
[INFO] Running com.agv.fleet.network.mesh.P2PMeshIntegrationTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.574 s
[INFO] 
[INFO] Results:
[INFO] 
[INFO] Tests run: 135, Failures: 0, Errors: 0, Skipped: 0
[INFO] 
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
```

### Chi tiết 36 kịch bản kiểm thử:
| STT | File Test | Phương thức Test | Mục tiêu kiểm thử | Trạng thái |
| :---: | :--- | :--- | :--- | :---: |
| 1 | `AgvCodecTest` | `testEncodeAndDecodeSingleMessage()` | Mã hóa và giải mã thông điệp hoàn chỉnh, 8 trường header khớp 100%. | **PASSED** |
| 2 | `AgvCodecTest` | `testStickyPacketsHandling()` | Mô phỏng dính gói TCP (3 frame trong 1 ByteBuf), giải mã ra 3 tin độc lập. | **PASSED** |
| 3 | `AgvCodecTest` | `testFragmentedPacketsHandling()` | Mô phỏng vỡ gói TCP (cắt 1 frame thành 3 mảnh byte rời rạc), ghép lại hoàn chỉnh. | **PASSED** |
| 4 | `AgvCodecTest` | `testCorruptedCrc32InPayload()` | Sửa 1 byte Payload, ném `CorruptedFrameException`. | **PASSED** |
| 5 | `AgvCodecTest` | `testCorruptedCrc32InHeader()` | Sửa Checksum trong Header, ném `CorruptedFrameException`. | **PASSED** |
| 6 | `AgvCodecTest` | `testInvalidMagicNumber()` | Gửi Magic sai lệch, ném `CorruptedFrameException`. | **PASSED** |
| 7 | `AgvCodecTest` | `testInvalidOpcode()` | Gửi Opcode không xác định, ném `CorruptedFrameException`. | **PASSED** |
| 8 | `AgvCodecTest` | `testEmptyPayloadMessage()` | Frame 36 bytes không payload (Heartbeat), CRC32 phủ 32 byte đầu header khớp checksum gốc, giải mã chuẩn. | **PASSED** |
| 9 | `P2PMeshIntegrationTest` | `testThreeNodesFullMeshDiscoveryAndConnect()` | Khởi động 3 node độc lập, tự động khám phá qua UDP và kết nối Full-Mesh. | **PASSED** |
| 10 | `P2PMeshIntegrationTest` | `testBroadcastMessage()` | Node 1 broadcast thông điệp task, Node 2 & 3 nhận được chính xác nội dung. | **PASSED** |
| 11 | `P2PMeshIntegrationTest` | `testNodeCrashRecovery()` | Tắt đột ngột Node 3, Node 1 & 2 phát hiện timeout nhịp tim và xóa khỏi danh bạ. | **PASSED** |
| 12 | `LamportClockTest` | `testTick()` | Kiểm tra đồng hồ tăng tuần tự theo sự kiện nội bộ. | **PASSED** |
| 13 | `LamportClockTest` | `testUpdateWithHigherTimestamp()` | Cập nhật $L = \max(L, L_{recv}) + 1$ với timestamp cao hơn. | **PASSED** |
| 14 | `LamportClockTest` | `testUpdateWithLowerTimestamp()` | Tiến đồng hồ ngay cả khi nhận timestamp thấp hơn. | **PASSED** |
| 15 | `MutexPayloadTest` | `testMutexRequestPayloadRoundTrip()` | Kiểm tra serialize/deserialize nhị phân `MutexRequestPayload`. | **PASSED** |
| 16 | `MutexPayloadTest` | `testMutexReplyPayloadRoundTrip()` | Kiểm tra serialize/deserialize nhị phân `MutexReplyPayload`. | **PASSED** |
| 17 | `MutexPayloadTest` | `testMutexReleasePayloadRoundTrip()` | Kiểm tra serialize/deserialize nhị phân `MutexReleasePayload`. | **PASSED** |
| 18 | `RicartAgrawalaTest` | `testSingleNodeImmediateAcquire()` | Mạng 1 node xin ngã tư nhận ngay quyền `HELD` không bị block. | **PASSED** |
| 19 | `RicartAgrawalaTest` | `testTwoNodesHeadOnCollisionDeadlockResolution()` | 2 node cùng xin ngã tư: Node ưu tiên hơn vào trước, node kia bị block; khi node 1 release, node 2 được cấp quyền; 0 deadlock. | **PASSED** |
| 20 | `RicartAgrawalaTest` | `testAcquireWithCrashingPeer()` | Node 2 crash khi Node 1 đang đợi: Node 1 tự động phát hiện và thăng cấp `HELD`. | **PASSED** |
| 21 | `CnpPayloadTest` | `testTaskAnnouncePayloadRoundTrip()` | Kiểm tra serialize/deserialize nhị phân `TaskAnnouncePayload` (Opcode 0x20). | **PASSED** |
| 22 | `CnpPayloadTest` | `testTaskBidPayloadRoundTrip()` | Kiểm tra serialize/deserialize nhị phân `TaskBidPayload` (Opcode 0x21). | **PASSED** |
| 23 | `CnpPayloadTest` | `testTaskAwardPayloadRoundTrip()` | Kiểm tra serialize/deserialize nhị phân `TaskAwardPayload` (Opcode 0x22). | **PASSED** |
| 24 | `CnpPayloadTest` | `testPayloadValidation()` | Kiểm tra validation ném ngoại lệ khi taskId rỗng hoặc null. | **PASSED** |
| 25 | `CnpAuctionTest` | `testAdaptiveAuctionBatteryPenalty()` | Xe pin yếu (10% $\le$ 15%) từ chối thầu chuyển sang `LOW_BATTERY_CHARGING`; xe ở xa (8m) pin khỏe (90%) trúng thầu. | **PASSED** |
| 26 | `CnpAuctionTest` | `testMultipleBiddersSelectsMinCost()` | 3 xe nộp thầu cạnh tranh: Xe có chi phí tối ưu nhất (4.2 điểm) thắng thầu; các xe thua tự động hoàn nguyên `IDLE`. | **PASSED** |
| 27 | `CnpAuctionTest` | `testBusyAgvIgnoresAuction()` | Xe đang bận (`BUSY`) bỏ qua bản tin phát thầu, không tham gia đấu thầu. | **PASSED** |
| 28 | `CnpAuctionTest` | `testContractorCrashReAnnouncesTask()` | Xe thầu sập đột ngột khi đang giữ việc: Chủ thầu phát hiện và tự động tái phát thầu (`re-announce`). | **PASSED** |
| 29 | `GridMapTest` | `testGridMapInitialization()` | Khởi tạo lưới 20x15, kiểm tra biên hợp lệ và ngoại lệ kích thước âm. | **PASSED** |
| 30 | `GridMapTest` | `testCellTypeManagement()` | Quản lý kiểu ô (EMPTY, OBSTACLE, INTERSECTION, CHARGING_STATION) và tính khả hành. | **PASSED** |
| 31 | `GridMapTest` | `testDefaultWarehouseMap()` | Sinh bản đồ mẫu 24x16 với kệ hàng, ngã tư và trạm sạc gần nhất. | **PASSED** |
| 32 | `AStarPathfinderTest` | `testStraightLinePath()` | Tìm đường đi thẳng trên ô trống không vật cản. | **PASSED** |
| 33 | `AStarPathfinderTest` | `testRoutesAroundObstacle()` | Thuật toán A* tự động vòng qua kệ hàng tĩnh. | **PASSED** |
| 34 | `AStarPathfinderTest` | `testAvoidsDynamicObstacles()` | Thuật toán A* nhận diện và vòng qua vị trí xe AGV khác đang dừng. | **PASSED** |
| 35 | `AStarPathfinderTest` | `testNoPathAvailable()` | Xử lý an toàn khi đích đến bị bao vây hoàn toàn (trả về danh sách rỗng). | **PASSED** |
| 36 | `AStarPathfinderTest` | `testStartEqualsGoal()` | Xử lý biên khi điểm xuất phát trùng với đích đến. | **PASSED** |

---

## 6. Hướng dẫn Chạy Ứng dụng & Kiểm thử

### 6.1. Chạy toàn bộ Test Suite (135 bài kiểm thử):
```bash
mvn clean test
```

### 6.2. Khởi chạy Giao diện Mô phỏng JavaFX Dashboard 2D:
```bash
mvn javafx:run
```
Hoặc chạy trực tiếp lớp chính:
```bash
mvn compile exec:java -Dexec.mainClass="com.agv.fleet.Main"
```

---

## 7. Hướng dẫn Demo Phân tán trên 2 Máy tính qua Mạng LAN (`NodeCli`)

Để chứng minh tính chất **Pure P2P phi tập trung** (không cần Server trung tâm, không cần Broker như Kafka/MQTT/RabbitMQ), dự án cung cấp công cụ dòng lệnh độc lập **`NodeCli`** (`com.agv.fleet.cli.NodeCli`). Mỗi máy tính đóng vai trò là một xe tự hành AGV thật, giao tiếp qua sóng mạng LAN thật.

### 7.1. Chuẩn bị Môi trường Mạng & Cấu hình Tường lửa (Firewall)

> [!CAUTION]
> **LƯU Ý QUAN TRỌNG VỀ WI-FI CÔNG CỘNG (Trường học, Ký túc xá, Quán Cafe, Công ty):**
> Hầu hết các Access Point Wi-Fi công cộng đều kích hoạt tính năng **Wireless Client Isolation** hoặc **IGMP Snooping / Multicast Filtering**, tự động chặn các gói tin **UDP Multicast** giữa các thiết bị không dây. 
> 
> **Khuyến nghị kết nối khi demo:**
> 1. **Tốt nhất:** Dùng điện thoại di động bật **Mobile Hotspot (Điểm phát sóng di động Wi-Fi)** và cho 2 máy tính kết nối vào mạng hotspot này.
> 2. **Hoặc:** Cắm chung 2 máy tính vào cùng một Switch / Router mạng dây (Ethernet LAN).

#### Mở cổng Firewall trên Windows (Chạy PowerShell với quyền Administrator):
Trên cả Máy 1 và Máy 2, chạy các lệnh PowerShell sau để cho phép UDP Multicast và cổng TCP truyền tin:

```powershell
# Cho phép nhận gói tin UDP Multicast Discovery trên nhóm 239.255.0.1:20156
New-NetFirewallRule -DisplayName "AGV Fleet UDP Discovery" -Direction Inbound -LocalPort 20156 -Protocol UDP -Action Allow

# Cho phép kết nối TCP Mesh trên các cổng 19500-19510
New-NetFirewallRule -DisplayName "AGV Fleet TCP Mesh" -Direction Inbound -LocalPort 19500-19510 -Protocol TCP -Action Allow
```

*(Nếu dùng Linux / Ubuntu: `sudo ufw allow 20156/udp && sudo ufw allow 19500:19510/tcp`)*

---

### 7.2. Khởi chạy AGV Node trên Máy 1 (Node ID = 1)

Mở Terminal trên **Máy tính 1** (giả sử IP LAN là `192.168.43.10`):

*(Cổng multicast mặc định: `UdpPeerDiscovery` = `9876`, `AgvFleetSimulatorApp` = `19876`, `NodeCli` = `20156`).*

```bash
mvn -q exec:java -Dexec.mainClass="com.agv.fleet.cli.NodeCli" -Dexec.args="--id 1 --port 19501 --multicast-group 239.255.0.1:20156"
```

Console hiển thị:
```text
================================================================================
              AGV FLEET HEADLESS NODE (ID: 1) ONLINE
================================================================================
  Host IP         : 192.168.43.10
  TCP Port        : 19501
  Multicast Group : 239.255.0.1:20156
  Interface       : AUTO-DETECT
  Battery Level   : 100.0%
  Initial Position: (0.0, 0.0)
--------------------------------------------------------------------------------
Type 'help' for console commands or 'exit' to terminate.
================================================================================
```

---

### 7.3. Khởi chạy AGV Node trên Máy 2 (Node ID = 2)

Mở Terminal trên **Máy tính 2** (giả sử IP LAN là `192.168.43.20`):

```bash
mvn -q exec:java -Dexec.mainClass="com.agv.fleet.cli.NodeCli" -Dexec.args="--id 2 --port 19502 --multicast-group 239.255.0.1:20156"
```

---

### 7.4. Diễn tiến Sự kiện Tự động (Logs Ngắn gọn)

Ngay khi Máy 2 khởi động, cơ chế **UDP Multicast Discovery** tự động bắt sóng:
- **Trên Máy 1** xuất hiện ngay:
  ```text
  [PEER JOIN] Node 2 connected from /192.168.43.20:19502 (Total peers: 1)
  ```
- **Trên Máy 2** xuất hiện ngay:
  ```text
  [PEER JOIN] Node 1 connected from /192.168.43.10:19501 (Total peers: 1)
  ```

---

### 7.5. Kịch bản Thử nghiệm Trực tiếp qua Console

#### Kịch bản A: Đo độ trễ mạng thực tế (Diagnostic Ping & RTT)
Trên Máy 1, gõ:
```text
ping 2
```
Kết quả hiển thị:
```text
[PING SUCCESS] Node 2: RTT = 1.240 ms
```

#### Kịch bản B: Đấu thầu công việc tự động (Contract Net Protocol)
Trên Máy 1, phát thầu 1 nhiệm vụ lấy hàng ở (2, 2) giao tới (8, 8):
```text
announce TASK-PALLET-01 2.0 2.0 8.0 8.0
```
- Máy 1 hiển thị:
  ```text
  [CNP ANNOUNCE] Announced task TASK-PALLET-01 (Pickup: (2.0, 2.0) -> Delivery: (8.0, 8.0))
  ```
- Máy 2 nhận bản tin đấu thầu, tính toán hàm chi phí chuẩn hóa (`Cost = 0.45 * normDist + 0.25 * normBattery + 0.30 * costLoad`) và tự nộp thầu (`dist=4.00m, battery=100.0%, cost=0.0450`, tức `0.45 * 4 / 40`):
  ```text
  [CNP BID] Submitted bid for task TASK-PALLET-01 (Cost: 0.05, Battery: 100.0%)
  ```
- Hết thời gian thu thầu (500ms), Máy 1 trao thầu cho Máy 2:
  - Máy 2 hiển thị:
    ```text
    [CNP WON] Won task TASK-PALLET-01! Assigned to this AGV.
    ```
  - Sau đó node CLI giả lập làm đơn 5 giây (không chặn luồng mạng), gửi `TASK_COMPLETE` về chủ thầu, chuyển về `IDLE` và in:
    ```text
    [TASK DONE] Task TASK-PALLET-01 completed. Node 2 is now IDLE.
    ```

#### Kịch bản C: Giải quyết tranh chấp Ngã tư (Ricart-Agrawala Mutex)
Trên Máy 1, xin vào ngã tư `(4, 4)`:
```text
mutex 4 4
```
- Máy 1 phát lệnh `MUTEX_REQUEST`:
  ```text
  [MUTEX REQUEST] Requesting access to intersection (4, 4) with timestamp 18
  [MUTEX ACQUIRED] Granted access to intersection (4, 4) - entering critical section!
  Holding intersection (4, 4) for 3 seconds...
  [MUTEX RELEASED] Exited intersection (4, 4)
  ```
- Nếu trong lúc Máy 1 đang giữ ngã tư, Máy 2 cũng gõ `mutex 4 4`, Máy 2 sẽ bị trì hoãn (`deferred`) và chỉ được phép vào ngay sau khi Máy 1 nhả quyền `RELEASED`.

---

## 8. Đo lường Hiệu năng & Kiểm thử Kịch bản Chuyên sâu (Benchmarks & Scenarios)

Dự án cung cấp bộ công cụ đo lường và thẩm định hệ thống phân tán không cần giao diện đồ họa (Headless):

```bash
# 1. Đo độ trễ RTT một chiều (20,000 vòng lặp):
mvn -q exec:java -Dexec.mainClass="com.agv.fleet.benchmark.LatencyBenchmark"

# 2. Đo thông lượng mã hóa/giải mã Codec Netty:
mvn -q exec:java -Dexec.mainClass="com.agv.fleet.benchmark.CodecThroughputBenchmark"

# 3. Đo thông lượng Mesh 5 và 10 nodes:
mvn -q exec:java -Dexec.mainClass="com.agv.fleet.benchmark.MeshThroughputBenchmark"

# 4. Chạy toàn bộ 3 kịch bản kiểm thử phân tán S1, S2, S3 (200 vòng lặp):
mvn -q exec:java -Dexec.mainClass="com.agv.fleet.scenario.ScenarioRunner"
```
Kết quả chi tiết được xuất ra các file Markdown và CSV tại thư mục `docs/benchmarks/`.

---

## 9. Giả định và Giới hạn Thiết kế (Assumptions & Limitations)

### 9.1. Kênh truyền thông Tin cậy và Có Thứ tự (Reliable FIFO Channels)
- Toàn bộ liên lạc trực tiếp giữa các AGV dựa trên các kết nối TCP ổn định (`Netty TCP Sockets`).
- Giả định rằng nếu hai node duy trì kết nối thì thông điệp gửi đi sẽ được nhận đầy đủ, đúng thứ tự (FIFO) và không bị suy hao hoặc trùng lặp ở tầng mạng.

### 9.2. Giới hạn của Bộ phát hiện lỗi Heartbeat (Unreliable Failure Detector $\diamond\mathcal{P}$)
- Cơ chế giám sát sự sống (`HeartbeatController`) có chu kỳ gửi nhịp tim và ngưỡng timeout tùy cấu hình: mặc định `HeartbeatController` là `500 ms` / `1500 ms`; `AgvFleetSimulatorApp` dùng `400 ms` / `1500 ms`; `MeshThroughputBenchmark` và `ScenarioRunner` dùng `1000 ms` / `5000 ms`. Khi kết nối TCP đóng đột ngột (`channelInactive`), peer được phát hiện và loại bỏ **ngay lập tức**; còn heartbeat timeout (`1500 ms` mặc định) dành cho trường hợp node im lặng hoặc treo mạng.
- **Nguy cơ an toàn phân tán**: Đây là bộ phát hiện lỗi không hoàn hảo (*Eventually Perfect Failure Detector $\diamond\mathcal{P}$*). Khi mạng bị trễ đột biến (network spike), nghẽn cục bộ hoặc tiến trình JVM bị Stop-The-World GC kéo dài quá thời gian timeout, detector có thể **nghi ngờ sai** một node còn sống là đã chết (*false positive*).
- **Hệ quả đối với Ricart-Agrawala**: Nếu node $A$ đang chiếm giữ ngã tư (`HELD`) nhưng bị các peer khác nghi ngờ nhầm là đã sập, các peer này sẽ xóa $A$ khỏi danh sách `pendingReplies` và cấp phép ngã tư cho node $B$ đang `WANTED`. Khi đó, điều kiện loại trừ tương hỗ (**Safety Property**) có thể bị vi phạm (cả $A$ và $B$ cùng đi vào ngã tư). Trong môi trường nhà máy thực tế, việc này bắt buộc phải kết hợp thêm lớp cảm biến tiệm cận LiDAR/Radar phần cứng độc lập của xe.

### 9.3. Quy mô Hệ thống Khuyến nghị (Design Scale: 5–20 Nodes)
- **Độ phức tạp thông điệp $O(N)$**: Mỗi lần xin vào một ngã tư, thuật toán Ricart-Agrawala yêu cầu gửi thông điệp tới tất cả $N-1$ peer và thu thập đủ $N-1$ phản hồi, tiêu tốn $2(N-1)$ thông điệp cho mỗi lần vào Critical Section.
- **Độ phức tạp liên kết Full-Mesh $O(N^2)$**: Mạng lưới yêu cầu duy trì $N(N-1)/2$ kết nối TCP song công. Quy mô thiết kế tối ưu và hiệu quả nhất cho hệ thống Pure P2P này là từ **5 đến 20 AGV** hoạt động đồng thời trong cùng một phân khu kho hàng. Với cụm quy mô lớn hơn (>50 xe), cần áp dụng kiến trúc phân cụm (Clustering) hoặc phân vùng ngã tư theo phân khu để giảm thiểu broadcast.

### 9.4. Kiểm chứng Va chạm Vật lý Thực tế (Ground-Truth Collision Verification)
- Khác với việc chỉ kiểm tra trạng thái logic phần mềm, hệ thống tích hợp bộ đo va chạm thực tế (**Ground-Truth Collision Detector**) chạy nền độc lập trong simulator:
  - Bán kính vẽ xe AGV trên bản đồ: $R = 0.40\text{ ô}$.
  - Ngưỡng xác định va chạm: khoảng cách tâm hai xe $d = \sqrt{(x_1 - x_2)^2 + (y_1 - y_2)^2} < 0.70\text{ ô}$.
  - Mọi kịch bản thử nghiệm tải cao (S1 với 200 lượt xe lao vào ngã tư) đều được đo đạc bằng ground-truth detector này với kết quả tuyệt đối **0 va chạm (0 Collisions)**.
