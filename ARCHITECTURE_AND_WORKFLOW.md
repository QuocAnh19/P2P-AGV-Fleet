
# Kiến trúc và Luồng Hoạt động Toàn diện (Architecture & Workflow Specification)
## Đề tài: Hệ thống điều phối đội xe tự hành (AGV Fleet) phi tập trung trên nền tảng Pure P2P Event Bus bằng Java

---

## 1. Tổng quan Kiến trúc Hệ thống (System Architecture)

Hệ thống được thiết kế theo mô hình **Pure Peer-to-Peer (P2P)** phi tập trung 100%, không sử dụng Broker trung tâm (như RabbitMQ, Kafka hay MQTT Broker) và không có Master/Coordinator node. Mỗi AGV là một thực thể độc lập (**Autonomous Agent**), tự vận hành các dịch vụ mạng, thuật toán phân tán và tác tử điều phối nhiệm vụ.

```mermaid
graph TB
    subgraph AGV_Node_Stack ["AGV Autonomous Node Stack"]
        subgraph Layer5 ["Layer 5: Navigation & JavaFX 2D Canvas Dashboard"]
            GUI[JavaFX 2D Canvas Simulator Dashboard]
            RobotLifecycle[AgvRobot: Movement & State Coordinator]
            AStar[Dynamic A* Pathfinder: Obstacle & Collision Avoidance]
            GridMap[Warehouse GridMap: 24x16 Layout]
        end

        subgraph Layer4 ["Layer 4: Multi-Agent Coordination (CNP Engine)"]
            CNP[Contract Net Protocol Engine]
            AgentState[Agent State Machine: IDLE / BIDDING / BUSY / MOVING / MUTEX]
            Battery[AgvBattery & Energy Safety Policy]
        end

        subgraph Layer3 ["Layer 3: Distributed Consensus & Synchronization"]
            Lamport[Lamport Logical Clock]
            RicartAgrawala[Ricart-Agrawala Mutual Exclusion Engine]
            CellMutex[Intersection Cell Conflict Resolution]
        end

        subgraph Layer2 ["Layer 2: P2P Mesh Transport & Discovery"]
            PeerManager[PeerManager: Topology & Deduplication]
            UDPDisc[UDP Multicast Auto-Discovery: 239.255.0.1:9876]
            Heartbeat[Heartbeat Controller & Failure Detector]
            TCPServer[Netty TCP Server: Inbound]
            TCPClient[Netty TCP Client: Outbound]
        end

        subgraph Layer1 ["Layer 1: High-Performance Binary Protocol"]
            Encoder[AgvPacketEncoder: ByteBuf Serialization]
            Decoder[AgvPacketDecoder: Frame Extraction & CRC32 Validation]
            FrameSpec[36-Byte Fixed Header + Binary Payload]
        end
    end

    Layer5 --> Layer4
    Layer4 --> Layer3
    Layer3 --> Layer2
    Layer2 --> Layer1
```

---

## 2. Đặc tả Tầng Giao thức Nhị phân (Binary Protocol Layer)

### 2.1. Cấu trúc Khung Nhị phân (Binary Frame Layout)

Khung truyền thông có phần đầu cố định (**Fixed Header**) đúng **36 Bytes**, định dạng Big-Endian:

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

### 2.2. Danh mục Opcode

| Mã Hex | Giá trị | Tên Opcode | Tầng sử dụng | Mục đích nghiệp vụ |
| :---: | :---: | :--- | :--- | :--- |
| `0x01` | `1` | `PEER_DISCOVERY` | Layer 2 | Handshake nhận dạng node ngay sau khi TCP Channel kích hoạt |
| `0x02` | `2` | `HEARTBEAT` | Layer 2 | Gói tin nhịp tim định kỳ kiểm tra sống chết (liveness check) |
| `0x03` | `3` | `POSITION_UPDATE`| Layer 2/5 | Quảng bá tọa độ thời gian thực của xe khi di chuyển giữa các ô |
| `0x04` | `4` | `PING` | Layer 2/Diag | Gói tin chẩn đoán đo trễ Round-Trip Time mang 8-byte nanoTime |
| `0x05` | `5` | `PONG` | Layer 2/Diag | Phản hồi đo trễ dội lại nanoTime đo RTT một chiều (RTT/2) |
| `0x10` | `16` | `MUTEX_REQUEST` | Layer 3 | Yêu cầu quyền vào ô ngã tư phân tán (Ricart-Agrawala) |
| `0x11` | `17` | `MUTEX_REPLY` | Layer 3 | Phản hồi cấp phép vào ô ngã tư |
| `0x12` | `18` | `MUTEX_RELEASE` | Layer 3 | Giải phóng ngã tư sau khi xe đã đi qua |
| `0x20` | `32` | `TASK_ANNOUNCE` | Layer 4 | Phát thầu nhiệm vụ vận chuyển hàng (pickup & delivery) |
| `0x21` | `33` | `TASK_BID` | Layer 4 | Nộp hồ sơ dự thầu kèm chi phí và mức pin |
| `0x22` | `34` | `TASK_AWARD` | Layer 4 | Trao thầu đơn hàng cho AGV có chi phí tối ưu nhất |
| `0x23` | `35` | `TASK_COMPLETE` | Layer 4 | Thông báo nhiệm vụ vận chuyển đã được hoàn thành |

### 2.3. Cơ chế Kiểm tra Toàn vẹn CRC32 (Header + Payload Checksum)
- Để đảm bảo chống sai lệch bit trên toàn khung tin (đặc biệt là Lamport Timestamp và Node ID), trường CRC32 (offset 32..35) được tính toán phủ:
  - **32 bytes đầu của Header** (từ offset 0 đến 31, bao gồm Magic, Opcode, Version, Sequence ID, Lamport Timestamp, Sender Node ID, Payload Length).
  - Kết hợp với toàn bộ **$N$ bytes Payload** (bắt đầu từ offset 36).
