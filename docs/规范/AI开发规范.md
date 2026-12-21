# AI 开发规范

> **一句话**：AI 的默认倾向是「多写」——多判空、多兜底、多抽象、多兼容。这份规范只做一件事：把这些默认倾向按下去。
>
> 分层、命名看 [开发规范](./开发规范.md)。**规则冲突时优先级**：安全 / 正确 > 最小改动 > 可读性 > 一致性；**不以仓库里的历史代码为准**。

---

## 一、校验只做一次：在信任边界

**规则**：入参校验只在数据进入系统的地方做一次，进去之后靠类型和契约，不再层层重复。

信任边界只有四处：

| 边界 | 校验方式 |
|------|---------|
| 对外 HTTP 入口 | Controller 的 `@Valid` + `*Request` 字段注解 |
| MQ 消费入口 | 消费者方法开头 |
| 定时任务 / 异步线程入口 | 任务方法开头 |
| 第三方回调 | 回调入口 |

**边界之内不校验**：ApplicationService、Repository、内部 Feign 调用不再判空、不再校验格式。

**domain 仍要校验，但校验的是业务不变量**，不是入参格式：

- ✅ 余额不能为负、状态机不能从「已取消」跳到「已支付」、资源归属必须是当前商户
- ❌ `if (request.getUserId() == null)`、`if (StringUtils.isBlank(name))` —— 边界已经做过

```java
// ❌ Controller 已 @Valid，Service 又判一遍格式
if (req.getUserId() == null) { throw BusinessFaultException.of(UserI18nKey.USER_ID_REQUIRED); }

// ✅ 只守业务不变量
if (order.getStatus() != STATUS_PENDING) { throw BusinessFaultException.of(OrderI18nKey.ORDER_STATUS_ILLEGAL); }
```

---

## 二、不过度设计：只给核心链路做一致性

**规则**：跨服务调用默认同步 Feign，失败就抛。只有**失败会导致资金 / 库存 / 权益不一致**的路径，才值得上 MQ、补偿表、本地消息表。

**判据一句话**：这个调用失败，用户是「少看一个推荐位」，还是「钱扣了货没发」？前者直接抛或降级，后者才做最终一致性。

**三个禁令**：

- ❌ 不要给每个 Feign 调用配「重试 + 熔断 + fallback + 补偿」四件套
- ❌ 不要因为「以后可能要异步」提前拆 MQ
- ❌ 不要为一个字段加配置开关，为一个实现建「接口 + 抽象类 + 工厂」

**自检**：这套机制如果永远不触发，代价是什么？如果答案是「多 200 行 + 一张没人看的补偿表」，就不该写。

---

## 三、异常：能不用 try-catch 就不用

**Controller 层一律不写 try-catch**。全局处理器已覆盖参数类错误（`@Valid` 失败 / 缺参 / 类型不匹配 / JSON 解析）、领域异常、限流、404/405 和兜底 500。再包一层只会把 500 变成 200，还把内部异常消息泄漏给前端。

```java
// ❌ 每个方法都包一层
try {
    return Result.success(service.doIt());
} catch (Exception e) {
    log.error("失败", e);
    return Result.error(e.getMessage());
}

// ✅ 直接抛，交给全局处理
return Result.success(service.doIt());
```

**业务错误直接 throw**：参数不合法走 `AssertParam`（`ClientFaultException` → 400），业务规则不允许走 `AssertBusiness`（`BusinessFaultException` → 200 + 业务码）。不要 `return Result.error(...)` —— 它默认 code 是 `400001`（HTTP 200），不会进统一 warn 日志和 `youyu_api_errors_total{fault="business"}`，排查时看不见；裸 `IllegalArgumentException` 是编程错误，落 500。

**只有三种情况该 catch**：

1. 外部不可控 IO（HTTP / 文件 / 第三方 SDK），需要降级或转换异常类型
2. 失败后必须做补偿或清理（释放锁、回滚本地状态）
3. 边界处把技术异常翻译成业务语义（解析 `NumberFormatException` 后抛 `ClientFaultException.of(key)`，而不是让它落 500）

**四条禁止**：

- ❌ `catch` 后 `return null` / 空集合 / 默认值 —— 异常变成「业务正常」
- ❌ `catch` 后只 `log` 不抛 —— 上层以为成功了
- ❌ `catch (Exception e)` 一把抓 —— NPE 也被当成业务异常
- ❌ 用异常做流程控制（`try { find() } catch (NotFound) {}`）

**catch 范围最小**：只包住真正可能抛的那一行，不要把整个方法体圈进去。

