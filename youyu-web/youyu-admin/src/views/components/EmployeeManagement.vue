<template>
  <div class="employee-management">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>{{ title }}</span>
          <el-button v-permission="'employee:create'" type="primary" :icon="Plus" @click="handleAdd">
            新增
          </el-button>
        </div>
      </template>

      <!-- 搜索栏 -->
      <el-form :inline="true" :model="query" class="search-form">
        <el-form-item label="关键词">
          <el-input
            v-model="query.keyword"
            placeholder="用户名/手机/邮箱"
            clearable
            style="width: 200px"
            @keyup.enter="handleQuery"
          />
        </el-form-item>
        <el-form-item label="部门">
          <el-tree-select
            v-model="query.deptId"
            :data="deptTree"
            node-key="id"
            :props="{ label: 'deptName', children: 'children' }"
            placeholder="请选择部门"
            clearable
            check-strictly
            style="width: 180px"
          />
        </el-form-item>
        <el-form-item label="岗位">
          <el-select v-model="query.postId" placeholder="请选择岗位" clearable style="width: 160px">
            <el-option v-for="post in posts" :key="post.id" :label="post.postName" :value="post.id" />
          </el-select>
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
        <el-form-item>
          <el-button type="primary" @click="handleQuery">查询</el-button>
          <el-button @click="handleResetQuery">重置</el-button>
        </el-form-item>
      </el-form>

      <!-- 列表 -->
      <el-table v-loading="loading" :data="employees" border stripe>
        <el-table-column prop="username" label="用户名" min-width="140">
          <template #default="{ row }">
            <span>{{ row.username }}</span>
            <el-tag v-if="row.owner" type="warning" size="small" style="margin-left: 6px">主账号</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="phone" label="手机号" width="130" />
        <el-table-column prop="email" label="邮箱" min-width="180" show-overflow-tooltip />
        <el-table-column label="部门" min-width="140">
          <template #default="{ row }">{{ deptNameMap.get(row.deptId) || '-' }}</template>
        </el-table-column>
        <el-table-column label="岗位" min-width="120">
          <template #default="{ row }">{{ postNameMap.get(row.postId) || '-' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'">{{ row.status === 1 ? '启用' : '禁用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="入职时间" width="160">
          <template #default="{ row }">{{ formatDateTime(row.hireDate) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="300" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'employee:update'" type="primary" link :icon="Edit" @click="handleEdit(row)">
              编辑
            </el-button>
            <el-button v-permission="'employee:update'" type="primary" link :icon="Key" @click="handleResetPassword(row)">
              重置密码
            </el-button>
            <el-button
              v-permission="'employee:update'"
              :type="row.status === 1 ? 'warning' : 'success'"
              link
              @click="handleToggleStatus(row)"
            >
              {{ row.status === 1 ? '禁用' : '启用' }}
            </el-button>
            <el-button
              v-permission="'employee:delete'"
              type="danger"
              link
              :icon="Delete"
              :disabled="row.owner"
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
        @size-change="loadEmployees"
        @current-change="loadEmployees"
      />
    </el-card>

    <!-- 新增 / 编辑 -->
    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="720px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="90px">
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="用户名" prop="username">
              <el-input v-model="form.username" placeholder="登录名，创建后不可修改" :disabled="isEdit" />
            </el-form-item>
          </el-col>
          <el-col v-if="!isEdit" :span="12">
            <el-form-item label="初始密码" prop="password">
              <el-input v-model="form.password" type="password" placeholder="至少 6 位" show-password />
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="手机号" prop="phone">
              <el-input v-model="form.phone" placeholder="请输入手机号" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="邮箱" prop="email">
              <el-input v-model="form.email" placeholder="请输入邮箱" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="部门" prop="deptId">
              <el-tree-select
                v-model="form.deptId"
                :data="deptTree"
                node-key="id"
                :props="{ label: 'deptName', children: 'children' }"
                placeholder="请选择部门"
                clearable
                check-strictly
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="岗位" prop="postId">
              <el-select v-model="form.postId" placeholder="请选择岗位" clearable style="width: 100%">
                <el-option v-for="post in posts" :key="post.id" :label="post.postName" :value="post.id" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>

        <el-form-item v-if="canAssignRole" label="角色" prop="roleIds">
          <el-select
            v-model="form.roleIds"
            multiple
            placeholder="请选择角色"
            style="width: 100%"
            :disabled="!canEditRoles"
          >
            <el-option v-for="role in roles" :key="role.id" :label="role.roleName" :value="role.id" />
          </el-select>
          <div v-if="!canEditRoles" class="form-tip">商户主账号的角色不可修改</div>
        </el-form-item>

        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio v-for="item in statusOptions" :key="item.value" :value="Number(item.value)">
              {{ item.label }}
            </el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">确定</el-button>
      </template>
    </el-dialog>

    <!-- 重置密码 -->
    <el-dialog v-model="passwordVisible" title="重置密码" width="420px" destroy-on-close>
      <el-form ref="passwordFormRef" :model="passwordForm" :rules="passwordRules" label-width="90px">
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="passwordForm.newPassword" type="password" placeholder="至少 6 位" show-password />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="passwordVisible = false">取消</el-button>
        <el-button type="primary" :loading="passwordLoading" @click="handleSubmitPassword">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Edit, Delete, Key } from '@element-plus/icons-vue'
