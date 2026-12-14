<template>
  <div class="product-list-container">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>商品管理</span>
          <el-button
            v-permission="'product:create'"
            type="primary"
            :icon="Plus"
            @click="handleAdd"
          >
            新增商品
          </el-button>
        </div>
      </template>

      <el-form :inline="true" :model="query" class="filter-form">
        <el-form-item label="商品名称">
          <el-input
            v-model="query.productName"
            placeholder="模糊搜索"
            clearable
            style="width: 200px"
            @keyup.enter="handleSearch"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="query.status" placeholder="全部" clearable style="width: 120px">
            <el-option label="上架" :value="1" />
            <el-option label="下架" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
          <el-button :icon="Refresh" @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="products" border stripe>
        <el-table-column prop="id" label="商品ID" width="100" />
        <el-table-column prop="productName" label="商品名称" min-width="180" show-overflow-tooltip />
        <el-table-column prop="description" label="描述" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ row.description || '-' }}</template>
        </el-table-column>
        <el-table-column label="售价" width="120">
          <template #default="{ row }">
            <span class="price">¥{{ formatAmount(row.price) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="stock" label="库存" width="100" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
              {{ row.status === 1 ? '上架' : '下架' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="300" fixed="right">
          <template #default="{ row }">
            <el-button
              v-permission="'product:update'"
              type="primary"
              link
              :icon="Edit"
              @click="handleEdit(row)"
            >
              编辑
            </el-button>
            <el-button
              v-permission="'product:update'"
              type="info"
              link
              @click="handleAdjustStock(row)"
            >
              调库存
            </el-button>
            <el-button
              v-if="row.status === 1"
              v-permission="'product:update'"
              type="warning"
              link
              @click="handleToggleShelf(row, false)"
            >
              下架
            </el-button>
            <el-button
              v-else
              v-permission="'product:update'"
              type="success"
              link
              @click="handleToggleShelf(row, true)"
            >
              上架
            </el-button>
            <el-button
              v-permission="'product:delete'"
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
        :page-sizes="[10, 20, 50, 100]"
        :total="total"
        layout="total, sizes, prev, pager, next, jumper"
        style="margin-top: 16px; justify-content: flex-end"
        @size-change="loadProducts"
        @current-change="loadProducts"
      />
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="520px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="90px">
        <el-form-item label="商品名称" prop="productName">
          <el-input v-model="form.productName" placeholder="请输入商品名称" />
        </el-form-item>
        <el-form-item label="商品描述" prop="description">
          <div class="desc-row">
            <el-input v-model="form.description" type="textarea" :rows="3" placeholder="选填" />
            <el-button
              class="desc-polish-btn"
              :icon="MagicStick"
              :disabled="!form.description?.trim()"
              @click="handlePolishOpen"
            >
              AI 润色
            </el-button>
          </div>
        </el-form-item>
        <el-form-item label="售价" prop="price">
          <el-input-number
            v-model="form.price"
            :min="0.01"
            :precision="2"
            :step="1"
            style="width: 200px"
          />
        </el-form-item>
        <el-form-item v-if="!editingId" label="初始库存" prop="stock">
          <el-input-number v-model="form.stock" :min="0" :precision="0" style="width: 200px" />
          <span class="form-hint">创建后库存由下单扣减、超时回滚维护</span>
        </el-form-item>
        <el-form-item v-else label="库存">
          <span class="form-hint">库存请用列表里的「调库存」：按增减量走原子更新，还会留下库存流水</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">确定</el-button>
      </template>
    </el-dialog>

    <!-- AI 润色：只出文本预览，写回仍由商品保存接口落库；嵌在编辑弹窗内，需要 append-to-body -->
    <el-dialog v-model="polishDialogVisible" title="AI 润色" width="560px" destroy-on-close append-to-body>
      <el-form label-width="90px">
        <el-form-item label="润色要求">
          <el-input
            v-model="polishHint"
            type="textarea"
            :rows="2"
            maxlength="200"
            show-word-limit
            placeholder="选填，用自己的话说想要的方向，如：突出性价比、面向年轻用户、更口语化"
          />
        </el-form-item>
        <el-form-item label="润色结果">
          <div v-if="polishLoading" class="form-hint">生成中，约需几秒…</div>
          <el-input v-else-if="polishResult" v-model="polishResult" type="textarea" :rows="6" />
          <span v-else class="form-hint">点「生成」开始润色，结果可直接改，确认后写回商品描述</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="polishDialogVisible = false">取消</el-button>
        <el-button :loading="polishLoading" @click="handlePolish">
          {{ polishResult ? '重新生成' : '生成' }}
        </el-button>
        <el-button type="primary" :disabled="!polishResult || polishLoading" @click="handleUsePolishResult">
          使用结果
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="stockDialogVisible" title="调整库存" width="460px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="商品">
          <span>{{ stockTarget?.productName }}</span>
        </el-form-item>
        <el-form-item label="当前库存">
          <span>{{ stockTarget?.stock }}</span>
        </el-form-item>
        <el-form-item label="调整数量">
          <el-input-number v-model="stockForm.delta" :precision="0" :step="1" style="width: 200px" />
          <span class="form-hint">正数入库（补货），负数出库（盘亏）</span>
        </el-form-item>
        <el-form-item label="调整后">
          <span :class="{ 'will-negative': stockAfter < 0 }">{{ stockAfter }}</span>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="stockForm.remark" placeholder="如：到货补 100 件 / 盘点盘亏" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="stockDialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="stockLoading"
          :disabled="stockForm.delta === 0 || stockAfter < 0"
          @click="handleAdjustStockSubmit"
        >
          确定
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Search, Refresh, Edit, Delete, MagicStick } from '@element-plus/icons-vue'
import {
  getProductList,
  createProduct,
  updateProduct,
  putProductOnShelf,
  takeProductOffShelf,
  deleteProduct,
  adjustProductStock,
  type ProductQuery,
  type ProductPayload
} from '@/api/product'
import { polishText } from '@/api/ai'
import type { Product } from '@/types'

const products = ref<Product[]>([])
const total = ref(0)
const loading = ref(false)

const query = reactive<ProductQuery>({
  page: 1,
  pageSize: 20,
  productName: '',
  status: null
})

const formatAmount = (value?: number) => (value == null ? '-' : Number(value).toFixed(2))

const loadProducts = async () => {
  loading.value = true
  try {
    const res = await getProductList(query)
    products.value = res.data.list || []
    total.value = res.data.total || 0
  } catch (error) {
    console.error('加载商品失败:', error)
  } finally {
    loading.value = false
  }
}

const handleSearch = () => {
  query.page = 1
  loadProducts()
}

const handleReset = () => {
  query.productName = ''
  query.status = null
  query.page = 1
  loadProducts()
}

// ==================== 新增 / 编辑 ====================
const dialogVisible = ref(false)
const dialogTitle = ref('')
const submitLoading = ref(false)
const editingId = ref<string | null>(null)
// 编辑回显时的版本号，提交时原样带回；不带的话服务端只能用请求内读到的值兜底，挡不住跨请求的并发覆盖
const editingVersion = ref<number | undefined>(undefined)
const formRef = ref<FormInstance>()

const form = reactive<ProductPayload>({
  productName: '',
  description: '',
  price: 0.01,
  stock: 0
})

const formRules: FormRules = {
  productName: [{ required: true, message: '请输入商品名称', trigger: 'blur' }],
  price: [{ required: true, message: '请输入售价', trigger: 'blur' }],
  stock: [{ required: true, message: '请输入初始库存', trigger: 'blur' }]
}

const resetForm = () => {
  Object.assign(form, { productName: '', description: '', price: 0.01, stock: 0 })
  formRef.value?.clearValidate()
}

const handleAdd = () => {
  editingId.value = null
  editingVersion.value = undefined
  dialogTitle.value = '新增商品'
  resetForm()
  dialogVisible.value = true
}

const handleEdit = (row: Product) => {
  editingId.value = row.id
  editingVersion.value = row.version
  dialogTitle.value = `编辑商品 #${row.id}`
  Object.assign(form, {
    productName: row.productName,
    description: row.description || '',
    price: Number(row.price),
    stock: row.stock
  })
  dialogVisible.value = true
}

const handleSubmit = async () => {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  submitLoading.value = true
  try {
    if (editingId.value) {
      await updateProduct(editingId.value, {
        productName: form.productName,
        description: form.description,
        price: Number(form.price),
        version: editingVersion.value
      })
      ElMessage.success('更新成功')
    } else {
      await createProduct({
        productName: form.productName,
        description: form.description,
        price: Number(form.price),
        stock: Number(form.stock)
      })
      ElMessage.success('创建成功')
    }
    dialogVisible.value = false
    loadProducts()
  } catch (error) {
    console.error('保存商品失败:', error)
  } finally {
    submitLoading.value = false
  }
}

// ==================== AI 润色 ====================
// 润色结果只在前端预览、可手改；写回 description 后仍走商品保存接口落库，AI 接口不碰商品数据
const polishDialogVisible = ref(false)
const polishLoading = ref(false)
const polishHint = ref('')
const polishResult = ref('')

const handlePolishOpen = () => {
  polishHint.value = ''
  polishResult.value = ''
  polishDialogVisible.value = true
}

const handlePolish = async () => {
  const original = form.description?.trim()
  if (!original) return
  polishLoading.value = true
  try {
    const res = await polishText({
      originalText: original,
      hint: polishHint.value.trim() || undefined
    })
    polishResult.value = res.data.polishedText
  } catch (error) {
    console.error('AI 润色失败:', error)
  } finally {
    polishLoading.value = false
  }
}

const handleUsePolishResult = () => {
  form.description = polishResult.value
  polishDialogVisible.value = false
  ElMessage.success('已写回商品描述，点「确定」保存后生效')
}

// ==================== 调库存 ====================
/** 库存调整走独立的「± 数量」入口，不和编辑表单混在一起：编辑里改库存等于覆盖，容易把并发扣减抹掉 */
const stockDialogVisible = ref(false)
const stockLoading = ref(false)
const stockTarget = ref<Product | null>(null)
const stockForm = reactive({ delta: 0, remark: '' })
const stockAfter = computed(() => (stockTarget.value?.stock ?? 0) + Number(stockForm.delta || 0))

const handleAdjustStock = (row: Product) => {
  stockTarget.value = row
  stockForm.delta = 0
  stockForm.remark = ''
  stockDialogVisible.value = true
}

const handleAdjustStockSubmit = async () => {
  if (!stockTarget.value) return
  stockLoading.value = true
  try {
    await adjustProductStock(stockTarget.value.id, Number(stockForm.delta), stockForm.remark || undefined)
    ElMessage.success('库存调整成功')
    stockDialogVisible.value = false
    loadProducts()
  } catch (error) {
    console.error('调整库存失败:', error)
  } finally {
    stockLoading.value = false
  }
}

// ==================== 上下架 / 删除 ====================
const handleToggleShelf = async (row: Product, onShelf: boolean) => {
  try {
    await ElMessageBox.confirm(
      onShelf
        ? `确定上架商品「${row.productName}」吗？`
        : `确定下架商品「${row.productName}」吗？若它正在参加秒杀活动，抢购会失败（请先结束或删除该活动）。`,
      '提示',
      { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' }
    )
    if (onShelf) {
      await putProductOnShelf(row.id)
    } else {
      await takeProductOffShelf(row.id)
    }
    ElMessage.success(`${onShelf ? '上架' : '下架'}成功`)
    loadProducts()
  } catch (error) {
    if (error !== 'cancel') console.error('切换商品上下架失败:', error)
  }
}

const handleDelete = async (row: Product) => {
  try {
    await ElMessageBox.confirm(
      `确定删除商品「${row.productName}」吗？删除后顾客买不到；若它有进行中的秒杀活动，抢购会失败（库存会自动回滚），建议先结束活动。`,
      '警告',
      { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' }
    )
    await deleteProduct(row.id)
    ElMessage.success('删除成功')
    loadProducts()
  } catch (error) {
    if (error !== 'cancel') console.error('删除商品失败:', error)
  }
}

onMounted(() => {
  loadProducts()
})
</script>

<style scoped lang="scss">
.product-list-container {
  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
  }

  .filter-form {
    margin-bottom: 8px;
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

  .desc-row {
    width: 100%;
    display: flex;
    align-items: flex-start;
    gap: 8px;

    .el-textarea {
      flex: 1;
    }

    .desc-polish-btn {
      flex-shrink: 0;
    }
  }

  .will-negative {
    color: var(--el-color-danger);
    font-weight: 600;
  }
}
</style>
