# YouYu 微服务项目 - Agent 指南

## 项目概览

基于 Spring Boot 4.0.5 + Spring Cloud 2025.1.0 + Java 25 的微服务电商项目。

## 核心命令

```bash
# 全量编译（必须从根目录执行）
mvn clean install -DskipTests

# 编译单个服务（需先编译基础设施层）
mvn clean install -pl youyu-auth -am -DskipTests

# 启动单个服务的 bootstrap 模块
mvn spring-boot:run -pl youyu-auth/youyu-auth-bootstrap
```

## 启动依赖顺序

1. Nacos（配置中心 + 注册中心）
2. Redis
3. RocketMQ
4. MySQL（执行各模块 `sql/init-*.sql`）
5. youyu-gateway-bootstrap
6. youyu-auth-bootstrap
7. 其他业务服务

## 模块架构

```
基础设施层: youyu-common → youyu-framework → youyu-starter
公共服务层: youyu-basics（file + notification）
网关服务:   youyu-gateway
业务服务层: youyu-auth, youyu-user, youyu-product, youyu-order, youyu-seckill
```

每个业务服务标准结构：`*-api`（接口定义） → `*-impl`（业务实现） → `*-bootstrap`（启动入口） → `*-sdk`（客户端封装）

## 关键约束

- **Java 25**：必须使用 JDK 25，低版本无法编译
- **Lombok + MapStruct**：编译器插件已配置 `lombok-mapstruct-binding`，不要手动修改 annotationProcessorPaths 顺序
- **服务间调用**：业务服务之间通过 Feign + SDK 调用，禁止直接依赖其他服务的 impl 模块
- **API 模块纯净**：`*-api` 只能依赖 youyu-common，不能依赖 impl 或 framework
- **循环依赖**：严禁模块间循环依赖

## DDD 四层结构（impl 模块内）

`interfaces`（Controller）→ `application`（Service 编排）→ `domain`（实体/领域服务）→ `infrastructure`（Mapper/Repository/外部调用）

### infrastructure 分包规范

impl 内 DDD 四层的分包形态分两种（详见 `docs/架构/DDD分层.md` 的"本项目落地约定"）：

- **单域服务**（auth/user/product/order/seckill/ai）：技术职责直接位于层下，如 `infrastructure/persistence/`
- **多域服务**（basics）：业务域作为层下第一级包，如 `infrastructure/file/persistence/`

多域形态（业务域作为二级前缀）：

```
infrastructure/
  {domain}/                    # 业务域：file / order / user ...
    persistence/               # 持久化
      entity/                  # DO（@TableName + 列常量，纯数据）
      mapper/                  # MyBatis Mapper
      converter/               # DO ↔ 领域模型互转（persistence converter）
      repository/              # Repository 接口的持久化实现
    external/                  # 外部调用
      adapter/                 # 实现 domain 定义的端口（依赖倒置实现侧），如 LocalFileStorageGateway
      acl/                     # 防腐层：包装无 SDK 的外部 HTTP 服务，隔离外部模型
    messaging/                 # MQ 消息生产/消费
```

### Domain Model 与 Persistence Entity 双对象

- 领域模型放 `domain/{domain}/model/`（如 `Order`、`File`、`DownloadRecord`）：`@Getter` + 手写 setter（仅 id 回填），无 MyBatis 依赖
- 充血行为内聚在模型：静态工厂 `create(...)`（新建入口）、`restore(...)`（从持久化重建，仅 converter 调用）、状态流转方法（带守卫与幂等，冲突抛 `DomainException`）
- DO 放 `infrastructure/{domain}/persistence/entity/`：纯数据 + 列常量，禁止承载业务行为
- Repository 接口（domain 层）签名一律使用领域模型，DO↔模型互转隔离在 `persistence/converter/`
- 应用层 Converter（`application/*/converter/`）只做 领域模型 ↔ DTO/VO；persistence Converter（`infrastructure/*/persistence/converter/`）只做 DO ↔ 领域模型

### acl 与 adapter 的区别（external 下）

- **adapter**：实现 domain 层定义的端口接口（如 `FileStorageGateway`、`UserRepository`），依赖倒置的实现侧，可加 Sentinel 熔断降级
- **acl（防腐层）**：封装对外部系统的原始访问（RestTemplate 裸调无 SDK 的服务），负责协议转换与统一异常处理，外部响应结构绝不暴露给领域层

