<template>
  <div class="merchant-order-container">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>商户订单</span>
          <span class="header-hint">总台视角：只读查看入驻商户的订单，不影响平台自营的边界</span>
        </div>
      </template>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        class="tip"
        title="这里是「看别家」的入口：数据边界由所选商户决定。要处理平台自营的订单，请到「交易中心 → 订单管理」。"
      />

      <el-form :inline="true" :model="query" class="filter-form">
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
        <el-form-item label="订单号">
          <el-input
            v-model="query.orderNo"
            placeholder="精确订单号"
            clearable
            style="width: 200px"
            @keyup.enter="handleQuery"
          />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="query.orderType" placeholder="全部" clearable style="width: 130px">
            <el-option label="普通订单" value="NORMAL" />
            <el-option label="秒杀订单" value="SECKILL" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="query.status" placeholder="全部" clearable style="width: 130px">
            <el-option
              v-for="item in statusOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="下单时间">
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
          <el-button type="primary" :disabled="!merchantId" @click="handleQuery">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="orders" border stripe>
        <el-table-column prop="orderNo" label="订单号" min-width="190" show-overflow-tooltip />
        <el-table-column label="类型" width="110">
          <template #default="{ row }">
            <el-tag :type="row.orderType === 'SECKILL' ? 'danger' : 'info'" size="small">
              {{ row.orderType === 'SECKILL' ? '秒杀' : '普通' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="商品" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span>{{ row.productName || `商品#${row.productId}` }}</span>
          </template>
        </el-table-column>
        <el-table-column label="单价" width="110">
          <template #default="{ row }">¥{{ formatAmount(row.productPrice) }}</template>
        </el-table-column>
        <el-table-column prop="quantity" label="数量" width="80" />
        <el-table-column label="金额" width="120">
          <template #default="{ row }">
            <span class="amount">¥{{ formatAmount(row.amount) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" size="small">
              {{ statusText(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="下单时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link :icon="View" @click="handleDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.pageSize"
        :page-sizes="[10, 20, 50, 100]"
        :total="total"
        layout="total, sizes, prev, pager, next, jumper"
        style="margin-top: 16px; justify-content: flex-end"
        @size-change="loadOrders"
        @current-change="loadOrders"
      />
    </el-card>

    <el-drawer v-model="detailVisible" title="订单详情" size="480px">
      <el-descriptions v-if="currentOrder" :column="1" border>
        <el-descriptions-item label="订单号">{{ currentOrder.orderNo }}</el-descriptions-item>
        <el-descriptions-item label="订单类型">
          <el-tag :type="currentOrder.orderType === 'SECKILL' ? 'danger' : 'info'" size="small">
            {{ currentOrder.orderType === 'SECKILL' ? '秒杀订单' : '普通订单' }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="订单状态">
          <el-tag :type="statusTagType(currentOrder.status)" size="small">
            {{ statusText(currentOrder.status) }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="订单金额">
          ¥{{ formatAmount(currentOrder.amount) }}
        </el-descriptions-item>
        <el-descriptions-item label="用户ID">{{ currentOrder.userId }}</el-descriptions-item>
        <el-descriptions-item label="商品">
          {{ currentOrder.productName || `商品#${currentOrder.productId}` }}
        </el-descriptions-item>
        <el-descriptions-item label="成交单价">
          ¥{{ formatAmount(currentOrder.productPrice) }}
        </el-descriptions-item>
        <el-descriptions-item label="购买数量">{{ currentOrder.quantity }}</el-descriptions-item>
        <el-descriptions-item v-if="currentOrder.activityId" label="秒杀活动ID">
          {{ currentOrder.activityId }}
        </el-descriptions-item>
        <el-descriptions-item label="支付截止时间">
          {{ formatDateTime(currentOrder.payExpireTime) }}
        </el-descriptions-item>
        <el-descriptions-item label="下单时间">
          {{ formatDateTime(currentOrder.createTime) }}
        </el-descriptions-item>
        <el-descriptions-item label="收货人">
          {{ currentOrder.receiverName || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="收货电话">
          {{ currentOrder.receiverPhone || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="收货地址">
          {{
            currentOrder.province
              ? `${currentOrder.province}${currentOrder.city}${currentOrder.district}${currentOrder.detailAddress}`
              : '-'
          }}
        </el-descriptions-item>
      </el-descriptions>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { View } from '@element-plus/icons-vue'
import { getPlatformOrderList, type OrderQuery } from '@/api/order'
import { getMerchantOptions, type MerchantOption } from '@/api/merchant'
import type { Order } from '@/types'

const statusOptions = [
  { label: '待支付', value: 0 },
  { label: '已支付', value: 1 },
  { label: '已发货', value: 2 },
  { label: '已完成', value: 3 },
  { label: '已取消', value: 4 }
]

const merchantOptions = ref<MerchantOption[]>([])
const merchantId = ref<string>('')

const orders = ref<Order[]>([])
const total = ref(0)
const loading = ref(false)
/** 时间控件绑定的数组，查询时拆成 startTime / endTime */
const timeRange = ref<[string, string] | null>(null)

const query = reactive({
  page: 1,
  pageSize: 10,
  orderNo: '',
  orderType: '',
  status: null as number | null
})

const formatDateTime = (value?: string | null) => (value ? value.replace('T', ' ').slice(0, 19) : '-')
const formatAmount = (value?: number | null) => (value == null ? '-' : Number(value).toFixed(2))

const statusText = (status: number) =>
  statusOptions.find((item) => item.value === status)?.label ?? `状态${status}`

const statusTagType = (status: number) => {
  if (status === 0) return 'warning'
  if (status === 1) return 'primary'
  if (status === 2) return 'success'
  if (status === 3) return 'success'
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

const loadOrders = async () => {
  if (!merchantId.value) {
    orders.value = []
    total.value = 0
    return
  }
  loading.value = true
  try {
    const params: OrderQuery = {
      page: query.page,
      pageSize: query.pageSize,
      orderNo: query.orderNo.trim() || undefined,
      orderType: query.orderType || undefined,
      status: query.status,
      startTime: timeRange.value?.[0],
      endTime: timeRange.value?.[1]
    }
    const res = await getPlatformOrderList(merchantId.value, params)
    orders.value = res.data.list || []
    total.value = res.data.total || 0
  } catch (error) {
    console.error('加载商户订单失败:', error)
  } finally {
    loading.value = false
  }
}

const handleMerchantChange = () => {
  query.page = 1
  loadOrders()
}

const handleQuery = () => {
  query.page = 1
  loadOrders()
}

const handleReset = () => {
  query.orderNo = ''
  query.orderType = ''
  query.status = null
  timeRange.value = null
  handleQuery()
}

// ==================== 详情 ====================
/** 列表行已经带全字段：总台不调 /orders/detail，那条接口按登录身份（平台自营 0）判可见性 */
const detailVisible = ref(false)
const currentOrder = ref<Order | null>(null)

const handleDetail = (row: Order) => {
  currentOrder.value = row
  detailVisible.value = true
}

onMounted(() => {
  loadMerchantOptions()
})
</script>

<style scoped lang="scss">
.merchant-order-container {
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

  .amount {
    color: var(--el-color-danger);
    font-weight: 600;
  }
}
</style>
