import request from '@/utils/request'
import type { PageRequest, PageResponse } from '@/types'

/** 提供商配置（密钥只回掩码，明文永不出后端） */
export interface AiProvider {
  id: number
  providerCode: string
  displayName: string
  baseUrl: string
  /** 厂商标识：DASHSCOPE / DEEPSEEK / SILICONFLOW / OPENAI / CUSTOM */
  vendor: string
  /** 厂商展示名 */
  vendorDisplayName: string
  /** 厂商级参数 JSON */
  vendorParams: string
  /** 展示排序，升序，0 表示未设置 */
  sortOrder: number
  /** 形如 sk-****abcd */
  maskedApiKey: string
  hasApiKey: boolean
  /** 0-停用 1-启用 */
  enabled: number
  timeoutMs: number
  maxRetries: number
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
  /** 明文：新增必填，编辑留空表示不改 */
  apiKey?: string
  enabled: boolean
  timeoutMs?: number
  maxRetries?: number
  /** 厂商标识，创建后不可修改 */
  vendor?: string
  vendorParams?: string
  sortOrder?: number
  /** 快捷加模型：新增厂商时勾选的预置模型编码 */
  presetModels?: string[]
  remark?: string
}

/** 厂商下拉选项 */
export interface AiVendorOption {
  code: string
  displayName: string
  /** 默认接口地址；为空表示需要手填 */
  defaultBaseUrl: string | null
  customBaseUrl: boolean
}

/** 厂商预置模型 */
export interface AiVendorPresetModel {
  modelCode: string
  displayName: string
  contextWindowTokens: number
  inputPricePer1k: number
  outputPricePer1k: number
}

export function getAiVendorOptions() {
  return request<AiVendorOption[]>({
    url: '/ai/provider/vendors',
    method: 'get'
  })
}

export function getAiVendorPresetModels(vendor: string) {
  return request<AiVendorPresetModel[]>({
    url: '/ai/provider/preset-models',
    method: 'get',
    params: { vendor }
  })
}

/** 场景路由 */
export interface AiSceneRoute {
  id: number
  sceneCode: string
  sceneName: string
  /** 路由指定的模型 ID（yy_ai_model_config.id，仅 CHAT 模型；不可用时自动模式按排序取下一个启用模型） */
  modelId: number
  temperature: number | null
  maxTokens: number | null
  dailyQuota: number | null
  configVersion: number
}

