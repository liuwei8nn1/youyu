# JSON 日志输出

> 基于 Log4j2 的结构化日志方案：TraceId 贯穿、异常精简、请求日志 JSON 化。

## 概述

项目使用 **Log4j2** 作为日志框架（非 Logback），配置文件位于 `youyu-starter/src/main/resources/log4j2-spring.xml`。各业务服务通过在 bootstrap 中依赖 `youyu-starter` 自动继承日志配置。

### 依赖治理：Logback 由根 pom 统一排除

Spring Boot 的所有 `spring-boot-starter-*` 最终都依赖 `spring-boot-starter`，而它默认带 `spring-boot-starter-logging`（即 Logback）。若不清除，类路径会同时出现 `logback-classic` 与 `log4j-slf4j2-impl` 两个 SLF4J 绑定，启动直接失败：

```
SLF4J(W): Class path contains multiple SLF4J providers.
Exception in thread "main" java.lang.IllegalStateException:
  LoggerFactory is not a Logback LoggerContext but Logback is on the classpath.
```

因此**根 `pom.xml` 的 `dependencyManagement` 对 `spring-boot-starter` 统一排除了 `spring-boot-starter-logging`**：

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter</artifactId>
    <version>${spring-boot.version}</version>
    <exclusions>
        <exclusion>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-logging</artifactId>
        </exclusion>
    </exclusions>
</dependency>
```

含义与约束：

| 事项 | 说明 |
|------|------|
| 新增模块 | **不需要**再自己写日志相关 exclusion，父 pom 已兜底 |
| 新增第三方 starter | 若它**直接**依赖 `spring-boot-starter-logging`（而非经 `spring-boot-starter`），仍需在该依赖上单独排除 |
| 排查手段 | `mvn dependency:tree -Dincludes=ch.qos.logback:*`，有输出就是漏排 |
| 不要只排 `log4j-to-slf4j` | 那只是去掉冲突的一半，`logback-classic` 仍在，会以另一种形态报错（本项即由此踩坑） |


### 日志输出清单

| 日志类型 | 输出位置 | 格式 | 说明 |
|----------|----------|------|------|
| 应用日志 | `logs/webapp.log` | 普通文本 | 业务日志、框架日志 |
| 请求日志 | `logs/request.json` | JSON | HTTP 请求/响应结构化日志 |
| 控制台 | Stdout | 彩色文本 | 开发调试用 |

## 架构

```
                          Log4j2 (log4j2-spring.xml)
                                  │
          ┌───────────────────────┼───────────────────────┐
          ▼                       ▼                       ▼
   Console Appender        webappLog Appender       requestLog Appender
  (彩色文本 + TraceId)     (文本 + TraceId)         (JSON 格式)
                                  │                       │
                          Pattern:                    Pattern:
                   %d{...} %5p appName              %m%n
                   [%X{TraceId}] %c - %m%n               │
                                                        ▼
                                                  Logs.logJSON()
                                                  (构建结构化 JSON)
```

## 核心组件

### 1. Log4j2 配置（log4j2-spring.xml）

```xml
<Configuration status="warn">

  <!-- 应用日志 Pattern：含 TraceId，异常用 log4j2 原生 %ex -->
  <Property name="PATTERN">
    %d{yyyy-MM-dd HH:mm:ss.SSS} %5p ${appName} [%X{TraceId}] %c - %m%n%ex
  </Property>

  <!-- 请求日志：纯消息体（JSON），Logs.logJSON 已构建好 JSON -->
  <Property name="JSON_LOG_PATTERN">%m%n</Property>

  <!-- 控制台：彩色 + TraceId -->
  <Property name="CONSOLE_LOG_PATTERN">
    %clr{%d{...}}{faint} %clr{%5p} ... %clr{[%X{TraceId}]}{yellow} ...
  </Property>
```

### 2. ThinThrowablePatternConverter（可选，当前未启用）

项目**默认不启用**这个转换器，异常栈走 log4j2 原生的 `%ex`。类保留在
`com.youyu.framework.logging.converter`，供日志膨胀时按需打开。

启用方式：Pattern 末尾把 `%ex` 换成 `%thinEx{com.youyu}`，并在配置根节点加
`<Configuration packages="com.youyu.framework.logging.converter">`。启用后的行为：

- **local / dev 环境**：打印完整堆栈（方便调试）
- **其他环境**：仅打印 `com.youyu` 包前缀下的堆栈帧，默认深度 7 行

> 启用时不要写成 `${sys:LOG_EXCEPTION_CONVERSION_WORD}`：Spring Boot 会把
> `logging.exception-conversion-word` 写成同名 JVM 系统属性并优先命中，可能覆盖掉自定义值。
> 直接写 `%thinEx{...}`，或用同文件内的 `${LOG_EXCEPTION_CONVERSION_WORD}` 中转。

### 3. GlobalLogFilter — 请求日志 JSON 化

`com.youyu.framework.context.web.filter.GlobalLogFilter`
通过 `RequestLoggingAutoConfiguration` 自动注册，拦截所有 HTTP 请求，调用 `Logs.logJSON()` 输出结构化 JSON 到 `logs/request.json`。

```json
{
  "app": "youyu-order-dev",
  "userId": 1001,
  "method": "POST",
  "uri": "/api/orders",
  "httpCode": 200,
  "traceId": "a1b2c3d4e5f6",
  "requestType": "JSON",
  "headers": {"content-type": "application/json", ...},
  "params": "{...}",
  "ip": "192.168.1.100",
  "useTimeMs": 45
}
```

### 4. TraceId 贯穿

TraceId 的传递链路：

```
GatewayLogFilter 生成 TraceId
  → MDC.put("TraceId")
  → exchange attributes
  → JwtFilter 写入 YY-RootTrace-Id 请求头（传下游）

GlobalLogFilter（各服务）
  → 接收 YY-RootTrace-Id 或重新生成
  → MDC.put("TraceId")
  → Log4j2 Pattern [%X{TraceId}] 输出到每条日志
```

> 详见 [框架组件/请求日志](./请求日志.md)

## 配置参考

| 属性 | 默认值 | 说明 |
|------|--------|------|
| `logging.request.enabled` | `true` | 是否启用请求日志 |
| `logging.request.sample-rate` | `1.0` | 采样率（0.0-1.0） |
| `logging.request.body.enabled` | `false` | 是否记录请求体（仅微服务，Gateway 不支持） |
| `logging.request.slow-threshold-ms` | `1000` | 慢请求阈值（毫秒），超过触发强制记录 |

> **慢请求兜底**：即使采样未命中，耗时超过 `slow-threshold-ms` 的请求仍会强制记录，确保低采样率不遗漏慢请求。

## 扩展

如需接入 ELK/Splunk 等日志中心，在现有 Log4j2 配置中追加 Socket Appender 即可，无需改代码。TraceId 已通过 MDC 贯穿，可直接关联调用链。