- Bất kỳ sự sai khác hay lật 1 bit nào trong Header hoặc Payload đều kích hoạt ngoại lệ `CorruptedFrameException` và hủy frame ngay lập tức.
- Giới hạn kích thước khung hình tối đa (`DEFAULT_MAX_FRAME_LENGTH`) được khống chế ở mức an toàn **64 KB** (65536 bytes).

---

## 3. Tầng Truyền tải P2P Mesh & Tự khám phá (Layer 2)

### 3.1. Cơ chế Tự động Khám phá (UDP Multicast Auto-Discovery)
- Mỗi AGV lắng nghe và định kỳ phát tín hiệu HELLO qua địa chỉ multicast `239.255.0.1` (cổng mặc định `9876` trong `UdpPeerDiscovery`, `19876` trong `AgvFleetSimulatorApp` UI, và `20156` trong `NodeCli`).
- Bản tin HELLO chứa: `nodeId`, `host`, `tcpPort`.

### 3.2. Quy tắc Chống trùng lặp kết nối (Duplicate Connection Prevention)
Để thiết lập mạng lưới Full-Mesh $O(N^2)$ giữa $N$ xe mà không bị mở 2 kết nối TCP song song giữa cùng một cặp xe:
- **Quy tắc bắt buộc**: Khi phát hiện node lân cận, chỉ node có `nodeId < peerId` mới được phép khởi tạo kết nối TCP Outbound (TCP Client) tới node có ID lớn hơn.
- Node có `nodeId > peerId` chỉ chờ kết nối Inbound từ node nhỏ hơn.

```mermaid
sequenceDiagram
    autonumber
    participant AGV1 as AGV Node 1 (ID: 1)
    participant UDP as Multicast Group (239.255.0.1)
    participant AGV2 as AGV Node 2 (ID: 2)

    AGV1->>UDP: UDP HELLO (NodeId: 1, Port: 9001)
    UDP->>AGV2: Nhận HELLO từ Node 1
    Note over AGV2: 2 > 1: Chờ Node 1 kết nối đến

    AGV2->>UDP: UDP HELLO (NodeId: 2, Port: 9002)
    UDP->>AGV1: Nhận HELLO từ Node 2
    Note over AGV1: 1 < 2: Chủ động kết nối TCP sang Node 2!

    AGV1->>AGV2: TCP SYN -> Connect (Port 9002)
    AGV1->>AGV2: PEER_DISCOVERY (0x01)
    AGV2->>AGV1: PEER_DISCOVERY (0x01)
    Note over AGV1,AGV2: Mesh Connection Established & Registered!
```

### 3.3. Định tuyến Thông điệp Overlay (`TopicRouter`)
- Hệ thống tích hợp một bộ định tuyến Pub/Sub Overlay nhẹ chạy trên các kết nối TCP Mesh:
  - Cho phép các module đăng ký theo dõi (subscribe) theo các topic cụ thể (`sys/ping`, `sys/pong`, `mutex/*`, `task/*`, ...).
  - Hỗ trợ khớp chủ đề chính xác, wildcard toàn phần (`"*"`) và wildcard tiền tố dạng `prefix/*` (như `mutex/*`, `task/*`).
  - **Cô lập lỗi (Fault Isolation)**: Khi một subscriber ném ra runtime exception trong quá trình xử lý gói tin, exception đó được ghi log lỗi và nuốt an toàn, bảo đảm các subscriber khác vẫn nhận được thông điệp mà không làm crash Netty EventLoop.

### 3.4. Bảng Giám sát Tọa độ Phi tập trung (`PeerPositionTable`)
- Mỗi AGV duy trì một bảng `PeerPositionTable` thread-safe lưu trữ vị trí tọa độ $(x, y)$, tọa độ đích $(targetX, targetY)$ và trạng thái (`AgentState`) của tất cả các xe lân cận.
- **Cơ chế Time-To-Live (TTL)**: Khi không nhận được gói tin `POSITION_UPDATE` (0x03) hoặc `HEARTBEAT` từ một xe quá thời gian hết hạn `Math.max(750 ms, heartbeatTimeoutMs)`, bản ghi của xe đó sẽ tự động bị loại bỏ khỏi danh sách vật cản động.
- **Tích hợp Dynamic A***: Pathfinder liên tục truy vấn các ô đang bị chiếm bởi các xe khác từ `PeerPositionTable` để đánh dấu là vật cản động tạm thời, giúp ngăn ngừa đối đầu trực diện trong hành lang hẹp từ khoảng cách xa.

---

## 4. Tầng Đồng thuận & Đồng bộ Phân tán (Layer 3)

### 4.1. Đồng hồ Logic Lamport (`LamportClock`)
- Đảm bảo tính thứ tự nhân quả (causal order) trong môi trường phân tán hoàn toàn:
  - Trước khi gửi tin hoặc có biến cố nội bộ: $L = L + 1$.
  - Khi nhận gói tin mang nhãn $L_{\text{recv}}$: $L = \max(L, L_{\text{recv}}) + 1$.

### 4.2. Thuật toán Ricart-Agrawala giải quyết Xung đột Ngã tư

