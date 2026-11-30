<template>
  <div class="merchant-management">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>商户管理</span>
          <el-button v-permission="'merchant:create'" type="primary" :icon="Plus" @click="handleAdd">
            开通商户
          </el-button>
        </div>
      </template>

      <el-form :inline="true" :model="query" class="search-form">
        <el-form-item label="店铺名">
          <el-input
            v-model="query.keyword"
            placeholder="按店铺名搜索"
            clearable
            style="width: 200px"
            @keyup.enter="handleQuery"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="query.status" placeholder="全部" clearable style="width: 120px">
            <el-option label="营业" :value="1" />
            <el-option label="停业" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleQuery">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="records" border stripe>
        <el-table-column prop="merchantName" label="店铺名" min-width="160" show-overflow-tooltip />
        <el-table-column prop="merchantCode" label="商户编码" width="140" />
        <el-table-column prop="contactName" label="联系人" width="120">
          <template #default="{ row }">{{ row.contactName || '-' }}</template>
        </el-table-column>
        <el-table-column prop="contactPhone" label="联系电话" width="140">
          <template #default="{ row }">{{ row.contactPhone || '-' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
              {{ row.status === 1 ? '营业' : '停业' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="开通时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="240" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'merchant:update'" type="primary" link :icon="Edit" @click="handleEdit(row)">
              编辑
            </el-button>
            <el-button
              v-permission="'merchant:update'"
              :type="row.status === 1 ? 'warning' : 'success'"
              link
              @click="handleToggleStatus(row)"
            >
              {{ row.status === 1 ? '停业' : '恢复营业' }}
            </el-button>
            <el-button
              v-permission="'merchant:delete'"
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
        v-model:current-page="query.pageNum"
        v-model:page-size="query.pageSize"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        class="pagination"
        @size-change="handleSizeChange"
        @current-change="load"
      />
    </el-card>

    <!-- 开通商户 -->
    <el-dialog v-model="createVisible" title="开通商户" width="680px" destroy-on-close>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="开通时会同时创建：默认部门、默认岗位、主账号登录身份，并分配「商户主账号」角色"
        description="主账号首次登录必须修改初始密码。"
        style="margin-bottom: 16px"
      />
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-width="110px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="店铺名" prop="merchantName">
              <el-input v-model="createForm.merchantName" placeholder="如：星辰数码旗舰店" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="商户编码" prop="merchantCode">
              <el-input v-model="createForm.merchantCode" placeholder="大写字母 / 数字 / 下划线" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="联系人" prop="contactName">
              <el-input v-model="createForm.contactName" placeholder="选填" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="联系电话" prop="contactPhone">
              <el-input v-model="createForm.contactPhone" placeholder="选填" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="店铺简介" prop="description">
          <el-input v-model="createForm.description" type="textarea" :rows="2" placeholder="选填" />
        </el-form-item>

        <el-divider content-position="left">主账号</el-divider>

        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="登录名" prop="ownerUsername">
              <el-input v-model="createForm.ownerUsername" placeholder="全局唯一的用户名" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="初始密码" prop="ownerPassword">
              <el-input v-model="createForm.ownerPassword" type="password" placeholder="8-64 位，至少两类字符" show-password />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="手机号" prop="ownerPhone">
              <el-input v-model="createForm.ownerPhone" placeholder="选填" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="邮箱" prop="ownerEmail">
              <el-input v-model="createForm.ownerEmail" placeholder="选填" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="开通后状态" prop="status">
          <el-radio-group v-model="createForm.status">
            <el-radio :value="1">营业</el-radio>
            <el-radio :value="0">停业（等资质审核）</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleCreateSubmit">确定开通</el-button>
      </template>
    </el-dialog>

    <!-- 编辑商户 -->
    <el-dialog v-model="editVisible" title="编辑商户" width="620px" destroy-on-close>
      <el-form ref="editFormRef" :model="editForm" :rules="editRules" label-width="110px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="店铺名" prop="merchantName">
              <el-input v-model="editForm.merchantName" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="商户编码" prop="merchantCode">
              <el-input v-model="editForm.merchantCode" placeholder="仅平台可改" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="联系人" prop="contactName">
              <el-input v-model="editForm.contactName" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="联系电话" prop="contactPhone">
              <el-input v-model="editForm.contactPhone" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="店铺简介" prop="description">
          <el-input v-model="editForm.description" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleEditSubmit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Edit, Delete } from '@element-plus/icons-vue'
import {
  getMerchantList,
  createMerchant,
  updateMerchant,
  changeMerchantStatus,
  deleteMerchant,
  type CreateMerchantPayload,
  type UpdateMerchantPayload
} from '@/api/merchant'
import type { Merchant } from '@/types'

const records = ref<Merchant[]>([])
const total = ref(0)
const loading = ref(false)
const submitting = ref(false)

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  status: null as number | null
})

const formatDateTime = (value?: string) => (value ? value.replace('T', ' ').slice(0, 19) : '-')

const load = async () => {
  loading.value = true
  try {
    const res = await getMerchantList({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      status: query.status
    })
    records.value = res.data.records
    total.value = res.data.total
  } catch (error) {
    console.error('加载商户列表失败:', error)
  } finally {
    loading.value = false
  }
}

const handleQuery = () => {
  query.pageNum = 1
  load()
}

