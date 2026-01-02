# JVM Memory Leak Lab with OpenTelemetry

This project is a small observability lab to experiment with JVM memory behavior (including leaks) using:

- Spring Boot 3 / Java 17 (Maven)
- OpenTelemetry Java agent (auto-instrumentation)
- OpenTelemetry Collector (OTLP in, Prometheus out)
- Prometheus
- Grafana (pre-provisioned JVM dashboard)

Everything runs via `docker compose`.

---

## 1. Running the stack

From the repository root:

```bash
docker compose build
docker compose up
```

Services:

- App: http://localhost:8080
- Grafana: http://localhost:3000 (admin / admin)
- Prometheus: http://localhost:9090

Grafana dashboard:

- Folder: **JVM**
- Dashboard: **JVM Memory Overview**

---

## 2. Memory load APIs and modes

The Spring Boot app exposes memory load endpoints:

- `GET /memory/start?mode=A`
- `GET /memory/start?mode=B`
- `GET /memory/stop`
- `GET /memory/burst?chunks=N`

### Mode A – Leaky (true leak)

- Endpoint:
  - `GET /memory/start?mode=A`
- Behavior:
  - Starts a background task that allocates fixed-size `byte[]` chunks (5 MB) every second.
  - Each chunk is appended to a list that is **never cleared**.
  - Over time, heap usage will grow and remain high, potentially leading to `OutOfMemoryError`.
- Stopping:
  - `POST /memory/stop` stops the background tasks, but **does not clear** the accumulated list.
  - This simulates a true leak where references are retained indefinitely.

### Mode B – Releasable (heavy but non-leaky)

- Endpoint:
  - `GET /memory/start?mode=B`
- Behavior:
  - Starts a background task that allocates 5 MB chunks every second.
  - Chunks are stored in a list, but the list is periodically **cleared** once it exceeds a size threshold.
  - Memory is therefore reclaimable by GC; heap usage should oscillate but stay bounded.
- Stopping:
  - `POST /memory/stop` cancels the tasks and clears the releasable list.

These two modes let you compare **healthy high allocation** vs **actual leak** patterns in JVM metrics and Grafana.

In addition, there is a **burst allocation** endpoint:

- `GET /memory/burst?chunks=N`

This performs a synchronous allocation of `N` chunks (each currently 100 MB) into the same leaky list used by Mode A. It is useful when you want to very quickly fill the heap and force an `OutOfMemoryError` for testing. Use with caution: large `chunks` values can crash the app immediately.

---

## 3. Metrics pipeline

Flow:

1. Spring Boot app (with OTEL Java agent) exports metrics via OTLP to the OTEL Collector.
2. OTEL Collector exposes a Prometheus endpoint on `:9464`.
3. Prometheus scrapes the Collector.
4. Grafana reads from Prometheus and visualizes JVM metrics.

Key pieces of configuration:

- App container:
  - Java agent mounted from host: `./otel/opentelemetry-javaagent.jar -> /otel/opentelemetry-javaagent.jar`
  - `JAVA_TOOL_OPTIONS=-javaagent:/otel/opentelemetry-javaagent.jar`
  - `OTEL_EXPORTER_OTLP_ENDPOINT=http://otel-collector:4317`
- OTEL Collector:
  - OTLP receiver (gRPC + HTTP)
  - Prometheus exporter on `:9464`
- Prometheus:
  - Scrapes `otel-collector:9464`
- Grafana:
  - Default Prometheus datasource pointing at `http://prometheus:9090`
  - JVM dashboard provisioned from JSON.

In Prometheus metrics, the app is typically identified via:

- `exported_job="memory-lab"`

The collector converts resource attributes to these Prometheus labels.

---

## 4. JVM memory metrics

The OpenTelemetry Java agent exposes several JVM memory metrics. The most relevant ones in this lab are:

All of these are available for different memory regions (heap vs non-heap) and pools via labels such as:

- `jvm_memory_type` – e.g. `heap`, `non_heap`
- `jvm_memory_pool_name` – e.g. `G1 Eden Space`, `CodeHeap 'non-nmethods'`
- `exported_job` – here: `memory-lab`

### 4.1 `otel_jvm_memory_used_bytes`

- **Meaning:** Current bytes **in use** in the given memory region.
- **Typical filter (heap):**
  - `otel_jvm_memory_used_bytes{exported_job="memory-lab", jvm_memory_type="heap"}`
- **Interpretation:**
  - How much of the heap is currently occupied by live objects.
  - Under a leak (Mode A), this tends to trend upwards over time and does not return to a stable baseline after GC.

### 4.2 `otel_jvm_memory_committed_bytes`

- **Meaning:** Bytes that the JVM has **committed** from the OS for that region.
- **Typical filter (heap):**
  - `otel_jvm_memory_committed_bytes{exported_job="memory-lab", jvm_memory_type="heap"}`
- **Interpretation:**
  - Memory already reserved from the OS and available for the JVM to use without further OS allocations.
  - Always `>= used` and `<= limit`.
  - Roughly corresponds to how much heap is actually allocated at the OS level.

### 4.3 `otel_jvm_memory_limit_bytes`

