<template>
  <div class="download-center">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>下载中心</span>
          <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        </div>
      </template>

      <el-form :inline="true" class="search-form">
        <el-form-item label="来源">
          <!-- allow-create：type 由业务方自定义（user / order / product / export ...），
               这里给出常见值，也允许直接输入未列出的 -->
          <el-select
            v-model="query.type"
            placeholder="全部"
            clearable
            filterable
            allow-create
            default-first-option
            style="width: 160px"
            @change="handleQuery"
          >
            <el-option label="用户" value="user" />
            <el-option label="订单" value="order" />
            <el-option label="商品" value="product" />
            <el-option label="导出" value="export" />
          </el-select>
        </el-form-item>
        <el-form-item label="子类型">
          <el-input
            v-model="query.subType"
            placeholder="如 system_user_export"
            clearable
            style="width: 200px"
            @keyup.enter="handleQuery"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleQuery">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="records" border stripe>
        <el-table-column prop="filename" label="文件名" min-width="240" show-overflow-tooltip />
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="大小" width="110">
          <template #default="{ row }">{{ formatSize(row.size) }}</template>
        </el-table-column>
        <el-table-column prop="type" label="来源" width="120">
          <template #default="{ row }">{{ row.type || '-' }}</template>
        </el-table-column>
        <el-table-column prop="subType" label="子类型" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.subType || '-' }}</template>
        </el-table-column>
        <el-table-column label="创建时间" width="180">
          <template #default="{ row }">{{ row.createTime || '-' }}</template>
        </el-table-column>
        <el-table-column label="完成时间" width="180">
          <template #default="{ row }">{{ row.finishTime || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'SUCCESS' && row.url"
              type="primary"
              link
              :icon="Download"
              @click="handleDownload(row)"
            >
              下载
            </el-button>
            <el-tooltip
              v-else-if="row.status === 'FAIL'"
              :content="row.failReason || '生成失败'"
              placement="left"
            >
              <span class="fail-text">失败原因</span>
            </el-tooltip>
            <span v-else class="muted">生成中…</span>
          </template>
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
import { onMounted, onUnmounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Download, Refresh } from '@element-plus/icons-vue'
import { pageDownloadRecords, type DownloadRecord, type DownloadStatus } from '@/api/downloadRecord'

const loading = ref(false)
const records = ref<DownloadRecord[]>([])
const total = ref(0)
/** 有「生成中」时定时刷新，避免用户手动点 */
let timer: ReturnType<typeof setTimeout> | null = null

const query = reactive({
  page: 1,
  pageSize: 10,
  type: '',
  subType: ''
})

async function load() {
  loading.value = true
  try {
    const res = await pageDownloadRecords({
      page: query.page,
      pageSize: query.pageSize,
      type: query.type || undefined,
      subType: query.subType || undefined
    })
    records.value = res.data.records ?? []
    total.value = res.data.total ?? 0
    scheduleRefresh()
  } catch (e) {
    ElMessage.error((e as Error).message || '加载失败')
  } finally {
    loading.value = false
  }
}

/** 筛选条件变化后回到第一页 */
function handleQuery() {
  query.page = 1
  load()
}

function handleReset() {
  query.type = ''
  query.subType = ''
  query.page = 1
  load()
}

/** 有未完成的记录时 8 秒后自动刷新一次（异步导出通常几秒内完成） */
function scheduleRefresh() {
  if (timer) {
    clearTimeout(timer)
    timer = null
  }
  if (records.value.some((r) => r.status === 'GENERATING')) {
    timer = setTimeout(() => load(), 8000)
  }
}

function handleSizeChange() {
  query.page = 1
  load()
}

/**
 * 直接打开后端签发的下载地址。
 * 地址里带有效期令牌，是匿名可访问的，不需要也不应该附加任何请求头。
 */
function handleDownload(row: DownloadRecord) {
  if (!row.url) {
    ElMessage.warning('下载地址已失效，请刷新列表')
    return
  }
  window.open(row.url, '_blank')
}

function statusType(status: DownloadStatus) {
  if (status === 'SUCCESS') return 'success'
  if (status === 'FAIL') return 'danger'
  return 'info'
}

function statusText(status: DownloadStatus) {
  if (status === 'SUCCESS') return '已完成'
  if (status === 'FAIL') return '失败'
  return '生成中'
}

function formatSize(size?: number) {
  if (!size || size <= 0) return '-'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(2)} MB`
}

onMounted(load)

onUnmounted(() => {
  if (timer) {
    clearTimeout(timer)
    timer = null
  }
})
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.search-form {
  margin-bottom: 4px;
}

.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}

.muted {
  color: var(--el-text-color-placeholder);
  font-size: 13px;
}

.fail-text {
  color: var(--el-color-danger);
  cursor: help;
}
</style>