```mermaid
sequenceDiagram
    autonumber
    participant AGV1 as AGV 1 (ID: 1, Clock: 10)
    participant AGV2 as AGV 2 (ID: 2, Clock: 10)

    Note over AGV1,AGV2: Cùng tranh chấp ô ngã tư "Intersection_A"
    par Đồng thời xin vào ngã tư
        AGV1->>AGV2: MUTEX_REQUEST (Cell: A, L: 10, ID: 1)
    and
        AGV2->>AGV1: MUTEX_REQUEST (Cell: A, L: 10, ID: 1)
    end

    Note over AGV1: So sánh ưu tiên: Clock bằng nhau (10 = 10)<br/>Nhưng ID 1 < 2 => AGV 1 thắng!<br/>Hoãn trả lời AGV 2 (đưa vào deferredQueue)
    Note over AGV2: So sánh ưu tiên: AGV 1 có ID nhỏ hơn<br/>=> AGV 2 thua!<br/>Gửi ngay MUTEX_REPLY cho AGV 1

    AGV2->>AGV1: MUTEX_REPLY (Cell: A)
    Note over AGV1: Thu đủ tất cả Reply => Chuyển trạng thái HELD!<br/>AGV 1 an toàn đi qua ngã tư.

    Note over AGV1: AGV 1 đi qua xong: releaseIntersection()<br/>Chuyển sang RELEASED và trả nợ Reply!
    AGV1->>AGV2: MUTEX_REPLY (Cell: A)
    AGV1->>AGV2: MUTEX_RELEASE (Cell: A)

    Note over AGV2: AGV 2 thu đủ Reply => Chuyển trạng thái HELD!<br/>AGV 2 an toàn đi qua ngã tư.
```

---

## 5. Tầng Đấu thầu Công việc Tự động - Contract Net Protocol (Layer 4)

### 5.1. Mô hình Vòng đời Trạng thái Tác tử (Agent State Machine)

Toàn bộ 7 trạng thái của tác tử AGV (`AgentState`) tương tác chặt chẽ theo sơ đồ:

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> BIDDING : Nhận TASK_ANNOUNCE (Pin > 15%)
    IDLE --> LOW_BATTERY_CHARGING : Pin <= 15% (Ngưỡng an toàn)
    IDLE --> MOVING : Lệnh điều phối di chuyển / Đã có lộ trình A*
    
    BIDDING --> BUSY : Nhận TASK_AWARD (Thắng thầu)
    BIDDING --> IDLE : Thua thầu / Chủ thầu crash / Hết hạn
    
    BUSY --> MOVING : Bắt đầu di chuyển lấy hàng / giao hàng
    MOVING --> WAITING_MUTEX : Gặp ngã tư (INTERSECTION) chờ MUTEX_REPLY
    WAITING_MUTEX --> MOVING : Thu đủ Reply (HELD) -> Đi qua ngã tư -> RELEASED
    
    MOVING --> BUSY : Đã tới điểm lấy/trả hàng nhưng chưa xong việc
    MOVING --> IDLE : Hoàn tất nhiệm vụ giao hàng
    
    LOW_BATTERY_CHARGING --> MOVING : Di chuyển đến trạm sạc gần nhất
    LOW_BATTERY_CHARGING --> IDLE : Pin sạc phục hồi > 15%
    
    IDLE --> CRASHED : Mô phỏng sự cố phần cứng / Mất nguồn
    BUSY --> CRASHED : Sự cố trong khi đang thực hiện nhiệm vụ
    MOVING --> CRASHED : Sự cố khi đang di chuyển
    WAITING_MUTEX --> CRASHED : Sự cố khi đang đợi ngã tư
    CRASHED --> IDLE : Khởi động lại (Reboot) thành công