**哪些 message 能透传给前端？**

| 异常 | 前端拿到 | 日志 |
|------|---------|------|
| `ClientFaultException`（参数不合法，`AssertParam` 抛） | 原始文案 | `info` 单行（route + code + key）；真实 400，趋势看 `http_server_requests` |
| `BusinessFaultException`（业务规则不允许） | 原始文案 | `info` 单行；量看 `youyu_api_errors_total{fault="business"}` |
| `RateLimitException`（限流 / 防抖） | 原始文案 | `warn` 单行（安全事件留痕）；429 由状态码表达 |
| 技术异常（NPE / SQL / IO / 第三方 SDK） | 固定文案「服务器内部错误」 | `error` + 完整堆栈 |

判据一句话：**文案是写给用户看的就透传；写给排查的人看的（表名 / SQL / 类名 / 路径）一律换成固定文案。**

**拒绝类日志一律 info 起步，且不带堆栈**：生产文件日志默认只收 INFO 及以上，落 debug 等于线上永远看不见。
业务拒绝的堆栈只说明「在哪个方法抛的」，而 route + code + key 已经把「哪一次、哪个接口、哪条规则」说清楚了。
完整映射与日志级别见 [`docs/框架组件/异常处理实现.md`](../框架组件/异常处理实现.md)。

**异常里只放 i18n key，不放中文字面量** —— 文案在**构造异常时**按当前 Locale 渲染一次
（`ErrorCode#message(args)` → `I18N.resolve`），`getMessage()` 就是最终文案，出口
（`GlobalExceptionHandler` 和 SSE 这类直接写响应的位置）直接使用，不再查字典。
代价要知道：日志里没有稳定的 key 可聚合，按 `code` 看；MQ / 定时任务 / 异步线程没有请求上下文，
按 JVM 默认 Locale 渲染（`ContextTaskDecorator` 负责把 Locale 透传到异步线程池）。

**不要用 `IllegalArgumentException` 表达「用户参数错了」**：JDK 里它的语义是「调用这个方法的那段代码传错了参数」，
是编程错误，`GlobalExceptionHandler` 会把它当 500。面向用户的入参校验一律走 `AssertParam`。

**断言统一用 `AssertParam` / `AssertBusiness` 单行断言**，不写 `if + throw new ...Exception(...)` 样板 ——
两个类靠名字区分异常语义，断言条件一律是「通过」的谓词：

| 类 | 语义 | 抛出 | 全局处理器行为 |
|---|---|---|---|
| `AssertParam` | 调用方的参数不合法（DTO validate、边界入参校验） | `ClientFaultException` | **HTTP 400**（与 Spring 绑定类 400 同口径，4xx 面板 = 契约违约率） |
| `AssertBusiness` | 业务规则没满足（服务端状态不满足：会话忙、编码重复、库存不足） | `BusinessFaultException` | **HTTP 200 + 业务码** + `youyu_api_errors_total{fault,uri}` |

```java
// ❌ 三行说一件事（参数校验），且在断言处就把 key 解成了译文
if (providerCode == null || providerCode.isBlank()) {
    throw ClientFaultException.of(I18N.msg(AiI18nKey.AI_PROVIDER_CODE_REQUIRED));
}

// ✅ 一行一条规则，只传 key
AssertParam.assertTrue(providerCode != null && !providerCode.isBlank(), AiI18nKey.AI_PROVIDER_CODE_REQUIRED);
AssertParam.assertTrue(maxTokens == null || (maxTokens >= MIN && maxTokens <= MAX),
        AiI18nKey.AI_MAX_TOKENS_INVALID, MIN, MAX);

// ✅ 业务规则（不是参数错了，是状态不允许）：走 AssertBusiness，别混进 AssertParam
AssertBusiness.assertTrue(lockAcquired, AiI18nKey.AI_CONVERSATION_BUSY);

// ✅ 需要指定业务码（409001 冲突）：码必须显式给，否则进不了 business_errors{code} 下钻
AssertBusiness.assertTrueWithCode(versionMatches, GenericErrorCode.CONFLICT, BaseI18nKey.COMMON_CONCURRENT_CONFLICT);
AssertBusiness.failWithCode(GenericErrorCode.CONFLICT, BaseI18nKey.COMMON_CONCURRENT_CONFLICT);

// ✅ 限流不是业务拒绝：独立类型，走真实 429，还能带 ext（前端据此起倒计时）
throw RateLimitException.of(SeckillI18nKey.SECKILL_SYSTEM_BUSY).withExt(Map.of("retryAfterSeconds", 3));
```

