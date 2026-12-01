# Real-Time Protocol Choice: Where We Use MQTT vs. WebSocket (and Why)

Tracer uses **both MQTT and WebSocket (STOMP)** intentionally—each for the exact client type where it excels—plus an HTTP REST fallback.

---

## 1. Decision Summary

| Traffic Path | Protocol Used | Why |
| :--- | :--- | :--- |
| **Driver Flutter App → Mosquitto → `tracking-service`** | **MQTT** (`tcp://...:1883`, topic `tracer/trips/{tripId}/location`) | Minimal packet overhead, battery-friendly keepalive, automatic reconnect over flaky mobile 3G/4G networks. |
| **Employee Flutter App ← Mosquitto (live ferry marker)** | **MQTT** (subscribe `tracer/trips/{tripId}/location`) | One-to-many broker fan-out directly to riders without waking up or overloading application HTTP threads. |
| **`tracking-service` → React Admin Web Portal** | **WebSocket (STOMP)** (`/tracking-service/ws`, `/topic/admin/fleet`) | Browser-native, authenticated with the admin's `auth-service` JWT on STOMP `CONNECT` (`WebSocketConfig`), no MQTT broker credentials exposed in browser JS. |
| **Fallback / Initial Snapshot** | **HTTP REST** (`POST /driver/trips/{tripId}/location`, `GET /admin/tracking/live`, `GET /employee/my-way`) | Works behind restrictive corporate firewalls/proxies where port `1883` is blocked and gives instant initial map state before the next real-time tick. |

---

## 2. Why Not WebSocket Everywhere?
- Maintaining thousands of stateful WebSocket connections directly inside Spring MVC (`tracking-service`) for mobile GPS streaming consumes more JVM threads/memory and suffers on unstable cellular handoffs compared to a dedicated C/Erlang MQTT broker (Eclipse Mosquitto / EMQX).
- MQTT QoS and tiny 2-byte fixed headers are purpose-built for continuous GPS telemetry on mobile devices.

## 3. Why Not MQTT-over-WebSocket Directly in the React Admin Portal?
- Connecting the React browser straight to Mosquitto (`ws://localhost:9001`) would either require anonymous broker access (insecure for fleet-wide data) or duplicating JWT/role checks inside a custom Mosquitto auth plugin.
- Routing Admin Portal live map updates through `tracking-service` over **STOMP WebSocket** lets Spring Security validate the `Bearer <JWT>` and `ROLE_ADMIN` authority cleanly using the exact same `JwtDecoder` as REST endpoints.

---

## 4. Real-Time Pipeline Flow

```mermaid
flowchart LR
    Drv["Driver Flutter App (GPS)"] -->|"MQTT PUBLISH tracer/trips/{id}/location"| Broker["Mosquitto MQTT (:1883)"]
    Broker -->|"MQTT Subscribe"| Emp["Employee Flutter App (Live Map)"]
    Broker -->|"MqttLocationSubscriber"| Track["tracking-service (:8082)"]
    Track -->|"Check pickup/dropoff window"| Eval["ScheduleWindowEvaluator"]
    Eval -->|"Save 15m TTL"| Redis["Redis"]
    Eval -->|"STOMP /topic/admin/fleet"| Admin["Admin React Portal"]
    Eval -->|"ETA <= 5 min (Redis SETNX dedupe)"| Kafka["Kafka (tracer.tracking.ferry-arriving)"]
    Kafka -->|"Send Push + Email"| Noti["noti-service (:8083)"]
```