```

#### Định nghĩa chi tiết 7 trạng thái `AgentState`:
1. **`IDLE`**: AGV rảnh rỗi, đỗ tại bãi hoặc trạm, sẵn sàng nhận nhiệm vụ mới hoặc nộp thầu.
2. **`BIDDING`**: AGV đã gửi gói thầu `TASK_BID` cho một đơn hàng và đang chờ kết quả phân bổ.
3. **`BUSY`**: AGV đã thắng thầu và được giao quyền phụ trách đơn hàng (`ASSIGNED`).
4. **`MOVING`**: Bánh xe AGV đang quay và xe di chuyển từng bước trên bản đồ kho.
5. **`WAITING_MUTEX`**: AGV dừng lại trước ngã tư, gửi `MUTEX_REQUEST` và chờ đủ phản hồi `MUTEX_REPLY`.
6. **`LOW_BATTERY_CHARGING`**: Mức pin $\le 15\%$, xe từ chối đấu thầu và tìm đường về trạm sạc.
7. **`CRASHED`**: Xe bị ngắt nguồn, treo tiến trình hoặc sập mạng (được kích hoạt để thử nghiệm khả năng tự phục hồi của đội xe).

### 5.2. Hàm Tính Toán Chi Phí Đấu Thầu Đa Tiêu Chí (Normalized Multi-Criteria Cost Function)

Mỗi xe AGV khi nhận bản tin phát thầu `TASK_ANNOUNCE` sẽ tự động tính toán hàm chi phí chuẩn hóa đa tiêu chí kết hợp cân bằng tải:

$$\text{Cost} = 0.45 \times \text{normDist} + 0.25 \times \text{normBattery} + 0.30 \times \text{costLoad}$$

Trong đó:
- $\text{normDist} = \min\left(1.0, \frac{d_{\text{pickup}}}{D_{\text{map}}}\right)$: Khoảng cách Manhattan chuẩn hóa tới điểm nhận hàng ($D_{\text{map}} = \text{mapWidth} + \text{mapHeight} = 40.0\text{m}$ mặc định trên lưới $24\times 16$, fallback $30.0\text{m}$). Trọng số $0.45$ ưu tiên xe ở gần; kết hợp $\text{normBattery} = \frac{100 - \text{pin}}{100}$ (trọng số $0.25$) và $\text{costLoad} = \min(1, \frac{\text{số việc 60s gần nhất}}{3})$ (trọng số $0.30$).
- $\text{normBattery} = \frac{100.0 - B}{100.0}$: Độ hao hụt pin chuẩn hóa từ mức pin hiện tại $B \in [0.0, 100.0]\%$. Trọng số $0.25$ phạt xe có pin yếu.
- $\text{costLoad} = \min\left(1.0, \frac{N_{\text{recent}}}{3.0}\right)$: Hệ số phạt phụ tải dựa trên số lượng đơn hàng xe đã trúng trong 60 giây gần nhất ($N_{\text{recent}}$). Trọng số $0.30$ giúp chia đều nhiệm vụ cho các xe trong đội, tránh tình trạng 1 xe gánh toàn bộ công việc.
- **Quy tắc an toàn pin**: Nếu $B \le 15.0\%$ (`LOW_BATTERY_THRESHOLD`), xe kiên quyết từ chối nộp thầu và tự động chuyển sang trạng thái `LOW_BATTERY_CHARGING` để quay về trạm sạc.

### 5.3. Bộ Điều Phối Tác Vụ Tự Động & Chế Độ 1 Chu Kỳ Mục Tiêu (`ContinuousTaskDriver`)

Để phục vụ trình diễn, kiểm thử và phân tích luồng dữ liệu P2P chuyên sâu:
1. **Trạng thái SẴN SÀNG khi khởi động (hoặc bấm `[R]` đặt lại)**:
   - 6 AGV khởi tạo với pin `100%` đỗ tại 6 trạm sạc `(0,1)`, `(0,2)`, `(0,13)`, `(0,14)`, `(23,1)`, `(23,2)` ở trạng thái `IDLE`, không tự di chuyển.
   - `ContinuousTaskDriver` mặc định tắt (`remainingCycles = 0`, `enabled = false`), banner hiện `"SẴN SÀNG - bấm Bắt đầu Auto Demo để chạy"`, nút điều khiển hiện **`▶ Bắt đầu Auto Demo`** (vẫn cho phép phát đơn thủ công).
2. **Các chế độ chạy sau khi bấm nút**:
   - **Chế độ 1 Chu kỳ Mục tiêu (mặc định khi bấm `▶ Bắt đầu Auto Demo` hoặc phím `[C]`)**: nút chuyển sang `⏹ Dừng chu kỳ`, hệ thống phát thầu đúng 1 đơn hàng mục tiêu; ngay khi xe hoàn thành (`COMPLETED`), hệ thống tự động dừng phát việc mới, hiển thị thông báo kết thúc chu kỳ và đổi nút thành **`▶ Chạy tiếp 1 chu kỳ`** để người dùng phân tích luồng gửi/nhận và các bản tin nhị phân.
   - **Chế độ Chạy liên tục (Continuous Mode)**: chọn trong menu tiện ích `⋯` để phát đơn liên tục không ngừng nghỉ; lúc này nút demo cho phép bật/tắt luân phiên giữa `⏹ Dừng Auto Demo` và `▶ Bắt đầu Auto Demo`.

### 5.4. Luồng Đấu Thầu Thích Ứng (Adaptive Auction Workflow)

```mermaid
sequenceDiagram
    autonumber
    participant Mgr as AGV 1 (Manager/Chủ thầu)
    participant AGV2 as AGV 2 (Gần: 4m, Pin: 10%)
    participant AGV3 as AGV 3 (Xa: 8m, Pin: 90%)

    Mgr->>Mgr: Tạo đơn hàng Task-1 (Pickup: 0,0)
    Mgr->>AGV2: TASK_ANNOUNCE (Task-1, Pickup: 0,0)
    Mgr->>AGV3: TASK_ANNOUNCE (Task-1, Pickup: 0,0)

    Note over AGV2: Pin 10% <= 15% (Ngưỡng an toàn!)<br/>Từ chối thầu -> Chuyển sang LOW_BATTERY_CHARGING
    Note over AGV3: Pin 90% > 15%, Trạng thái IDLE<br/>Tính Cost đa tiêu chí chuẩn hóa<br/>Chuyển sang BIDDING

    AGV3->>Mgr: TASK_BID (Task-1, Cost, Pin: 90%)
    Note over Mgr: Chờ hết Auction Timeout (500ms)<br/>Thu thập danh sách Bids<br/>AGV 3 có Cost tối ưu nhất!

    Mgr->>AGV2: TASK_AWARD (Task-1, Winner: AGV 3)
    Mgr->>AGV3: TASK_AWARD (Task-1, Winner: AGV 3)

    Note over AGV3: Trúng thầu! Chuyển trạng thái sang BUSY<br/>Bắt đầu di chuyển thực thi nhiệm vụ.
```

### 5.4. Cơ chế Chịu lỗi khi Node Sập (Fault-Tolerance & Re-Auctioning)

```mermaid
sequenceDiagram
    autonumber
    participant Mgr as AGV 1 (Manager)
    participant Contractor as AGV 2 (Contractor đang giữ Task-1)

    Note over Contractor: AGV 2 gặp sự cố phần cứng / Mất nguồn đột ngột!
    Mgr->>Contractor: HEARTBEAT (3 lần không có phản hồi)
    Note over Mgr: Heartbeat Timeout (1500ms)<br/>Phát hiện AGV 2 đã ngắt kết nối (onPeerDropped)
    Note over Mgr: Kiểm tra: AGV 2 đang giữ Task-1 (Status: ASSIGNED)<br/>Tự động tái phát thầu đơn hàng: announceTask(Task-1)!
    Mgr->>Mgr: Task-1 quay về AUCTIONING<br/>Phát broadcast TASK_ANNOUNCE ra toàn mạng lưới mới.
