<template>
  <div class="mq-compensation">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>MQ 补偿</span>
          <div class="actions">
            <el-button :icon="Refresh" :loading="loading" :disabled="!service" @click="loadAll">刷新</el-button>
            <el-button
              v-permission="'mqcomp:retry'"
              type="warning"
              :icon="RefreshRight"
              :disabled="!service || failedTotal === 0"
              @click="openRequeueAll"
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
        description="每个服务只展示自己的补偿记录；服务清单来自后端枚举。"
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
            <div class="stat-label">处理中</div>
            <div class="stat-value">{{ stats.processing }}</div>
          </el-card>
        </el-col>
        <el-col :span="6">
          <el-card shadow="never" class="stat-card">
            <div class="stat-label">成功</div>
            <div class="stat-value success">{{ stats.success }}</div>
          </el-card>
        </el-col>
        <el-col :span="6">
          <el-card shadow="never" class="stat-card">
            <div class="stat-label">需人工介入</div>
            <div class="stat-value danger">{{ stats.failed }}</div>
          </el-card>
        </el-col>
      </el-row>

      <el-table v-if="service" v-loading="loading" :data="records" border stripe>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="messageId" label="消息ID" min-width="200" show-overflow-tooltip />
        <el-table-column prop="topic" label="Topic" min-width="150" show-overflow-tooltip />
        <el-table-column prop="tag" label="Tag" width="110">
          <template #default="{ row }">{{ row.tag || '-' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="重试" width="90">
          <template #default="{ row }">{{ row.retryCount }} / {{ row.maxRetryCount }}</template>
        </el-table-column>
        <el-table-column prop="errorMessage" label="错误信息" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">{{ row.errorMessage || '-' }}</template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
            <el-button
              v-if="row.status === 3"
              v-permission="'mqcomp:retry'"
              link
              type="warning"
              @click="handleRequeue(row)"
            >
              重放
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

    <el-dialog v-model="detailVisible" title="补偿详情" width="720px" destroy-on-close>
      <template v-if="detail">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="消息ID" :span="2">{{ detail.messageId }}</el-descriptions-item>
          <el-descriptions-item label="服务">{{ detail.serviceName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="状态">{{ statusText(detail.status) }}</el-descriptions-item>
          <el-descriptions-item label="Topic">{{ detail.topic }}</el-descriptions-item>
          <el-descriptions-item label="Tag">{{ detail.tag || '-' }}</el-descriptions-item>
          <el-descriptions-item label="Key">{{ detail.messageKey || '-' }}</el-descriptions-item>
          <el-descriptions-item label="重试">{{ detail.retryCount }} / {{ detail.maxRetryCount }}</el-descriptions-item>
          <el-descriptions-item label="创建时间">{{ formatDateTime(detail.createTime) }}</el-descriptions-item>
          <el-descriptions-item label="下次重试">{{ formatDateTime(detail.nextRetryTime) }}</el-descriptions-item>
          <el-descriptions-item label="错误信息" :span="2">{{ detail.errorMessage || '-' }}</el-descriptions-item>
        </el-descriptions>
        <div class="body-title">
          <span>消息体</span>
          <el-button link type="primary" @click="copyBody">复制</el-button>
        </div>
        <pre class="body">{{ prettyBody }}</pre>
      </template>
    </el-dialog>

    <el-dialog v-model="requeueAllVisible" title="批量重放失败记录" width="420px">
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="重放前请确认 MQ 已恢复"
        description="记录会被重置为待处理并清零重试次数，由补偿任务重新投递。"
        class="requeue-tip"
      />
      <el-form label-width="90px">
        <el-form-item label="本次最多">
          <el-input-number v-model="requeueLimit" :min="1" :max="500" style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="requeueAllVisible = false">取消</el-button>
        <el-button type="warning" :loading="requeueing" @click="handleRequeueAll">确认重放</el-button>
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
  getCompensationDetail,
  getCompensationPage,
  getCompensationStats,
  requeueCompensation,
  requeueFailedCompensations
} from '@/api/mqCompensation'
import type { CompensationRecord, CompensationStats } from '@/types'

// 服务清单走后端枚举，不在前端硬编码
const { options: serviceOptions } = useEnumOptions('mqCompensationService')

const statusOptions = [
  { label: '待处理', value: 0 },
  { label: '处理中', value: 1 },
  { label: '成功', value: 2 },
  { label: '失败（需人工介入）', value: 3 }
]

const service = ref('')
const records = ref<CompensationRecord[]>([])
const total = ref(0)
const loading = ref(false)
const timeRange = ref<[string, string] | null>(null)
const stats = reactive<CompensationStats>({ pending: 0, processing: 0, success: 0, failed: 0 })

const query = reactive({
  page: 1,
  pageSize: 10,
  status: 3 as number | null,
  topic: '',
  keyword: ''
})

const detailVisible = ref(false)
const detail = ref<CompensationRecord | null>(null)

const requeueAllVisible = ref(false)
const requeueLimit = ref(100)
const requeueing = ref(false)

const failedTotal = computed(() => (service.value ? stats.failed : 0))

const prettyBody = computed(() => {
  if (!detail.value?.messageBody) return '-'
  try {
    return JSON.stringify(JSON.parse(detail.value.messageBody), null, 2)
  } catch {
    return detail.value.messageBody
  }
})

const statusText = (status?: number | null) => {
  return statusOptions.find((item) => item.value === status)?.label || '-'
}

const statusTagType = (status?: number | null) => {
  if (status === 2) return 'success'
  if (status === 3) return 'danger'
  if (status === 1) return 'warning'
  return 'info'
}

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
    const res = await getCompensationStats(service.value)
    Object.assign(stats, res.data)
  } catch (error) {
    console.error('加载补偿统计失败:', error)
  }
}

