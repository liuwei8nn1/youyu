<template>
  <div class="post-container">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>岗位管理</span>
          <el-button v-permission="'post:create'" type="primary" :icon="Plus" @click="handleAdd">
            新增岗位
          </el-button>
        </div>
      </template>

      <el-form :inline="true" :model="query" class="search-form">
        <el-form-item label="关键词">
          <el-input
            v-model="query.keyword"
            placeholder="岗位编码/名称"
            clearable
            style="width: 200px"
            @keyup.enter="handleQuery"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="query.status" placeholder="请选择" clearable style="width: 120px">
            <el-option
              v-for="item in statusOptions"
              :key="item.value"
              :label="item.label"
              :value="Number(item.value)"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="canViewMerchants" label="所属商户">
          <el-select v-model="query.merchantScope" placeholder="全部" clearable style="width: 180px">
            <el-option label="平台岗位" value="platform" />
            <el-option
              v-for="merchant in merchantOptions"
              :key="merchant.id"
              :label="merchant.merchantName"
              :value="merchant.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleQuery">查询</el-button>
          <el-button @click="handleResetQuery">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="posts" border stripe>
        <el-table-column prop="postCode" label="岗位编码" width="160" />
        <el-table-column prop="postName" label="岗位名称" min-width="160" />
        <el-table-column v-if="canViewMerchants" label="所属商户" min-width="160">
          <template #default="{ row }">
            <el-tag v-if="!row.merchantId" type="info" size="small">平台</el-tag>
            <span v-else>{{ row.merchantName || `商户#${row.merchantId}` }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="200" show-overflow-tooltip />
        <el-table-column prop="sortOrder" label="排序" width="90" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'">{{ row.status === 1 ? '启用' : '禁用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'post:update'" type="primary" link :icon="Edit" @click="handleEdit(row)">
              编辑
            </el-button>
            <el-button v-permission="'post:delete'" type="danger" link :icon="Delete" @click="handleDelete(row)">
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
        @size-change="loadPosts"
        @current-change="loadPosts"
      />
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="560px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="90px">
        <el-form-item v-if="canViewMerchants" label="所属商户">
          <span>平台岗位</span>
        </el-form-item>
        <el-form-item label="岗位编码" prop="postCode">
          <el-input v-model="form.postCode" placeholder="字母、数字、下划线，创建后不可修改" :disabled="isEdit" />
        </el-form-item>
        <el-form-item label="岗位名称" prop="postName">
          <el-input v-model="form.postName" placeholder="请输入岗位名称" />
        </el-form-item>
        <el-form-item label="排序" prop="sortOrder">
          <el-input-number v-model="form.sortOrder" :min="0" :max="999" />
        </el-form-item>
        <el-form-item v-if="isEdit" label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio v-for="item in statusOptions" :key="item.value" :value="Number(item.value)">
              {{ item.label }}
            </el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input v-model="form.remark" type="textarea" :rows="3" placeholder="请输入备注" />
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
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Edit, Delete } from '@element-plus/icons-vue'
import { getPostList, createPost, updatePost, deletePost } from '@/api/post'
import { getMerchantOptions, type MerchantOption } from '@/api/merchant'
import { useEnumOptions } from '@/composables/useEnumOptions'
import { useUserStore } from '@/stores/user'
import type { Post } from '@/types'

const { options: statusOptions } = useEnumOptions('enableStatus', 'user')

const userStore = useUserStore()
/** 商户管理是平台专属能力，用它区分平台视角与商户视角 */
const canViewMerchants = computed(() => userStore.hasPermission('merchant:view'))
const merchantOptions = ref<MerchantOption[]>([])

const posts = ref<Post[]>([])
const total = ref(0)
const loading = ref(false)

const query = reactive({
  page: 1,
  pageSize: 10,
  keyword: '',
  status: null as number | null,
  /** '' 全部 | 'platform' 平台岗位 | 具体商户ID */
  merchantScope: '' as '' | 'platform' | string
})

const loadPosts = async () => {
  loading.value = true
  try {
    const merchantScope = query.merchantScope
    const res = await getPostList({
      page: query.page,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      status: query.status,
      platformOnly: merchantScope === 'platform' ? true : undefined,
      merchantId: merchantScope && merchantScope !== 'platform' ? Number(merchantScope) : undefined
    })
    posts.value = res.data.records
    total.value = res.data.total
  } catch (error) {
    console.error('加载岗位列表失败:', error)
  } finally {
    loading.value = false
  }
}

const handleQuery = () => {
  query.page = 1
  loadPosts()
}

const handleResetQuery = () => {
  query.keyword = ''
  query.status = null
  query.merchantScope = ''
  handleQuery()
}

const dialogVisible = ref(false)
const dialogTitle = ref('')
const submitLoading = ref(false)
const isEdit = ref(false)
const currentEditId = ref<number | null>(null)
const formRef = ref<FormInstance>()

const createEmptyForm = () => ({
  postCode: '',
  postName: '',
  sortOrder: 0,
  status: 1,
  remark: ''
})

const form = reactive(createEmptyForm())

const formRules: FormRules = {
  postCode: [
    { required: true, message: '请输入岗位编码', trigger: 'blur' },
    { pattern: /^[A-Za-z0-9_]+$/, message: '只允许字母、数字和下划线', trigger: 'blur' }
  ],
  postName: [{ required: true, message: '请输入岗位名称', trigger: 'blur' }]
}

const resetForm = () => {
  Object.assign(form, createEmptyForm())
  formRef.value?.clearValidate()
}

const handleAdd = () => {
  isEdit.value = false
  currentEditId.value = null
  dialogTitle.value = '新增岗位'
  resetForm()
  dialogVisible.value = true
}

const handleEdit = (row: Post) => {
  isEdit.value = true
  currentEditId.value = row.id
  dialogTitle.value = '编辑岗位'
  Object.assign(form, {
    postCode: row.postCode,
    postName: row.postName,
    sortOrder: row.sortOrder ?? 0,
    status: row.status,
    remark: row.remark || ''
  })
  dialogVisible.value = true
}

const handleSubmit = async () => {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  submitLoading.value = true
  try {
    if (isEdit.value && currentEditId.value) {
      await updatePost({
        id: currentEditId.value,
        postName: form.postName,
        sortOrder: form.sortOrder,
        status: form.status,
        remark: form.remark
      })
      ElMessage.success('更新成功')
    } else {
      await createPost({
        postCode: form.postCode,
        postName: form.postName,
        sortOrder: form.sortOrder,
        remark: form.remark
      })
      ElMessage.success('创建成功')
    }
    dialogVisible.value = false
    loadPosts()
  } catch (error) {
    console.error('保存岗位失败:', error)
  } finally {
    submitLoading.value = false
  }
}

const handleDelete = async (row: Post) => {
  try {
    await ElMessageBox.confirm(
      `确定要删除岗位"${row.postName}"吗？已被员工引用的岗位无法删除。`,
      '警告',
      { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' }
    )
    await deletePost(row.id)
    ElMessage.success('删除成功')
    loadPosts()
  } catch (error) {
    if (error !== 'cancel') console.error('删除岗位失败:', error)
  }
}

const loadMerchantOptions = async () => {
  if (!canViewMerchants.value) return
  try {
    const res = await getMerchantOptions()
    merchantOptions.value = res.data.records || []
  } catch (error) {
    console.error('加载商户下拉失败:', error)
  }
}

onMounted(() => {
  loadMerchantOptions()
  loadPosts()
})
</script>

<style scoped lang="scss">
.post-container {
  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
  }

  .search-form {
    margin-bottom: 16px;
  }
}
</style>
