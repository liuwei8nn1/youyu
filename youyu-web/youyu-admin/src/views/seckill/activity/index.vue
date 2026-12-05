<template>
  <div class="seckill-activity-container">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>秒杀活动</span>
          <div class="header-actions">
            <el-button :icon="Refresh" @click="loadActivities">刷新库存</el-button>
            <el-button
              v-permission="'seckill:activity:create'"
              type="primary"
              :icon="Plus"
              @click="handleAdd"
            >
              新增活动
            </el-button>
          </div>
        </div>
      </template>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        class="tip"
        title="活动保存后会把库存预热到 Redis；抢购走 Lua 原子扣减 + MQ 异步建单，订单在「交易中心 → 订单管理」可见。"
      />

      <el-table v-loading="loading" :data="activities" border stripe>
        <el-table-column prop="id" label="活动ID" width="90" />
        <el-table-column prop="productId" label="商品ID" width="110" />
        <el-table-column v-if="isPlatform" label="所属商户" min-width="150">
          <template #default="{ row }">
            <el-tag v-if="isPlatformMerchant(row.merchantId)" type="info" size="small">平台</el-tag>
            <span v-else>{{ merchantName(row.merchantId) }}</span>
          </template>
        </el-table-column>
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
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button
              v-permission="'seckill:activity:update'"
              type="primary"
              link
              :icon="Edit"
              @click="handleEdit(row)"
            >
              编辑
            </el-button>
            <el-button
              v-permission="'seckill:activity:delete'"
              type="danger"
              link
              :icon="Delete"
              @click="handleDelete(row)"
            >
              删除
            </el-button>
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

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="560px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="100px">
        <el-form-item label="商品" prop="productId">
          <el-select
            v-model="form.productId"
            filterable
            placeholder="选择商品"
            :disabled="editingStarted"
            style="width: 280px"
          >
            <el-option
              v-for="item in productOptions"
              :key="item.id"
              :label="productLabel(item)"
              :value="Number(item.id)"
            />
          </el-select>
          <span class="form-hint">
            {{ editingStarted ? '活动已开始，商品不可修改' : '活动归属自动取自商品所属商户' }}
          </span>
        </el-form-item>
        <el-form-item label="秒杀价" prop="seckillPrice">
          <el-input-number
            v-model="form.seckillPrice"
            :min="0.01"
            :precision="2"
            :step="1"
            :disabled="editingStarted"
            style="width: 200px"
          />
        </el-form-item>
        <el-form-item label="秒杀库存" prop="stock">
          <el-input-number
            v-model="form.stock"
            :min="editingStarted ? editingBaseStock : 1"
            :precision="0"
            style="width: 200px"
          />
          <span class="form-hint">
            {{ editingStarted ? `活动已开始，库存只能增加（当前 ${editingBaseStock}）` : '保存后预热到 Redis' }}
          </span>
        </el-form-item>
        <el-form-item label="每人限购" prop="limitPerUser">
          <el-input-number
            v-model="form.limitPerUser"
            :min="1"
            :precision="0"
            :disabled="editingStarted"
            style="width: 200px"
          />
          <span v-if="editingStarted" class="form-hint">活动已开始，限购不可修改</span>
        </el-form-item>
        <el-form-item label="开始时间" prop="startTime">
          <el-date-picker
            v-model="form.startTime"
            type="datetime"
            placeholder="选择开始时间"
            value-format="YYYY-MM-DDTHH:mm:ss"
            :disabled="editingStarted"
            style="width: 220px"
          />
        </el-form-item>
        <el-form-item label="结束时间" prop="endTime">
          <el-date-picker
            v-model="form.endTime"
            type="datetime"
            placeholder="选择结束时间"
            value-format="YYYY-MM-DDTHH:mm:ss"
            style="width: 220px"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Edit, Delete, Refresh } from '@element-plus/icons-vue'
