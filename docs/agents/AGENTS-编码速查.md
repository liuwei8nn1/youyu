# 编码速查 - Agent 参考

> 编写/修改代码时读取。DDD 详细规范见 `docs/架构/DDD分层.md`，完整开发规范见 `docs/规范/开发规范.md`。

## 关键约束（违反则编译失败/架构错误）

- **Java 25**：必须使用 JDK 25，低版本无法编译
- **Lombok + MapStruct**：编译器插件已配置 `lombok-mapstruct-binding`，不要手动修改 annotationProcessorPaths 顺序
- **API 模块纯净**：`*-api` 只能依赖 youyu-common，不能依赖 impl 或 framework
- **循环依赖**：严禁模块间循环依赖
- **编译范围**：改了哪个模块就编译哪个模块（`mvn -pl youyu-<svc>/youyu-<svc>-impl test-compile`），
  不要每次小改都全量 `mvn clean install -DskipTests`；全量只用于多服务同时改、公共模块签名变化、合并前验证。
  细则见 `docs/规范/测试规范.md` §二

## DDD 分层速查

`interfaces` → `application` → `domain` ← `infrastructure`

> 各层职责、包路径、命名规范详见 `docs/架构/DDD分层.md`，以下仅列编码时最高频参照的模板。

### 单域 vs 多域分包差异

- **单域服务**（auth/user/product/order/seckill/ai）：`infrastructure/persistence/entity/` 直接放 DO
- **多域服务**（basics）：`infrastructure/{domain}/persistence/entity/` 业务域作为二级前缀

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

多字段参数对象按读写分家：写侧 `XxxCmd` 放 `domain/command/`，读侧 `XxxQuery` 放 `domain/query/`，都不放进 `domain/model/`。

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

后端 `Page` 的 JSON 字段是 **`list`**（`records` 被 `@JsonIgnore`）；前端 `PageResponse` 只读 `list`，
不要写 `records`。踩坑记录见 `docs/最佳实践/最佳实践与常见问题.md`「分页接口有数据但表格 No Data」。

详见 `docs/框架组件/ProxyRequest统一请求封装.md`

### 5. MyBatis-Plus 查询：SmartQueryWrapper + DO 常量

```java
// ✅ 推荐
remove(new SmartQueryWrapper<FileDO>().eq(FileDO.FILE_ID, fileId));

// ❌ 禁止
remove(Wrappers.<FileDO>lambdaQuery().eq(FileDO::getFileId, fileId));
```

**注解 SQL 约定**：
- 简单增删改查能用 `SmartQueryWrapper` / `UpdateWrapper` / `BaseDao` 实现的，**不要**写 `@Select` / `@Update` 注解 SQL（例如按条件结算、置空字段、批量 `IN` 更新）。
- 复杂 SQL（聚合、统计、跨表等）才用注解，且必须用 Java 文本块 `"""` 直接写完整 SQL；表名写死，**禁止** `"UPDATE " + XxxDO.TABLE + ...` 这类字符串/常量拼接。
- 默认主表别名统一用 `t`，全字段查询直接 `t.*`，多表字段带别名，SQL 可直接复制到客户端排查。

### 6. MapStruct：同名字段自动映射，不同名字段显式 @Mapping → 详见 `docs/规范/开发规范.md#对象转换规范`

**≥3 个同名字段**的同构转换一律用 MapStruct 生成，禁止手写逐字段 getter/setter；生成的是普通 getter/setter 调用，无反射。

### 7. import：同包多类用通配符

```java
import com.youyu.basics.api.file.dto.*;
```

### 8. MQ 发送：统一用 YouYuMqTemplate

框架层 `YouYuMqTemplate`（youyu-framework），禁止直接使用 RocketMQTemplate。

详见 `docs/框架组件/MQ消息补偿.md`

### 9. acl 与 adapter 的区别

- **adapter**：实现 domain 定义的端口接口，依赖倒置实现侧
- **acl（防腐层）**：封装无 SDK 的外部 HTTP 服务，隔离外部模型

### 10. 敏感配置：存 `yy-encr:` 密文，不存明文

数据库密码、第三方 key、`jwt.secret` 一律写 `yy-encr:...`（AES-256-GCM，启动自动解密）。
生成密文用 `ConfigPropertyEncryptor` 的 `main`，详见 `docs/框架组件/配置中心加密.md`。
密钥不一致时服务**启动即失败**（fail-closed），这是设计而非 bug。

### 11. 内部接口：Controller 实现 api 的契约接口

`*-impl` 的内部 Controller 必须 `implements` api 模块里的契约接口，不要手写同签名映射。
两种形态：

