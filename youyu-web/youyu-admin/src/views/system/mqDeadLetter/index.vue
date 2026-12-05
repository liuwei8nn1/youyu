<template>
  <div class="mq-dead-letter">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>MQ 死信</span>
          <div class="actions">
            <el-button :icon="Refresh" :loading="loading" :disabled="!service" @click="loadAll">刷新</el-button>
            <el-button
              v-permission="'mqdead:retry'"
              type="warning"
              :icon="RefreshRight"
              :disabled="!service || stats.pending === 0"
              @click="openReplayAll"
            >
              全部重放
            </el-button>
          </div>
        </div>
      </template>

      <el-alert
        v-if="!service"
        type="info"
        :closable="false"
        show-icon
        title="请先选择要查看的服务"
        description="每个服务只展示自己的死信记录；服务清单来自后端枚举。"
        class="service-tip"
      />

      <el-form :inline="true" class="search-form">
        <el-form-item label="服务" required>
          <el-select
            v-model="service"
            placeholder="请选择服务"
            style="width: 160px"
            @change="handleServiceChange"
          >
            <el-option
              v-for="item in serviceOptions"
              :key="item.value"
              :label="item.label"
              :value="String(item.value)"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="query.status" placeholder="全部" clearable style="width: 150px">
            <el-option v-for="item in statusOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="Topic">
          <el-input
            v-model="query.topic"
            placeholder="模糊匹配"
            clearable
            style="width: 160px"
            @keyup.enter="handleQuery"
          />
        </el-form-item>
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            placeholder="消息ID / Key"
            clearable
            style="width: 180px"
            @keyup.enter="handleQuery"
          />
        </el-form-item>
        <el-form-item label="时间">
          <el-date-picker
            v-model="timeRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            value-format="YYYY-MM-DDTHH:mm:ss"
            style="width: 360px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :disabled="!service" @click="handleQuery">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-row v-if="service" :gutter="12" class="stats">
        <el-col :span="6">
          <el-card shadow="never" class="stat-card">
            <div class="stat-label">待处理</div>
            <div class="stat-value">{{ stats.pending }}</div>
          </el-card>
        </el-col>
        <el-col :span="6">
          <el-card shadow="never" class="stat-card">
            <div class="stat-label">重放成功</div>
            <div class="stat-value success">{{ stats.replayed }}</div>
          </el-card>
        </el-col>
        <el-col :span="6">
          <el-card shadow="never" class="stat-card">
            <div class="stat-label">重放失败</div>
            <div class="stat-value danger">{{ stats.replayFailed }}</div>
          </el-card>
        </el-col>
        <el-col :span="6">
          <el-card shadow="never" class="stat-card">
            <div class="stat-label">已忽略</div>
            <div class="stat-value">{{ stats.ignored }}</div>
          </el-card>
        </el-col>
      </el-row>

      <el-table v-if="service" v-loading="loading" :data="records" border stripe>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="messageId" label="消息ID" min-width="200" show-overflow-tooltip />
        <el-table-column prop="topic" label="Topic" min-width="150" show-overflow-tooltip />
        <el-table-column prop="tag" label="Tag" width="120">
          <template #default="{ row }">{{ row.tag || '-' }}</template>
        </el-table-column>
        <el-table-column prop="messageKey" label="Key" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.messageKey || '-' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="finalRetryCount" label="重试次数" width="90" />
        <el-table-column prop="errorMessage" label="错误信息" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">{{ row.errorMessage || '-' }}</template>
        </el-table-column>
        <el-table-column prop="deadAt" label="进入死信时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.deadAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
            <el-button
              v-if="canReplay(row.status)"
              v-permission="'mqdead:retry'"
              link
              type="warning"
              @click="handleReplay(row)"
            >
              重放
            </el-button>
            <el-button
              v-if="canReplay(row.status)"
              v-permission="'mqdead:retry'"
              link
              type="info"
              @click="handleIgnore(row)"
            >
              忽略
            </el-button>
            <el-button
              v-permission="'mqdead:delete'"
              link
              type="danger"
              @click="handleDelete(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-if="service"
        v-model:current-page="query.page"
        v-model:page-size="query.pageSize"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        class="pagination"
        @size-change="handleSizeChange"
        @current-change="loadRecords"
      />
    </el-card>

    <el-dialog v-model="detailVisible" title="死信详情" width="760px" destroy-on-close>
      <template v-if="detail">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="消息ID" :span="2">{{ detail.messageId }}</el-descriptions-item>
          <el-descriptions-item label="服务">{{ detail.serviceName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="状态">{{ statusText(detail.status) }}</el-descriptions-item>
          <el-descriptions-item label="Topic">{{ detail.topic }}</el-descriptions-item>
          <el-descriptions-item label="Tag">{{ detail.tag || '-' }}</el-descriptions-item>
          <el-descriptions-item label="Key">{{ detail.messageKey || '-' }}</el-descriptions-item>
          <el-descriptions-item label="消费组">{{ detail.consumerGroup || '-' }}</el-descriptions-item>
          <el-descriptions-item label="重试次数">{{ detail.finalRetryCount }}</el-descriptions-item>
          <el-descriptions-item label="进入死信时间">{{ formatDateTime(detail.deadAt) }}</el-descriptions-item>
          <el-descriptions-item label="重放时间">{{ formatDateTime(detail.replayedAt) }}</el-descriptions-item>
          <el-descriptions-item label="重放人">{{ detail.replayBy || '-' }}</el-descriptions-item>
          <el-descriptions-item label="错误信息" :span="2">{{ detail.errorMessage || '-' }}</el-descriptions-item>
        </el-descriptions>

        <div class="body-title">
          <span>消息体</span>
          <el-button link type="primary" @click="copyText(detail.payload)">复制</el-button>
        </div>
        <pre class="body">{{ prettyPayload }}</pre>

        <template v-if="detail.headersJson">
          <div class="body-title">
            <span>Headers</span>
            <el-button link type="primary" @click="copyText(detail.headersJson)">复制</el-button>
          </div>
          <pre class="body">{{ prettyHeaders }}</pre>
        </template>

        <template v-if="detail.errorStackTrace">
          <div class="body-title">
            <span>异常堆栈</span>
            <el-button link type="primary" @click="copyText(detail.errorStackTrace)">复制</el-button>
          </div>
          <pre class="body">{{ detail.errorStackTrace }}</pre>
        </template>
      </template>
    </el-dialog>

    <el-dialog v-model="replayAllVisible" title="批量重放待处理死信" width="420px">
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="重放会把消息立即重新投递到原 topic"
        description="请先确认消费端问题已修复，否则消息会再次消费失败并重新进入死信。"
        class="replay-tip"
      />
      <el-form label-width="90px">
        <el-form-item label="本次最多">
          <el-input-number v-model="replayLimit" :min="1" :max="500" style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="replayAllVisible = false">取消</el-button>
        <el-button type="warning" :loading="replaying" @click="handleReplayAll">确认重放</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { Refresh, RefreshRight } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useEnumOptions } from '@/composables/useEnumOptions'
import {
  deleteDeadLetter,
  getDeadLetterDetail,
  getDeadLetterPage,
  getDeadLetterStats,
  ignoreDeadLetter,
  replayAllDeadLetters,
  replayDeadLetter
} from '@/api/deadLetter'
import type { DeadLetterRecord, DeadLetterStats } from '@/types'

// 服务清单走后端枚举，不在前端硬编码
const { options: serviceOptions } = useEnumOptions('mqCompensationService')

const statusOptions = [
  { label: '待处理', value: 0 },
  { label: '重放成功', value: 1 },
  { label: '重放失败', value: 2 },
  { label: '已忽略', value: 3 }
]

const service = ref('')
const records = ref<DeadLetterRecord[]>([])
const total = ref(0)
const loading = ref(false)
const timeRange = ref<[string, string] | null>(null)
const stats = reactive<DeadLetterStats>({ pending: 0, replayed: 0, replayFailed: 0, ignored: 0 })

const query = reactive({
  page: 1,
  pageSize: 10,
  status: 0 as number | null,
  topic: '',
  keyword: ''
})

const detailVisible = ref(false)
const detail = ref<DeadLetterRecord | null>(null)

const replayAllVisible = ref(false)
const replayLimit = ref(100)
const replaying = ref(false)

const prettyPayload = computed(() => prettyJson(detail.value?.payload))

const prettyHeaders = computed(() => prettyJson(detail.value?.headersJson))

function prettyJson(value?: string | null) {
  if (!value) return '-'
  try {
    return JSON.stringify(JSON.parse(value), null, 2)
  } catch {
    return value
  }
}

const statusText = (status?: number | null) => {
  return statusOptions.find((item) => item.value === status)?.label || '-'
}

const statusTagType = (status?: number | null) => {
  if (status === 1) return 'success'
  if (status === 2) return 'danger'
  if (status === 3) return 'info'
  return 'warning'
}

const canReplay = (status?: number | null) => status === 0 || status === 2

const formatDateTime = (value?: string | null) => (value ? value.replace('T', ' ').slice(0, 19) : '-')

const buildFilters = () => ({
  status: typeof query.status === 'number' ? query.status : undefined,
  topic: query.topic || undefined,
  keyword: query.keyword || undefined,
  startTime: timeRange.value?.[0],
  endTime: timeRange.value?.[1]
})

const loadStats = async () => {
  if (!service.value) return
  try {
    const res = await getDeadLetterStats(service.value)
    Object.assign(stats, res.data)
  } catch (error) {
    console.error('加载死信统计失败:', error)
  }
}

const loadRecords = async () => {
  if (!service.value) return
  loading.value = true
  try {
    const res = await getDeadLetterPage(service.value, {
      page: query.page,
      pageSize: query.pageSize,
      ...buildFilters()
    })
    records.value = res.data.list
    total.value = res.data.total
  } catch (error) {
    console.error('加载死信记录失败:', error)
    records.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

const loadAll = async () => {
  if (!service.value) return
  await Promise.all([loadStats(), loadRecords()])
}

const handleServiceChange = () => {
  query.page = 1
  records.value = []
  total.value = 0
  Object.assign(stats, { pending: 0, replayed: 0, replayFailed: 0, ignored: 0 })
  loadAll()
}

const handleQuery = () => {
  query.page = 1
  loadRecords()
}

const handleReset = () => {
  query.status = null
  query.topic = ''
  query.keyword = ''
  timeRange.value = null
  handleQuery()
}

const handleSizeChange = (size: number) => {
  query.pageSize = size
  query.page = 1
  loadRecords()
}

const openDetail = async (row: DeadLetterRecord) => {
  const res = await getDeadLetterDetail(service.value, row.id)
  detail.value = res.data
  detailVisible.value = true
}

const copyText = async (value?: string | null) => {
  if (!value) return
  await navigator.clipboard.writeText(value)
  ElMessage.success('已复制')
}

const handleReplay = async (row: DeadLetterRecord) => {
  try {
    await ElMessageBox.confirm(
      `确定重放消息 ${row.messageId} 吗？消息会立即重新投递到 ${row.topic}。`,
      '重放确认',
      { type: 'warning', confirmButtonText: '重放', cancelButtonText: '取消' }
    )
    const res = await replayDeadLetter(service.value, row.id)
    ElMessage.success(res.data ? '已重放' : '记录状态已变化或重放失败')
    loadAll()
  } catch (error) {
    if (error !== 'cancel') console.error('重放失败:', error)
  }
}

const handleIgnore = async (row: DeadLetterRecord) => {
  try {
    await ElMessageBox.confirm(
      `确定忽略消息 ${row.messageId} 吗？忽略后不会再重放，但记录仍保留。`,
      '忽略确认',
      { type: 'warning', confirmButtonText: '忽略', cancelButtonText: '取消' }
    )
    const res = await ignoreDeadLetter(service.value, row.id)
    ElMessage.success(res.data ? '已忽略' : '记录状态已变化')
    loadAll()
  } catch (error) {
    if (error !== 'cancel') console.error('忽略失败:', error)
  }
}

const handleDelete = async (row: DeadLetterRecord) => {
  try {
    await ElMessageBox.confirm(
      `确定删除消息 ${row.messageId} 吗？删除后不可恢复。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
    const res = await deleteDeadLetter(service.value, row.id)
    ElMessage.success(res.data ? '已删除' : '记录不存在')
    loadAll()
  } catch (error) {
    if (error !== 'cancel') console.error('删除失败:', error)
  }
}

const openReplayAll = () => {
  replayLimit.value = 100
  replayAllVisible.value = true
}

const handleReplayAll = async () => {
  replaying.value = true
  try {
    const res = await replayAllDeadLetters(service.value, replayLimit.value)
    ElMessage.success(`已重放 ${res.data} 条记录`)
    replayAllVisible.value = false
    loadAll()
  } catch (error) {
    console.error('批量重放失败:', error)
  } finally {
    replaying.value = false
  }
}
</script>

<style scoped lang="scss">
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;

  .actions {
    display: flex;
    gap: 8px;
  }
}

.service-tip {
  margin-bottom: 12px;
}

.search-form {
  margin-bottom: 4px;
}

.stats {
  margin: 8px 0 16px;

  .stat-card {
    text-align: center;

    .stat-label {
      color: var(--el-text-color-secondary);
      font-size: 13px;
    }

    .stat-value {
      margin-top: 6px;
      font-size: 22px;
      font-weight: 600;

      &.success {
        color: var(--el-color-success);
      }

      &.danger {
        color: var(--el-color-danger);
      }
    }
  }
}

.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}

.body-title {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin: 16px 0 8px;
  color: var(--el-text-color-secondary);
}

.body {
  max-height: 320px;
  overflow: auto;
  padding: 12px;
  margin: 0;
  background: var(--el-fill-color-light);
  border-radius: 4px;
  font-size: 12px;
  word-break: break-all;
  white-space: pre-wrap;
}

.replay-tip {
  margin-bottom: 16px;
}
</style>