注意条件是「通过」的谓词（正向断言），不是抛错条件；`null` 允许缺省的字段写成 `xx == null || 合法`。
取不到就抛的场景（`Optional orElseThrow`）不走断言：`.orElseThrow(() -> BusinessFaultException.of(XxxI18nKey.XXX))`。
完整方法面看源码：`AssertParam` 带 `assertFalse` / `assertNotNull`；`AssertBusiness` 是其业务异常版子集，
另有 `*WithCode` / `failWithCode`（显式业务码）。编译器需要「这里一定抛出」的位置（catch 之后还要用 try 里赋的值、
方法有返回值）保持 `throw BusinessFaultException.withKey(...)` 原样。

⚠️ 断言不接受 `Supplier<String>` 这类「本地拼调试文案」的入参：文案必须是 key。无消息版本抛通用参数错误，
在 MQ 消费者 / 定时任务 / 单测里同样不会炸（`I18N.resolve` 在 `MessageSource` 未初始化时直接返回 key）。

**文案本身怎么写**（key 命名、常量类、中英文两份）见 [国际化规范](./国际化规范.md) —— 这里只管抛什么异常，不管文案内容。

---

## 四、复用优先：有现成的就不准手搓

AI 最高频的浪费是重写一个已经存在的东西。**框架组件 / 已有注解 / 项目工具类能做的，一律不许自己写一套**。动手前按顺序停：

1. 这个类 / 方法**需要存在**吗？（YAGNI）
2. **框架组件**里有没有？（按场景查 [场景到组件映射表](../速查/场景到组件映射.md)）
3. **项目工具类**里有没有？（按类名查 [公共工具类清单](../速查/公共工具类清单.md)）
4. 标准库 / 框架能覆盖吗？
5. 已装的依赖能解决吗？（别为几行代码引新依赖）
6. 以上都不行，才写最少的可用代码

**项目里现成的、最容易被重复实现的**：

| 别自己写 | 用现成的 |
|---|---|
| `BeanUtils.copyProperties` | MapStruct `*Converter` |
| 集合空安全取值 / 批量构造 / `filter` `map` 转换 | `CollectionUtil` |
| 自定义分页对象 | framework 的 `Page` + `page.transform()` |
| 手写 `merchant_id` 过滤 | DO 实现 `MerchantScoped` + `merchantId` 标 `@TableField(fill = FieldFill.INSERT_UPDATE)`（条件由租户插件加） |
| 手写幂等 / 防重 | `@Idempotent` / `@AntiShake` |
| 手写权限判断 | `@Permission` |
| 手写限流 / 熔断 | Sentinel（网关 + 服务侧） |
| 手写加解密 / 密文配置 | `yy-encr:` / `@EncryptedField` / `@EncryptResponse` |
| 直接 `RocketMQTemplate` 发消息 | `YouYuMqTemplate` |
| 手写文件上传 / 导出 | 三段式上传组件 / `@Export` |
| 手写异常告警 | [告警通知](../框架组件/告警通知.md) |

**完整的公共工具清单**（判空 / 集合 / 日期 / JSON / 金额 / 脱敏 / 雪花 ID / 表单校验）见 [公共工具类清单](../速查/公共工具类清单.md) —— 写之前先扫一眼，不要靠猜方法名。
**按场景找组件**（MQ、幂等、权限、商户隔离、导出、加密、分页、并发更新、动态线程池…）见 [场景到组件映射表](../速查/场景到组件映射.md)。

**查完确实没有**：自己写可以，但要守住两条——
- 它是**通用能力**（预计 ≥2 个调用点）→ 先说明「仓库没有、打算新增 X」，经确认后放进 `youyu-common`（纯静态工具）或 `youyu-framework`（要注入 / 配配置 / 加注解的组件），**不要私藏在业务模块**
- 只用一次的一次性逻辑 → 内联在调用处，不要为「以后可能复用」在 common 里加方法

