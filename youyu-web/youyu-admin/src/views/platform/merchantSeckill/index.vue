<template>
  <div class="merchant-seckill-container">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>商户秒杀</span>
          <span class="header-hint">总台视角：只读查看入驻商户的秒杀活动，不影响平台自营的边界</span>
        </div>
      </template>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        class="tip"
        title="这里是「看别家」的入口：数据边界由所选商户决定。要维护平台自营的活动，请到「秒杀中心 → 活动管理」。"
      />

      <el-form :inline="true" class="filter-form">
        <el-form-item label="所属商户">
          <el-select
            v-model="merchantId"
            placeholder="请选择商户"
            filterable
            style="width: 220px"
            @change="handleMerchantChange"
          >
            <el-option
              v-for="item in merchantOptions"
              :key="item.id"
              :label="item.merchantName"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Refresh" :disabled="!merchantId" @click="loadActivities">
            刷新
          </el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="activities" border stripe>
        <el-table-column prop="id" label="活动ID" width="90" />
        <el-table-column prop="productId" label="商品ID" width="110" />
        <el-table-column label="秒杀价" width="120">
          <template #default="{ row }">
            <span class="price">¥{{ formatAmount(row.seckillPrice) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="stock" label="配置库存" width="100" />
        <el-table-column label="剩余库存" width="110">
          <template #default="{ row }">
            <el-tag :type="stockTagType(row.remainingStock)" size="small">
              {{ row.remainingStock ?? '-' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="limitPerUser" label="每人限购" width="100" />
        <el-table-column label="活动时间" min-width="300">
          <template #default="{ row }">
            {{ formatDateTime(row.startTime) }} ~ {{ formatDateTime(row.endTime) }}
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row)" size="small">{{ statusText(row) }}</el-tag>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.pageSize"
        :page-sizes="[10, 20, 50]"
        :total="total"
        layout="total, sizes, prev, pager, next, jumper"
        style="margin-top: 16px; justify-content: flex-end"
        @size-change="loadActivities"
        @current-change="loadActivities"
      />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { getPlatformSeckillActivities } from '@/api/seckill'
import { getMerchantOptions, type MerchantOption } from '@/api/merchant'
import type { SeckillActivity } from '@/types'

const merchantOptions = ref<MerchantOption[]>([])
const merchantId = ref<string>('')

const activities = ref<SeckillActivity[]>([])
const total = ref(0)
const loading = ref(false)

const query = reactive({ page: 1, pageSize: 20 })

const formatDateTime = (value?: string) => (value ? value.replace('T', ' ').slice(0, 19) : '-')
const formatAmount = (value?: number) => (value == null ? '-' : Number(value).toFixed(2))

const stockTagType = (remaining?: number) => {
  if (remaining == null) return 'info'
  if (remaining <= 0) return 'danger'
  return 'success'
}

const statusText = (row: SeckillActivity) => {
  const now = Date.now()
  const start = new Date(row.startTime).getTime()
  const end = new Date(row.endTime).getTime()
  if (now < start) return '未开始'
  if (now > end) return '已结束'
  return '进行中'
}

const statusTagType = (row: SeckillActivity) => {
  const text = statusText(row)
  if (text === '进行中') return 'success'
  if (text === '未开始') return 'warning'
  return 'info'
}

const loadMerchantOptions = async () => {
  try {
    const res = await getMerchantOptions()
    merchantOptions.value = res.data.list || []
  } catch (error) {
    console.error('加载商户下拉失败:', error)
  }
}

const loadActivities = async () => {
  if (!merchantId.value) {
    activities.value = []
    total.value = 0
    return
  }
  loading.value = true
  try {
    const res = await getPlatformSeckillActivities(merchantId.value, query)
    activities.value = res.data.list || []
    total.value = res.data.total || 0
  } catch (error) {
    console.error('加载商户秒杀活动失败:', error)
  } finally {
    loading.value = false
  }
}

const handleMerchantChange = () => {
  query.page = 1
  loadActivities()
}

onMounted(() => {
  loadMerchantOptions()
})
</script>

<style scoped lang="scss">
.merchant-seckill-container {
  .card-header {
    display: flex;
    align-items: center;
    gap: 12px;
  }

  .header-hint {
    color: var(--el-text-color-secondary);
    font-size: 12px;
  }

  .tip {
    margin-bottom: 16px;
  }

  .filter-form {
    margin-bottom: 16px;
  }

  .price {
    color: var(--el-color-danger);
    font-weight: 600;
  }
}
</style>