import {
  getSeckillActivities,
  createSeckillActivity,
  updateSeckillActivity,
  deleteSeckillActivity,
  type SeckillActivityPayload
} from '@/api/seckill'
import { getProductList } from '@/api/product'
import { getMerchantOptions, type MerchantOption } from '@/api/merchant'
import { useUserStore } from '@/stores/user'
import type { Product, SeckillActivity } from '@/types'

const userStore = useUserStore()
/** 平台视角用 merchantId === '0' 判断，不要用权限码反推 */
const isPlatform = computed(() => userStore.userInfo?.merchantId === '0')

const activities = ref<SeckillActivity[]>([])
const total = ref(0)
const loading = ref(false)
const merchantMap = ref<Record<string, string>>({})
/** 商品下拉（含已下架：活动绑定的商品可能已下架，不能让它在下拉里消失） */
const productOptions = ref<Product[]>([])

const query = reactive({ page: 1, pageSize: 20 })

const formatDateTime = (value?: string) => (value ? value.replace('T', ' ').slice(0, 19) : '-')
const formatAmount = (value?: number) => (value == null ? '-' : Number(value).toFixed(2))
const isPlatformMerchant = (merchantId?: string) => !merchantId || merchantId === '0'
const merchantName = (merchantId?: string) =>
  (merchantId && merchantMap.value[merchantId]) || (merchantId ? `商户#${merchantId}` : '平台')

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

const loadActivities = async () => {
  loading.value = true
  try {
    const res = await getSeckillActivities(query)
    activities.value = res.data.list || []
    total.value = res.data.total || 0
  } catch (error) {
    console.error('加载秒杀活动失败:', error)
  } finally {
    loading.value = false
  }
}

const productLabel = (item: Product) =>
  `${item.productName}（ID: ${item.id}${item.status === 1 ? '' : ' · 已下架'}）`

const loadProductOptions = async () => {
  try {
    // 管理端商品数量有限，一次拉够做下拉；商品上千后应改成远程搜索
    const res = await getProductList({ page: 1, pageSize: 200 })
    productOptions.value = res.data.list || []
  } catch (error) {
    console.error('加载商品下拉失败:', error)
  }
}

const loadMerchantOptions = async () => {
  try {
    const res = await getMerchantOptions()
    const map: Record<string, string> = {}
    ;(res.data.list || []).forEach((item: MerchantOption) => {
      map[item.id] = item.merchantName
    })
    merchantMap.value = map
  } catch (error) {
    console.error('加载商户下拉失败:', error)
  }
}

// ==================== 新增 / 编辑 ====================
const dialogVisible = ref(false)
const dialogTitle = ref('')
const submitLoading = ref(false)
const editingId = ref<string | null>(null)
const formRef = ref<FormInstance>()
/** 编辑已开始的活动时，商品/秒杀价/开始时间/限购后端会锁死，前端一并禁用；库存只允许往上加 */
const editingStarted = ref(false)
/** 编辑前的配置库存，用于把已开始活动的库存输入下限抬到当前值（只增不减） */
const editingBaseStock = ref(1)

/** 表单模型：全是可选，提交时才组装成后端要求的必填结构 */
interface ActivityForm {
  productId?: number
  seckillPrice?: number
  stock?: number
  limitPerUser?: number
  startTime?: string
  endTime?: string
}

const form = reactive<ActivityForm>({
  productId: undefined,
  seckillPrice: undefined,
  stock: 10,
  limitPerUser: 1,
  startTime: '',
  endTime: ''
})

const validateTimeOrder = (_rule: unknown, value: string, callback: (error?: Error) => void) => {
  if (value && form.startTime && new Date(value).getTime() <= new Date(form.startTime).getTime()) {
    callback(new Error('结束时间必须晚于开始时间'))
    return
  }
  callback()
}