const loadRecords = async () => {
  if (!service.value) return
  loading.value = true
  try {
    const res = await getCompensationPage(service.value, {
      page: query.page,
      pageSize: query.pageSize,
      ...buildFilters()
    })
    records.value = res.data.records
    total.value = res.data.total
  } catch (error) {
    console.error('加载补偿记录失败:', error)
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
  Object.assign(stats, { pending: 0, processing: 0, success: 0, failed: 0 })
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

const openDetail = async (row: CompensationRecord) => {
  const res = await getCompensationDetail(service.value, row.id)
  detail.value = res.data
  detailVisible.value = true
}

const copyBody = async () => {
  if (!detail.value?.messageBody) return
  await navigator.clipboard.writeText(detail.value.messageBody)
  ElMessage.success('已复制')
}

const handleRequeue = async (row: CompensationRecord) => {
  try {
    await ElMessageBox.confirm(
      `确定重放消息 ${row.messageId} 吗？重放前请确认 MQ 已恢复。`,
      '重放确认',
      { type: 'warning', confirmButtonText: '重放', cancelButtonText: '取消' }
    )
    const res = await requeueCompensation(service.value, row.id)
    ElMessage.success(res.data ? '已重置为待处理' : '记录状态已变化，未重放')
    loadAll()
  } catch (error) {
    if (error !== 'cancel') console.error('重放失败:', error)
  }
}

const openRequeueAll = () => {
  requeueLimit.value = 100
  requeueAllVisible.value = true
}

const handleRequeueAll = async () => {
  requeueing.value = true
  try {
    const res = await requeueFailedCompensations(service.value, requeueLimit.value)
    ElMessage.success(`已重置 ${res.data} 条记录为待处理`)
    requeueAllVisible.value = false
    loadAll()
  } catch (error) {
    console.error('批量重放失败:', error)
  } finally {
    requeueing.value = false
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

.requeue-tip {
  margin-bottom: 16px;
}
</style>