import {
  getEmployeeList,
  getEmployeeRoles,
  createEmployee,
  updateEmployee,
  updateEmployeeStatus,
  resetEmployeePassword,
  deleteEmployee,
  replaceEmployeeRoles
} from '@/api/employee'
import { getDeptTree } from '@/api/dept'
import { getAllPosts } from '@/api/post'
import { getAssignableRoles } from '@/api/role'
import { useEnumOptions } from '@/composables/useEnumOptions'
import { useUserStore } from '@/stores/user'
import type { Department, Employee, Post, Role } from '@/types'

const props = defineProps<{ title: string }>()

const userStore = useUserStore()
const canAssignRole = computed(() => userStore.hasPermission('employee:assign_role'))

const { options: statusOptions } = useEnumOptions('enableStatus', 'user')

const employees = ref<Employee[]>([])
const deptTree = ref<Department[]>([])
const posts = ref<Post[]>([])
const roles = ref<Role[]>([])
const total = ref(0)
const loading = ref(false)

const query = reactive({
  page: 1,
  pageSize: 10,
  keyword: '',
  deptId: null as number | null,
  postId: null as number | null,
  status: null as number | null
})

const deptNameMap = computed(() => {
  const map = new Map<number, string>()
  const walk = (nodes: Department[]) => {
    nodes.forEach((node) => {
      map.set(node.id, node.deptName)
      if (node.children?.length) walk(node.children)
    })
  }
  walk(deptTree.value)
  return map
})

const postNameMap = computed(() => new Map(posts.value.map((post) => [post.id, post.postName])))

const formatDateTime = (value?: string) => (value ? value.replace('T', ' ').slice(0, 19) : '-')

const loadEmployees = async () => {
  loading.value = true
  try {
    const res = await getEmployeeList({
      page: query.page,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      deptId: query.deptId,
      postId: query.postId,
      status: query.status
    })
    employees.value = res.data.records
    total.value = res.data.total
  } catch (error) {
    console.error('加载员工列表失败:', error)
  } finally {
    loading.value = false
  }
}

const loadOptions = async () => {
  const [deptRes, postRes] = await Promise.all([getDeptTree(), getAllPosts()])
  deptTree.value = deptRes.data
  posts.value = postRes.data
  if (canAssignRole.value) {
    roles.value = (await getAssignableRoles()).data
  }
}

const handleQuery = () => {
  query.page = 1
  loadEmployees()
}

const handleResetQuery = () => {
  query.keyword = ''
  query.deptId = null
  query.postId = null
  query.status = null
  handleQuery()
}

// ==================== 新增 / 编辑 ====================

const dialogVisible = ref(false)
const dialogTitle = ref('')
const submitLoading = ref(false)
const isEdit = ref(false)
/** 当前编辑行（新增时为 null） */
const currentRow = ref<Employee | null>(null)
const formRef = ref<FormInstance>()

/** 主账号角色由注册流程决定，后端也会拒绝，这里同步禁用下拉 */
const canEditRoles = computed(() => !isEdit.value || !currentRow.value?.owner)

const createEmptyForm = () => ({
  username: '',
  password: '',
  phone: '',
  email: '',
  deptId: null as number | null,
  postId: null as number | null,
  status: 1,
  roleIds: [] as number[]
})

const form = reactive(createEmptyForm())

const formRules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入初始密码', trigger: 'blur' }],
  phone: [{ pattern: /^1[3-9]\d{9}$/, message: '手机号格式错误', trigger: 'blur' }],
  email: [{ type: 'email', message: '邮箱格式错误', trigger: 'blur' }]
}