const formRules: FormRules = {
  productId: [{ required: true, message: '请选择商品', trigger: 'change' }],
  seckillPrice: [{ required: true, message: '请输入秒杀价', trigger: 'blur' }],
  stock: [{ required: true, message: '请输入秒杀库存', trigger: 'blur' }],
  limitPerUser: [{ required: true, message: '请输入每人限购数量', trigger: 'blur' }],
  startTime: [{ required: true, message: '请选择开始时间', trigger: 'change' }],
  endTime: [
    { required: true, message: '请选择结束时间', trigger: 'change' },
    { validator: validateTimeOrder, trigger: 'change' }
  ]
}

const resetForm = () => {
  Object.assign(form, {
    productId: undefined,
    seckillPrice: undefined,
    stock: 10,
    limitPerUser: 1,
    startTime: '',
    endTime: ''
  })
  formRef.value?.clearValidate()
}

const handleAdd = () => {
  editingId.value = null
  editingStarted.value = false
  editingBaseStock.value = 1
  dialogTitle.value = '新增秒杀活动'
  resetForm()
  dialogVisible.value = true
}

const handleEdit = (row: SeckillActivity) => {
  editingId.value = row.id
  editingStarted.value = new Date(row.startTime).getTime() <= Date.now()
  editingBaseStock.value = row.stock
  dialogTitle.value = `编辑秒杀活动 #${row.id}`
  Object.assign(form, {
    productId: Number(row.productId),
    seckillPrice: Number(row.seckillPrice),
    stock: row.stock,
    limitPerUser: row.limitPerUser,
    startTime: row.startTime,
    endTime: row.endTime
  })
  dialogVisible.value = true
}

const handleSubmit = async () => {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  const stock = Number(form.stock)
  // 输入框已经用 min 卡住了，这里再挡一次：手动输入/粘贴可能绕过组件下限
  if (editingStarted.value && stock < editingBaseStock.value) {
    ElMessage.warning('活动已开始，库存只能增加不能减少')
    return
  }

  const payload: SeckillActivityPayload = {
    productId: Number(form.productId),
    seckillPrice: Number(form.seckillPrice),
    stock,
    limitPerUser: Number(form.limitPerUser),
    startTime: form.startTime as string,
    endTime: form.endTime as string
  }

  const addedStock = stock - editingBaseStock.value

  submitLoading.value = true
  try {
    if (editingId.value) {
      await updateSeckillActivity({ ...payload, id: editingId.value })
      ElMessage.success(
        editingStarted.value && addedStock > 0 ? `库存已增加 ${addedStock}` : '更新成功'
      )
    } else {
      await createSeckillActivity(payload)
      ElMessage.success('创建成功，库存已预热到 Redis')
      // 新活动按 ID 倒序在首页，创建后回到第一页才看得见
      query.page = 1
    }
    dialogVisible.value = false
    loadActivities()
  } catch (error) {
    console.error('保存秒杀活动失败:', error)
  } finally {
    submitLoading.value = false
  }
}

const handleDelete = async (row: SeckillActivity) => {
  try {
    await ElMessageBox.confirm(
      `确定删除活动 #${row.id}（商品 ${row.productId}）吗？删除后该商品将不能再按秒杀价下单。`,
      '警告',
      { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' }
    )
    await deleteSeckillActivity(row.id)
    ElMessage.success('删除成功')
    loadActivities()
  } catch (error) {
    if (error !== 'cancel') console.error('删除秒杀活动失败:', error)
  }
}

onMounted(() => {
  if (isPlatform.value) loadMerchantOptions()
  loadProductOptions()
  loadActivities()
})
</script>

<style scoped lang="scss">
.seckill-activity-container {
  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
  }

  .header-actions {
    display: flex;
    gap: 8px;
  }

  .tip {
    margin-bottom: 16px;
  }

  .price {
    color: var(--el-color-danger);
    font-weight: 600;
  }

  .form-hint {
    margin-left: 12px;
    color: var(--el-text-color-secondary);
    font-size: 12px;
  }
}
</style>
