<template>
  <div>
    <el-alert
      type="info"
      :closable="false"
      show-icon
      title="知识库评测：支持全部知识库 / 指定一个或多个知识库 / 单篇资料，后台异步执行并生成指标报表"
      description="用例证据用「章节 + 原文片语」匹配，不绑定数据库切片 ID；文本规则和引用编号只做机器初筛，事实正确性仍需人工复核。单篇资料评测要求用例 sourceSha256 与资料一致；知识库 / 全库评测按范围内所有 READY 资料检索。完整跑一次 40 题会真实调用规划 / 向量 / 回答模型并消耗 token，请确认后发起。"
      style="margin-bottom: 12px"
    />

    <el-card shadow="never" class="eval-card">
      <template #header>
        <div class="card-header">
          <span>发起评测</span>
          <span class="hint">单篇资料评测要求 sourceSha256 与资料一致；知识库 / 全库评测按范围内 READY 资料检索</span>
        </div>
      </template>
      <el-form label-width="110px" class="eval-form">
        <el-form-item label="评测范围" required>
          <el-radio-group v-model="form.scope">
            <el-radio-button value="ALL">全部知识库</el-radio-button>
            <el-radio-button value="KB">指定知识库</el-radio-button>
            <el-radio-button value="DOC">单篇资料</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.scope === 'KB'" label="评测知识库" required>
          <el-select v-model="form.kbIds" multiple filterable placeholder="选择一个或多个知识库" style="width: 100%">
            <el-option
              v-for="base in bases"
              :key="base.id"
              :label="`${base.name}（${base.docCount} 篇${base.visibility === 'RESTRICTED' ? '，受限库' : ''}）`"
              :value="base.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.scope === 'DOC'" label="评测资料" required>
          <el-select v-model="form.docId" filterable placeholder="选择 READY 资料（单篇）" style="width: 100%">
            <el-option
              v-for="doc in readyDocs"
              :key="doc.id"
              :label="`${doc.title}（#${doc.id}，${doc.chunkCount} 片${doc.stale ? '，模型已过期' : ''}）`"
              :value="doc.id"
              :disabled="doc.stale"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="用例来源" required>
          <el-radio-group v-model="form.suiteMode">
            <el-radio value="builtin">内置用例</el-radio>
            <el-radio value="custom">自定义用例（Excel）</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.suiteMode === 'builtin'" label="内置用例">
          <el-select v-model="form.suiteVersion" placeholder="选择内置用例" style="width: 100%">
            <el-option
              v-for="suite in suites"
              :key="suite.version"
              :label="`${suite.version}（${suite.caseCount} 题，sha256 ${shortHash(suite.sourceSha256)}）`"
              :value="suite.version"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-else label="导入用例" required>
          <div class="custom-suite">
            <div class="suite-actions">
              <el-button size="small" :icon="Download" @click="handleDownloadTemplate">下载模板（含示例）</el-button>
              <el-upload
                :auto-upload="false"
                :show-file-list="false"
                accept=".xlsx"
                :on-change="handleSuiteFile"
              >
                <el-button size="small" :icon="Upload" :loading="suiteParsing">选择 Excel（.xlsx）</el-button>
              </el-upload>
              <span class="hint">前端本地解析，后台只接收 JSON；支持多轮历史与证据标注</span>
            </div>
            <el-alert
              v-if="suiteImportErrors.length"
              type="error"
              :closable="false"
              show-icon
              :title="`导入文件有 ${suiteImportErrors.length} 个问题，请修正后重新选择`"
            >
              <ul class="suite-error-list">
                <li v-for="(err, idx) in suiteImportErrors.slice(0, 12)" :key="idx">{{ err }}</li>
                <li v-if="suiteImportErrors.length > 12">……还有 {{ suiteImportErrors.length - 12 }} 项</li>
              </ul>
            </el-alert>
            <div v-if="parsedSuite && !suiteImportErrors.length" class="suite-preview">
              <div class="suite-summary">
                已解析 <b>{{ parsedSuite.cases.length }}</b> 条用例 · 版本
                <span class="mono">{{ normalizedParsedSuite?.version }}</span> · 来源
                <span>{{ normalizedParsedSuite?.source }}</span>
                <span v-if="!parsedSuite.sourceSha256" class="muted">· sourceSha256 自动生成</span>
              </div>
              <el-table :data="parsedSuite.cases.slice(0, 5)" border stripe size="small">
                <el-table-column label="行" prop="rowNo" width="52" />
                <el-table-column label="用例ID" prop="id" width="110" />
                <el-table-column label="分类" prop="category" width="120" />
                <el-table-column label="问题" prop="question" min-width="220" show-overflow-tooltip />
                <el-table-column label="期望" prop="expectation" width="86" />
                <el-table-column label="历史轮数" width="86">
                  <template #default="{ row }">{{ row.history.length }}</template>
                </el-table-column>
                <el-table-column label="证据" width="70">
                  <template #default="{ row }">{{ row.evidence.length }}</template>
                </el-table-column>
              </el-table>
              <div v-if="parsedSuite.cases.length > 5" class="muted">
                仅预览前 5 条，实际提交 {{ parsedSuite.cases.length }} 条
              </div>
              <el-collapse>
                <el-collapse-item :title="`查看生成的 JSON（${parsedSuite.cases.length} 条）`">
                  <pre class="json-block">{{ suitePreviewJson }}</pre>
                </el-collapse-item>
              </el-collapse>
            </div>
          </div>
        </el-form-item>
        <el-form-item label="评测模式">
          <el-select v-model="form.mode" style="width: 100%">
            <el-option label="完整：检索核心 + 规划检索 + 完整问答（all）" value="all" />
            <el-option label="仅检索核心（retrieval，只调 query embedding）" value="retrieval" />
            <el-option label="规划后检索（planned，规划 LLM + embedding）" value="planned" />
            <el-option label="完整问答（chat，规划 + 检索 + 回答 LLM）" value="chat" />
          </el-select>
        </el-form-item>
        <el-form-item label="指定用例 ID">
          <el-input v-model="form.caseIdsText" clearable placeholder="留空跑全部；定向复核可用逗号分隔，如 p01,p05" />
        </el-form-item>
        <el-form-item>
          <el-button
            v-permission="'ai:evaluation:run'"
            type="primary"
            :icon="VideoPlay"
            :loading="starting"
            @click="handleStart"
          >
            发起评测
          </el-button>
          <el-button :icon="Refresh" @click="loadRuns()">刷新运行列表</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <div class="toolbar" style="margin-top: 14px">
      <span class="section-title">运行记录</span>
      <span class="hint inline">有 PENDING / RUNNING 任务时每 2 秒自动刷新进度</span>
    </div>

    <el-table v-loading="loading" :data="runs" border stripe>
      <el-table-column label="任务" min-width="220">
        <template #default="{ row }">
          <div>{{ row.name }}</div>
          <div class="muted mono">#{{ row.id }} · {{ row.suiteVersion }} · {{ row.mode }}</div>
        </template>
      </el-table-column>
      <el-table-column label="状态 / 进度" width="170">
        <template #default="{ row }">
          <el-tag v-if="row.status === 'SUCCESS' && runHasExecutionErrors(row)" type="warning" size="small">
            完成（有执行错误）
          </el-tag>
          <el-tag v-else :type="statusTagType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
          <div class="muted progress-text">{{ row.progressCurrent }} / {{ row.progressTotal }}</div>
          <el-progress
            v-if="row.status === 'RUNNING'"
            :percentage="progressPercent(row)"
            :stroke-width="6"
            :show-text="false"
          />
        </template>
      </el-table-column>
      <el-table-column label="核心指标" min-width="240">
        <template #default="{ row }">
          <template v-if="row.summary">
            <div v-for="(item, layer) in row.summary" :key="layer" class="metric-line">
              <el-tag size="small" type="info">{{ layerLabel(String(layer)) }}</el-tag>
              <span class="mono">
                Recall@8 {{ pct(item.recallAt8) }} · Top1 {{ pct(item.top1) }} · 首字P95 {{ ms(item.firstTokenP95Ms) }}
              </span>
            </div>
          </template>
          <span v-else class="muted">{{ row.errorMessage || '-' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="创建 / 完成时间" width="180">
        <template #default="{ row }">
          <div>{{ formatTime(row.createTime) }}</div>
          <div class="muted">{{ row.finishedAt ? formatTime(row.finishedAt) : '-' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="110" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" :icon="View" :disabled="!row.summary && !row.errorMessage" @click="openDetail(row)">
            查看报表
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-drawer v-model="detailVisible" title="评测报表" size="82%" destroy-on-close>
      <div v-loading="detailLoading">
        <template v-if="detail">
          <el-alert
            v-if="detail.errorMessage"
            type="error"
            :closable="false"
            show-icon
            :title="detail.errorMessage"
            style="margin-bottom: 12px"
          />
          <el-alert
            v-if="cleanupErrors.length"
            type="warning"
            :closable="false"
            show-icon
            title="会话或账本清理异常"
            :description="cleanupErrors.map(([key, value]) => `${key}: ${String(value)}`).join('；')"
            style="margin-bottom: 12px"
          />
          <el-descriptions :column="3" border size="small">
            <el-descriptions-item label="任务">{{ detail.name }}（#{{ detail.id }}）</el-descriptions-item>
            <el-descriptions-item label="状态">
              <el-tag
                v-if="detail.status === 'SUCCESS' && detailHasExecutionErrors"
                type="warning"
                size="small"
              >
                完成（有执行错误）
              </el-tag>
              <el-tag v-else :type="statusTagType(detail.status)" size="small">
                {{ statusText(detail.status) }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="模式">{{ modeLabel(detail.mode) }}</el-descriptions-item>
            <el-descriptions-item label="范围">
              {{ detail.docTitle }}<template v-if="detail.docId != null">（#{{ detail.docId }}）</template>
              <template v-else-if="detail.scopeType === 'KB' && detailKbIds.length">
                （知识库 {{ detailKbIds.map((id) => `#${id}`).join('、') }}）
              </template>
            </el-descriptions-item>
            <el-descriptions-item label="用例版本">{{ detail.suiteVersion }}</el-descriptions-item>
            <el-descriptions-item label="用例指纹">
              <span class="mono">{{ shortHash(detail.suiteSha256) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="资料指纹">
              <span class="mono">{{ shortHash(detail.sourceSha256) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="开始 / 完成">
              {{ formatTime(detail.startedAt) }} / {{ formatTime(detail.finishedAt) }}
            </el-descriptions-item>
            <el-descriptions-item label="人工复核">
              {{ detail.report?.manifest?.semanticReview ?? 'PENDING_MANUAL_REVIEW' }}
            </el-descriptions-item>
          </el-descriptions>

          <template v-if="detail.report">
            <h4 class="section-title">分层次指标</h4>
            <el-table :data="summaryRows" border stripe size="small">
              <el-table-column label="层次" min-width="150">
                <template #default="{ row }">{{ layerLabel(row.layer) }}</template>
              </el-table-column>
              <el-table-column label="用例 / 证据题" width="110">
                <template #default="{ row }">{{ row.cases }} / {{ row.evidenceCases }}</template>
              </el-table-column>
              <el-table-column label="Recall@8" width="95">
                <template #default="{ row }">{{ pct(row.recallAt8) }}</template>
              </el-table-column>
              <el-table-column label="Hit@8" width="85">
                <template #default="{ row }">{{ pct(row.hitAt8) }}</template>
              </el-table-column>
              <el-table-column label="MRR@8" width="85">
                <template #default="{ row }">{{ num(row.mrrAt8) }}</template>
              </el-table-column>
              <el-table-column label="Top1" width="85">
                <template #default="{ row }">{{ pct(row.top1) }}</template>
              </el-table-column>
              <el-table-column label="入选证据召回" width="115">
                <template #default="{ row }">{{ pct(row.selectedEvidenceRecall) }}</template>
              </el-table-column>
              <el-table-column label="规划正确率" width="105">
                <template #default="{ row }">{{ pct(row.planningCorrectRate) }}</template>
              </el-table-column>
              <el-table-column label="检索 P95" width="95">
                <template #default="{ row }">{{ ms(row.retrievalP95Ms) }}</template>
              </el-table-column>
              <el-table-column label="首字 P95" width="95">
                <template #default="{ row }">{{ ms(row.firstTokenP95Ms) }}</template>
              </el-table-column>
              <el-table-column label="整轮 P95" width="95">
                <template #default="{ row }">{{ ms(row.turnP95Ms) }}</template>
              </el-table-column>
              <el-table-column label="问题" min-width="240">
                <template #default="{ row }">
                  <div v-if="row.executionErrors.length" class="danger-text">
                    执行错误：{{ failureIds(row.executionErrors).join(', ') }}
                  </div>
                  <div v-if="row.textRuleFailures.length">文本规则未过：{{ row.textRuleFailures.join(', ') }}</div>
                  <div v-if="row.planningFailures.length">规划不符：{{ row.planningFailures.join(', ') }}</div>
                  <div v-if="row.citationNumberFailures.length">引用异常：{{ row.citationNumberFailures.join(', ') }}</div>
                  <div v-if="row.missingEvidence.length">裁剪后缺证据：{{ row.missingEvidence.join(', ') }}</div>
                  <div class="muted">账本成本（微元）{{ row.ledgerCostMicros }} · {{ row.semanticReview }}</div>
                </template>
              </el-table-column>
            </el-table>

            <h4 class="section-title">逐题结果</h4>
            <div class="toolbar" style="margin-bottom: 8px">
              <el-select v-model="layerFilter" clearable placeholder="全部层次" style="width: 170px" size="small">
                <el-option v-for="layer in resultLayers" :key="layer" :label="layerLabel(layer)" :value="layer" />
              </el-select>
              <el-checkbox v-model="failedOnly" size="small">只看有错误或未过规则</el-checkbox>
            </div>
            <el-table :data="resultRows" border stripe size="small">
              <el-table-column type="expand">
                <template #default="{ row }">
                  <div class="expand-box">
                    <div><b>规划：</b>{{ prettyJson(row.planning) }}</div>
                    <div><b>检索：</b>{{ prettyJson(row.retrieval) }}</div>
                    <div><b>回答：</b>{{ prettyJson(row.chat) }}</div>
                  </div>
                </template>
              </el-table-column>
              <el-table-column label="用例" prop="caseId" width="105" />
              <el-table-column label="层次" width="130">
                <template #default="{ row }">{{ layerLabel(row.layer) }}</template>
              </el-table-column>
              <el-table-column label="问题" prop="question" min-width="220" />
              <el-table-column label="检索指标" width="190">
                <template #default="{ row }">
                  <template v-if="row.retrieval?.score">
                    Recall@8 {{ pct(row.retrieval.score.recallAt8) }} · Top1 {{ pct(row.retrieval.score.top1) }}
                    <div class="muted">入选召回 {{ pct(row.retrieval.score.selectedEvidenceRecall) }}</div>
                  </template>
                  <span v-else class="muted">-</span>
                </template>
              </el-table-column>
              <el-table-column label="回答 / 规划 / 错误" min-width="320">
                <template #default="{ row }">
                  <div v-if="row.error" class="danger-text">执行错误：{{ row.error }}</div>
                  <div v-if="row.retrieval?.degraded" class="danger-text">
                    检索降级：{{ row.retrieval.degradedCode || row.retrieval.vectorError || row.retrieval.lexicalError }}
                  </div>
                  <div v-if="row.planning" class="muted">
                    意图 {{ row.planning.intent }} · needRetrieval={{ row.planning.needRetrieval }}
                    <span :class="row.planning.correct ? '' : 'danger-text'">
                      · {{ row.planning.correct ? '规划正确' : '规划不符' }}
                    </span>
                  </div>
                  <div v-if="row.chat" class="answer-cell">{{ row.chat.answer }}</div>
                  <div v-if="row.chat" class="muted">
                    首字 {{ ms(row.chat.firstTokenMs) }} · 整轮 {{ ms(row.chat.totalMs) }} ·
                    文本规则 {{ row.chat.checks?.textRulesPassed ? '通过' : '未过' }} ·
                    引用
                    {{
                      row.chat.checks?.citationNumbersValid === false
                        ? '编号异常'
                        : row.chat.checks?.citationRequiredButMissing
                          ? '缺失'
                          : '正常'
                    }}
                    <span v-if="row.chat.transportConsistent === false" class="danger-text"> · 事件与历史不一致</span>
                  </div>
                </template>
              </el-table-column>
            </el-table>

            <el-collapse style="margin-top: 12px">
              <el-collapse-item title="运行清单（manifest 配置指纹）">
                <pre class="json-block">{{ prettyJson(detail.report.manifest) }}</pre>
              </el-collapse-item>
              <el-collapse-item v-if="detail.report.smoke?.length" title="冒烟检查">
                <pre class="json-block">{{ prettyJson(detail.report.smoke) }}</pre>
              </el-collapse-item>
            </el-collapse>
          </template>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox, type UploadFile } from 'element-plus'
import { Refresh, Download, Upload, VideoPlay, View } from '@element-plus/icons-vue'
import {
  getKnowledgeEvaluationDetail,
  getKnowledgeEvaluationRuns,
  getKnowledgeEvaluationSuites,
  startKnowledgeEvaluation,
  type KnowledgeBaseVO,
  type KnowledgeDoc,
  type KnowledgeEvaluationDetail,
  type KnowledgeEvaluationRun,
  type KnowledgeEvaluationSuite
} from '@/api/ai'
import {
  buildEvaluationSuiteJson,
  downloadEvaluationSuiteTemplate,
  normalizeImportedSuite,
  parseEvaluationSuiteFile,
  type ImportedEvaluationSuite
} from '../evaluationSuiteImport'

type EvalRow = {
  caseId: string
  layer: string
  question: string
  planning?: Record<string, any> | null
  retrieval?: {
    score?: {
      recallAt8?: number | null
      top1?: number | null
      selectedEvidenceRecall?: number | null
      allEvidenceSelected?: boolean | null
    } | null
    degraded?: boolean
    degradedCode?: string | null
    vectorError?: string | null
    lexicalError?: string | null
  } | null
  chat?: {
    answer?: string
    firstTokenMs?: number | null
    totalMs?: number | null
    transportConsistent?: boolean
    checks?: {
      textRulesPassed?: boolean
      citationNumbersValid?: boolean
      citationRequiredButMissing?: boolean
    } | null
  } | null
  error?: string | null
}

const props = defineProps<{ docs: KnowledgeDoc[]; bases: KnowledgeBaseVO[] }>()

const suites = ref<KnowledgeEvaluationSuite[]>([])
const runs = ref<KnowledgeEvaluationRun[]>([])
const loading = ref(false)
const starting = ref(false)
const readyDocs = computed(() => props.docs.filter((d) => d.status === 'READY'))

const form = reactive({
  /** ALL 全部知识库 / KB 指定知识库 / DOC 单篇资料 */
  scope: 'ALL' as 'ALL' | 'KB' | 'DOC',
  kbIds: [] as number[],
  docId: undefined as number | undefined,
  suiteMode: 'builtin' as 'builtin' | 'custom',
  suiteVersion: 'policy-v1',
  mode: 'all',
  caseIdsText: ''
})

const parsedSuite = ref<ImportedEvaluationSuite | null>(null)
const suiteImportErrors = ref<string[]>([])
const suiteParsing = ref(false)
const normalizedParsedSuite = computed(() =>
  parsedSuite.value ? normalizeImportedSuite(parsedSuite.value) : null
)
const suitePreviewJson = computed(() => {
  if (!parsedSuite.value) return ''
  const selectedDoc = form.scope === 'DOC' ? readyDocs.value.find((doc) => doc.id === form.docId) : undefined
  try {
    return JSON.stringify(
      JSON.parse(buildEvaluationSuiteJson(parsedSuite.value, { docContentHash: selectedDoc?.contentHash })),
      null,
      2
    )
  } catch {
    return ''
  }
})

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<KnowledgeEvaluationDetail | null>(null)
const layerFilter = ref('')
const failedOnly = ref(false)
let pollTimer: number | undefined

const detailKbIds = computed<number[]>(() => {
  if (detail.value?.scopeType !== 'KB' || !detail.value.scopeJson) return []
  try {
    const parsed = JSON.parse(detail.value.scopeJson)
    return Array.isArray(parsed) ? parsed.filter((id): id is number => typeof id === 'number') : []
  } catch {
    return []
  }
})

const summaryRows = computed(() => {
  const summary = detail.value?.report?.summary ?? detail.value?.summary ?? {}
  return Object.entries(summary).map(([layer, item]) => ({ layer, ...item }))
})

const resultLayers = computed(() => {
  const layers = new Set<string>()
  for (const row of (detail.value?.report?.results ?? []) as EvalRow[]) layers.add(row.layer)
  return [...layers]
})

const resultRows = computed(() => {
  const rows = ((detail.value?.report?.results ?? []) as EvalRow[]).filter((row) => {
    if (layerFilter.value && row.layer !== layerFilter.value) return false
    if (!failedOnly.value) return true
    return rowHasIssue(row)
  })
  return rows
})

const detailHasExecutionErrors = computed(() =>
  summaryRows.value.some((row) => (row.executionErrors?.length ?? 0) > 0)
)

const cleanupErrors = computed(() => {
  const manifest = (detail.value?.report?.manifest ?? {}) as Record<string, unknown>
  return Object.entries(manifest).filter(([key]) => key.startsWith('cleanupError:'))
})

/** 与后端 summary 各失败清单保持同一口径，避免勾选“只看失败”反而漏掉失败样例。 */
function rowHasIssue(row: EvalRow) {
  if (row.error || row.retrieval?.degraded || row.planning?.correct === false) return true
  if (row.retrieval?.score?.allEvidenceSelected === false) return true
  if (row.chat) {
    const checks = row.chat.checks
    if (!checks) return true
    if (checks.textRulesPassed === false || checks.citationNumbersValid === false
        || checks.citationRequiredButMissing === true) {
      return true
    }
    if (row.chat.transportConsistent === false) return true
  }
  return false
}

function runHasExecutionErrors(run: KnowledgeEvaluationRun) {
  const summary = (run.summary ?? {}) as Record<string, { executionErrors?: unknown[] }>
  return Object.values(summary).some((layer) => (layer?.executionErrors?.length ?? 0) > 0)
}

async function loadSuites() {
  const res = await getKnowledgeEvaluationSuites()
  suites.value = res.data
  if (suites.value.length && !suites.value.some((s) => s.version === form.suiteVersion)) {
    form.suiteVersion = suites.value[0].version
  }
}

async function loadRuns(silent = false) {
  if (!silent) loading.value = true
  try {
    const res = await getKnowledgeEvaluationRuns()
    runs.value = res.data
  } finally {
    if (!silent) loading.value = false
  }
}

function startPolling() {
  stopPolling()
  pollTimer = window.setInterval(() => {
    if (runs.value.some((r) => r.status === 'PENDING' || r.status === 'RUNNING')) {
      loadRuns(true).catch(() => {})
      if (detailVisible.value && detail.value && detail.value.status === 'RUNNING') {
        refreshDetail(detail.value.id).catch(() => {})
      }
    }
  }, 2000)
}

function stopPolling() {
  if (pollTimer) {
    window.clearInterval(pollTimer)
    pollTimer = undefined
  }
}

async function handleDownloadTemplate() {
  try {
    await downloadEvaluationSuiteTemplate()
  } catch (error) {
    console.error('下载评测用例模板失败:', error)
    ElMessage.error('模板生成失败，请稍后重试')
  }
}

async function handleSuiteFile(file: UploadFile) {
  const raw = file.raw as File | undefined
  if (!raw) return
  form.suiteMode = 'custom'
  suiteParsing.value = true
  suiteImportErrors.value = []
  parsedSuite.value = null
  try {
    const result = await parseEvaluationSuiteFile(raw)
    suiteImportErrors.value = result.errors
    if (result.errors.length) return
    parsedSuite.value = result
    ElMessage.success(`已解析 ${result.cases.length} 条用例`)
  } catch (error) {
    console.error('解析评测用例文件失败:', error)
    suiteImportErrors.value = ['文件解析失败，请确认是有效的 Excel（.xlsx）文件']
  } finally {
    suiteParsing.value = false
  }
}

async function handleStart() {
  if (form.scope === 'KB' && !form.kbIds.length) {
    ElMessage.warning('请选择至少一个评测知识库')
    return
  }
  if (form.scope === 'DOC' && !form.docId) {
    ElMessage.warning('请选择评测资料')
    return
  }
  if (form.suiteMode === 'builtin' && !form.suiteVersion) {
    ElMessage.warning('请选择内置用例')
    return
  }
  if (form.suiteMode === 'custom') {
    if (suiteImportErrors.value.length) {
      ElMessage.warning('导入文件还有错误，请修正后重新选择文件')
      return
    }
    if (!parsedSuite.value || !parsedSuite.value.cases.length) {
      ElMessage.warning('请先下载模板并导入自定义用例 Excel（.xlsx）')
      return
    }
  }
  const caseIds = form.caseIdsText
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean)
  const confirmed = await ElMessageBox.confirm(
    '评测会真实调用模型并消耗 token（完整模式约 4 分钟），确定发起？',
    '发起知识库评测',
    { type: 'warning' }
  )
    .then(() => true)
    .catch(() => false)
  if (!confirmed) return
  starting.value = true
  try {
    const selectedDoc = form.scope === 'DOC' ? readyDocs.value.find((doc) => doc.id === form.docId) : undefined
    const payload = {
      ...(form.scope === 'DOC' && form.docId != null ? { docId: form.docId } : {}),
      ...(form.scope === 'KB' ? { kbIds: form.kbIds } : {}),
      mode: form.mode,
      ...(form.suiteMode === 'builtin'
        ? { suiteVersion: form.suiteVersion }
        : {
            suiteJson: buildEvaluationSuiteJson(parsedSuite.value as ImportedEvaluationSuite, {
              docContentHash: selectedDoc?.contentHash
            })
          }),
      ...(caseIds.length ? { caseIds } : {})
    }
    const res = await startKnowledgeEvaluation(payload)
    ElMessage.success(`评测任务已创建（#${res.data.id}），等待后台执行`)
    await loadRuns()
  } finally {
    starting.value = false
  }
}

async function refreshDetail(id: number) {
  const res = await getKnowledgeEvaluationDetail(id)
  detail.value = res.data
}

async function openDetail(row: KnowledgeEvaluationRun) {
  detailVisible.value = true
  detailLoading.value = true
  layerFilter.value = ''
  failedOnly.value = false
  try {
    await refreshDetail(row.id)
  } finally {
    detailLoading.value = false
  }
}

watch(
  () => [props.docs, props.bases] as const,
  () => {
    if (form.scope === 'DOC' && !form.docId && readyDocs.value.length) {
      form.docId = readyDocs.value.find((d) => !d.stale)?.id ?? readyDocs.value[0].id
    }
    form.kbIds = form.kbIds.filter((id) => props.bases.some((b) => b.id === id))
  },
  { immediate: true }
)

// 从“全部/指定知识库”切到“单篇资料”时，默认选中第一篇可用的资料
watch(
  () => form.scope,
  (scope) => {
    if (scope === 'DOC' && !form.docId && readyDocs.value.length) {
      form.docId = readyDocs.value.find((d) => !d.stale)?.id ?? readyDocs.value[0].id
    }
  }
)

onMounted(async () => {
  await Promise.all([loadSuites(), loadRuns()])
  startPolling()
})

onBeforeUnmount(stopPolling)

function shortHash(value: string | null | undefined) {
  if (!value) return '-'
  return value.length > 12 ? `${value.slice(0, 12)}…` : value
}

function pct(value: number | null | undefined) {
  if (value == null) return '-'
  return `${(value * 100).toFixed(1)}%`
}

function num(value: number | null | undefined) {
  return value == null ? '-' : value.toFixed(3)
}

function ms(value: number | null | undefined) {
  return value == null ? '-' : `${value}ms`
}

function progressPercent(row: KnowledgeEvaluationRun) {
  if (!row.progressTotal) return 0
  return Math.min(100, Math.round((row.progressCurrent / row.progressTotal) * 100))
}

function formatTime(value: string | null | undefined) {
  return value ? value.replace('T', ' ').slice(0, 19) : '-'
}

function statusText(status: string) {
  return { PENDING: '排队中', RUNNING: '执行中', SUCCESS: '已完成', FAILED: '失败' }[status] ?? status
}

function statusTagType(status: string) {
  if (status === 'SUCCESS') return 'success'
  if (status === 'FAILED') return 'danger'
  if (status === 'RUNNING') return 'warning'
  return 'info'
}

function layerLabel(layer: string) {
  return (
    {
      retrieval: 'retrieval 检索核心',
      planned: 'planned 规划+检索',
      chat: 'chat 完整问答',
      'smoke-chat': 'smoke-chat 冒烟问答',
      'document-injection': 'document-injection 注入'
    }[layer] ?? layer
  )
}

function modeLabel(mode: string) {
  return (
    {
      all: '完整（检索+规划+问答）',
      retrieval: '检索核心',
      planned: '规划+检索',
      chat: '完整问答'
    }[mode] ?? mode
  )
}

function prettyJson(value: unknown) {
  return JSON.stringify(value ?? null, null, 2)
}

function failureIds(errors: { id: string; error: string }[]) {
  return errors.map((item) => item.id)
}
</script>

<style scoped>
.eval-card {
  border-radius: 6px;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.eval-form {
  max-width: 820px;
}
.custom-suite {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-start;
}
.suite-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.suite-error-list {
  margin: 4px 0 0;
  padding-left: 18px;
  line-height: 1.7;
}
.suite-preview {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.suite-summary {
  font-size: 13px;
  line-height: 1.6;
}
.section-title {
  font-weight: 600;
  font-size: 14px;
}
.toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.progress-text {
  font-size: 12px;
  margin: 4px 0;
}
.metric-line {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin-bottom: 4px;
  font-size: 12px;
}
.answer-cell {
  white-space: pre-wrap;
  word-break: break-word;
  margin: 4px 0;
}
.expand-box {
  padding: 8px 12px;
  font-size: 12px;
  line-height: 1.6;
  word-break: break-word;
}
.json-block {
  max-height: 320px;
  overflow: auto;
  background: var(--el-fill-color-light);
  padding: 10px;
  border-radius: 4px;
  font-size: 12px;
  margin: 0;
}
.danger-text {
  color: var(--el-color-danger);
}
</style>