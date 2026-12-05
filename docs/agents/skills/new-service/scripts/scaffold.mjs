#!/usr/bin/env node
/**
 * 新服务脚手架生成器 —— 规则来源：docs/规范/新增模块检查清单.md
 *
 * 用法：
 *   node docs/agents/skills/new-service/scripts/scaffold.mjs --name inventory --port 9008 --desc "库存服务"
 *
 * 零依赖，Node 18+。生成 youyu-{name} 四模块骨架；不自动改根 pom / 网关 / Nacos。
 */
import {existsSync, mkdirSync, readdirSync, rmSync, writeFileSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

// scripts 位于 docs/agents/skills/<name>/scripts，向上 5 级才是仓库根
const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..', '..', '..', '..');

// ---------- 参数 ----------
function arg(flag) {
	const i = process.argv.indexOf(flag);
	return i > -1 ? process.argv[i + 1] : null;
}
const name = arg('--name');
const port = arg('--port');
const desc = arg('--desc') || `${name} 服务`;
if (!name || !port) {
	console.error('用法: scaffold.mjs --name <kebab-name> --port <dev端口> [--desc "中文名"]');
	process.exit(2);
}
if (!/^[a-z][a-z0-9-]*$/.test(name)) {
	console.error(`✗ 服务名 "${name}" 不合法：kebab-case，字母开头`);
	process.exit(1);
}
if (!/^\d{4}$/.test(port)) {
	console.error(`✗ 端口 "${port}" 不合法`);
	process.exit(1);
}
const svcDir = path.join(ROOT, `youyu-${name}`);
// Windows 删除挂起态：existsSync 为 true 但枚举 ENOENT（句柄未释放），与真实占用区分开
if (existsSync(svcDir)) {
	let state = 'exists';
	try {
		readdirSync(svcDir);
	} catch {
		state = 'pending';
	}
	if (state === 'exists') {
		console.error(`✗ 目录已存在: youyu-${name}`);
		process.exit(1);
	}
	console.error('✗ 目录处于删除挂起状态（句柄未释放），尝试强制清理...');
	try {
		rmSync(svcDir, {recursive: true, force: true, maxRetries: 10, retryDelay: 500});
		console.log('  清理成功，继续生成');
	} catch (e) {
		console.error(`✗ 清理失败（${e.code}），请稍等几秒后重试`);
		process.exit(1);
	}
}
const pascal = name.split('-').map(s => s[0].toUpperCase() + s.slice(1)).join('');
const pkg = `com.youyu.${name}`;
const pkgPath = pkg.replace(/\./g, '/');

let fileCount = 0;
function emit(rel, content) {
	const abs = path.join(svcDir, rel);
	mkdirSync(path.dirname(abs), {recursive: true});
	writeFileSync(abs, content, 'utf8');
	fileCount++;
	console.log('  +', rel);
}

console.log(`生成 youyu-${name}（${desc}，dev 端口 ${port}）...`);

// ---------- 父 pom ----------
emit('pom.xml', `<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
	xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
	<modelVersion>4.0.0</modelVersion>
	<parent>
		<groupId>com.youyu</groupId>
		<artifactId>youyu</artifactId>
		<version>0.0.1-SNAPSHOT</version>
	</parent>
	<artifactId>youyu-${name}</artifactId>
	<packaging>pom</packaging>
	<name>youyu-${name}</name>
	<description>${desc} Parent POM</description>

	<modules>
		<module>youyu-${name}-api</module>
		<module>youyu-${name}-impl</module>
		<module>youyu-${name}-sdk</module>
		<module>youyu-${name}-bootstrap</module>
	</modules>
	<dependencyManagement>
		<dependencies>
			<dependency>
				<groupId>com.youyu</groupId>
				<artifactId>youyu-${name}-api</artifactId>
				<version>\${project.version}</version>
			</dependency>
			<dependency>
				<groupId>com.youyu</groupId>
				<artifactId>youyu-${name}-impl</artifactId>
				<version>\${project.version}</version>
			</dependency>
			<dependency>
				<groupId>com.youyu</groupId>
				<artifactId>youyu-${name}-sdk</artifactId>
				<version>\${project.version}</version>
			</dependency>
			<dependency>
				<groupId>com.youyu</groupId>
				<artifactId>youyu-${name}-bootstrap</artifactId>
				<version>\${project.version}</version>
			</dependency>
		</dependencies>
	</dependencyManagement>

</project>
`);

// ---------- api ----------
emit(`youyu-${name}-api/pom.xml`, `<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
	xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
	<modelVersion>4.0.0</modelVersion>
	<parent>
		<groupId>com.youyu</groupId>
		<artifactId>youyu-${name}</artifactId>
		<version>0.0.1-SNAPSHOT</version>
	</parent>
	<artifactId>youyu-${name}-api</artifactId>
	<packaging>jar</packaging>
	<name>youyu-${name}-api</name>
	<description>YouYu ${pascal} API - Feign Client and DTOs</description>

	<dependencies>
		<!-- Spring Cloud OpenFeign -->
		<dependency>
			<groupId>org.springframework.cloud</groupId>
			<artifactId>spring-cloud-starter-openfeign</artifactId>
		</dependency>

		<!-- Common Module for Result class -->
		<dependency>
			<groupId>com.youyu</groupId>
			<artifactId>youyu-common</artifactId>
		</dependency>

		<!-- Lombok -->
		<dependency>
			<groupId>org.projectlombok</groupId>
			<artifactId>lombok</artifactId>
			<optional>true</optional>
		</dependency>
	</dependencies>

</project>
`);

emit(`youyu-${name}-api/src/main/java/${pkgPath}/api/client/${pascal}InternalFeignClient.java`, `package ${pkg}.api.client;

import com.youyu.common.model.Result;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * ${desc}内部 Feign 契约（服务间调用只走本模块，禁止依赖其他服务的 -impl）。
 * <p>
 * internal 接口约定（见 docs/规范/新增模块检查清单.md）：
 * 路径固定 {@code /internal/${name}/**}、不加 {@code @Permission}、禁止列表查询。
 * 本 ping 为链路演示样例，接入真实接口后删除或改写。
 */
public interface ${pascal}InternalFeignClient {

	/**
	 * 健康探针样例：验证服务间链路连通。
	 */
	@PostMapping("/internal/${name}/ping")
	Result<String> ping();
}
`);

// ---------- sdk ----------
emit(`youyu-${name}-sdk/pom.xml`, `<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
	xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
	<modelVersion>4.0.0</modelVersion>
	<parent>
		<groupId>com.youyu</groupId>
		<artifactId>youyu-${name}</artifactId>
		<version>0.0.1-SNAPSHOT</version>
	</parent>
	<artifactId>youyu-${name}-sdk</artifactId>
	<packaging>jar</packaging>
	<name>youyu-${name}-sdk</name>
	<description>${desc} SDK - 对外暴露的客户端能力（需要时再填）</description>

	<dependencies>
		<!-- YouYu ${pascal} API -->
		<dependency>
			<groupId>com.youyu</groupId>
			<artifactId>youyu-${name}-api</artifactId>
		</dependency>
	</dependencies>

</project>
`);

// ---------- impl ----------
emit(`youyu-${name}-impl/pom.xml`, `<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
	xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
	<modelVersion>4.0.0</modelVersion>
	<parent>
		<groupId>com.youyu</groupId>
		<artifactId>youyu-${name}</artifactId>
		<version>0.0.1-SNAPSHOT</version>
	</parent>
	<artifactId>youyu-${name}-impl</artifactId>
	<packaging>jar</packaging>
	<name>youyu-${name}-impl</name>
	<description>${desc} Implementation - DDD Domain Logic</description>

	<dependencies>
		<!-- 本服务 API 契约 -->
		<dependency>
			<groupId>com.youyu</groupId>
			<artifactId>youyu-${name}-api</artifactId>
		</dependency>
		<!-- auth-api：@Permission 注解与权限模型 -->
		<dependency>
			<groupId>com.youyu</groupId>
			<artifactId>youyu-auth-api</artifactId>
		</dependency>

		<!-- Spring Boot Web -->
		<dependency>
			<groupId>org.springframework.boot</groupId>
			<artifactId>spring-boot-starter-web</artifactId>
			<exclusions>
				<!-- 排除默认的 Logback -->
				<exclusion>
					<groupId>org.springframework.boot</groupId>
					<artifactId>spring-boot-starter-logging</artifactId>
				</exclusion>
			</exclusions>
		</dependency>

		<!-- MyBatis Plus -->
		<dependency>
			<groupId>com.baomidou</groupId>
			<artifactId>mybatis-plus-spring-boot4-starter</artifactId>
		</dependency>

		<!-- MySQL Driver -->
		<dependency>
			<groupId>com.mysql</groupId>
			<artifactId>mysql-connector-j</artifactId>
			<scope>runtime</scope>
		</dependency>

		<!-- Common -->
		<dependency>
			<groupId>com.youyu</groupId>
			<artifactId>youyu-common</artifactId>
		</dependency>

		<!-- Base Starter (自动配置) -->
		<dependency>
			<groupId>com.youyu</groupId>
			<artifactId>youyu-starter</artifactId>
		</dependency>

		<!-- MapStruct -->
		<dependency>
			<groupId>org.mapstruct</groupId>
			<artifactId>mapstruct</artifactId>
		</dependency>

		<!-- Lombok -->
		<dependency>
			<groupId>org.projectlombok</groupId>
			<artifactId>lombok</artifactId>
			<optional>true</optional>
		</dependency>
	</dependencies>

	<build>
		<plugins>
			<plugin>
				<groupId>org.apache.maven.plugins</groupId>
				<artifactId>maven-compiler-plugin</artifactId>
				<configuration>
					<annotationProcessorPaths>
						<path>
							<groupId>org.projectlombok</groupId>
							<artifactId>lombok</artifactId>
							<version>\${lombok.version}</version>
						</path>
						<path>
							<groupId>org.mapstruct</groupId>
							<artifactId>mapstruct-processor</artifactId>
							<version>\${mapstruct.version}</version>
						</path>
						<path>
							<groupId>org.projectlombok</groupId>
							<artifactId>lombok-mapstruct-binding</artifactId>
							<version>0.2.0</version>
						</path>
						<!-- therapi scribe：编译期解析 javadoc 生成 __Javadoc.json 资源，供 springdoc 运行时读取 -->
						<path>
							<groupId>com.github.therapi</groupId>
							<artifactId>therapi-runtime-javadoc-scribe</artifactId>
							<version>\${therapi.version}</version>
						</path>
					</annotationProcessorPaths>
				</configuration>
			</plugin>
		</plugins>
	</build>

</project>
`);

emit(`youyu-${name}-impl/src/main/java/${pkgPath}/application/package-info.java`,
	`/**\n * 应用层：用例编排、事务边界、跨域服务调用。不写业务规则（那是 domain 的事）。\n */\npackage ${pkg}.application;\n`);
emit(`youyu-${name}-impl/src/main/java/${pkgPath}/domain/package-info.java`,
	`/**\n * 领域层：实体、值对象、业务不变量。只守业务规则，不做入参格式校验（那是信任边界的事）。\n */\npackage ${pkg}.domain;\n`);
emit(`youyu-${name}-impl/src/main/java/${pkgPath}/infrastructure/persistence/package-info.java`,
	`/**\n * 持久层：DO、Mapper、Repository 实现。带 merchant_id 的表继承 MerchantScopedRepositoryImpl。\n */\npackage ${pkg}.infrastructure.persistence;\n`);
emit(`youyu-${name}-impl/src/main/java/${pkgPath}/interfaces/package-info.java`,
	`/**\n * 接口层：对外 Controller（@Permission + 文档注解）与 internal/ 内部接口（不加 @Permission）。\n */\npackage ${pkg}.interfaces;\n`);

emit(`youyu-${name}-impl/src/main/java/${pkgPath}/interfaces/controller/internal/${pascal}InternalController.java`, `package ${pkg}.interfaces.controller.internal;

import com.youyu.common.model.Result;
import com.youyu.${name}.api.client.${pascal}InternalFeignClient;
import org.springframework.web.bind.annotation.RestController;

/**
 * ${desc}内部接口实现（服务间调用入口）。
 * <p>
 * internal 约定：路径 /internal/${name}/**、<b>不加</b> {@code @Permission}、禁止列表查询；
 * 网关 {@code InternalPathBlockFilter} 会拦截外部对 /internal 的直连访问。
 * 本 ping 为链路演示样例，接入真实接口后删除或改写。
 */
@RestController
public class ${pascal}InternalController implements ${pascal}InternalFeignClient {

	@Override
	public Result<String> ping() {
		return Result.success("pong");
	}
}
`);

emit(`youyu-${name}-impl/src/main/resources/messages.properties`, `# ${desc} i18n 文案（英文默认）\n`);
emit(`youyu-${name}-impl/src/main/resources/messages_zh_CN.properties`, `# ${desc} i18n 文案（简体中文）\n`);

// ---------- bootstrap ----------
emit(`youyu-${name}-bootstrap/pom.xml`, `<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
	xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
	<modelVersion>4.0.0</modelVersion>
	<parent>
		<groupId>com.youyu</groupId>
		<artifactId>youyu-${name}</artifactId>
		<version>0.0.1-SNAPSHOT</version>
	</parent>
	<artifactId>youyu-${name}-bootstrap</artifactId>
	<packaging>jar</packaging>
	<name>youyu-${name}-bootstrap</name>
	<description>${desc} Bootstrap - Application Startup Module</description>

	<dependencies>
		<!-- ${pascal} Service Implementation -->
		<dependency>
			<groupId>com.youyu</groupId>
			<artifactId>youyu-${name}-impl</artifactId>
		</dependency>

		<!-- Spring Cloud Alibaba Nacos Discovery -->
		<dependency>
			<groupId>com.alibaba.cloud</groupId>
			<artifactId>spring-cloud-starter-alibaba-nacos-discovery</artifactId>
			<exclusions>
				<!-- 排除 log4j-to-slf4j，避免与 log4j-slf4j2-impl 冲突 -->
				<exclusion>
					<groupId>org.apache.logging.log4j</groupId>
					<artifactId>log4j-to-slf4j</artifactId>
				</exclusion>
			</exclusions>
		</dependency>

		<!-- Spring Cloud Alibaba Nacos Config -->
		<dependency>
			<groupId>com.alibaba.cloud</groupId>
			<artifactId>spring-cloud-starter-alibaba-nacos-config</artifactId>
			<exclusions>
				<exclusion>
					<groupId>org.apache.logging.log4j</groupId>
					<artifactId>log4j-to-slf4j</artifactId>
				</exclusion>
			</exclusions>
		</dependency>

		<!-- Test Dependencies -->
		<dependency>
			<groupId>org.springframework.boot</groupId>
			<artifactId>spring-boot-starter-test</artifactId>
			<scope>test</scope>
			<exclusions>
				<exclusion>
					<groupId>org.springframework.boot</groupId>
					<artifactId>spring-boot-starter-logging</artifactId>
				</exclusion>
			</exclusions>
		</dependency>
	</dependencies>

	<build>
		<!-- 固定产物名（不含版本号）：容器镜像的 COPY 路径与版本号解耦，改版本不必动 Dockerfile -->
		<finalName>youyu-${name}-bootstrap</finalName>
		<plugins>
			<plugin>
				<groupId>org.springframework.boot</groupId>
				<artifactId>spring-boot-maven-plugin</artifactId>
				<executions>
					<execution>
						<goals>
							<goal>repackage</goal>
						</goals>
					</execution>
				</executions>
			</plugin>
		</plugins>
	</build>

</project>
`);

emit(`youyu-${name}-bootstrap/src/main/java/${pkgPath}/${pascal}Application.java`, `package ${pkg};

import com.youyu.framework.BaseApplication;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * ${desc}启动类
 * <p>
 * 接入其他服务的 Feign 客户端时，在此加 {@code @EnableFeignClients(clients = {...})}（写具体类，不扫包）。
 */
@SpringBootApplication
@EnableDiscoveryClient
@MapperScan("${pkg}.infrastructure.persistence.mapper")
public class ${pascal}Application extends BaseApplication {

	public static void main(String[] args) {
		startup(${pascal}Application.class, args);
	}
}
`);

emit(`youyu-${name}-bootstrap/src/main/resources/application.yml`, `# ========================================
# 应用基础配置
# ========================================
server:
  port: 8080
  # 启用虚拟线程（JDK 21+）
  tomcat:
    threads:
      virtual: true

spring:
  application:
    name: ${name}-service
  # 默认激活 dev 环境
  profiles:
    active: dev
`);

emit(`youyu-${name}-bootstrap/src/main/resources/application-dev.yml`, `# ========================================
# 开发环境配置（纯本地，不依赖 Nacos）
# ========================================
server:
  port: ${port}

spring:
  # 清空 Nacos 配置导入（必须在最前面，避免触发连接）
  config:
    import: ""

  # 排除 RocketMQ 自动配置（dev 走 redis_stream，不连 Broker）
  autoconfigure:
    exclude:
      - org.apache.rocketmq.spring.autoconfigure.RocketMQAutoConfiguration

  # 禁用 Nacos
  cloud:
    nacos:
      config:
        enabled: false
        server-addr: ""
        namespace: ""
        group: ""
      discovery:
        enabled: false
        server-addr: ""
        namespace: ""
        register-enabled: false

  # 数据源配置
  datasource:
    driver-class-name: com.mysql.cj.jdbc.Driver
    url: jdbc:mysql://localhost:3306/youyu_db?useUnicode=true&characterEncoding=utf-8&useSSL=true&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true
    username: root
    password: Xyz123456

  # Redis 配置（MQ 幂等 + Redis Stream 后端依赖）
  data:
    redis:
      host: localhost
      port: 6379
      database: 0
      timeout: 3000ms
      lettuce:
        pool:
          max-active: 8
          max-idle: 8
          min-idle: 0
          max-wait: -1ms

# MyBatis-Plus 配置
mybatis-plus:
  configuration:
    map-underscore-to-camel-case: true

service:
  url:
    auth-service: http://localhost:9001
    basics-service: http://localhost:9000

# 日志配置（开发环境详细日志）
logging:
  level:
    root: INFO
    com.youyu.${name}: DEBUG
`);

emit(`youyu-${name}-bootstrap/src/main/resources/application-prod.yml`, `# ========================================
# 应用基础配置（生产环境默认配置）
# ========================================
spring:
  cloud:
    nacos:
      config:
        enabled: true
        server-addr: \${NACOS_SERVER_ADDR:127.0.0.1:8848}
        namespace: \${NACOS_NAMESPACE:youyu-cloud}_\${spring.profiles.active}
        group: \${NACOS_GROUP:DEFAULT_GROUP}
        file-extension: yaml
        refresh-enabled: true
      discovery:
        enabled: true
        server-addr: \${NACOS_SERVER_ADDR:127.0.0.1:8848}
        namespace: \${NACOS_NAMESPACE:youyu-cloud}_\${spring.profiles.active}
        register-enabled: true
        heart-beat-interval: 5000
        heart-beat-timeout: 15000
  config:
    import:
      - "nacos:common-db.yaml"
      - "nacos:common-redis.yaml"
      - "nacos:common-sentinel.yaml"
      # xxl-job 为可选能力：Nacos 上没配该 dataId 时用默认值（关闭）启动
      - "optional:nacos:common-xxl-job.yaml"
      - "nacos:\${spring.application.name}.yaml"
`);

emit(`youyu-${name}-bootstrap/src/main/resources/sentinel-default-rules/.gitkeep`, ``);

// ---------- SQL 占位 ----------
emit(`sql/init-${name}.sql`, `-- ========================================
-- ${desc} 初始化脚本
-- 表结构遵循 docs/规范/数据库设计规范.md：
--   表名 yy_ 前缀、InnoDB/utf8mb4、COMMENT 齐全、逻辑删除用 delete_time BIGINT DEFAULT 0
-- 建表后跑校验：node docs/agents/skills/db-init-check/scripts/check.mjs
-- ========================================
`);

// ---------- 手工收尾清单 ----------
console.log(`
✅ 生成完成：youyu-${name}（${fileCount} 个文件）

─── 手工收尾清单（逐项打勾，规则见 docs/规范/新增模块检查清单.md）───
1. 根 pom.xml 加 <module>youyu-${name}</module>
2. 网关路由（gateway application-dev.yml + Nacos gateway-service.yaml 同步）：
     - id: ${name}-service
       uri: http://localhost:${port}
       predicates:
         - Path=/api/${name}/**
         - NotInternal=
       filters:
         - name: PermissionFilter
           args:
             requiredUserType: LOGIN
         - StripPrefix=2
3. nacos-config/ 加 ${name}-service.yaml（参考现有服务；同步用 export-configs.mjs）
4. 建表写入 sql/init-${name}.sql，跑 node docs/agents/skills/db-init-check/scripts/check.mjs
5. 新增权限码同步进菜单数据（init-auth.sql 或迁移脚本）
6. 文档：docs/README.md 登记；服务文档放 docs/服务文档/${desc}/
7. 根目录全量编译：mvn clean install -DskipTests
8. 更新 docs/待办清单.md / AGENTS.md（若涉及导航）
`);
