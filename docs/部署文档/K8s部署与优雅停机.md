# K8s 部署与优雅停机

> 适用场景：上测试 / 生产 K8s、滚动发布、排查「发版时请求偶发 502 / 连接被拒 / 请求被掐断」。
> 面向运维和开发：说明停机相关配置各是什么值、Pod 删掉时按什么顺序停、K8s 那边要配什么。

---

## 一、停机相关配置一览

| 项 | 默认 | 现值 | 位置 | 描述 |
| ---- | ---- | ---- | ---- | ---- |
| 优雅停机开关 | 开启（Boot 4 默认） | 开启 | `server.shutdown`（业务服务由 starter 兜底；网关走 Boot 默认） | 停止接收新连接，等在途 HTTP 请求完成后再退出 |
| HTTP 在途等待上限 | 30s（Boot 默认） | **10s** | `spring.lifecycle.timeout-per-shutdown-phase`（starter；网关 `application.yml`） | 等在途 HTTP 请求结束的最长时间，超时强停 |
| 主动摘流 | 无（不做） | `curl POST /actuator/serviceregistry`（body `DOWN`）→ `sleep 20` | Deployment `lifecycle.preStop` | 从 Nacos 注销本实例，再留 20s 给网关 / Feign 刷新实例列表 |
| Nacos 注销后等待 | 10s（SCA 默认） | 10s（不覆盖） | `spring.cloud.nacos.discovery.graceful-shutdown-wait-time` | SIGTERM 阶段再注销一次（幂等）后固定等 10s，preStop 没摘成功时的兜底 |
| 动态线程池收尾等待 | 10s | 10s | `youyu.thread-pool.pools.*.await-termination-seconds`（可按池覆盖） | 每个池销毁时最多等在途任务 10s，**多个池串行相加** |
| 定时任务收尾等待 | 不等待（Boot 默认） | 10s | `spring.task.scheduling.shutdown.await-termination` + `await-termination-period`（starter 默认） | `@Scheduled` 任务停机时最多等 10s，超时中断 |
| 平台 `@Async` 执行器收尾等待 | 不等待（Boot 默认） | 10s | `spring.task.execution.shutdown.await-termination` + `await-termination-period`（starter 默认） | 平台执行器最多等 10s（虚拟线程执行器不读这组参数） |
| Pod 宽限期 | 30s（K8s 默认） | **90s** | Deployment `terminationGracePeriodSeconds` | 必须大于以上各段耗时之和，含 preStop |
| 存活 / 就绪探针 | 无 | `/actuator/health/liveness`、`/actuator/health/readiness` | Deployment 探针（8080 端口） | 启动慢用 `startupProbe` 兜底 |
| Actuator 暴露 | 仅 health（Boot 默认） | `health,info,prometheus,serviceregistry` | `management.endpoints.web.exposure.include`（starter；网关 `application.yml`） | 网关端口对外，**Ingress / Nginx 必须屏蔽 `/actuator/**`** |
| 运行镜像 | 不带 curl | 缺 `curl` 时自动 `dnf install -y curl-minimal` | 各 `*-bootstrap/Dockerfile` | preStop 要用 curl |

业务服务（auth / user / product / order / seckill / basics / ai）依赖 starter，上表「starter」列的值自动生效；网关不依赖 starter，已在 `youyu-gateway-bootstrap/application.yml` 显式声明同样的值。各值都能被 application.yml / Nacos / 环境变量覆盖。

---

## 二、删一个 Pod 时按什么顺序停

1. **K8s 删 Pod**：Pod 进入 Terminating，同时 K8s 把 Pod 从 Service 端点里摘掉（异步传播，需要一点时间）。
2. **执行 `preStop`**（计入宽限期倒计时）：
   - `curl -m 3 -X POST http://127.0.0.1:8080/actuator/serviceregistry`，body `DOWN`：立刻从 Nacos 注销本实例，网关 / Feign 随后收到实例列表变更；
   - `sleep 20`：等 Nacos 推送 + 订阅端刷新完成，同时覆盖 K8s 端点摘除的传播时间。
   - 这期间进程照常接请求（还没收到 SIGTERM），所以摘流前已经在途的请求不受影响。
3. **kubelet 发 SIGTERM**，应用开始优雅停机：
   - 再注销一次 Nacos（preStop 已摘过，幂等）并固定等 **10s**（SCA 默认，兜底）；
   - 停止接收新 HTTP 连接，等在途请求完成，最多 **10s**；
   - 动态线程池逐池等待在途任务完成，每池最多 **10s**（串行相加）；
   - `@Scheduled` / 平台执行器最多等 **10s**。
4. **进程退出**。若超过 `terminationGracePeriodSeconds` 还没退完 → **SIGKILL**（不再走优雅停机，在途请求直接断）。

> nacos-client 3.1.1 注销实例后会清掉本地注册信息，**不会**被心跳重新注册回来；被摘掉的实例要重启才会回到 Nacos。
> 如果看到配置项 `youyu.discovery.shutdown-drain-millis`：当前不生效，别去调它；要调「Nacos 注销后等待」用 `spring.cloud.nacos.discovery.graceful-shutdown-wait-time`（当前就是默认 10s）。

