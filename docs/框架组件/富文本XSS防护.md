# 富文本 XSS 防护（XssCleaner / @XssCheck）

> 富文本（商品详情、公告、评论）天生要保留 HTML 标签，不能用「过滤尖括号」的朴素方式，
> 必须用 jsoup 白名单清洗。本项目分两层防护：入参拦截（`@XssCheck`）+ 存储清洗（`XssCleaner`）。

## 一、双层防护各司其职

| 层 | 手段 | 适用场景 | 行为 |
|----|------|---------|------|
| 入参拦截 | `@XssCheck`（字段级校验注解） | 富文本字段（会 `v-html` 渲染的输入） | 命中危险内容直接校验失败、拦截拒绝 |
| 存储清洗 | `XssCleaner.clean()` | 服务端存储富文本时 | 白名单清洗后落库，读取无需重复清洗 |

**关键原则：XSS 只针对「富文本字段」，不针对普通字段。** 手机号、金额、ID、密码等字段
不含 HTML，不需要也不应该清洗（清洗反而可能误伤，如密码中的 `<` 字符）。

## 二、@XssCheck 入参拦截

字段级注解，纳入自研 `@CheckForm` 校验体系（与 `@NotEmpty`、`@WordCase` 等规则注解同族），
命中白名单外内容即校验失败拒绝，**不静默清洗**（清洗 = 静默篡改用户输入，拒绝能让用户自行修正）：

```java
@CheckForm(label = "商品发布")
public class ProductPublishForm implements Form {
    @Check(value = "商品详情", required = true)
    @XssCheck          // 宽松白名单（允许 img），适用于商品详情
    private String detail;

    @Check(value = "评论内容", required = true)
    @XssCheck(mode = XssCheck.Mode.BASIC)   // 默认白名单（不含 img），适用于评论
    private String comment;
}
```

**为什么拦截而不是清洗？** 用户输入 `<b>好</b><script>坏</script>` 被静默改成 `<b>好</b>`
时用户毫无感知；直接拒绝则用户明确知道内容不合法。真正需要保留安全标签的场景，
走 `Form.preHandle()` 或存储时 `XssCleaner.clean()` 主动清洗。

## 三、XssCleaner 存储 / 判定 API

```java
// 默认白名单（basic 基础排版，不含 img）：评论、昵称、普通富文本
String safe = XssCleaner.clean(userInput);

// 宽松白名单（含 img、表格）：商品详情等需要展示图片的富文本
String safe = XssCleaner.cleanRelaxed(userInput);

// 判定是否含危险内容（不修改输入）：配合 @XssCheck / 自定义流程使用
boolean dirty = XssCleaner.isDirty(userInput);          // 默认白名单
boolean dirty = XssCleaner.isDirtyRelaxed(userInput);   // 宽松白名单
```

判定用 jsoup `Cleaner.isValid()`（所有标签/属性/协议均在白名单内即干净），
不受强制属性、属性顺序规范化的影响，不会把合法链接误判为危险内容（已用 jsoup 1.17.2 实测验证）。

## 四、白名单细节

两个内置白名单共同的安全约束：

| 约束 | 说明 |
|------|------|
| 链接协议收窄 | `a[href]`、`img[src]` 仅允许 `http/https`（ftp/mailto/javascript 全拒） |
| 强制 `rel="nofollow noopener noreferrer"` | nofollow 防 SEO 操纵；noopener/noreferrer 防 `target=_blank` 反向标签劫持（window.opener 攻击） |
| 白名单分层 | `BASIC` 基于 `Safelist.basic()`（不含 img）；`RELAXED` 基于 `Safelist.relaxed()`（含 img） |

命中剔除的内容：`<script>`、`<iframe>`、事件属性（`on*`）、`javascript:` 协议、
`style` 属性等一切白名单外标签与属性。

## 五、清洗时机与前端兜底

1. **入参**：富文本字段标注 `@XssCheck` 拦截
2. **存储**：需要保留安全标签的场景，落库前 `XssCleaner.clean()` 清洗一次，读取时无需重复清洗
3. **前端**：`v-html` 渲染前可用 DOMPurify 兜底（纵深防御，不依赖单点）

## 六、依赖

jsoup 1.17.2（根 pom 版本管理 + `youyu-common` 引入），业务模块无需单独添加。