- 默认：`implements XxxFeignClient`
- 契约需多传输方式复用 / 服务端不感知服务名时：拆 `XxxServiceApi`（纯契约），
  `XxxFeignClient extends XxxServiceApi`，Controller `implements XxxServiceApi`

好处：签名、参数注解、返回值由编译期对齐，防止「接口改了实现没改」的 400/404；
IDE 一键跳到实现。放在 `interfaces/controller/internal/`，类名 `XxxInternalController`。
详见 `docs/规范/开发规范.md`「内部接口」。

### 12. 多字段参数：参数对象（阈值 ≥5）

方法参数 ≥5 个，或含 ≥2 个同类型易混淆参数（如连续多个 `Integer`），必须封装参数对象：

- 应用层入参用 `*Request`（`application/dto/`），Controller 一行转发给应用服务，不展开字段
- 领域写方法用 `domain/command/` 下的 `XxxCmd`（`record`），读方法用 `domain/query/` 下的 `XxxQuery`（`record`），应用层用 MapStruct 转换（`application/converter/`）；两者都不能被 Controller 直接绑定，也不能放 `application/dto/` 或混进 `domain/model/`
- 禁止把 `*Request` 传进领域层（依赖倒置），禁止 `Map<String, Object>` 传参

详见 `docs/规范/开发规范.md#参数对象规范`。

### 13. 先看现成组件：有就不许手搓

写任何一个功能前，先按场景查 [`docs/速查/场景到组件映射.md`](../速查/场景到组件映射.md) —— 框架组件、已有注解、项目工具类能做的，不许自己再写一套。最常踩的几条：

| 需求 | 别自己写，用 | 
|---|---|
| 发 MQ / 补偿 | `YouYuMqTemplate`（禁 `RocketMQTemplate`） |
| 幂等 / 防重复提交 | `@Idempotent` / `@AntiShake` |
| 接口鉴权 | `@Permission` |
| 商户数据隔离 | `MerchantScoped` + 租户插件（禁手写 `merchant_id` 过滤） |
| 文件上传 / 导出 | 三段式上传 / `@Export` |
| 加密 / 敏感配置 | `@EncryptedField` / `@EncryptResponse` / `yy-encr:` |
| 并发更新 / 乐观锁 | `@Version` / `updateChecked` |
| 分页 / 请求封装 | `ProxyRequest` + `Page` + `page.transform()` |

确实没有，才自己写；通用能力（≥2 个调用点）先说明再抽到 common / framework，不私藏业务模块。完整规则见 `docs/规范/AI开发规范.md` §四。

## 文档索引

| 找什么 | 去哪 |
|--------|------|
| DDD 完整分层规范 | `docs/架构/DDD分层.md` |
| 开发规范 | `docs/规范/开发规范.md` |
| 代码审查（口径 / 分级 / 证据 / 清单） | `docs/规范/代码审查.md` |
| Git 提交（type/scope / 粒度 / 提交前检查） | `docs/规范/Git提交规范.md` |
| 测试（写不写、怎么跑、不启动服务） | `docs/规范/测试规范.md` |
| 建表 / 改表 | `docs/规范/数据库设计规范.md` |
| 配置项 / 热更 | `docs/规范/配置规范.md` |
| Redis Key / 缓存 / 锁 | `docs/规范/Redis使用规范.md` |
| 安全红线（验签 / JWT / 设备标识 / 文件上传） | `docs/规范/安全规范.md` |
| 模块职责划分 | `docs/架构/模块职责划分.md` |
| **按场景找现成组件（禁止手搓）** | `docs/速查/场景到组件映射.md` |
| **框架能力总索引（20 余篇）** | `docs/README.md` → 「框架组件」表 |
| 文件上传 / 下载 / 短链 | `docs/框架组件/文件上传.md` |
| 文件导出（CSV，同步/异步） | `docs/框架组件/文件导出.md` |
| 配置加密（`yy-encr:`） | `docs/框架组件/配置中心加密.md` |
| 接口签名与请求摘要 | `docs/框架组件/接口签名与请求摘要.md` |
| 权限鉴权（给接口加鉴权） | `docs/框架组件/权限鉴权使用指南.md` |
| 商户数据隔离（租户表 / 跨商户 / 逻辑删除） | `docs/框架组件/商户隔离使用指南.md` |
| MQ 可靠发送 | `docs/框架组件/MQ消息补偿.md` |
| 常见问题与解决方案 | `docs/最佳实践/最佳实践与常见问题.md` |
| 快速参考手册 | `docs/速查/快速参考手册.md` |