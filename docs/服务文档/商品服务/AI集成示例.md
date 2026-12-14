# 商品编辑页「AI 润色」接入示例

## 结论先说

**不经过 youyu-product 后端**。商品编辑页（管理端 H5）直接调 AI 服务的 `/api/ai/text/polish`，拿到文本后在**前端**预览、编辑、写回表单；点「保存」时才走商品自己的保存接口落库。

理由：

- 润色结果是纯文本，不是商品状态，商品服务不需要保存它，也没有「润色」这个业务动作；
- AI 服务已挂在网关 `/api/ai/**`（LOGIN），H5 带登录态就能调，中间再加一层转发只是多一次网络跳转和一份 DTO；
- 写权限仍归商品保存接口——润色接口不鉴权到 `product:update`，它只出文本，不落库。

> `youyu-ai-api` / `youyu-ai-sdk` / `AiFeignClient` / `AiServiceClient` 模块保留（契约与 SDK 骨架），
> 但**当前没有内部 Feign 提供方**（`InternalAiController` 已于 2026-12-14 删除），别的服务要走 AI 就照本页经网关调 `/api/ai/**`。

## 前端调用

```javascript
// 商品编辑页：点「AI 润色」（管理端商品编辑弹窗已接入，见 views/product/list/index.vue）
async function polishDescription() {
  const originalText = form.description
  if (!originalText.trim()) return

  loading.value = true
  try {
    const resp = await request.post('/api/ai/text/polish', {
      originalText,
      hint: polishHint.value || undefined,  // 可选：用户用自己的话给润色方向，如「突出性价比」，不填也能润
      style: 'marketing',                   // 营销推广风格
      targetLanguage: 'zh',
      maxLength: Math.min(originalText.length * 2, 2000)
    })
    // resp.data = { polishedText, modelName, tokensUsed, processingTimeMs }
    preview.value = resp.data.polishedText   // 进预览抽屉，可编辑 / 重生成
    modelName.value = resp.data.modelName
  } catch (e) {
    // 失败保留原文，给可重试提示；不要静默改表单
    ElMessage.warning('AI 润色失败，可稍后重试')
  } finally {
    loading.value = false
  }
}
```

交互链路：**润色 → 预览（可编辑 / 重生成）→ 点「应用」写回表单 → 点「保存」才落库**。
润色结果绝不自动覆盖用户正在编辑的内容。

## 后端（可选，当前不需要）

如果以后真要由后端代调（例如批量任务），不要再建 api/sdk 模块，一个 `RestClient` 打网关即可：

```java
// POST /api/ai/text/polish，带 YY-User-Id / YY-User-Type / YY-Digest
// 批量场景注意：AI 按次计费，先限流再谈批量
```

## 注意事项

1. **耗时**：一次调用 1–3 秒，前端必须给 loading，按钮置灰防连点（连点就是连扣费）
2. **降级**：失败保留原文 + 提示重试，不要让编辑页因为 AI 挂掉而不可用
3. **成本**：AI 调用按 token 计费，`maxLength` 不要放飞；批量优化要单独限流
4. **内容**：润色后仍需人工确认，落库前过一遍平台的敏感词规则
