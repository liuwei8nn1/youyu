<template>
  <div class="oper-log">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>操作日志</span>
          <div>
            <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
            <el-button
              v-permission="'operlog:view:export'"
              type="primary"
              :icon="Download"
              :loading="exporting"
              @click="handleExport"
            >
              导出
            </el-button>
          </div>
        </div>
      </template>

      <el-form :inline="true" :model="query" class="search-form">
        <el-form-item label="模块">
          <el-input
            v-model="query.module"
            placeholder="如 product"
            clearable
            style="width: 160px"
            @keyup.enter="handleQuery"
          />
        </el-form-item>
        <el-form-item label="操作人">
          <el-select v-model="query.operatorType" placeholder="全部" clearable style="width: 120px">
            <el-option label="员工" :value="2" />
            <el-option label="顾客" :value="1" />
          </el-select>
        </el-form-item>
        <el-form-item label="结果">
          <el-select v-model="query.status" placeholder="全部" clearable style="width: 120px">
            <el-option label="成功" :value="1" />
            <el-option label="失败" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item label="IP">
          <el-input
            v-model="query.ip"
            placeholder="来源 IP"
            clearable
            style="width: 150px"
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
          <el-button type="primary" @click="handleQuery">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="records" border stripe>
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="detail">
              <p><span class="detail-label">TraceId：</span>{{ row.traceId || '-' }}</p>
              <p><span class="detail-label">请求路径：</span>{{ row.requestUri || '-' }}</p>
              <p><span class="detail-label">参数：</span>{{ row.params || '-' }}</p>
              <p v-if="row.errorMsg"><span class="detail-label">错误信息：</span>{{ row.errorMsg }}</p>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="operTime" label="操作时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.operTime) }}</template>
        </el-table-column>
        <el-table-column label="操作人" width="150" show-overflow-tooltip>
          <template #default="{ row }">
            {{ row.operatorName || '-' }}
            <el-tag v-if="row.operatorType" size="small" type="info">
              {{ operatorTypeText(row.operatorType) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="module" label="模块" width="110" show-overflow-tooltip />
        <el-table-column prop="operation" label="操作" min-width="150" show-overflow-tooltip />
        <el-table-column label="请求" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.requestMethod" class="method">{{ row.requestMethod }}</span>
            {{ row.requestUri || '-' }}
          </template>
        </el-table-column>
        <el-table-column prop="ip" label="IP" width="130">
          <template #default="{ row }">{{ row.ip || '-' }}</template>
        </el-table-column>
        <el-table-column label="结果" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'" size="small">
              {{ row.status === 1 ? '成功' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="90">
          <template #default="{ row }">{{ row.costTime != null ? `${row.costTime} ms` : '-' }}</template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.pageSize"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        class="pagination"
        @size-change="handleSizeChange"
        @current-change="load"
      />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { Download, Refresh } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { exportOperLogs, getOperLogs } from '@/api/operLog'
import type { OperLog } from '@/types'

const records = ref<OperLog[]>([])
const total = ref(0)
const loading = ref(false)
const exporting = ref(false)

/** 时间控件绑定的数组，查询时拆成 startTime / endTime */
const timeRange = ref<[string, string] | null>(null)

const query = reactive({
  page: 1,
  pageSize: 10,
  module: '',
  operatorType: null as number | null,
  status: null as number | null,
  ip: ''
})

const formatDateTime = (value?: string) => (value ? value.replace('T', ' ').slice(0, 19) : '-')

const operatorTypeText = (value?: number | null) => {
  if (value === 1) return '顾客'
  if (value === 2) return '员工'
  return '-'
}

const buildFilters = () => ({
  module: query.module || undefined,
  operatorType: query.operatorType,
  status: query.status,
  ip: query.ip || undefined,
  startTime: timeRange.value?.[0],
  endTime: timeRange.value?.[1]
})

const load = async () => {
  loading.value = true
  try {
    const res = await getOperLogs({ page: query.page, pageSize: query.pageSize, ...buildFilters() })
    records.value = res.data.records
    total.value = res.data.total
  } catch (error) {
    console.error('加载操作日志失败:', error)
  } finally {
    loading.value = false
  }
}

const handleQuery = () => {
  query.page = 1
  load()
}

const handleReset = () => {
  query.module = ''
  query.operatorType = null
  query.status = null
  query.ip = ''
  timeRange.value = null
  handleQuery()
}

const handleSizeChange = (size: number) => {
  query.pageSize = size
  query.page = 1
  load()
}

const handleExport = async () => {
  exporting.value = true
  try {
    await exportOperLogs(buildFilters())
    ElMessage.success('导出成功')
  } catch (error) {
    console.error('导出操作日志失败:', error)
  } finally {
    exporting.value = false
  }
}

onMounted(load)
</script>

<style scoped lang="scss">
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.search-form {
  margin-bottom: 12px;
}

.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}

.method {
  color: var(--el-color-primary);
  font-weight: 600;
  margin-right: 4px;
}

.detail {
  padding: 4px 20px;
  line-height: 1.8;
  word-break: break-all;

  .detail-label {
    color: var(--el-text-color-secondary);
  }
}
</style>
