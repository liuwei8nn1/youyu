<template>
  <div class="merchant-product-container">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>商户商品</span>
          <span class="header-hint">总台视角：只读查看入驻商户的商品，不影响平台自营的边界</span>
        </div>
      </template>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        class="tip"
        title="这里是「看别家」的入口：数据边界由所选商户决定。要维护平台自营的商品，请到「商品中心 → 商品管理」。"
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
          <el-button type="primary" :icon="Search" :disabled="!merchantId" @click="handleSearch">
            查询
          </el-button>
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
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { Search, Refresh } from '@element-plus/icons-vue'
import { getPlatformProductList, type ProductQuery } from '@/api/product'
import { getMerchantOptions, type MerchantOption } from '@/api/merchant'
import type { Product } from '@/types'

const merchantOptions = ref<MerchantOption[]>([])
const merchantId = ref<string>('')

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

const loadMerchantOptions = async () => {
  try {
    const res = await getMerchantOptions()
    merchantOptions.value = res.data.list || []
  } catch (error) {
    console.error('加载商户下拉失败:', error)
  }
}

const loadProducts = async () => {
  if (!merchantId.value) {
    products.value = []
    total.value = 0
    return
  }
  loading.value = true
  try {
    const res = await getPlatformProductList(merchantId.value, query)
    products.value = res.data.list || []
    total.value = res.data.total || 0
  } catch (error) {
    console.error('加载商户商品失败:', error)
  } finally {
    loading.value = false
  }
}

const handleMerchantChange = () => {
  query.page = 1
  loadProducts()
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

onMounted(() => {
  loadMerchantOptions()
})
</script>

<style scoped lang="scss">
.merchant-product-container {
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