```

---

## 6. Tầng Điều hướng Dynamic A* và Mô phỏng Trực quan JavaFX 2D (Layer 5)

### 6.1. Thuật toán Dynamic A* Pathfinding (`DynamicAStarPathfinder`)
- Tìm kiếm đường đi ngắn nhất không va chạm từ `(startX, startY)` đến `(goalX, goalY)`:
  $$f(n) = g(n) + h(n)$$
  - $g(n)$: Chi phí thực tế tích lũy từ điểm xuất phát (1.0 đơn vị mỗi bước).
  - $h(n) = |n.x - \text{goal}.x| + |n.y - \text{goal}.y|$: Manhattan heuristic phù hợp cho chuyển động trực giao 4 hướng.
- Tránh vật cản tĩnh: Kệ hàng (`OBSTACLE`) trong kho.
- Tránh vật cản động: Vị trí của các xe AGV khác đang dừng đỗ (`dynamicObstacles`).

### 6.2. Vòng đời Điều phối AGV Robot (`AgvRobot`)
```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> BIDDING : Nhận TASK_ANNOUNCE & Chi phí hợp lệ
    IDLE --> LOW_BATTERY_CHARGING : Pin <= 15% (Ngưỡng an toàn)
    
    BIDDING --> MOVING : Thắng thầu (TASK_AWARD) -> A* tới Pickup
    BIDDING --> IDLE : Thua thầu
    
    MOVING --> WAITING_MUTEX : Gặp ô ngã tư chưa có quyền
    WAITING_MUTEX --> MOVING : Nhận đủ MUTEX_REPLY (HELD)
    
    MOVING --> IDLE : Giao hàng xong tại Goal
    LOW_BATTERY_CHARGING --> IDLE : Đã sạc đầy tại trạm
```

### 6.3. Kiến trúc Giao diện Trung tâm Điều hành Doanh nghiệp (Enterprise FMS Dashboard - `AgvFleetSimulatorApp`)
Ứng dụng giao diện JavaFX 21 được module hóa thành các panel chuyên trách:
- **`MetricsPanel`**:
  - Giám sát thời gian thực: Va chạm đo đạc khách quan (`Ground-Truth Collisions` hiển thị số cực lớn), Số task hoàn thành / thất bại, Thời gian chờ Mutex trung bình (sliding window), Tốc độ thông điệp (msgs/s), Phân vị độ trễ ping/pong ($p50/p95$), Số peer đang hoạt động.
  - Cập nhật định kỳ 1 giây/lần không làm nghẽn FX Application Thread.
- **`WireTrafficPanel`**:
  - Bảng `TableView` thời gian thực hiển thị từng frame mạng: Thời gian, Lamport Clock, Opcode (badge màu nhận diện), From $\to$ To, Chi tiết cell/task.
  - Bộ đệm vòng thread-safe tối đa 2000 dòng.
  - Điều khiển: Bộ lọc theo Opcode, Bộ lọc theo Node ID, Nút Tạm dừng (Pause/Resume), Nút Xuất CSV.
- **`ScenarioBannerOverlay`**:
  - Khi chọn kịch bản S1/S2/S3, hệ thống dựng xe ở trạng thái SẴN SÀNG (đứng yên, đóng băng vòng vật lý) và hiển thị nút `▶ Bắt đầu kịch bản` cùng các nút biến thể; chỉ khi bấm bắt đầu mới chạy các bước và bật đồng hồ 30s.
  - Banner hiển thị hướng dẫn từng bước trên đầu màn hình khi kịch bản chạy (với biến thể `Crash Holding Mutex`, xe hỏng nằm yên như vật cản tĩnh để xe khác nhả khóa và đi vòng tránh).
  - Thẻ kết quả xuất hiện khi kết thúc kịch bản, hiển thị `PASS` / `FAIL` kèm thống kê chi tiết.
- **Bản đồ Canvas 2D Digital Twin Trực quan hóa Thuật toán**:
  - Trực quan hóa trạng thái ngã tư: `RELEASED` (xám), `WANTED` (vàng nhấp nháy), `HELD` (đỏ kèm nhãn xe đang giữ). Mũi tên nét đứt vẽ từ xe hoãn sang xe đang giữ.
  - Trực quan hóa phiên đấu thầu CNP: Nét đứt nối từ chủ thầu tới các xe nộp thầu kèm giá thầu; viền phát sáng xanh lá bo quanh xe trúng thầu.
  - Trực quan hóa chất lượng mạng P2P Mesh: Đường nối xanh lá (tốt), vàng (trễ $>1$ chu kỳ), đỏ nét đứt (nghi ngờ ngắt kết nối).
- **Thanh Điều khiển & Chế độ Thuyết trình**:
  - Slider điều chỉnh tốc độ mô phỏng từ $0.25\times$ đến $4.0\times$.
  - Nút Tạm dừng toàn đội xe, Nút Xuất báo cáo (CSV Metrics + CSV Wire Log).
  - Phím tắt tiện lợi: `1`, `2`, `3` chuẩn bị kịch bản về trạng thái SẴN SÀNG (bấm `▶ Bắt đầu kịch bản` hoặc `Enter` để chạy), `Space` tạm dừng, `R` đặt lại mô phỏng, `F11` bật Chế độ Thuyết trình (phóng to Canvas, ẩn panel phụ).

---

## 7. Tổng hợp Bộ Kiểm thử Đã Xác Thực (Verification & Test Suite)

Dự án hiện có **135 bài kiểm thử hoàn chỉnh** trên 47 test suite (Unit Tests, Integration Tests, Fault-Tolerance & UI Scenario Tests), tỷ lệ đạt **100% (135/135 PASSED, 0 Failures)**:

```
[INFO] Results:
[INFO] Tests run: 135, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