---

## 三、K8s 怎么配

### 1. Deployment 骨架（片段）

```yaml
spec:
  replicas: 2
  strategy:
    type: RollingUpdate
    rollingUpdate:
      maxUnavailable: 0      # 网关务必为 0：旧 Pod 退掉前新 Pod 已 ready
      maxSurge: 1
  minReadySeconds: 5         # 新 Pod ready 后多等 5s 再继续滚动
  template:
    spec:
      terminationGracePeriodSeconds: 90   # 默认 30 太紧，见第 3 小节预算
      containers:
        - name: app
          image: youyu-gateway:0.0.1-SNAPSHOT
          ports:
            - containerPort: 8080
          env:
            - name: SPRING_PROFILES_ACTIVE
              value: prod
            # 其余变量按 docs/agents/AGENTS-启动运维.md「必须注入的环境变量」配
          lifecycle:
            preStop:
              exec:
                command:
                  - /bin/sh
                  - -c
                  - "curl -s -m 3 -X POST -H 'Content-Type: text/plain' -d DOWN http://127.0.0.1:8080/actuator/serviceregistry || true; sleep 20"
          startupProbe:                    # 防 JVM / 建连接慢启动被 liveness 误杀
            httpGet: { path: /actuator/health/liveness, port: 8080 }
            periodSeconds: 5
            failureThreshold: 30           # 最多容忍 ~150s 启动
          readinessProbe:
            httpGet: { path: /actuator/health/readiness, port: 8080 }
            periodSeconds: 5
            failureThreshold: 3
          livenessProbe:
            httpGet: { path: /actuator/health/liveness, port: 8080 }
            periodSeconds: 10
            failureThreshold: 3
```

要点：

- preStop 用 shell 形式写，`-m 3` 给 curl 兜超时（卡死会吃掉宽限期），`|| true` 保证摘流失败也不让 hook 报错；hook 失败不阻断 SIGTERM，但没必要留一条 Failed 事件。
- 业务服务和网关**用同一段 preStop**；端口不是 8080 的服务改成自己的 `server.port`。
- `maxUnavailable: 0` + `maxSurge: 1` 保证新 Pod ready 之前旧 Pod 不退。

### 2. 网关与业务服务的差别

| | 网关 `youyu-gateway` | 业务服务（auth / user / product / order / seckill / basics / ai） |
| ---- | -------------------- | ---------------------------------------------------------------- |
| 谁把流量送进来 | Ingress / K8s Service → Pod | 网关 / Feign 经 **Nacos 服务发现** → 直连 Pod IP |
| 摘流靠什么 | preStop curl 摘 Nacos（prod `register-enabled: true`）+ `sleep 20` 等 K8s 端点与 Nacos 列表刷新 | preStop curl 摘 Nacos + `sleep 20` 等订阅端刷新 |
| `serviceregistry` 写端点 | **暴露**（preStop 要用）；**必须由 Ingress / Nginx 屏蔽 `/actuator/**`** | 暴露，只留集群内（业务服务是 ClusterIP，网关只转发 `/api/**`、`/f/**`，`/actuator/**` 不会出网关） |
| 误调用的后果 | 一次 POST `DOWN` 会让该 Pod 立刻从 Nacos 注销，且不会自己回来（要重启）。**所以暴露 `serviceregistry` 的前提是 Ingress 已屏蔽 `/actuator/**`** | 同左；只在集群内可达，内网内视为可信 |

### 3. 时间预算

| 阶段 | 现值 | 配置项 |
| ---- | ---- | ------ |
| ① `preStop` | curl ≤3s（本机一般毫秒级）+ `sleep 20` | Deployment `lifecycle.preStop` |
| ② Nacos 注销后等待（SIGTERM 阶段兜底） | **10s** | `spring.cloud.nacos.discovery.graceful-shutdown-wait-time`（SCA 默认） |
| ③ HTTP 在途等待 | ≤10s | `spring.lifecycle.timeout-per-shutdown-phase` |
| ④ 动态线程池（逐池，串行） | 每池 ≤10s | `youyu.thread-pool.*.await-termination-seconds` |
| ⑤ `@Scheduled` / 平台 `@Async` 执行器 | ≤10s | `spring.task.scheduling.shutdown.await-termination-period` 等 |

**20 + 10 + 10 + 10 + 10 = 60s**（curl 超时吃满时 ~63s）→ 宽限期至少 75s，建议 **90s**。
`terminationGracePeriodSeconds` 必须大于 ①~⑤ 之和（preStop 也在同一倒计时里）；定时任务调大、线程池变多或慢接口服务把 ③ 调大时继续往上加。

K8s 默认的 30s 绝对不够：光 preStop 20s + Nacos 等待 10s 就已经 30s，后面的 HTTP / 线程池收尾全被 SIGKILL。

### 4. 探针与暴露面

