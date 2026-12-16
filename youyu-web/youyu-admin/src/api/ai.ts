import request from '@/utils/request'

/** 提供商配置（密钥只回掩码，明文永不出后端） */
export interface AiProvider {
  id: number
  providerCode: string
  displayName: string
  baseUrl: string
  model: string
  /** 形如 sk-****abcd */
  maskedApiKey: string
  hasApiKey: boolean
  /** 0-停用 1-启用 */
  enabled: number
  /** 0-否 1-是 */
  isDefault: number
  timeoutMs: number
  maxRetries: number
  /** 分/千 token */
  inputPricePer1k: number
  /** 分/千 token */
  outputPricePer1k: number
  /** OK / FAIL / UNKNOWN */
  healthStatus: string
  lastCheckTime: string | null
  configVersion: number
  remark: string | null
}

export interface AiProviderPayload {
  id?: number
  providerCode?: string
  displayName: string
  baseUrl: string
  model: string
  /** 明文：新增必填，编辑留空表示不改 */
  apiKey?: string
  enabled: boolean
  defaultProvider: boolean
  timeoutMs?: number
  maxRetries?: number
  inputPricePer1k?: number
  outputPricePer1k?: number
  remark?: string
}

/** 场景路由 */
export interface AiSceneRoute {
  id: number
  sceneCode: string
  sceneName: string
  providerCode: string
  fallbackCode: string | null
  modelOverride: string | null
  temperature: number | null
  maxTokens: number | null
  dailyQuota: number | null
  configVersion: number
}

export interface AiSceneRoutePayload {
  id?: number
  sceneCode?: string
  providerCode: string
  fallbackCode?: string
  modelOverride?: string
  temperature?: number | null
  maxTokens?: number | null
  dailyQuota?: number | null
}

export interface AiSceneOption {
  code: string
  name: string
}

export function getAiProviderList() {
  return request<AiProvider[]>({
    url: '/ai/provider/list',
    method: 'get'
  })
}

export function createAiProvider(data: AiProviderPayload) {
  return request<number>({
    url: '/ai/provider/create',
    method: 'post',
    data
  })
}

export function updateAiProvider(data: AiProviderPayload) {
  return request<void>({
    url: '/ai/provider/update',
    method: 'post',
    data
  })
}

export function deleteAiProvider(id: number) {
  return request<void>({
    url: '/ai/provider/delete',
    method: 'post',
    params: { id }
  })
}

/** 设为默认（后端保证唯一） */
export function setDefaultAiProvider(id: number) {
  return request<void>({
    url: '/ai/provider/set-default',
    method: 'post',
    params: { id }
  })
}

/** 连通性测试：真打一次模型，返回最新健康状态 */
export function testAiProvider(id: number) {
  return request<AiProvider>({
    url: '/ai/provider/test',
    method: 'post',
    params: { id },
    timeout: 60000
  })
}

/** AI 模型配置（模型级上下文窗口与摘要压缩策略） */
export interface AiModel {
  id: number
  providerCode: string
  modelCode: string
  displayName: string
  /** 0-停用 1-启用 */
  enabled: number
  contextWindowTokens: number
  /** 每次模型请求保留的历史消息条数上限，0 不限 */
  contextMessages: number
  /** 0-否 1-是 */
  summaryEnabled: number
  summaryTriggerTokens: number
  summaryKeepMessages: number
  summaryCharsPerToken: number
  remark: string | null
  configVersion: number
}

export interface AiModelPayload {
  id?: number
  providerCode: string
  modelCode: string
  displayName: string
  enabled: boolean
  contextWindowTokens: number
  contextMessages: number
  summaryEnabled: boolean
  summaryTriggerTokens: number
  summaryKeepMessages: number
  summaryCharsPerToken: number
  remark?: string
}

export function getAiModelList() {
  return request<AiModel[]>({
    url: '/ai/model/list',
    method: 'get'
  })
}

export function createAiModel(data: AiModelPayload) {
  return request<number>({
    url: '/ai/model/create',
    method: 'post',
    data
  })
}

export function updateAiModel(data: AiModelPayload) {
  return request<void>({
    url: '/ai/model/update',
    method: 'post',
    data
  })
}

export function deleteAiModel(id: number) {
  return request<void>({
    url: '/ai/model/delete',
    method: 'post',
    params: { id }
  })
}

export function getAiSceneRouteList() {
  return request<AiSceneRoute[]>({
    url: '/ai/scene-route/list',
    method: 'get'
  })
}

export function getAiSceneOptions() {
  return request<AiSceneOption[]>({
    url: '/ai/scene-route/scenes',
    method: 'get'
  })
}

/** 保存路由：不传 id 即新增 */
export function saveAiSceneRoute(data: AiSceneRoutePayload) {
  return request<number>({
    url: '/ai/scene-route/save',
    method: 'post',
    data
  })
}

export function deleteAiSceneRoute(id: number) {
  return request<void>({
    url: '/ai/scene-route/delete',
    method: 'post',
    params: { id }
  })
}

// ==================== 一次性文本（业务接入） ====================

export interface AiPolishPayload {
  /** 待润色文本，必填，最多 4000 字 */
  originalText: string
  /** 润色方向 / 要求，可选，用自己的话说想要的效果，如「突出性价比」「更口语化」 */
  hint?: string
}

export interface AiPolishResult {
  polishedText: string
  modelName: string
  tokensUsed: number
  processingTimeMs: number
}

/**
 * 文本润色：走网关 /api/ai/text/polish（LOGIN），不经商品后端。
 * 返回结果只在前端预览，写回仍由商品自己的保存接口落库。
 */
export function polishText(data: AiPolishPayload) {
  return request<AiPolishResult>({
    url: '/ai/text/polish',
    method: 'post',
    data,
    timeout: 60000
  })
}