| Tầng | Lớp Test | Số lượng Test | Nội dung kiểm thử chính |
| :--- | :--- | :---: | :--- |
| **Layer 1: Codec** | `AgvCodecTest` | 10 | Mã hóa/giải mã, dính gói, vỡ gói, CRC32 phủ 32B header + payload, lật 1 bit senderId/Lamport bị CorruptedFrameException. |
| **Layer 2: Mesh** | `P2PMeshIntegrationTest` | 3 | Tự khám phá 3 node Full-Mesh, Broadcast ứng dụng, Phát hiện node crash qua Heartbeat timeout. |
| **Layer 2: Mesh** | `PeerSessionControlPriorityTest` | 1 | Khi kênh chưa writable, gói điều khiển (`MUTEX_REPLY`) vẫn được ghi còn `POSITION_UPDATE` bị bỏ qua. |
| **Layer 2: Diag** | `PingPongTest` | 3 | Gửi PING (0x04) và nhận phản hồi PONG (0x05) đo RTT hai chiều trên kết nối Netty thật. |
| **Layer 2: Overlay**| `TopicRouterTest` | 6 | Khớp chủ đề chính xác, khớp wildcard `"*"` và `"prefix/*"` (`mutex/*`, `task/*`), cô lập lỗi thuê bao (fault-isolation). |
| **Common / Log** | `Slf4jFormatSpecifierTest` | 1 | Kiểm tra toàn bộ mã nguồn không dùng format specifier SLF4J không hợp lệ như `{.2f}`. |
| **Layer 3: Clock** | `LamportClockTest` | 3 | Tăng tiến đồng hồ nội bộ, Cập nhật đồng hồ Lamport với timestamp lớn hơn/nhỏ hơn. |
| **Layer 3: Mutex** | `MutexPayloadTest` | 3 | Serialize/deserialize nhị phân cho `MutexRequestPayload`, `MutexReplyPayload`, `MutexReleasePayload`. |
| **Layer 3: Mutex** | `RicartAgrawalaTest` | 3 | Mạng 1 node tự cấp quyền, 2 node đối đầu phân giải theo Lamport & ID (0 deadlock), Node crash tự giải phóng. |
| **Layer 3: Mutex** | `LateJoiningPeerMutexTest` | 1 | Peer C tham gia muộn vẫn phải được hỏi `MUTEX_REQUEST` trước khi A chuyển sang `HELD`. |
| **Layer 3: Mutex** | `NodeCrashAndFreezeMutexTest` | 2 | Xe sập khi đang HELD ngã tư, Xe bị đóng băng mạng (heartbeat timeout) tự nhả ngã tư. |
| **Layer 4: CNP** | `CnpPayloadTest` | 5 | Round-trip nhị phân `TaskAnnouncePayload`, `TaskBidPayload`, `TaskAwardPayload`, `TaskCompletePayload`. |
| **Layer 4: CNP** | `CnpAuctionTest` | 5 | Phạt pin yếu ($\le 15\%$) đi sạc; Đa xe nộp thầu chọn min cost; Xe `BUSY` bỏ qua đấu thầu; Tái phát thầu khi thầu phụ crash. |
| **Layer 4: CNP** | `FairTaskAllocationTest` | 1 | Phân bổ 60 đơn cho 6 xe đa dạng pin bảo đảm cân bằng tải và xe pin yếu từ chối nộp thầu. |
| **Layer 4: CNP** | `BiddingStuckResolutionTest` | 3 | Không có xe nào nộp thầu (0 bids) phát Negative Award và hoàn nguyên trạng thái. |
| **Layer 4: CNP** | `TaskCompletionFaultToleranceTest`| 1 | Đơn hàng đã COMPLETED không bị tái phát thầu nhầm khi xe hoàn thành bị crash sau đó. |
| **Layer 5: Map** | `GridMapTest` | 3 | Kích thước bản đồ, phân loại ô (Obstacle, Intersection, Dock), sinh bản đồ kho mẫu 24x16. |
| **Layer 5: Path** | `AStarPathfinderTest` | 5 | Đường thẳng, vòng qua kệ hàng tĩnh, tránh xe đỗ động, bao vây không lối đi, điểm xuất phát trùng đích. |
| **Layer 5: Spatial**| `PeerPositionTableTest` | 4 | Bảng vị trí động, hết hạn TTL theo timeout, hỗ trợ A* né vật cản động phân tán. |
| **Layer 5: Safe** | `HeadOnCorridorCollisionTest` | 1 | Hai xe đi ngược chiều trong hành lang hẹp tự né tránh không đâm nhau. |
| **Layer 5: Safe** | `HeadOnOpenCorridorLivelockTest` | 1 | Hai xe đối đầu giữa `(3,2)` và `(6,2)` tới đích trong tối đa 40 tick không trùng ô hay hoán đổi vị trí. |
| **Layer 5: Node** | `AgvNodeRecoverTest` | 1 | Chuỗi `start -> stop -> start -> announceTask` không ném `RejectedExecutionException` và đấu thầu thành công. |
| **Layer 5: Agent** | `AgvRobotBatterySafetyTest` | 3 | Xe pin yếu không bị kẹt khi nhận thông báo thầu, tự về trạm sạc hoặc hoàn thành đơn đang chạy trước khi sạc. |
| **Layer 5: Agent** | `AgvRobotChargingDockTest` | 5 | Xe rời trạm hoặc đi ngang trạm sạc không bị kẹt, tự về sạc đạt $\ge 95\%$ khi được gọi về, pin yếu hoặc đỗ sẵn tại trạm. |
| **Layer 5: Agent** | `AgvRobotRecoverTest` | 2 | `recover()` sau `crash()` đưa mutex từ `HELD` về `RELEASED` trước khi khởi động lại và xóa đơn cũ cùng các cờ trạng thái. |
| **Layer 5: Agent** | `CrashedRobotObstacleAvoidanceTest` | 1 | Xe 2 đi vòng tránh xe 1 sập tại ngã tư `(7,6)`, giải phóng mutex `(7,6)` về `RELEASED` và đi qua được `(7,6)` sau khi xe 1 reboot. |
| **CLI** | `NodeCliTest` | 4 | Phân tích tham số CLI, cờ `--help`, vòng đời lệnh và ghép mesh/đấu thầu giữa 2 node qua CLI. |
| **CLI** | `NodeCliMutexNonBlockingTest` | 1 | Hai node CLI giữ kết nối ổn định trong và sau khi giữ khóa mutex 3 giây không chặn luồng mạng. |
| **CLI** | `NodeCliTaskExecutionTest` | 1 | Node CLI hoàn thành đơn thắng thầu sau ~5 giây, báo chủ thầu, về `IDLE` và đấu thầu tiếp được. |
| **Headless** | `AutoDemoHeadlessTest` | 1 | Mô phỏng Auto Demo không giao diện với 5 AGV tạo và hoàn thành $\ge 2$ đơn với 0 va chạm. |
| **Headless** | `FreeRunningSmokeHeadlessTest` | 1 | Chạy thử 20 giây với 5 AGV và 3 đơn đồng thời đạt $\ge 3$ đơn xong, 0 va chạm, không lỗi frame. |
| **Benchmarks** | `BenchmarkSmokeTest` | 4 | Kiểm thử khói độc lập cho LatencyBenchmark, CodecThroughputBenchmark, MeshThroughputBenchmark. |
| **Scenarios** | `ScenarioRunnerSmokeTest` | 2 | Kiểm thử kịch bản S2 (Adaptive Auction 5 xe) và S3 (Fault Tolerance 3 biến thể crash). |
| **UI Driver** | `ContinuousTaskDriverTest` | 2 | Chế độ 1 chu kỳ tự tạm dừng khi hoàn thành 1 đơn và `triggerSingleCycle` cho chạy tiếp đúng 1 chu kỳ. |
| **UI Driver** | `ContinuousTaskDriverSmokeTest` | 1 | Chạy `ContinuousTaskDriver` headless 6 node tối đa 30 giây: hoàn thành $\ge 5$ đơn, mọi xe đều di chuyển, 0 va chạm. |
| **UI Layout** | `MapScaleHelperTest` | 3 | Tính `cellSize` theo vùng trống, ánh xạ tọa độ chuột sang ô lưới và kiểm tra co giãn bố cục cửa sổ `1100x650`. |
| **UI Dialog** | `AgvIdValidationTest` | 1 | `validateAgvId` từ chối ID rỗng, không phải số, $\le 0$, trùng lặp và chấp nhận ID hợp lệ. |
| **UI Loop** | `PhysicsLoopControllerTest` | 3 | Gọi `restart` nhiều lần vẫn giữ đúng 1 ticker ~4 Hz, bắt tốc độ rời rạc và tạm dừng khi Pause. |
| **UI Metrics** | `FleetMetricsCollectorTest` | 4 | Ground-truth collision calculation, Mutex wait sliding window, Ping/Pong latency percentiles, CSV export. |
| **UI Traffic** | `WireTrafficLogTest` | 8 | Buffer vòng 2000 dòng, Bộ lọc Opcode/Node, Pause/Resume, Định dạng file CSV. |
| **UI Scenarios**| `UiScenarioTest` | 3 | Khởi tạo và điều phối các kịch bản S1 (Head-on), S2 (Adaptive Auction), S3 (Crash recovery). |
| **UI Scenarios**| `UiScenarioControllerTest` | 3 | Theo dõi stepper tiến trình, trả `FAIL` khi hết thời gian và `PASS` khi S1 hoàn thành với 0 va chạm. |
| **UI Scenarios**| `S3EvaluationAndReallocationTest` | 4 | Chấm PASS/FAIL thật cho S1, Freeze Network, Hard Crash và chứng minh `CnpEngine` tự tái phát thầu cho AGV 3. |
| **UI Scoreboard**| `CnpScoreboardDataTest` | 3 | Bảng đấu thầu CNP và nhãn từ chối hiển thị đúng mã đơn, người phát thầu, % pin thật (76%/79% không bị từ chối, $\le 15\%$ không có thầu mới từ chối) và "Không nộp thầu" sau khi chốt thắng. |
| **UI Metrics** | `GroundTruthCollisionCrashedTest` | 1 | Bộ đo va chạm ground-truth tính va chạm giữa xe sống và xe sập trong ngưỡng `0.70` ô, bỏ qua cặp hai xe cùng sập. |
| **UI Startup** | `InitialFleetReadyStateTest` | 2 | 6 xe khởi tạo với pin `100%` tại đúng 6 trạm sạc mặc định, và `autoDriver` khởi động ở trạng thái tắt (`enabled=false`, `remainingCycles=0`). |
| **UI Scenarios**| `PendingScenarioStarterTest` | 6 | Chuẩn bị/bắt đầu kịch bản chạy đúng 1 lần rồi xóa, `prepare` thay thế bản cũ, `cancel` chặn chạy, và `shouldSkipPhysicsTick` đóng băng tick khi `paused` hoặc đang chờ kịch bản. |
| **Tổng cộng** | *(47 test suites)* | **135** | **Toàn bộ 135 bài test đều PASSED 100%, không sử dụng Thread.sleep (dùng Awaitility).** |

