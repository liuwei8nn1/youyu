<template>
  <div class="login-log">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>登录日志</span>
          <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        </div>
      </template>

      <el-form :inline="true" :model="query" class="search-form">
        <el-form-item label="登录名">
          <el-input
            v-model="query.username"
            placeholder="用户名 / 脱敏手机号"
            clearable
            style="width: 200px"
            @keyup.enter="handleQuery"
          />
        </el-form-item>
        <el-form-item label="IP">
          <el-input
            v-model="query.ip"
            placeholder="来源 IP"
            clearable
            style="width: 160px"
            @keyup.enter="handleQuery"
          />
        </el-form-item>
        <el-form-item label="结果">
          <el-select v-model="query.success" placeholder="全部" clearable style="width: 120px">
            <el-option label="成功" :value="true" />
            <el-option label="失败" :value="false" />
          </el-select>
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
        <el-table-column prop="loginTime" label="登录时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.loginTime) }}</template>
        </el-table-column>
        <el-table-column prop="username" label="登录名" min-width="140" show-overflow-tooltip />
        <el-table-column label="用户类型" width="100">
          <template #default="{ row }">{{ userTypeText(row.userType) }}</template>
        </el-table-column>
        <el-table-column prop="loginType" label="方式" width="100">
          <template #default="{ row }">{{ row.loginType || '-' }}</template>
        </el-table-column>
        <el-table-column label="结果" width="90">
          <template #default="{ row }">
            <el-tag :type="row.success ? 'success' : 'danger'" size="small">
              {{ row.success ? '成功' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="failReason" label="失败原因" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.failReason || '-' }}</template>
        </el-table-column>
        <el-table-column prop="ip" label="IP" width="140">
          <template #default="{ row }">{{ row.ip || '-' }}</template>
        </el-table-column>
        <el-table-column label="终端" width="130">
          <template #default="{ row }">{{ clientTypeText(row.clientType) }}</template>
        </el-table-column>
        <el-table-column prop="userAgent" label="User-Agent" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">{{ row.userAgent || '-' }}</template>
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
import { Refresh } from '@element-plus/icons-vue'
import { getLoginLogs } from '@/api/auth'
import { useEnumOptions } from '@/composables/useEnumOptions'
import type { LoginLog } from '@/types'

const records = ref<LoginLog[]>([])
const total = ref(0)
const loading = ref(false)

/** 时间控件绑定的数组，查询时拆成 startTime / endTime */
const timeRange = ref<[string, string] | null>(null)

const query = reactive({
  page: 1,
  pageSize: 10,
  username: '',
  ip: '',
  success: null as boolean | null
})

// 终端类型用服务端枚举翻译，不在前端硬编码
const { options: terminalTypeOptions } = useEnumOptions('terminalType')

const clientTypeText = (code?: string | null) => {
  if (!code) return '-'
  const hit = terminalTypeOptions.value.find((item) => String(item.value) === code)
  return hit?.label ?? code
}

const formatDateTime = (value?: string) => (value ? value.replace('T', ' ').slice(0, 19) : '-')

const userTypeText = (value?: number | null) => {
  if (value === 1) return '顾客'
  if (value === 2) return '员工'
  return '-'
}

const load = async () => {
  loading.value = true
  try {
    const res = await getLoginLogs({
      page: query.page,
      pageSize: query.pageSize,
      username: query.username || undefined,
      ip: query.ip || undefined,
      success: query.success,
      startTime: timeRange.value?.[0],
      endTime: timeRange.value?.[1]
    })
    records.value = res.data.records
    total.value = res.data.total
  } catch (error) {
    console.error('加载登录日志失败:', error)
  } finally {
    loading.value = false
  }
}

const handleQuery = () => {
  query.page = 1
  load()
}

const handleReset = () => {
  query.username = ''
  query.ip = ''
  query.success = null
  timeRange.value = null
  handleQuery()
}

const handleSizeChange = (size: number) => {
  query.pageSize = size
  query.page = 1
  load()
}

onMounted(load)
</script>

<style scoped lang="scss">
.search-form {
  margin-bottom: 12px;
}

.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}
</style>
