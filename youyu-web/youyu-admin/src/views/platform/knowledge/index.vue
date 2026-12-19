<template>
  <div class="page-container">
    <el-tabs v-model="activeTab">
      <!-- ==================== 资料列表 ==================== -->
      <el-tab-pane label="资料列表" name="docs">
        <el-alert
          type="info"
          :closable="false"
          show-icon
          title="首版仅支持 TXT / Markdown（.md）格式，单文件 ≤ 10MB，归一化后有效字符 ≤ 200000。"
          description="上传后先落 PENDING，由后台轮询异步完成归一化 / 切块 / 向量化；切片只在 READY 且向量模型与当前启用的 EMBEDDING 模型一致时参与检索。"
          style="margin-bottom: 12px"
        />
        <div class="toolbar">
          <el-button v-permission="'ai:knowledge:create'" type="primary" :icon="Upload" @click="openUploadDialog">
            上传资料
          </el-button>
          <el-button :icon="Refresh" @click="loadDocs()">刷新</el-button>
          <el-button v-permission="'ai:knowledge:update'" :icon="RefreshRight" :loading="reembedLoading" @click="handleReembedAll">
            重新向量化过期资料
          </el-button>
          <span class="hint inline">有 PENDING / PROCESSING 资料时每 5 秒自动刷新状态</span>
        </div>

        <el-table v-loading="loading" :data="docs" border stripe>
          <el-table-column label="标题" min-width="180">
            <template #default="{ row }">
              <span>{{ row.title }}</span>
              <div class="muted mono">{{ row.fileName }}</div>
            </template>
          </el-table-column>
          <el-table-column label="类型" width="80">
            <template #default="{ row }">
              <el-tag size="small" type="info">{{ (row.fileExt || '').toUpperCase() }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="大小" width="100">
            <template #default="{ row }">{{ formatSize(row.fileSize) }}</template>
          </el-table-column>
          <el-table-column label="状态" width="120">
            <template #default="{ row }">
              <el-tag :type="statusTagType(row.status)" size="small">{{ statusLabel(row.status) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="切片数" width="80" prop="chunkCount" />
          <el-table-column label="向量模型" min-width="180">
            <template #default="{ row }">
              <span v-if="row.embeddingModel" class="mono">{{ row.embeddingModel }}</span>
              <span v-else class="muted">-</span>
              <el-tag v-if="row.stale" type="warning" size="small" style="margin-left: 6px">模型已切换</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="失败原因" min-width="180">
            <template #default="{ row }">
              <span v-if="row.errorMessage" class="danger-text">{{ row.errorMessage }}</span>
              <span v-else class="muted">-</span>
            </template>
          </el-table-column>
          <el-table-column label="更新时间" width="160">
            <template #default="{ row }">{{ formatDateTime(row.updateTime) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="210" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="openDetail(row)">详情</el-button>
              <el-button
                v-permission="'ai:knowledge:update'"
                link
                type="primary"
                :disabled="row.status !== 'READY' && row.status !== 'FAILED'"
                @click="handleReprocess(row)"
              >
                重新处理
              </el-button>
              <el-button v-permission="'ai:knowledge:delete'" link type="danger" @click="handleDelete(row)">删除</el-button>
            </template>
          </el-table-column>
          <template #empty>
            <div class="empty">
              <p>还没有知识库资料。</p>
              <el-button v-permission="'ai:knowledge:create'" type="primary" :icon="Upload" @click="openUploadDialog">
                上传第一份资料
              </el-button>
            </div>
          </template>
        </el-table>
      </el-tab-pane>

      <!-- ==================== 检索调试 ==================== -->
      <el-tab-pane label="检索调试" name="debug">
        <el-alert
          type="info"
          :closable="false"
          show-icon
          title="调试台直接走线上同一套检索核心（词项 + 向量 + RRF 融合），返回完整通道明细、不做单资料限 3 条与字符预算裁剪；两种词项策略都用 PG pdb.jieba 分词，区别仅在排序算法，可在这里临时切换对比；生产检索固定使用服务端配置。"
          style="margin-bottom: 12px"
        />
        <el-form :model="debugForm" label-width="100px" class="debug-form">
          <el-form-item label="检索内容">
            <el-input
              v-model="debugForm.query"
              type="textarea"
              :rows="2"
              maxlength="500"
              show-word-limit
              placeholder="输入政策问题，如：生鲜可以退吗 / 退货期限是几天"
            />
          </el-form-item>
          <el-form-item label="检索方式">
            <el-radio-group v-model="debugForm.mode">
              <el-radio-button value="HYBRID">HYBRID（默认）</el-radio-button>
              <el-radio-button value="LEXICAL">LEXICAL 仅词项</el-radio-button>
              <el-radio-button value="VECTOR">VECTOR 仅向量</el-radio-button>
            </el-radio-group>
            <span class="hint inline">HYBRID 下向量不可用 / 超时会自动降级为仅词项结果</span>
          </el-form-item>
          <el-form-item label="词项策略">
            <el-radio-group v-model="debugForm.lexicalStrategy">
              <el-radio-button value="">跟随服务端配置</el-radio-button>
              <el-radio-button value="BM25">BM25（BM25 排序）</el-radio-button>
              <el-radio-button value="TS_RANK">TS_RANK（ts_rank_cd 排序）</el-radio-button>
            </el-radio-group>
            <span class="hint inline">两者都用 PG pdb.jieba 分词；生产检索固定按服务端配置执行，这里只用于对比两种排序效果</span>
          </el-form-item>
          <el-form-item label="限定资料">
            <el-select v-model="debugForm.docId" clearable filterable placeholder="全部 READY 资料" style="width: 320px">
              <el-option v-for="doc in readyDocs" :key="doc.id" :label="doc.title" :value="doc.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="通道参数">
            <div class="debug-params">
              <span>词项 TopK</span>
              <el-input-number v-model="debugForm.lexicalTopK" :min="1" :max="50" controls-position="right" placeholder="默认 20" />
              <span>向量 TopK</span>
              <el-input-number v-model="debugForm.vectorTopK" :min="1" :max="50" controls-position="right" placeholder="默认 20" />
              <span>融合 TopK</span>
              <el-input-number v-model="debugForm.fusionTopK" :min="1" :max="50" controls-position="right" placeholder="默认 8" />
              <span>最大距离</span>
              <el-input-number v-model="debugForm.maxDistance" :min="0" :max="2" :step="0.05" :precision="2" controls-position="right" placeholder="默认 0.35" />
            </div>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" :icon="Search" :loading="debugLoading" @click="handleDebug">开始检索</el-button>
            <span class="hint inline">留空的通道参数使用服务端配置默认值；最大距离仅 VECTOR / HYBRID 生效</span>
          </el-form-item>
        </el-form>

        <template v-if="debugResult">
          <el-alert v-if="debugResult.degraded" type="warning" :closable="false" show-icon style="margin-bottom: 12px"
            :title="debugResult.mode === 'VECTOR' ? '向量通道不可用（未配置向量模型 / 调用失败），本次没有结果' : '向量通道不可用（未配置向量模型 / 调用失败 / 超时），已降级为仅词项结果'" />
          <el-descriptions :column="4" border size="small" style="margin-bottom: 12px">
            <el-descriptions-item label="检索方式">{{ debugResult.mode }}</el-descriptions-item>
            <el-descriptions-item label="词项策略">{{ debugResult.lexicalStrategy }}</el-descriptions-item>
            <el-descriptions-item label="向量模型">{{ debugResult.embeddingModel || '未启用' }}</el-descriptions-item>
            <el-descriptions-item label="向量通道">{{ debugResult.vectorAvailable ? '可用' : '未调用 / 不可用' }}</el-descriptions-item>
            <el-descriptions-item label="耗时">
              总 {{ debugResult.elapsedMs }} ms · 词项 {{ debugResult.lexicalElapsedMs }} ms · 向量 {{ debugResult.vectorElapsedMs }} ms
            </el-descriptions-item>
            <el-descriptions-item label="查询词元" :span="4">
              <el-tag v-for="token in debugResult.queryTokens" :key="token" size="small" type="info" style="margin: 0 4px 4px 0">
                {{ token }}
              </el-tag>
              <span v-if="!debugResult.queryTokens.length" class="muted">无</span>
            </el-descriptions-item>
          </el-descriptions>

          <h4 class="section-title">RRF 融合排序（{{ debugResult.fused.length }} 条）</h4>
          <el-table :data="debugResult.fused" border stripe size="small">
            <el-table-column label="#" type="index" width="50" />
            <el-table-column label="RRF" width="90">
              <template #default="{ row }">{{ row.rrfScore.toFixed(4) }}</template>
            </el-table-column>
            <el-table-column label="向量排名 / 词项排名" width="150">
              <template #default="{ row }">
                向量 {{ row.vectorRank ?? '-' }} / 词项 {{ row.lexicalRank ?? '-' }}
              </template>
            </el-table-column>
            <el-table-column label="资料 / 章节" min-width="200">
              <template #default="{ row }">
                <div>{{ row.title }} <span class="muted">#{{ row.chunkIndex + 1 }}</span></div>
                <div class="muted">{{ row.sectionPath || '-' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="内容" min-width="320">
              <template #default="{ row }"><div class="content-cell">{{ row.content }}</div></template>
            </el-table-column>
          </el-table>

          <h4 class="section-title">词项通道命中（{{ debugResult.lexicalHits.length }} 条）</h4>
          <el-table :data="debugResult.lexicalHits" border stripe size="small">
            <el-table-column label="排名" type="index" width="60" />
            <el-table-column :label="debugResult.lexicalStrategy === 'BM25' ? 'BM25 分' : 'ts_rank_cd'" width="100">
              <template #default="{ row }">{{ row.rank.toFixed(4) }}</template>
            </el-table-column>
            <el-table-column label="资料 / 章节" min-width="200">
              <template #default="{ row }">
                <div>{{ row.title }} <span class="muted">#{{ row.chunkIndex + 1 }}</span></div>
                <div class="muted">{{ row.sectionPath || '-' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="内容" min-width="320">
              <template #default="{ row }"><div class="content-cell">{{ row.content }}</div></template>
            </el-table-column>
          </el-table>

          <h4 class="section-title">向量通道命中（{{ debugResult.vectorHits.length }} 条）</h4>
          <el-table :data="debugResult.vectorHits" border stripe size="small">
            <el-table-column label="排名" type="index" width="60" />
            <el-table-column label="余弦距离" width="100">
              <template #default="{ row }">{{ row.distance.toFixed(4) }}</template>
            </el-table-column>
            <el-table-column label="资料 / 章节" min-width="200">
              <template #default="{ row }">
                <div>{{ row.title }} <span class="muted">#{{ row.chunkIndex + 1 }}</span></div>
                <div class="muted">{{ row.sectionPath || '-' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="内容" min-width="320">
              <template #default="{ row }"><div class="content-cell">{{ row.content }}</div></template>
            </el-table-column>
          </el-table>
        </template>
      </el-tab-pane>
    </el-tabs>

    <!-- 上传登记 -->
    <el-dialog v-model="uploadDialogVisible" title="上传知识库资料" width="560px" destroy-on-close>
      <el-form label-width="100px">
        <el-form-item label="资料标题" required>
          <el-input v-model="uploadForm.title" maxlength="200" show-word-limit placeholder="展示为来源名，默认取文件名" />
        </el-form-item>
        <el-form-item label="选择文件" required>
          <el-upload
            ref="uploadRef"
            :auto-upload="false"
            :limit="1"
            accept=".txt,.md"
            :on-change="handleUploadFileChange"
            :on-remove="handleUploadFileRemove"
            :on-exceed="handleUploadExceed"
          >
            <el-button :icon="Upload">选择 TXT / MD 文件</el-button>
            <template #tip>
              <div class="hint">仅支持 .txt / .md，单文件 ≤ 10MB；选择后标题为空会自动填入文件名</div>
            </template>
          </el-upload>
        </el-form-item>
        <el-form-item label="政策生效时间">
          <el-date-picker
            v-model="uploadForm.effectiveAt"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            placeholder="可留空"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="uploadDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="uploadLoading" @click="handleSubmitUpload">上传并登记</el-button>
      </template>
    </el-dialog>

    <!-- 资料详情 -->
    <el-drawer v-model="detailVisible" :title="detail?.title || '资料详情'" size="60%">
      <template v-if="detail">
        <el-descriptions :column="3" border size="small">
          <el-descriptions-item label="状态">
            <el-tag :type="statusTagType(detail.status)" size="small">{{ statusLabel(detail.status) }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="切片数">{{ detail.chunkCount }}</el-descriptions-item>
          <el-descriptions-item label="当前可检索">{{ detail.searchable ? '是' : '否' }}</el-descriptions-item>
          <el-descriptions-item label="文件名" :span="2">{{ detail.fileName }}</el-descriptions-item>
          <el-descriptions-item label="大小">{{ formatSize(detail.fileSize) }}</el-descriptions-item>
          <el-descriptions-item label="向量模型" :span="2">
            {{ detail.embeddingModel || '-' }}
            <el-tag v-if="detail.stale" type="warning" size="small" style="margin-left: 6px">模型已切换</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="生效时间">{{ formatDateTime(detail.effectiveAt) }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.errorMessage" label="失败原因" :span="3">
            <span class="danger-text">{{ detail.errorMessage }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <h4 class="section-title">归一化 Markdown 预览（前 2000 字）</h4>
        <pre class="md-preview">{{ detail.rawTextPreview || '（尚无归一化结果：资料尚未处理成功）' }}</pre>

        <h4 class="section-title">切片列表（共 {{ detail.chunkTotal }} 片）</h4>
        <el-table :data="detail.chunks" border stripe size="small">
          <el-table-column label="#" width="60">
            <template #default="{ row }">{{ row.chunkIndex + 1 }}</template>
          </el-table-column>
          <el-table-column label="章节路径" min-width="180">
            <template #default="{ row }">{{ row.sectionPath || '-' }}</template>
          </el-table-column>
          <el-table-column label="内容（前 300 字）" min-width="320">
            <template #default="{ row }"><div class="content-cell">{{ row.content }}</div></template>
          </el-table-column>
        </el-table>
        <div class="pager">
          <el-pagination
            v-model:current-page="detailPage"
            v-model:page-size="detailSize"
            :total="detail.chunkTotal"
            :page-sizes="[10, 20, 50, 100]"
            layout="total, sizes, prev, pager, next"
            small
            @current-change="loadDetailChunks"
            @size-change="handleDetailSizeChange"
          />
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type UploadFile, type UploadInstance, type UploadRawFile } from 'element-plus'
import { Refresh, RefreshRight, Search, Upload } from '@element-plus/icons-vue'
import {
  debugKnowledgeSearch,
  deleteKnowledgeDoc,
  getKnowledgeDocDetail,
  getKnowledgeDocList,
  reembedKnowledgeDocs,
  reprocessKnowledgeDoc,
  uploadKnowledgeDoc,
  type KnowledgeDebugRequest,
  type KnowledgeDebugResult,
  type KnowledgeDetail,
  type KnowledgeDoc
} from '@/api/ai'
import { uploadFile } from '@/api/file'

const activeTab = ref<'docs' | 'debug'>('docs')

// ==================== 资料列表 ====================

const loading = ref(false)
const reembedLoading = ref(false)
const docs = ref<KnowledgeDoc[]>([])
let pollTimer: number | undefined

const readyDocs = computed(() => docs.value.filter((d) => d.status === 'READY'))

async function loadDocs(silent = false) {
  if (!silent) loading.value = true
  try {
    const res = await getKnowledgeDocList()
    docs.value = res.data
  } finally {
    if (!silent) loading.value = false
  }
}

function startPolling() {
  stopPolling()
  pollTimer = window.setInterval(() => {
    if (docs.value.some((d) => d.status === 'PENDING' || d.status === 'PROCESSING')) {
      loadDocs(true).catch(() => {})
    }
  }, 5000)
}

function stopPolling() {
  if (pollTimer) {
    window.clearInterval(pollTimer)
    pollTimer = undefined
  }
}

async function handleReprocess(row: KnowledgeDoc) {
  await ElMessageBox.confirm(
    `重新处理「${row.title}」？切块配置未变化时只重算向量，配置变化或没有切片时按原文重新切块。`,
    '重新处理',
    { type: 'warning' }
  )
  await reprocessKnowledgeDoc(row.id)
  ElMessage.success('已提交，等待后台处理')
  await loadDocs()
}

async function handleReembedAll() {
  await ElMessageBox.confirm(
    '把所有「向量模型与当前启用的 EMBEDDING 模型不一致」的 READY/FAILED 资料重新向量化（只重算向量，不重新切块）？',
    '重新向量化过期资料',
    { type: 'warning' }
  )
  reembedLoading.value = true
  try {
    const res = await reembedKnowledgeDocs()
    ElMessage.success(res.data.queued > 0 ? `已提交 ${res.data.queued} 份资料` : '没有需要重新向量化的资料')
    await loadDocs()
  } finally {
    reembedLoading.value = false
  }
}

async function handleDelete(row: KnowledgeDoc) {
  await ElMessageBox.confirm(`删除资料「${row.title}」及其全部切片（不删除文件服务里的源文件）？`, '删除资料', {
    type: 'warning'
  })
  await deleteKnowledgeDoc(row.id)
  ElMessage.success('已删除')
  await loadDocs()
}

// ==================== 上传登记 ====================

const uploadDialogVisible = ref(false)
const uploadLoading = ref(false)
const uploadRef = ref<UploadInstance>()
const uploadFileObj = ref<File | null>(null)
const uploadForm = reactive({
  title: '',
  effectiveAt: '' as string
})

function openUploadDialog() {
  uploadForm.title = ''
  uploadForm.effectiveAt = ''
  uploadFileObj.value = null
  uploadDialogVisible.value = true
}

function handleUploadFileChange(uploadItem: UploadFile) {
  uploadFileObj.value = uploadItem.raw || null
  if (!uploadForm.title && uploadItem.name) {
    uploadForm.title = uploadItem.name.replace(/\.[^.]+$/, '')
  }
}

function handleUploadFileRemove() {
  uploadFileObj.value = null
}

function handleUploadExceed(files: File[]) {
  uploadRef.value?.clearFiles()
  const file = files[0]
  if (!file) return
  uploadRef.value?.handleStart(file as UploadRawFile)
}

async function handleSubmitUpload() {
  if (!uploadForm.title.trim()) {
    ElMessage.warning('请填写资料标题')
    return
  }
  if (!uploadFileObj.value) {
    ElMessage.warning('请选择 TXT / MD 文件')
    return
  }
  const name = uploadFileObj.value.name
  const ext = name.slice(name.lastIndexOf('.') + 1).toLowerCase()
  if (!['txt', 'md'].includes(ext)) {
    ElMessage.warning('仅支持 .txt / .md 文件')
    return
  }
  uploadLoading.value = true
  try {
    const info = await uploadFile(uploadFileObj.value, 'ai-policy')
    const res = await uploadKnowledgeDoc({
      title: uploadForm.title.trim(),
      fileId: info.fileId,
      effectiveAt: uploadForm.effectiveAt || undefined
    })
    ElMessage.success(`已登记（docId=${res.data.docId}），等待后台处理`)
    uploadDialogVisible.value = false
    await loadDocs()
  } finally {
    uploadLoading.value = false
  }
}

// ==================== 资料详情 ====================

const detailVisible = ref(false)
const detail = ref<KnowledgeDetail | null>(null)
const detailPage = ref(1)
const detailSize = ref(20)

async function openDetail(row: KnowledgeDoc) {
  currentDetailId.value = row.id
  detailPage.value = 1
  detailSize.value = 20
  detailVisible.value = true
  detail.value = null
  await loadDetailChunks()
}

async function loadDetailChunks() {
  const id = currentDetailId.value
  if (!id || !detailVisible.value) return
  const res = await getKnowledgeDocDetail(id, detailPage.value, detailSize.value)
  detail.value = res.data
}

const currentDetailId = ref<number | undefined>(undefined)

async function handleDetailSizeChange() {
  detailPage.value = 1
  await loadDetailChunks()
}

// ==================== 检索调试 ====================

const debugLoading = ref(false)
const debugResult = ref<KnowledgeDebugResult | null>(null)
const debugForm = reactive({
  query: '',
  mode: 'HYBRID',
  lexicalStrategy: '',
  docId: undefined as number | undefined,
  lexicalTopK: undefined as number | undefined,
  vectorTopK: undefined as number | undefined,
  fusionTopK: undefined as number | undefined,
  maxDistance: undefined as number | undefined
})

async function handleDebug() {
  if (!debugForm.query.trim()) {
    ElMessage.warning('请输入检索内容')
    return
  }
  const payload: KnowledgeDebugRequest = {
    query: debugForm.query.trim(),
    mode: debugForm.mode
  }
  if (debugForm.lexicalStrategy) payload.lexicalStrategy = debugForm.lexicalStrategy
  if (debugForm.docId != null) payload.docId = debugForm.docId
  if (debugForm.lexicalTopK != null) payload.lexicalTopK = debugForm.lexicalTopK
  if (debugForm.vectorTopK != null) payload.vectorTopK = debugForm.vectorTopK
  if (debugForm.fusionTopK != null) payload.fusionTopK = debugForm.fusionTopK
  if (debugForm.maxDistance != null) payload.maxDistance = debugForm.maxDistance
  debugLoading.value = true
  try {
    const res = await debugKnowledgeSearch(payload)
    debugResult.value = res.data
  } finally {
    debugLoading.value = false
  }
}

// ==================== 展示工具 ====================

function statusLabel(status: string) {
  switch (status) {
    case 'PENDING':
      return '排队中'
    case 'PROCESSING':
      return '处理中'
    case 'READY':
      return '已完成'
    case 'FAILED':
      return '失败'
    default:
      return status
  }
}

function statusTagType(status: string) {
  switch (status) {
    case 'READY':
      return 'success'
    case 'FAILED':
      return 'danger'
    case 'PROCESSING':
      return 'warning'
    default:
      return 'info'
  }
}

function formatDateTime(value?: string | null) {
  return value ? value.replace('T', ' ').slice(0, 19) : '-'
}

function formatSize(size?: number | null) {
  if (!size) return '0 B'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(2)} MB`
}

onMounted(async () => {
  await loadDocs()
  startPolling()
})

onBeforeUnmount(() => {
  stopPolling()
})
</script>

<style scoped>
.page-container {
  padding: 16px;
}

.toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.hint.inline {
  margin-left: 8px;
}

.muted {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}

.danger-text {
  color: var(--el-color-danger);
}

.empty {
  padding: 24px 0;
  color: var(--el-text-color-secondary);
}

.debug-form {
  margin-bottom: 8px;
}

.debug-params {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 13px;
}

.debug-params .el-input-number {
  width: 120px;
}

.section-title {
  margin: 16px 0 8px;
  font-size: 14px;
  font-weight: 600;
}

.content-cell {
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 140px;
  overflow-y: auto;
  font-size: 12px;
  line-height: 1.6;
}

.md-preview {
  max-height: 320px;
  overflow-y: auto;
  padding: 12px;
  background: var(--el-fill-color-light);
  border-radius: 4px;
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 12px;
  line-height: 1.6;
}

.pager {
  margin-top: 12px;
  display: flex;
  justify-content: flex-end;
}
</style>