const resetForm = () => {
  Object.assign(form, createEmptyForm())
  formRef.value?.clearValidate()
}

const handleAdd = () => {
  isEdit.value = false
  currentRow.value = null
  dialogTitle.value = `新增${props.title.replace('管理', '')}`
  resetForm()
  dialogVisible.value = true
}

const handleEdit = async (row: Employee) => {
  isEdit.value = true
  currentRow.value = row
  dialogTitle.value = '编辑'
  Object.assign(form, {
    ...createEmptyForm(),
    username: row.username,
    phone: row.phone || '',
    email: row.email || '',
    deptId: row.deptId ?? null,
    postId: row.postId ?? null,
    status: row.status
  })
  dialogVisible.value = true

  if (canAssignRole.value) {
    try {
      const res = await getEmployeeRoles(row.id)
      form.roleIds = res.data || []
    } catch (error) {
      console.error('加载员工角色失败:', error)
    }
  }
}

const handleSubmit = async () => {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  submitLoading.value = true
  try {
    if (isEdit.value && currentRow.value) {
      await updateEmployee({
        id: currentRow.value.id,
        phone: form.phone,
        email: form.email,
        deptId: form.deptId,
        postId: form.postId,
        status: form.status
      })
      if (canAssignRole.value && canEditRoles.value) {
        await replaceEmployeeRoles(currentRow.value.id, form.roleIds)
      }
      ElMessage.success('更新成功')
    } else {
      await createEmployee({
        username: form.username,
        password: form.password,
        phone: form.phone || undefined,
        email: form.email || undefined,
        deptId: form.deptId,
        postId: form.postId,
        status: form.status,
        roleIds: canAssignRole.value ? form.roleIds : undefined
      })
      ElMessage.success('创建成功')
    }
    dialogVisible.value = false
    loadEmployees()
  } catch (error) {
    console.error('保存员工失败:', error)
  } finally {
    submitLoading.value = false
  }
}

// ==================== 状态 / 密码 / 删除 ====================

const handleToggleStatus = async (row: Employee) => {
  const nextStatus = row.status === 1 ? 0 : 1
  const action = nextStatus === 1 ? '启用' : '禁用'
  try {
    await ElMessageBox.confirm(`确定要${action}员工"${row.username}"吗？`, '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await updateEmployeeStatus(row.id, nextStatus)
    ElMessage.success(`${action}成功`)
    loadEmployees()
  } catch (error) {
    if (error !== 'cancel') console.error(`${action}失败:`, error)
  }
}

const passwordVisible = ref(false)
const passwordLoading = ref(false)
const passwordFormRef = ref<FormInstance>()
const passwordForm = reactive({ employeeId: 0, newPassword: '' })
const passwordRules: FormRules = {
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, message: '密码长度不能少于 6 位', trigger: 'blur' }
  ]
}

const handleResetPassword = (row: Employee) => {
  passwordForm.employeeId = row.id
  passwordForm.newPassword = ''
  passwordVisible.value = true
  passwordFormRef.value?.clearValidate()
}

const handleSubmitPassword = async () => {
  const valid = await passwordFormRef.value?.validate().catch(() => false)
  if (!valid) return

  passwordLoading.value = true
  try {
    await resetEmployeePassword(passwordForm.employeeId, passwordForm.newPassword)
    ElMessage.success('密码已重置，旧登录状态已失效')
    passwordVisible.value = false
  } catch (error) {
    console.error('重置密码失败:', error)
  } finally {
    passwordLoading.value = false
  }
}

const handleDelete = async (row: Employee) => {
  try {
    await ElMessageBox.confirm(
      `确定要删除员工"${row.username}"吗？账号将同时失效，且不可恢复。`,
      '警告',
      { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' }
    )
    // 先禁用再删除：中间任何一步失败都中断，避免留下可登录的孤儿账号
    await updateEmployeeStatus(row.id, 0)
    await deleteEmployee(row.id)
    ElMessage.success('删除成功')
    loadEmployees()
  } catch (error) {
    if (error !== 'cancel') console.error('删除员工失败:', error)
  }
}

onMounted(() => {
  loadEmployees()
  loadOptions()
})
</script>

<style scoped lang="scss">
.employee-management {
  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
  }

  .search-form {
    margin-bottom: 16px;
  }

  .form-tip {
    font-size: 12px;
    color: var(--el-text-color-secondary);
  }
}
</style>