---

## 8. Giả định và Giới hạn Thiết kế (Assumptions & Limitations)

### 8.1. Giả định Kênh truyền thông Tin cậy & Có Thứ tự (Reliable FIFO Channels)
Hệ thống giả định kênh truyền thông điểm-tới-điểm giữa hai AGV bất kỳ là tin cậy và đảm bảo thứ tự (FIFO) thông qua giao thức TCP (Netty TCP Sockets). Gói tin không bị suy hao hoặc đảo thứ tự trong điều kiện kết nối hoạt động bình thường.

### 8.2. Giới hạn của Bộ phát hiện lỗi Heartbeat (Unreliable Failure Detector $\diamond\mathcal{P}$)
Cơ chế phát hiện node hỏng kết hợp hai lớp: khi kết nối TCP bị đóng (`channelInactive`), hệ thống phát hiện và loại bỏ peer ngay lập tức; đối với trường hợp peer im lặng/đóng băng mạng, `HeartbeatController` dùng heartbeat định kỳ và timeout (`500 ms` / `1500 ms` mặc định, `400 ms` / `1500 ms` trong `AgvFleetSimulatorApp`, `1000 ms` / `5000 ms` trong `MeshThroughputBenchmark` và `ScenarioRunner`).
- **Hệ quả phân tán**: Đây là một Unreliable Failure Detector thuộc lớp $\diamond\mathcal{P}$ (Eventually Perfect). Trong môi trường mạng có độ trễ biến động mạnh, phân mảnh mạng (network partition) hoặc hiện tượng GC Pause kéo dài vượt quá timeout, detector có thể nghi ngờ sai một node còn sống là đã chết (*false positive suspicion*).
- **Rủi ro an toàn của Ricart-Agrawala**: Nếu một node $A$ đang chiếm giữ ngã tư (`HELD`), nhưng bị các peer khác nghi ngờ nhầm là đã chết do chậm Heartbeat và loại bỏ khỏi danh sách `pendingReplies`, node $B$ đang `WANTED` có thể tự động cấp quyền vào ngã tư cho chính nó. Khi đó, tính an toàn (*Safety Property*) của thuật toán loại trừ tương hỗ có thể bị vi phạm (2 xe cùng vào ngã tư). Do đó, trong môi trường công nghiệp thực tế, cần kết hợp cảm biến tiệm cận LiDAR/radar phần cứng độc lập.