**常量同理，而且更严格**：**不为一个常量新建类**。先找它天然的「家」——枚举自己 / DO 的字段常量区 /
领域模型 / 使用方私有常量；只有「跨模块共享 + 没有自然归属」才放进已有的 `*Constants` 类。
一个只有 1~2 个 `static final` 的 `public final class` 就是凑数文件。细则见
[开发规范 § 常量放在哪](./开发规范.md#常量放在哪别为一个常量新建类)。

**两个额外自检**：

- **派生值不当独立入参**：能从别的参数算出来的值（`total = price * qty`），不要让调用方再传一遍，内部算
- **有等价实现就别新建**：先 grep，存在行为相同的函数就扩展它，不要造平行的第二个

---

## 五、精准修改：只动需求涉及的行

- 不改相邻代码、注释、格式；不重命名无关变量
- 不重构没坏的东西，即使你觉得能更好
- 看到无关的死代码 / 坏味道 → **只提，不动**
- 自己改动产生的孤儿 import / 变量 → 必须删
- **不在项目里留临时文件**（调试脚本、日志、备份、草稿、未被要求的文档）；调试完立即删

**「无人调用的方法」不必然要删**。删不删看「它是否还有存在必要性」，而不是「当前有没有调用点」：

- **该留**：它是能力的一部分、有明确的使用场景或即将被用——工具类的某个方法暂无人用、某条业务规则的唯一入口（如死信重放时的人工回滚入口）、对外可复用的 API。
- **该删**：它承载的逻辑已被别的实现取代、语义与现状矛盾、或纯属历史残留——例如旧写法被新写法替代后，旧方法留着只会误导。

判据一句话：**这个方法的删除，是「清理误导」，还是「砍掉能力」？** 前者删，后者留。拿不准就只提不动。

**检验**：每一行 diff 都能直接追溯到这次的需求。

---

## 六、不要防御性幻想

不假设「数据库字段被人改了」「Redis 数据被污染」「上游给了脏数据」。这些真发生了，是整个链路已经崩了，不是某个小函数判个空能兜住的。

具体表现：

- 给不可能为 null 的参数判空
- 给内部调用套 try-catch
- 给理论上才存在的并发场景加锁
- 为「万一以后要支持多租户」提前加 `tenantId` 参数

噪音会掩盖真问题，还让人误以为已经处理过了。

**如果确实认为某个边界需要额外防护**（并发冲突、极端输入、安全攻击），先说明三件事：会出什么问题、概率多大、要多写多少代码。确认后再加，不要默默扩大范围。

---

## 七、AI 特有的坑

这三类最容易出现在 AI 生成的代码里，review 时重点看：

| 坑 | 表现 | 怎么防 |
|---|---|---|
| 幻觉 API | 调了不存在的方法、注解属性、配置项 | 逐处点进定义，确认签名存在 |
| 伪造验证 | 声称「已测试通过」实际没跑；`assertTrue(true)` | 要求贴命令和输出 |
| 注释复读 | `// 设置名称`、`// 返回结果` | 注释只解释「为什么」 |

更完整的审查口径见 [代码审查 §七 AI 生成代码专项](./代码审查.md#七ai-生成代码专项)。

---

## 八、对外接口必须带文档注解

**规则**：新增或修改 `interfaces/controller/` 下的对外接口时，同步补齐文档描述
——没有描述的接口，doc.html 里只剩裸方法名，等于没写文档。

分工（详见 [SpringDoc使用指南](./SpringDoc使用指南.md)，项目已接入 therapi）：

- **DTO 类和字段：优先写 javadoc**（自动进文档），**不必逐个加 @Schema**；
  @Schema 只在枚举字段标 `allowableValues`（**禁止 implementation**，会把 Integer 渲染成
  string 枚举导致文档误导）、需要 example 或覆盖 javadoc 时用
- **Controller 必须手工配** `@Tag` + `@Operation(summary)`（javadoc 不生成 summary）
- `internal/` 包不用配

**这是新增接口的一部分，不是可选项**：diff 里出现新端点而没有任何文档描述，视为没写完。

---

## 自检清单

提交前逐条过：

- [ ] 入参校验只在 Controller / MQ / 定时任务 / 回调入口，Service 没有重复判空；domain 只守业务不变量
- [ ] 普通跨服务调用没有 MQ / 补偿 / 重试四件套
- [ ] Controller 层没有 try-catch；所有 catch 都有明确目的，没有 `return null` / 只 log / 一把抓
- [ ] 新增的工具类 / 方法仓库里确实没有，没有把派生值当独立入参；框架组件 / 已有注解 / 工具类能做的没有自己重写
- [ ] 改动只涉及需求相关的行，没有留下临时文件
- [ ] 新增 / 修改的对外接口带齐文档描述（Controller 配 @Tag/@Operation；DTO 优先 javadoc，@Schema 按需），见 SpringDoc使用指南
- [ ] 没有为「以后可能」加参数、开关、抽象层

---

**最后更新**: 2026-12-21（第四节升级为「有现成的就不准手搓」：补场景到组件映射表入口、禁止手搓清单、查无时的处理）