export interface AiSceneRoutePayload {
  id?: number
  sceneCode?: string
  modelId: number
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

/** 连通性测试：用该提供商下第一个启用的 CHAT 模型真打一次，返回最新健康状态 */
export function testAiProvider(id: number) {
  return request<AiProvider>({
    url: '/ai/provider/test',
    method: 'post',
    params: { id },
    timeout: 60000
  })
}

/** AI 模型配置（模型级上下文窗口与摘要压缩策略 / EMBEDDING 向量化参数） */
export interface AiModel {
  id: number
  /** 所属提供商主键 */
  providerId: number
  /** 所属提供商编码（后端回填，只读） */
  providerCode: string
  modelCode: string
  displayName: string
  /** CHAT-对话模型（默认） / EMBEDDING-向量模型（全局仅允许启用一个） */
  modelType: string
  /** 0-停用 1-启用 */
  enabled: number
  /** 展示排序 */
  sortOrder: number
  /** 自动路由权重 0-100 */
  weight: number
  /** 模型级厂商参数 JSON，覆盖厂商级同名配置 */
  vendorParams: string
  contextWindowTokens: number
  /** 每次模型请求保留的历史消息条数上限，0 不限 */
  contextMessages: number
  /** 单次用户提问内最多模型迭代次数（工具循环按需调整） */
  maxModelCallsPerRun: number
  /** 0-否 1-是 */
  summaryEnabled: number
  summaryTriggerTokens: number
  summaryKeepMessages: number
  summaryCharsPerToken: number
  /** 向量维度，固定 1024（与 pgvector 列一致） */
  embeddingDimension: number
  /** 输入单价（分/千 token）；EMBEDDING 模型即向量单价 */
  inputPricePer1k: number
  /** 输出单价（分/千 token）；EMBEDDING 模型不使用 */
  outputPricePer1k: number
  remark: string | null
  configVersion: number
}

export interface AiModelPayload {
  id?: number
  /** 所属提供商主键 */
  providerId: number
  modelCode: string
  displayName: string
  /** CHAT / EMBEDDING */
  modelType: string
  enabled: boolean
  sortOrder?: number
  weight?: number
  vendorParams?: string
  contextWindowTokens: number
  contextMessages: number
  maxModelCallsPerRun: number
  summaryEnabled: boolean
  summaryTriggerTokens: number
  summaryKeepMessages: number
  summaryCharsPerToken: number
  embeddingDimension?: number
  /** 输入单价（分/千 token）；EMBEDDING 模型即向量单价 */
  inputPricePer1k?: number
  /** 输出单价（分/千 token）；EMBEDDING 模型不使用 */
  outputPricePer1k?: number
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

// ==================== 知识库管理 ====================

export interface KnowledgeBaseVO {
  id: number
  name: string
  description: string | null
  /** PUBLIC 所有用户可检索 / RESTRICTED 仅所有者与授权用户可检索 */
  visibility: string
  ownerId: number | null
  grantUserIds: number[]
  docCount: number
  createTime: string | null
  updateTime: string | null
}

export interface KnowledgeBasePayload {
  id?: number
  name: string
  description?: string
  visibility: 'PUBLIC' | 'RESTRICTED'
  userIds?: number[]
}

export function getKnowledgeBaseList() {
  return request<KnowledgeBaseVO[]>({ url: '/ai/knowledge/base/list', method: 'get' })
}

export function createKnowledgeBase(data: KnowledgeBasePayload) {
  return request<{ id: number }>({ url: '/ai/knowledge/base/create', method: 'post', data })
}

export function updateKnowledgeBase(data: KnowledgeBasePayload) {
  return request<void>({ url: '/ai/knowledge/base/update', method: 'post', data })
}

export function deleteKnowledgeBase(id: number) {
  return request<void>({ url: '/ai/knowledge/base/delete', method: 'post', params: { id } })
}

// ==================== 知识库（RAG 阶段一） ====================

export interface KnowledgeDoc {
  id: number
  kbId: number
  kbName: string | null
  title: string
  fileName: string
  fileExt: string
  fileSize: number
  /** PENDING / PROCESSING / READY / FAILED */
  status: string
  chunkCount: number
  errorCode: string | null
  /** 后端已按当前语言渲染的失败原因 */
  errorMessage: string | null
  effectiveAt: string | null
  embeddingModel: string | null
  /** 资料原文内容 SHA-256（自定义单篇评测时用于自动回填 sourceSha256） */
  contentHash?: string | null
  /** 是否与当前启用的向量模型不一致（需要重新向量化） */
  stale: boolean
  /** PROCESSING 进度：已向量化切片数 / 总切片数 */
  processedChunks: number
  totalChunks: number
  createBy: number | null
  updateTime: string | null
}

export interface KnowledgeChunk {
  chunkId: number
  chunkIndex: number
  sectionPath: string | null
  content: string
}

export interface KnowledgeDetail extends Omit<KnowledgeDoc, 'createBy' | 'updateTime'> {
  searchable: boolean
  /** TXT 文档级自定义分隔符（可空） */
  txtSeparator: string | null
  /** TXT 文档级最大 token（可空） */
  maxTokens: number | null
  /** 本篇文档级有效切块参数 */
  targetChars: number
  maxChars: number
  overlapChars: number
  minChars: number
  rawTextPreview: string | null
  chunkTotal: number
  page: number
  size: number
  chunks: KnowledgeChunk[]
}

export interface KnowledgeDebugRequest {
  query: string
  /** LEXICAL / VECTOR / HYBRID */
  mode: string
  /** BM25 / TS_RANK；两者都用 PG pdb.jieba 分词，仅调试台用于对比排序，不传用检索调优配置默认值 */
  lexicalStrategy?: string
  vectorTopK?: number
  lexicalTopK?: number
  fusionTopK?: number
  maxDistance?: number
  docId?: number
  kbId?: number
}

export interface KnowledgeDebugHit {
  chunkId: number
  docId: number
  title: string
  sectionPath: string | null
  chunkIndex: number
  content: string
}

export interface KnowledgeDebugResult {
  query: string
  mode: string
  /** 实际使用的词项策略：BM25 / TS_RANK */
  lexicalStrategy: string
  queryTokens: string[]
  embeddingModel: string | null
  lexicalAvailable: boolean
  /** 词项通道失败原因码；正常为 null */
  lexicalError: string | null
  vectorAvailable: boolean
  /** 向量通道降级 / 失败原因码；正常为 null */
  vectorError: string | null
  degraded: boolean
  elapsedMs: number
  vectorElapsedMs: number
  lexicalElapsedMs: number
  lexicalHits: (KnowledgeDebugHit & { rank: number })[]
  vectorHits: (KnowledgeDebugHit & { distance: number })[]
  fused: (KnowledgeDebugHit & { rrfScore: number; vectorRank: number | null; lexicalRank: number | null })[]
  /** 按 maxPerDoc / maxContextChars 裁剪后的最终注入片段 */
  selected: (KnowledgeDebugHit & { rrfScore: number; vectorRank: number | null; lexicalRank: number | null })[]
}

export function uploadKnowledgeDoc(data: {
  kbId: number
  title: string
  fileId: string
  effectiveAt?: string
  /** 仅 TXT 生效：自定义分隔符，支持 \\n 转义 */
  txtSeparator?: string
  /** 仅 TXT 生效：单切片最大 token（50~2000，估算）；与 targetChars / maxChars 互斥 */
  maxTokens?: number
  /** 文档级切块参数（空则用默认值 / 按 maxChars 等比推导） */
  targetChars?: number
  maxChars?: number
  overlapChars?: number
  minChars?: number
}) {
  return request<{ docId: number; status: string }>({
    url: '/ai/knowledge/upload',
    method: 'post',
    data
  })
}

export function getKnowledgeDocList(kbId?: number) {
  return request<KnowledgeDoc[]>({
    url: '/ai/knowledge/list',
    method: 'get',
    params: kbId != null ? { kbId } : undefined
  })
}

export function getKnowledgeDocDetail(id: number, page = 1, size = 20) {
  return request<KnowledgeDetail>({
    url: '/ai/knowledge/detail',
    method: 'get',
    params: { id, page, size }
  })
}

export function reprocessKnowledgeDoc(id: number) {
  return request<{ status: string }>({
    url: '/ai/knowledge/reprocess',
    method: 'post',
    params: { id }
  })
}

export function reparseKnowledgeDoc(id: number) {
  return request<{ status: string }>({
    url: '/ai/knowledge/reparse',
    method: 'post',
    params: { id }
  })
}

export function updateKnowledgeChunkConfig(data: {
  id: number
  targetChars: number
  maxChars: number
  overlapChars: number
  minChars: number
}) {
  return request<{ status: string }>({
    url: '/ai/knowledge/chunk-config',
    method: 'post',
    data
  })
}

export function stopKnowledgeDoc(id: number) {
  return request<{ status: string }>({
    url: '/ai/knowledge/stop',
    method: 'post',
    params: { id }
  })
}

export function reembedKnowledgeDocs(docIds?: number[], kbId?: number) {
  return request<{ queued: number }>({
    url: '/ai/knowledge/reembed',
    method: 'post',
    data: { ...(docIds && docIds.length ? { docIds } : {}), ...(kbId != null ? { kbId } : {}) }
  })
}

export function deleteKnowledgeDoc(id: number) {
  return request<void>({
    url: '/ai/knowledge/delete',
    method: 'post',
    params: { id }
  })
}

export function debugKnowledgeSearch(data: KnowledgeDebugRequest) {
  return request<KnowledgeDebugResult>({
    url: '/ai/knowledge/debug',
    method: 'post',
    data,
    timeout: 30000
  })
}

// ==================== 知识库评测（管理端） ====================

export interface KnowledgeEvaluationSuite {
  version: string
  source: string
  sourceSha256: string
  caseCount: number
}

export interface KnowledgeEvaluationStartPayload {
  /** 单篇资料评测；与 kbIds 互斥；都不传表示全部知识库 */
  docId?: number
  /** 一个或多个知识库评测；不传且 docId 为空表示全部知识库 */
  kbIds?: number[]
  /** all / retrieval / planned / chat，默认 all */
  mode?: string
  /** 内置用例版本，与 suiteJson 二选一 */
  suiteVersion?: string
  /** 自定义用例 JSON，与 suiteVersion 二选一 */
  suiteJson?: string
  /** 可选：只跑指定用例 ID */
  caseIds?: string[]
}

export interface KnowledgeEvaluationLayerSummary {
  cases: number
  evidenceCases: number
  recallAt8: number | null
  hitAt8: number | null
  mrrAt8: number | null
  top1: number | null
  selectedEvidenceRecall: number | null
  allEvidenceSelectedRate: number | null
  planningCorrectRate: number | null
  retrievalP95Ms: number | null
  retrievalSamples: number
  firstTokenP95Ms: number | null
  turnP95Ms: number | null
  vectorDistances?: { samples: number; min: number | null; median: number | null; p95: number | null }
  refusalRulePass?: { passed: number; total: number }
  textRuleFailures: string[]
  citationNumberFailures: string[]
  transportFailures: string[]
  planningFailures: string[]
  executionErrors: { id: string; error: string }[]
  degradedCases: string[]
  missingEvidence: string[]
  ledgerCostMicros: number
  semanticReview: string
}

export interface KnowledgeEvaluationRun {
  id: number
  name: string
  docId: number | null
  docTitle: string
  /** DOC / KB / ALL */
  scopeType: string
  scopeJson: string | null
  suiteVersion: string
  suiteSha256: string
  sourceSha256: string
  mode: string
  /** PENDING / RUNNING / SUCCESS / FAILED */
  status: string
  progressCurrent: number
  progressTotal: number
  errorMessage: string | null
  summary: Record<string, KnowledgeEvaluationLayerSummary> | null
  startedAt: string | null
  finishedAt: string | null
  createTime: string | null
}

export interface KnowledgeEvaluationDetail extends KnowledgeEvaluationRun {
  report: {
    manifest: Record<string, unknown>
    smoke: Record<string, unknown>[]
    cases: Record<string, unknown>[]
    results: Record<string, unknown>[]
    summary: Record<string, KnowledgeEvaluationLayerSummary>
  } | null
}

export function getKnowledgeEvaluationSuites() {
  return request<KnowledgeEvaluationSuite[]>({
    url: '/ai/knowledge/evaluation/suites',
    method: 'get'
  })
}

export function getKnowledgeEvaluationRuns() {
  return request<KnowledgeEvaluationRun[]>({
    url: '/ai/knowledge/evaluation/runs',
    method: 'get'
  })
}

export function getKnowledgeEvaluationDetail(id: number) {
  return request<KnowledgeEvaluationDetail>({
    url: '/ai/knowledge/evaluation/detail',
    method: 'get',
    params: { id }
  })
}

export function startKnowledgeEvaluation(data: KnowledgeEvaluationStartPayload) {
  return request<{ id: number; status: string }>({
    url: '/ai/knowledge/evaluation/start',
    method: 'post',
    data
  })
}

/** AI 运行观测：调用账本记录 */
export interface AiCallRecord {
  id: number
  conversationId: number
  turnId: number
  userId: number
  sceneCode: string
  providerCode: string
  callType: string
  model: string
  promptTokens: number
  completionTokens: number
  totalTokens: number
  costMicros: number
  status: number
  errorCode: string | null
  processingTimeMs: number
  requestContent?: string | null
  responseContent?: string | null
  traceId: string | null
  createTime: string
}

export interface AiCallRecordQuery extends PageRequest {
  userId?: number | null
  conversationId?: number | null
  turnId?: number | null
  sceneCode?: string
  providerCode?: string
  callType?: string
  model?: string
  status?: number | null
  traceId?: string
  startTime?: string
  endTime?: string
}

export interface AiUsageStat {
  userId: number
  sceneCode: string
  statDate: string
  callCount: number
  successCount: number
  failCount: number
  promptTokens: number
  completionTokens: number
  totalTokens: number
  costMicros: number
  totalProcessingTimeMs: number
}

export interface AiUsageStatsQuery extends PageRequest {
  userId?: number | null
  sceneCode?: string
  startDate?: string
  endDate?: string
}

export interface AiConversationTrace {
  id: number
  userId: number
  title: string
  status: number
  turnCount: number
  lastMessageAt: string | null
  createTime: string
  updateTime: string
}

export interface AiConversationQuery extends PageRequest {
  userId?: number | null
  keyword?: string
  status?: number | null
  startTime?: string
  endTime?: string
}

export interface AiTurnMessage {
  id: number
  role: string
  content: string | null
  reasoningContent: string | null
  sources: Array<Record<string, unknown>>
  productId: number | null
  createTime: string
}

export interface AiToolCall {
  id: number
  callIndex: number
  toolCallId: string
  toolName: string
  arguments: string | null
  result: string | null
  status: number
  errorCode: string | null
  elapsedMs: number
  truncated?: boolean
  createTime: string
}

export interface AiTurnTrace {
  id: number
  conversationId: number
  userId: number
  status: number
  errorCode: string | null
  intent: string | null
  needRetrieval: number
  rewrittenQuery: string | null
  keywords: string | null
  degradedCode: string | null
  createTime: string | null
  retrievalMode: string | null
  lexicalStrategy: string | null
  queryTokens: string | null
  embeddingModel: string | null
  lexicalAvailable: number
  vectorAvailable: number
  retrievalElapsedMs: number
  selectedChunks: string | null
  candidateChunks: string | null
  traceId: string | null
  userMessage: AiTurnMessage | null
  assistantMessage: AiTurnMessage | null
  toolCalls: AiToolCall[]
  callRecords: AiCallRecord[]
}

export interface AiConversationDetail {
  id: number
  userId: number
  title: string
  status: number
  turnCount: number
  lastMessageAt: string | null
  createTime: string
  updateTime: string
  turns: AiTurnTrace[]
}

/** 调用账本分页（不含请求/响应正文） */
export function getAiCallRecordPage(query: AiCallRecordQuery) {
  const { page, pageSize, ...body } = query
  return request<PageResponse<AiCallRecord>>({
    url: '/ai/observability/call-record/page',
    method: 'post',
    params: { page, pageSize },
    data: body
  })
}

/** 调用账本详情（含请求/响应正文） */
export function getAiCallRecordDetail(id: number) {
  return request<AiCallRecord>({
    url: '/ai/observability/call-record/detail',
    method: 'get',
    params: { id }
  })
}

/** 用量日统计分页 */
export function getAiUsageStatsPage(query: AiUsageStatsQuery) {
  const { page, pageSize, ...body } = query
  return request<PageResponse<AiUsageStat>>({
    url: '/ai/observability/usage-stat/page',
    method: 'post',
    params: { page, pageSize },
    data: body
  })
}

/** 会话追踪分页 */
export function getAiConversationPage(query: AiConversationQuery) {
  const { page, pageSize, ...body } = query
  return request<PageResponse<AiConversationTrace>>({
    url: '/ai/observability/conversation/page',
    method: 'post',
    params: { page, pageSize },
    data: body
  })
}

/** 会话追踪详情 */
export function getAiConversationDetail(id: number) {
  return request<AiConversationDetail>({
    url: '/ai/observability/conversation/detail',
    method: 'get',
    params: { id }
  })
}