- **Meaning:** Upper limit for that memory region.
- **Typical filter (heap):**
  - `otel_jvm_memory_limit_bytes{exported_job="memory-lab", jvm_memory_type="heap"}`
- **Interpretation:**
  - The maximum heap size allowed by the JVM and (if applicable) the container’s memory limits.
  - For heap, this approximates the configured `-Xmx` (max heap) subject to container constraints.
  - If `used` and `committed` approach `limit`, the application is close to exhausting available heap.

### 4.4 `otel_jvm_memory_used_after_last_gc_bytes`

- **Meaning:** Heap usage **immediately after the last GC**.
- **Typical filter (heap):**
  - `otel_jvm_memory_used_after_last_gc_bytes{exported_job="memory-lab", jvm_memory_type="heap"}`
- **Interpretation:**
  - Amount of live data that survives GC.
  - Under healthy conditions, this value oscillates but stays within a band.
  - Under a leak, this value drifts upwards over time even though GC is occurring.

This metric is especially useful for leak debugging because it removes transient allocations and focuses on what actually stays alive.

---

## 5. Relation to `-Xms` and `-Xmx`

If you configure the JVM with `-Xms` (initial heap size) and `-Xmx` (maximum heap size), you will see the effect in the **values** of the above metrics (not necessarily new metric names):

- **`-Xmx` (max heap)**
  - Influences `otel_jvm_memory_limit_bytes{..., jvm_memory_type="heap"}`.
  - A larger `-Xmx` means a higher heap limit; the `limit_bytes` line moves up.

- **`-Xms` (initial heap)**
  - Influences `otel_jvm_memory_committed_bytes{..., jvm_memory_type="heap"}` at startup.
  - Initial committed heap is typically close to `Xms` and may grow towards `Xmx` as the JVM needs more memory.

In all cases:

- `used_bytes <= committed_bytes <= limit_bytes`

A leak is best detected by watching:

- `used_bytes` and `used_after_last_gc_bytes` moving steadily upward over time.
- Their relationship to `committed_bytes` and `limit_bytes` as they approach the cap.

---

## 6. Using the lab to study leaks

1. Start the stack with `docker compose up`.
2. Open Grafana (http://localhost:3000), go to **JVM / JVM Memory Overview**.
3. Watch heap metrics for a baseline.
4. Trigger Mode B (releasable load):
   - `POST http://localhost:8080/memory/start?mode=B`
   - Observe `used_bytes` oscillating within a band; `used_after_last_gc_bytes` should not drift steadily upward.
5. Stop: `GET http://localhost:8080/memory/stop`.
6. Trigger Mode A (leaky):
   - `GET http://localhost:8080/memory/start?mode=A`
   - Observe `used_bytes` and `used_after_last_gc_bytes` trending upward over time, approaching `committed_bytes` and eventually `limit_bytes`.

By comparing these patterns to your real application, you can distinguish between

- genuinely leaky behavior (survivor data grows over time), and
- high but healthy allocation patterns (high churn but stable post-GC baseline).

---

## 7. Grafana panels for heap analysis

The JVM dashboard includes two additional panels that help you understand heap behavior in detail.

### 7.1 Heap Used / Committed / Limit

Panel: **"Heap Used / Committed / Limit (bytes)"**

Queries (all filtered to `exported_job="memory-lab"` and `jvm_memory_type="heap"`):

- Used:
  - `otel_jvm_memory_used_bytes{exported_job="memory-lab", jvm_memory_type="heap"}`
- Committed:
  - `otel_jvm_memory_committed_bytes{exported_job="memory-lab", jvm_memory_type="heap"}`
- Limit:
  - `otel_jvm_memory_limit_bytes{exported_job="memory-lab", jvm_memory_type="heap"}`

Interpretation:

- **Used** shows current live heap.
- **Committed** shows how much heap the JVM has reserved from the OS.
- **Limit** shows the effective maximum heap (roughly `-Xmx`, adjusted for container constraints).

This panel lets you see:

- How close `used` gets to `limit` under different workloads.
- How `committed` grows over time as the JVM needs more heap.
- The impact of changing `-Xms` and `-Xmx` on heap capacity.

### 7.2 Heap Used vs After GC

Panel: **"Heap Used vs After GC (bytes)"**

Queries (heap only):

- Used:
  - `otel_jvm_memory_used_bytes{exported_job="memory-lab", jvm_memory_type="heap"}`
- Used after last GC:
  - `otel_jvm_memory_used_after_last_gc_bytes{exported_job="memory-lab", jvm_memory_type="heap"}`

Interpretation:

- The **used** line includes all current allocations.
- The **used_after_last_gc** line focuses on what remains live immediately after GC.

Patterns:

- Healthy, non-leaky behavior (e.g. Mode B):
  - `used_after_last_gc` oscillates but remains within a band over time.
  - Short-lived spikes in `used` are removed after GC; the baseline is stable.
- Leaky behavior (e.g. Mode A or a real leak):
  - `used_after_last_gc` trends upward over time, forming a staircase or rising baseline.
  - Each GC leaves more data behind than the previous one.

Together, these two panels provide a clear visualization of both **how much heap is available vs used** and **how much is actually being retained across GCs**, which is critical for diagnosing memory leaks.
