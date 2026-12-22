# ==============================================================================
#  YouYu · AI 服务（youyu-ai）容器镜像
# ==============================================================================
#  镜像结构：Spring Boot 分层 JAR（layertools）→ 按层 COPY，最大化命中构建缓存
#
#  ── 构建前提（宿主机先完成全量编译）────────────────────────────────────────
#      mvn clean install -DskipTests
#
#  ── 构建命令（构建上下文 = 当前 bootstrap 模块目录）────────────────────────
#      docker build -t youyu-ai:0.0.1-SNAPSHOT youyu-ai/youyu-ai-bootstrap
#
#  ── 运行（K8s 下由 Deployment 注入同样的环境变量）─────────────────────────
#      docker run -d -p 9010:9010 \
#        -e SPRING_PROFILES_ACTIVE=prod \
#        -e NACOS_SERVER_ADDR=nacos:8848 \
#        youyu-ai:0.0.1-SNAPSHOT
# ==============================================================================

# --------------------------- Stage 0：解包分层 JAR -----------------------------
FROM amazoncorretto:25.0.5 AS extractor

WORKDIR /workspace

# 多模块工程：可执行 JAR 落在 bootstrap 模块的 target 下
# 产物名由 pom 的 <finalName> 固定（不含版本号），改版本号不必动这里
ARG JAR_FILE=target/youyu-ai-bootstrap.jar
COPY ${JAR_FILE} app.jar

# 拆成 4 层：dependencies / spring-boot-loader / snapshot-dependencies / application
RUN java -Djarmode=layertools -jar app.jar extract

# --------------------------- Stage 1：运行时镜像 --------------------------------
FROM amazoncorretto:25.0.5 AS runtime

LABEL org.opencontainers.image.title="youyu-ai" \
      org.opencontainers.image.version="0.0.1-SNAPSHOT" \
      org.opencontainers.image.description="YouYu 电商平台 - AI 服务" \
      org.opencontainers.image.vendor="youyu"

# 运行时环境变量：K8s 中同名 env 会覆盖这里的默认值
# 大模型 API Key 等凭据不要写在这里，由 K8s 从 Secret 注入
ENV TZ=Asia/Shanghai \
    LANG=C.UTF-8 \
    SPRING_PROFILES_ACTIVE=prod \
    JAVA_OPTS="-Xms256m -Xmx1024m -XX:MaxMetaspaceSize=256m -XX:+UseCompactObjectHeaders -XX:+ExitOnOutOfMemoryError -Dfile.encoding=UTF-8 -Djava.security.egd=file:/dev/./urandom"

# 工作目录即“启动器根目录”：各分层被扁平化到这里，
# META-INF/MANIFEST.MF（含 Start-Class）与 org/springframework/boot/loader 必须同级，
# 否则 JarLauncher 读不到 Start-Class。
WORKDIR /app

# 依赖层最稳定 → 先复制，日常构建几乎全部命中缓存
# 用 --chown 直接在复制时定属主，避免事后 chown -R 再多出一层 130MB+ 的重复层
COPY --from=extractor --chown=1000:1000 /workspace/dependencies/ ./
COPY --from=extractor --chown=1000:1000 /workspace/spring-boot-loader/ ./
COPY --from=extractor --chown=1000:1000 /workspace/snapshot-dependencies/ ./
# 应用层（业务代码 + 内部模块 jar）最后复制 → 只有代码变更才失效
COPY --from=extractor --chown=1000:1000 /workspace/application/ ./

# log4j2 的 LOG_DIR 固定为相对路径 logs → 落到 /app/logs，需可写
# 直接写 /etc/passwd、/etc/group 建号，避免依赖 shadow-utils（AL2023 基础镜像不一定自带 useradd）
RUN mkdir -p /app/logs \
 && echo 'app:x:1000:1000::/app:/sbin/nologin' >> /etc/passwd \
 && echo 'app:x:1000:' >> /etc/group \
 && chown 1000:1000 /app/logs
# K8s preStop 钩子要调本机 /actuator/serviceregistry 摘 Nacos 流量；基础镜像不保证带 curl，缺了就装
RUN (command -v curl >/dev/null 2>&1 || (dnf install -y curl-minimal && dnf clean all))
USER app

EXPOSE 9010

# Spring Boot 4 的启动类已迁到 .launch 包：org.springframework.boot.loader.launch.JarLauncher
# 用 sh -c 展开 $JAVA_OPTS，让 K8s 可用环境变量整体覆盖 JVM 参数；
# exec 保证 java 成为 PID 1，K8s 的 SIGTERM 能触发优雅停机。
STOPSIGNAL SIGTERM
ENTRYPOINT ["sh", "-c", "exec java \
  --add-opens=java.base/java.lang=ALL-UNNAMED \
  --add-opens=java.base/java.util=ALL-UNNAMED \
  --add-opens=java.base/java.io=ALL-UNNAMED \
  $JAVA_OPTS \
  org.springframework.boot.loader.launch.JarLauncher \"$@\"", "--"]