### 8.3. Quy mô Hệ thống Khuyến nghị (Design Scale: 5–20 Nodes)
- **Độ phức tạp thông điệp $O(N)$**: Mỗi lần xin vào một ngã tư, thuật toán Ricart-Agrawala yêu cầu gửi bản tin `MUTEX_REQUEST` tới tất cả $N-1$ peer và thu thập đủ $N-1$ bản tin `MUTEX_REPLY`, tạo ra chi phí $2(N-1)$ thông điệp cho mỗi lần vào Critical Section.
- **Tô-pô Full-Mesh $O(N^2)$**: Mạng lưới yêu cầu duy trì $N(N-1)/2$ kết nối TCP song công. Quy mô thiết kế tối ưu của hệ thống thuần P2P này là từ **5 đến 20 AGV** hoạt động đồng thời trong cùng một phân khu kho hàng. Khi mở rộng vượt quá 50 xe, cần kiến trúc phân cụm (Clustering / Multi-Zone Mesh) để giới hạn phạm vi đồng thuận ngã tư.

### 8.4. Kiểm chứng Va chạm Vật lý Thực tế (Ground-Truth Collision Verification)
- Thay vì chỉ tin cậy vào trạng thái logic phân tán, hệ thống tích hợp bộ giám sát va chạm thực tế (**Ground-Truth Collision Detector**) chạy độc lập ở simulator:
  - Bán kính vẽ hiển thị thân xe AGV trên bản đồ: $R = 0.40\text{ ô}$.
  - Ngưỡng phát hiện va chạm ground-truth (khoảng cách tâm hai xe): $d = \sqrt{(x_1 - x_2)^2 + (y_1 - y_2)^2} < 0.70\text{ ô}$.
  - Toàn bộ kết quả kiểm thử kịch bản S1/S2/S3 đều lấy số liệu từ detector này làm thước đo chứng minh hệ số va chạm bằng 0 (Zero Collisions).

---

## 9. Giới hạn đã biết

- **Chủ thầu sập sau khi giao việc:** Nếu node phát thầu (announcer) sập sau khi gửi `TASK_AWARD`, đơn hàng đang chạy không có cơ chế bầu chủ thầu thay thế để theo dõi tiếp.
- **Đánh đổi của cơ chế phát hiện rớt peer bằng heartbeat:** Khi mạng chậm kéo dài vượt `heartbeatTimeoutMs` (mặc định `1500 ms`), một node còn sống có thể bị đánh dấu timeout nhầm — đây là đánh đổi chủ đích giữa tính không treo (liveness) và tính an toàn tuyệt đối.
- **`MUTEX_REPLY` không mang mã yêu cầu:** Giao thức giả định kênh TCP giữa hai peer giữ đúng thứ tự FIFO và loại bỏ peer nếu mất kết nối; không có `requestId` riêng để đối chiếu reply cũ nếu xảy ra trễ bất thường.
- **Chế độ CLI (`NodeCli`) chỉ giả lập thực thi:** Khi thắng thầu trên CLI, node giả lập làm đơn trong `5 giây` rồi trả `TASK_COMPLETE` và in `[TASK DONE]`, không chạy mô phỏng vật lý trên lưới.
- **UDP Multicast trong mạng thực:** Cơ chế khám phá peer qua multicast (`239.255.0.1`) chưa mã hóa và có thể bị chặn bởi tường lửa hoặc cấu hình router ở một số môi trường mạng.
