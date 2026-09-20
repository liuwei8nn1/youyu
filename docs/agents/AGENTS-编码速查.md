# 编码速查 - Agent 参考

> 编写/修改代码时读取。DDD 详细规范见 `docs/架构/DDD分层.md`，完整开发规范见 `docs/规范/开发规范.md`。

## 关键约束（违反则编译失败/架构错误）

- **Java 25**：必须使用 JDK 25，低版本无法编译
- **Lombok + MapStruct**：编译器插件已配置 `lombok-mapstruct-binding`，不要手动修改 annotationProcessorPaths 顺序
- **API 模块纯净**：`*-api` 只能依赖 youyu-common，不能依赖 impl 或 framework
- **循环依赖**：严禁模块间循环依赖
- **全量编译**：必须从根目录执行 `mvn clean install -DskipTests`

## DDD 分层速查

`interfaces` → `application` → `domain` ← `infrastructure`

| 层 | 包路径 | 职责 | 关键命名 |
|----|--------|------|----------|
| interfaces | `interfaces/controller/` | 接收请求、参数校验、响应格式化 | `*Controller`, `*Request`, `*VO` |
| application | `application/service/` | 用例编排、事务控制 | `*ApplicationService` |
| domain | `domain/model/` | 领域模型、业务规则 | 不加后缀（如 `Order`、`Product`） |
| domain | `domain/repository/` | 持久化抽象契约（接口） | `*Repository` |
| domain | `domain/service/` | 跨聚合领域逻辑 | `*DomainService` |
| infrastructure | `infrastructure/persistence/` | 持久化实现 | `*DO`, `*Mapper`, `*RepositoryImpl` |
| infrastructure | `infrastructure/external/` | 外部服务适配/防腐 | `adapter/`, `acl/` |

### 单域 vs 多域分包差异

- **单域服务**（auth/user/product/order/seckill/ai）：`infrastructure/persistence/entity/` 直接放 DO
- **多域服务**（basics）：`infrastructure/{domain}/persistence/entity/` 业务域作为二级前缀

详见 `docs/架构/DDD分层.md`

### Domain Model 核心约定

```java
// domain/model/ 下，@Getter 类级，仅 id 手写 setter（回填用）
@Getter
public class Order implements Serializable {
    @Getter
    private Long id;
    public void setId(Long id) { this.id = id; }
    
    private String orderNo;
    private Long userId;
    // 充血方法：静态工厂 create(...)、restore(...)、状态流转
}
```

### DO 核心约定

```java
// infrastructure/{domain}/persistence/entity/ 下
@Data
@TableName("file")
public class FileDO extends BaseDO {
    private String fileId;
    private String fileName;
    // 列常量（必须），供 SmartQueryWrapper 使用
    public static final String FILE_ID = "file_id";
}
```

## 高频编码约定

### 1. DTO 构造：静态工厂 `of(...)`

```java
// ✅ 推荐
DownloadRecordRequest request = DownloadRecordRequest.of(userId, filename, type, subType, remark);

// ❌ 禁止
DownloadRecordRequest request = new DownloadRecordRequest();
request.setUserId(userId);
```

### 2. 字段注释：单行 Javadoc

```java
/** 文件名称 */
private String fileName;
```

### 3. 集合/字符串：优先自研工具类

```java
// ✅ 推荐 - 用 CollectionUtil / StringUtil（youyu-common）
List<String> fileIds = CollectionUtil.filterAndMap(records, 
    t -> !StringUtil.isBlank(t.getFileId()), DownloadRecordDO::getFileId);

// ❌ 禁止 - 手写 Stream 链
List<String> fileIds = records.stream().map(...).filter(...).distinct().toList();
```

### 4. 分页契约：参数与条件分离

```java
// Controller 用 ProxyRequest q 承接分页
// Service 方法签名：pageQuery(Page<?> page, XxxQuery query)
// 结果转换用 page.transform(r -> ...)，禁止手动 set total/pageNum/pageSize
```

详见 `docs/框架组件/ProxyRequest统一请求封装.md`

### 5. MyBatis-Plus 查询：SmartQueryWrapper + DO 常量

```java
// ✅ 推荐
remove(new SmartQueryWrapper<FileDO>().eq(FileDO.FILE_ID, fileId));

// ❌ 禁止
remove(Wrappers.<FileDO>lambdaQuery().eq(FileDO::getFileId, fileId));
```

### 6. MapStruct：同名字段自动映射

- 同名字段不写冗余 `@Mapping`
- 仅不同名/需类型转换的字段写显式 `@Mapping`
- ⚠️ 漏写会静默丢字段，编译不报错

### 7. import：同包多类用通配符

```java
import com.youyu.basics.api.file.dto.*;
```

### 8. MQ 发送：统一用 ReliableMessageProducer

框架层 `ReliableMessageProducer`（youyu-framework），禁止直接使用 RocketMQTemplate。

详见 `docs/框架组件/MQ消息补偿.md`

### 9. acl 与 adapter 的区别

- **adapter**：实现 domain 定义的端口接口，依赖倒置实现侧
- **acl（防腐层）**：封装无 SDK 的外部 HTTP 服务，隔离外部模型

## 文档索引

| 找什么 | 去哪 |
|--------|------|
| DDD 完整分层规范 | `docs/架构/DDD分层.md` |
| 开发规范与 CR 清单 | `docs/规范/开发规范.md` |
| 框架组件（MQ/缓存/限流/导出） | `docs/框架组件/` |
| 常见问题与解决方案 | `docs/最佳实践/最佳实践与常见问题.md` |
| 快速参考手册 | `docs/速查/快速参考手册.md` |