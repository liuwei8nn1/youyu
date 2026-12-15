# SpringDoc OpenAPI 注解使用指南

本文档介绍如何在 Java 代码中使用 SpringDoc OpenAPI 注解来生成 API 文档，特别关注枚举类型的处理。

## 适用范围

- **只给对外 Controller 配注解**：`interfaces/controller/` 下的普通 Controller 必须配；
  `internal/` 包的内部接口走 Feign、不经网关暴露，不需要文档注解
- **描述类信息优先写 javadoc**：项目已接入 therapi（编译期把 javadoc 嵌入 class 资源，
  springdoc 运行时读取），DTO 类和字段的 javadoc 会**自动**变成文档描述，无需 @Schema。
  **@Schema 只在三种情况用**：枚举字段标 `allowableValues`（**禁止 implementation**，
  会把 Integer 字段渲染成 string 枚举）、需要 example、要覆盖 javadoc 内容（注解优先于 javadoc）
- Controller 层仍要手工配：`@Tag`（类）+ `@Operation(summary)`（每个端点）——
  javadoc 只填 @Operation 的 description，不填 summary（doc.html 列表显示的是 summary）
- `@ApiResponse` / `@Parameter` 只在错误语义或参数含义不直观时才加，不逐个堆
- 注意：javadoc 第一行才是描述正文，`@param` / `<p>` 后的内容也会带进文档，
  写 javadoc 时首行保持一句话概括

## Javadoc 集成（therapi）排错

描述没出现在文档时按此排查（**全程无报错，纯静默**）：

1. 模块的 `annotationProcessorPaths` 是否含 `therapi-runtime-javadoc-scribe`——
   **部分 impl 模块（auth/user/order/product/seckill/ai）在各自 pom 里覆盖了根 pom 的处理器配置**，
   改处理器配置时根 pom 和这 6 个模块要一起改；basics-impl 无覆盖，继承根配置
2. scribe 处理器依赖 `therapi-runtime-javadoc` jar 里的重打包 JSON 类，
   单独只给 scribe 会 `NoClassDefFoundError`——手动 javac 调试时 processorpath 要给两个 jar
3. 运行时库 `therapi-runtime-javadoc` 由 `youyu-starter` 提供（springdoc 对其声明 optional 不传递），
   新服务接入文档功能时确认 starter 已引入
4. 编译产物检查：`target/classes` 下应有 `Xxx__Javadoc.json` 资源；没有 = 处理器没跑
5. 改了 impl 的处理器配置后，**bootstrap 也要重打**（fat jar 里的嵌套 impl jar 才会带 json 资源）

## 常用注解概览

### @Tag - API 分组标签
```java
@Tag(name = "用户管理", description = "用户相关的操作接口")
@RestController
@RequestMapping("/api/users")
public class UserController { }
```

### @Operation - 接口方法描述
```java
@Operation(summary = "创建新用户", description = "根据提供的用户信息创建新的用户账户")
@PostMapping
public Result<UserVO> createUser(@RequestBody CreateUserRequest request) { }
```

### @Parameter - 参数描述
```java
@GetMapping("detail")
public Result<UserVO> getUserDetail(
    @Parameter(description = "用户ID", required = true, example = "1001")
    @RequestParam("id") Long id
) { }
```

### @ApiResponse - 响应描述
```java
@ApiResponses({
    @ApiResponse(responseCode = "200", description = "删除成功"),
    @ApiResponse(responseCode = "404", description = "用户不存在")
})
@PostMapping("delete")
public Result<Void> deleteUser(@RequestParam("id") Long id) { }
```

### @Schema - 数据模型描述
```java
@Schema(description = "用户信息")
public class UserVO {
    @Schema(description = "用户ID", example = "1001")
    private Long id;
}
```

## 枚举类型处理最佳实践

**项目约定：DTO / DO 一律用 Integer 承载枚举值，枚举类只做业务层语义翻译**——
Jackson 与 MyBatis 都不接触枚举对象，序列化歧义和「存 name 还是存 value」的心智负担从架构上消除
（参见 `UserType` javadoc：「实体里持久化的是 Integer，不是枚举，不需要 @EnumValue」）。

### 推荐做法：Integer + javadoc/@Schema 说明取值

```java
/**
 * 用户类型（Integer 存储，对应 UserType 枚举的 value 值）
 * @see com.youyu.common.context.UserType
 */
@Schema(description = "用户类型（0-未知 1-顾客 2-员工）", allowableValues = {"0", "1", "2"})
private Integer userType;
```

- 取值少（≤5 个）且稳定：加 `allowableValues`，doc.html 显示可选值下拉，
  **类型仍渲染为 integer**，与实际传输一致
- 取值多或常变：只写 description 文字说明，javadoc 同样能进文档（therapi）
- `@Schema` 与 javadoc 二选一即可，注解优先

### 禁止：`implementation = 枚举.class`

```java
// ❌ 禁止——springdoc 会用枚举的 schema 替换字段 schema：
// Integer 字段被渲染成 string + 可选值 "ENABLED"，调用者照文档传字符串直接反序列化失败
@Schema(description = "启用状态", implementation = EnableStatus.class)
private Integer status;
```

### 对应的枚举定义（framework 模块）

`com.youyu.common.context.UserType` 只区分「谁是用户」，**不区分「属于哪个组织」**：
平台员工与商户员工都是 `STAFF`，归属差异由 `employee.merchant_id`（0 = 平台员工）+ 角色表达。

```java
@Getter
public enum UserType {
    /** value: 0 未登录 / 异常情况 */
    UNKNOWN("unknown", "未知用户类型"),
    /** value: 1 C 端顾客（商城、秒杀） */
    CUSTOMER("customer", "外部顾客"),
    /** value: 2 员工（平台员工 + 商户员工），用于各类 B 端后台 */
    STAFF("staff", "员工");

    @EnumValue  // MyBatis-Plus 使用此字段存储到数据库
    private final Integer value;
    private final String code;
    private final String description;

    UserType(String code, String description) {
        this.value = ordinal();
        this.code = code;
        this.description = description;
    }
}
```

> 常见配套工具方法：`UserType.of(Integer)`（越界返回 `UNKNOWN`）、
> `UserType.fromCode(String)`（无效 code 抛 `ClientFaultException` → HTTP 400）。

### 优势说明
1. ✅ **文档准确**: allowableValues 显示可选值且类型保持 integer，与实际传输一致
2. ✅ **解耦依赖**: API 模块不需要依赖 MyBatis-Plus
3. ✅ **传输效率高**: 使用 Integer 传输，体积小，序列化快
4. ✅ **零 MyBatis 心智负担**: 枚举不进 DO，不存在「存 name 还是存 value」问题
5. ✅ **演进安全**: 枚举新增取值不会导致旧客户端反序列化失败（Integer 透传）

## 完整实战流程

1. **前端请求**: `{status: 0}`
2. **API 层 (DTO)**: `Integer status` (@Schema 指向枚举)
3. **应用服务层**: `OrderStatus.of(0)` 转换为枚举进行业务逻辑处理
4. **领域层**: 使用枚举保证业务规则
5. **DO 层**: `Integer status` (MyBatis-Plus 自动与枚举转换)
6. **数据库**: 存储 `0`

---

**文档版本**: 1.0  
**最后更新**: 2026-05-07  
**维护者**: Alan