- 探针和业务接口同端口 8080（没有配 `management.server.port`）。
- `readiness` 没通过前 K8s 不会把 Pod 放进 Endpoints；`liveness` 只表示进程活着，慢启动一定要有 `startupProbe` 兜着，别把 `livenessProbe` 的 `initialDelaySeconds` 当启动保护。
- `/actuator/**` 不能出公网（见 [上线安全基线](../规范/上线安全基线.md)）：网关的 `/actuator/prometheus`、`/actuator/health`、`/actuator/serviceregistry` 与业务同端口 8080，**必须由 Nginx / Ingress 显式屏蔽 `/actuator/**`**（例如 Ingress 加一条 `path: /actuator` 的规则指向 404，或 `nginx.ingress.kubernetes.io/configuration-snippet` 里 `location ^~ /actuator/ { return 404; }`）。
  - 如果上线环境做不到屏蔽 `/actuator/**`，就退回：网关不暴露 `serviceregistry`、preStop 只 `sleep`，摘流交给 SIGTERM 阶段的 Nacos 注销 + 10s 等待；不要裸露写端点。
- 探针打的是 `/actuator/health/*`，不受 Ingress 屏蔽 `/actuator/**` 的影响（kubelet 直连 Pod）。
- `GET /actuator/serviceregistry` 只反映「实例是否在运行」，**preStop 摘流后它仍返回 UP**；摘流是否生效看 Nacos 控制台或订阅端实例列表。

---

## 四、怎么验证

### 本地（进程级）

```bash
java -jar youyu-order/youyu-order-bootstrap/target/youyu-order-bootstrap.jar
```

1. 发起一个耗时 2~4s 的请求，同时 `kill -15 <pid>`（需要能发 SIGTERM 的环境：Linux / macOS / WSL；Windows 任务管理器结束进程不触发优雅停机）；
2. 预期：在途请求正常返回 200；停机过程中新请求被拒绝；进程在 10s（Nacos 等待）+ ≤10s（HTTP）+ 线程池收尾内退出；
3. prod + Nacos 下日志会先出现 Nacos 优雅停机日志（约 10s 后继续），再出现 Web 优雅停机日志。dev（Nacos 关闭）没有等待，直接进 Web 优雅停机。

### 手工验证摘流端点（容器内或宿主机，prod + Nacos）

```bash
curl -i -X POST -H 'Content-Type: text/plain' -d DOWN http://127.0.0.1:8080/actuator/serviceregistry   # 2xx，无 body
# Nacos 控制台对应服务实例数应立刻 -1；进程仍在跑，普通接口仍可用
```

### K8s（滚动发布）

```bash
kubectl delete pod <pod>          # 或 kubectl rollout restart deploy/<name>
kubectl get pods -w               # 观察 Terminating → 新 Pod Running/Ready
kubectl logs -f <pod> -c app      # 核对日志顺序：Nacos 注销（约 10s）→ Web 优雅停机 → 退出
```

- Pod 进入 Terminating 后（preStop 阶段）Nacos 控制台实例数应立刻 -1，早于 Web 停机；
- 用循环 `curl` 打网关的慢接口，`rollout restart` 期间不应出现连接拒绝 / 502；若出现，先看 preStop 里的 curl 是否成功（镜像有没有 curl、端口对不对）、`sleep 20` 够不够（慢环境可加长）、`maxUnavailable` 是否为 0、`terminationGracePeriodSeconds` 是否够。

---

## 五、常见坑

- `terminationGracePeriodSeconds` 用默认 30s：preStop 20s + Nacos 等待 10s 就占满了，后面全被 SIGKILL。
- 多个动态线程池的收尾等待是**串行相加**的，池越多宽限期余量越小。
- `timeout-per-shutdown-phase=10s` 是全局值：有慢接口 / 大文件下载 / 长导出的服务，在服务自己的配置里调大并计入预算。
- 镜像里没有 curl：Dockerfile 已补，自建镜像或换基础镜像时别漏；改完确认容器里 `command -v curl`。
- preStop 的 curl 没 `-m` 超时会挂住把宽限期耗光；必须带 `-m 3` 与 `|| true`。
- 网关 `serviceregistry` 是写端点：Ingress / Nginx 必须屏蔽 `/actuator/**`；公网不屏蔽时一次 POST `DOWN` 就能让实例从 Nacos 消失且不会自己回来。
- 业务服务 Service 别开成 NodePort / LoadBalancer 又不屏蔽 `/actuator/**`。
- 滚动发布时 `maxUnavailable` 设大于 0，旧 Pod 已退、新 Pod 未 ready 会出现一段没有可用实例的窗口。
- `@Scheduled` 超时会中断，靠任务本身可重入兜底（MQ 补偿、文件清理都是可重入的）。

---

## 相关文档

- [部署与初始化](./部署与初始化.md)：本机起中间件、建库建表、启动顺序与排错
- [启动与运维 - Agent 速查](../agents/AGENTS-启动运维.md)：环境变量表、dev 最小启动、健康探针速查
- [动态线程池](../框架组件/动态线程池.md)：`await-termination-seconds` 与线程池停机行为
- [上线安全基线](../规范/上线安全基线.md)：Actuator 暴露面要求

**最后更新**：2026-12-22