### Domain 层约束
- 允许持有 Repository Interface 等抽象契约（依赖反转）
- 允许使用 Caffeine、RedisUtil 等标配工具
- 禁止依赖 MyBatis Mapper、RocketMQTemplate、JdbcTemplate 等具体实现类
- 禁止使用 Spring 注解（@Service、@Transactional 等）
- 领域异常继承 `DomainException`（位于 `youyu-common`）
- 禁止引用 api 模块的 DTO；基础设施配置类（@ConfigurationProperties）不放入 domain，归 infrastructure

## MQ 可靠发送

框架层提供 `ReliableMessageProducer`（位于 youyu-framework），支持同步/异步/延时消息，内置补偿机制。业务服务禁止直接使用 RocketMQTemplate，统一通过 ReliableMessageProducer 发送。

延时级别：1=1s, 5=1m, 9=5m, 17=1h, 18=2h（共 18 级）

## 数据库管理

每个模块独立管理 SQL 脚本，位于 `模块/sql/init-*.sql`。执行顺序：auth → user → product → order → seckill。生产环境建议迁移到 Flyway/Liquibase。

## 重要文档

所有文档统一存放于 `docs/` 目录（总导航见 `docs/README.md`），服务源码目录下不再存放 md 文档（`nacos-config/` 下的 README 除外）。文档文件名使用中文。

- `docs/架构/DDD分层.md` - DDD 四层结构与分包规范详解
- `docs/架构/项目知识库总览.md` - 项目整体概览
- `docs/架构/技术栈详解.md` - 技术栈详细说明
- `docs/规范/开发规范.md` - 开发规范与 Code Review 检查清单
- `docs/框架组件/MQ消息补偿.md` - ReliableMessageProducer 可靠发送与补偿机制
- `docs/待办清单.md` - 待开发功能与状态核对清单

## 代码风格规范

### DTO 构造：静态工厂 `of(...)`

Request DTO 统一提供 `public static XxxRequest of(...)` 静态工厂，调用方一行构造，禁止在外部逐个 setter：

```java
// 推荐
DownloadRecordRequest request = DownloadRecordRequest.of(userId, filename, type, subType, remark);

// 禁止
DownloadRecordRequest request = new DownloadRecordRequest();
request.setUserId(userId);
request.setFilename(filename);
```

### 字段注释：单行 Javadoc

字段注释使用单行形式，禁止多行注释块：

```java
/** 文件名称 */
private String fileName;
```

### 集合与字符串：优先自研工具类

用 `CollectionUtil` / `StringUtil`（youyu-common）替代 Stream 链与原生方法：

```java
// 推荐
List<String> fileIds = CollectionUtil.filterAndMap(records, t -> !StringUtil.isBlank(t.getFileId()), DownloadRecordDO::getFileId);
HashMap<String, String> urlMap = CollectionUtil.toFilterHashMap(byIds, t -> !StringUtil.isBlank(t.getFileId()), FileDO::getFileId, FileDO::getAccessUrl);

// 禁止（手写 Stream 链）
List<String> fileIds = records.stream().map(...).filter(...).distinct().toList();
```

### 分页契约：分页参数与业务条件分离

- 分页参数不进入业务 Query DTO
- Controller 用 `ProxyRequest q` 承接分页（`q.getPage()`）
- Service / Repository 方法签名：`pageQuery(Page<?> page, XxxQuery query)`，`Page` 逐层透传
- 结果转换用 `page.transform(r -> ...)`，禁止手动 set total/pageNum/pageSize

### MyBatis-Plus 查询：SmartQueryWrapper + DO 常量

统一用 `SmartQueryWrapper` + DO 字符串常量字段，禁止 `Wrappers.lambdaQuery()` + 方法引用：

```java
// 推荐
remove(new SmartQueryWrapper<FileDO>().eq(FileDO.FILE_ID, fileId));

// 禁止
remove(Wrappers.<FileDO>lambdaQuery().eq(FileDO::getFileId, fileId));
```

### MapStruct：同名字段自动映射

- 同名字段依赖 MapStruct 自动映射，不写冗余 `@Mapping`
- 仅不同名/需要类型转换的字段写显式 `@Mapping`（漏写会静默丢字段，编译不报错）

### import：同包多类用通配符

引用同一 DTO 包下多个类时用 `import com.youyu.basics.api.file.dto.*;`

## 常见坑

- 新增服务后必须在根 pom.xml 的 `<modules>` 中注册
- bootstrap 模块打包为可执行 JAR，其他模块为普通 JAR
- Nacos 配置文件位于 `nacos-config/` 目录
- 日志输出到 `logs/` 目录
