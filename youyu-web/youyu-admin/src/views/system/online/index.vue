<template>
  <div class="online-user">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>在线用户</span>
          <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        </div>
      </template>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="一行 = 一个已登录设备"
        description="「活跃」表示 15 分钟内刷新过 Token（presence 未过期）。浏览器直接关闭时设备记录仍是已登录状态，直到 presence 过期。"
        style="margin-bottom: 12px"
      />

      <el-form :inline="true" :model="query" class="search-form">
        <el-form-item label="用户名">
          <el-input
            v-model="query.keyword"
            placeholder="按用户名搜索"
            clearable
            style="width: 200px"
            @keyup.enter="handleQuery"
          />
        </el-form-item>
        <el-form-item label="终端大类">
          <el-select v-model="query.category" placeholder="全部" clearable style="width: 130px">
            <el-option v-for="item in categoryOptions" :key="item.name" :label="item.label" :value="item.name" />
          </el-select>
        </el-form-item>
        <el-form-item label="终端">
          <el-select v-model="query.clientType" placeholder="全部" clearable style="width: 150px">
            <el-option
              v-for="item in terminalTypeOptions"
              :key="String(item.value)"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleQuery">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="records" border stripe>
        <el-table-column prop="username" label="用户名" min-width="140">
          <template #default="{ row }">{{ row.username || '-' }}</template>
        </el-table-column>
        <el-table-column label="用户类型" width="100">
          <template #default="{ row }">{{ userTypeText(row.userType) }}</template>
        </el-table-column>
        <el-table-column prop="ip" label="IP" width="140">
          <template #default="{ row }">{{ row.ip || '-' }}</template>
        </el-table-column>
        <el-table-column label="终端" min-width="220">
          <template #default="{ row }">
            <el-tooltip
              v-if="row.userAgent"
              :content="row.userAgent"
              placement="top"
              :show-after="300"
            >
              <span>{{ terminalText(row) }}</span>
            </el-tooltip>
            <span v-else>{{ terminalText(row) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="登录时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.loginTime) }}</template>
        </el-table-column>
        <el-table-column label="最近活跃" width="170">
          <template #default="{ row }">{{ formatMillis(row.lastActiveTime) }}</template>
        </el-table-column>
        <el-table-column label="活跃" width="90">
          <template #default="{ row }">
            <el-tag :type="row.online ? 'success' : 'info'" size="small">
              {{ row.online ? '活跃' : '空闲' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="120" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'online:kick'" type="danger" link :icon="SwitchButton" @click="handleKick(row)">
              强制下线
            </el-button>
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
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, SwitchButton } from '@element-plus/icons-vue'
import { getOnlineUsers, kickOnlineUser } from '@/api/auth'
import { useEnumOptions } from '@/composables/useEnumOptions'
import type { OnlineUser } from '@/types'

const records = ref<OnlineUser[]>([])
const total = ref(0)
const loading = ref(false)

const query = reactive({
  page: 1,
  pageSize: 10,
  keyword: '',
  /** 大类 code（WEB / APP / MINI / OTHER），细类为空时生效 */
  category: '',
  /** 细类 code（WEB_PC…），优先于大类 */
  clientType: ''
})

// 终端类型是服务端枚举白名单，不在前端硬编码
const { options: categoryOptions } = useEnumOptions('terminalCategory')
const { options: terminalTypeOptions } = useEnumOptions('terminalType')

const formatDateTime = (value?: string) => (value ? value.replace('T', ' ').slice(0, 19) : '-')

const formatMillis = (value?: number | null) => {
  if (!value) return '-'
  const date = new Date(value)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

const userTypeText = (value?: number | null) => {
  if (value === 1) return '顾客'
  if (value === 2) return '员工'
  return '-'
}

const terminalTypeLabel = (code?: string | null) => {
  if (!code) return ''
  const hit = terminalTypeOptions.value.find((item) => String(item.value) === code)
  // 枚举里没有的 code（比如老数据的 UNKNOWN）原样显示，别吞掉
  return hit?.label ?? code
}

const terminalText = (row: OnlineUser) => {
  const runtime = [row.browser, row.os].filter((item) => !!item).join(' / ')
  const parts = [terminalTypeLabel(row.clientType), row.deviceName, runtime].filter((item) => !!item)
  return parts.length ? parts.join(' · ') : '-'
}

const load = async () => {
  loading.value = true
  try {
    const res = await getOnlineUsers({
      page: query.page,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      // 细类优先，其次大类；都为空则不筛选
      clientType: query.clientType || query.category || undefined
    })
    records.value = res.data.records
    total.value = res.data.total
  } catch (error) {
    console.error('加载在线用户失败:', error)
  } finally {
    loading.value = false
  }
}

const handleQuery = () => {
  query.page = 1
  load()
}

const handleReset = () => {
  query.keyword = ''
  query.category = ''
  query.clientType = ''
  handleQuery()
}

const handleSizeChange = (size: number) => {
  query.pageSize = size
  query.page = 1
  load()
}

const handleKick = async (row: OnlineUser) => {
  await ElMessageBox.confirm(
    `确认让「${row.username || row.identityId}」的这台设备下线？该设备需要重新登录。`,
    '强制下线',
    { type: 'warning' }
  )
  await kickOnlineUser(row.identityId, row.userType ?? 2, row.deviceId)
  ElMessage.success('已强制下线')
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
}
</style>