const handleReset = () => {
  query.keyword = ''
  query.status = null
  handleQuery()
}

const handleSizeChange = (size: number) => {
  query.pageSize = size
  query.pageNum = 1
  load()
}

// ==================== 开通 ====================

const createVisible = ref(false)
const createFormRef = ref<FormInstance>()
const createForm = reactive<CreateMerchantPayload>({
  merchantName: '',
  merchantCode: '',
  contactName: '',
  contactPhone: '',
  description: '',
  status: 1,
  ownerUsername: '',
  ownerPassword: '',
  ownerPhone: '',
  ownerEmail: ''
})

/**
 * 密码规则与后端 {@code PasswordPolicy} 对齐：8-64 位，至少两类字符
 */
const passwordValidator = (_rule: unknown, value: string, callback: (error?: Error) => void) => {
  if (!value) return callback()
  if (/\s/.test(value)) return callback(new Error('密码不能包含空白字符'))
  const kinds = [/[A-Z]/, /[a-z]/, /\d/, /[^A-Za-z0-9]/].filter((re) => re.test(value)).length
  if (kinds < 2) return callback(new Error('密码必须包含大写字母、小写字母、数字、符号中的至少两类'))
  callback()
}

const createRules: FormRules = {
  merchantName: [{ required: true, message: '请输入店铺名', trigger: 'blur' }],
  merchantCode: [
    { required: true, message: '请输入商户编码', trigger: 'blur' },
    { pattern: /^[A-Z0-9_]+$/, message: '只允许大写字母、数字和下划线', trigger: 'blur' }
  ],
  ownerUsername: [{ required: true, message: '请输入主账号登录名', trigger: 'blur' }],
  ownerPassword: [
    { required: true, message: '请输入主账号初始密码', trigger: 'blur' },
    { min: 8, max: 64, message: '密码长度必须在 8-64 位之间', trigger: 'blur' },
    { validator: passwordValidator, trigger: 'blur' }
  ]
}

const handleAdd = () => {
  createVisible.value = true
  Object.assign(createForm, {
    merchantName: '',
    merchantCode: '',
    contactName: '',
    contactPhone: '',
    description: '',
    status: 1,
    ownerUsername: '',
    ownerPassword: '',
    ownerPhone: '',
    ownerEmail: ''
  })
}

const handleCreateSubmit = async () => {
  const valid = await createFormRef.value?.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  try {
    // 空串转 undefined：避免把 "" 写进联系人 / 手机号 / 邮箱这些可空列
    const payload: CreateMerchantPayload = {
      merchantName: createForm.merchantName.trim(),
      merchantCode: createForm.merchantCode.trim(),
      contactName: createForm.contactName?.trim() || undefined,
      contactPhone: createForm.contactPhone?.trim() || undefined,
      description: createForm.description?.trim() || undefined,
      status: createForm.status,
      ownerUsername: createForm.ownerUsername.trim(),
      ownerPassword: createForm.ownerPassword,
      ownerPhone: createForm.ownerPhone?.trim() || undefined,
      ownerEmail: createForm.ownerEmail?.trim() || undefined
    }
    const res = await createMerchant(payload)
    ElMessage.success(`商户开通成功（商户ID：${res.data?.merchantId ?? '-'}），请把登录名与初始密码告知主账号`)
    createVisible.value = false
    load()
  } catch (error) {
    console.error('开通商户失败:', error)
  } finally {
    submitting.value = false
  }
}

// ==================== 编辑 ====================

const editVisible = ref(false)
const editFormRef = ref<FormInstance>()
const editForm = reactive<UpdateMerchantPayload>({
  id: '',
  merchantName: '',
  merchantCode: '',
  contactName: '',
  contactPhone: '',
  description: ''
})

const editRules: FormRules = {
  merchantName: [{ required: true, message: '请输入店铺名', trigger: 'blur' }]
}

const handleEdit = (row: Merchant) => {
  editVisible.value = true
  Object.assign(editForm, {
    id: row.id,
    merchantName: row.merchantName,
    merchantCode: row.merchantCode,
    contactName: row.contactName ?? '',
    contactPhone: row.contactPhone ?? '',
    description: row.description ?? ''
  })
}

const handleEditSubmit = async () => {
  const valid = await editFormRef.value?.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  try {
    await updateMerchant({ ...editForm })
    ElMessage.success('保存成功')
    editVisible.value = false
    load()
  } catch (error) {
    console.error('保存商户失败:', error)
  } finally {
    submitting.value = false
  }
}

// ==================== 状态 / 删除 ====================

const handleToggleStatus = async (row: Merchant) => {
  const next = row.status === 1 ? 0 : 1
  await ElMessageBox.confirm(
    next === 0 ? `确认让「${row.merchantName}」停业？停业后该商户员工无法正常使用后台。` : `确认恢复「${row.merchantName}」营业？`,
    next === 0 ? '停业' : '恢复营业',
    { type: 'warning' }
  )
  await changeMerchantStatus(row.id, next)
  ElMessage.success('状态已更新')
  load()
}

const handleDelete = async (row: Merchant) => {
  await ElMessageBox.confirm(
    `确认删除商户「${row.merchantName}」？名下员工、商品、订单数据不会级联删除。`,
    '删除商户',
    { type: 'warning' }
  )
  await deleteMerchant(row.id)
  ElMessage.success('已删除')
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
