<template>
  <div class="role-container">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>角色管理</span>
          <el-button v-permission="'role:create'" type="primary" :icon="Plus" @click="handleAdd">
            新增角色
          </el-button>
        </div>
      </template>

      <el-table v-loading="loading" :data="roles" border stripe>
        <el-table-column prop="roleCode" label="角色编码" width="180" />
        <el-table-column prop="roleName" label="角色名称" width="160" />
        <el-table-column label="类型" width="110">
          <template #default="{ row }">
            <el-tag v-if="row.builtin === 1" type="warning">系统内置</el-tag>
            <el-tag v-else type="info">自定义</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="用户类型" width="110">
          <template #default="{ row }">{{ userTypeLabel(row.userType) }}</template>
        </el-table-column>
        <el-table-column prop="description" label="描述" min-width="200" show-overflow-tooltip />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'">{{ row.status === 1 ? '启用' : '禁用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="sortOrder" label="排序" width="80" />
        <el-table-column label="操作" width="300" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'role:update'" type="primary" link :icon="Edit" @click="handleEdit(row)">
              编辑
            </el-button>
            <el-button
              v-permission="'role:assign_menu'"
              type="primary"
              link
              :icon="Key"
              :disabled="row.builtin === 1"
              @click="handleAssignMenus(row)"
            >
              分配菜单
            </el-button>
            <el-button
              v-permission="'role:delete'"
              type="danger"
              link
              :icon="Delete"
              :disabled="row.builtin === 1"
              @click="handleDelete(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 新增 / 编辑 -->
    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="520px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="100px">
        <el-form-item label="角色编码" prop="roleCode">
          <el-input v-model="form.roleCode" placeholder="创建后不可修改" :disabled="isEdit" />
        </el-form-item>
        <el-form-item label="角色名称" prop="roleName">
          <el-input v-model="form.roleName" placeholder="请输入角色名称" />
        </el-form-item>
        <el-form-item label="用户类型" prop="userType">
          <el-select
            v-model="form.userType"
            placeholder="请选择用户类型"
            style="width: 100%"
            :disabled="isEdit || !isPlatformStaff"
          >
            <el-option
              v-for="item in userTypeOptions"
              :key="item.value"
              :label="item.label"
              :value="Number(item.value)"
            />
          </el-select>
          <div v-if="isEdit" class="form-hint">用户类型创建后不可修改</div>
          <div v-else-if="!isPlatformStaff" class="form-hint">商户只能创建员工角色</div>
        </el-form-item>
        <el-form-item label="描述" prop="description">
          <el-input v-model="form.description" type="textarea" :rows="3" placeholder="请输入描述" />
        </el-form-item>
        <el-form-item label="排序" prop="sortOrder">
          <el-input-number v-model="form.sortOrder" :min="0" :max="999" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">确定</el-button>
      </template>
    </el-dialog>

    <!-- 分配菜单 -->
    <el-dialog v-model="menuDialogVisible" title="分配菜单" width="560px" destroy-on-close>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="父子菜单独立勾选：勾选父节点不会自动勾选子节点，请按实际权限勾选。"
        description="节点后的标签是「归属」：仅平台 = 平台专属，商户角色勾不到；平台与商户 = 也能授给商户。"
        style="margin-bottom: 12px"
      />
      <el-tree
        ref="menuTreeRef"
        :data="menuTree"
        :props="{ label: 'name', children: 'children' }"
        node-key="id"
        show-checkbox
        check-strictly
        default-expand-all
        empty-text="暂无菜单"
      >
        <template #default="{ data }">
          <span class="menu-node">
            <span>{{ data.name }}</span>
            <el-tag v-if="data.type !== 3" size="small" effect="plain" :type="data.scope === 1 ? 'warning' : 'success'">
              {{ data.scope === 1 ? '仅平台' : '平台与商户' }}
            </el-tag>
          </span>
        </template>
      </el-tree>
      <template #footer>
        <el-button @click="menuDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="menuSubmitLoading" @click="handleMenuSubmit">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.menu-node {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
</style>

<script setup lang="ts">
import { ref, reactive, computed, onMounted, nextTick } from 'vue'
import { ElMessage, ElMessageBox, ElTree, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Edit, Delete, Key } from '@element-plus/icons-vue'
import { getRoleList, createRole, updateRole, deleteRole, getRoleMenus, getAssignableMenus, assignRoleMenus } from '@/api/role'
import { useEnumOptions } from '@/composables/useEnumOptions'
import { useUserStore } from '@/stores/user'
import { buildTree, collectTreeIds } from '@/utils/tree'
import type { MenuItem, Role } from '@/types'

const { options: userTypeOptions } = useEnumOptions('userType')

const userStore = useUserStore()
/**
 * 平台视角 = 平台员工（`merchantId === '0'`），登录响应里直接带。
 * 不要用「有没有 menu:view」之类的权限码反推：权限码按角色授予，平台角色也可能没配菜单管理。
 */
const isPlatformStaff = computed(() => userStore.userInfo?.merchantId === '0')

const roles = ref<Role[]>([])
const loading = ref(false)

const userTypeLabel = (userType?: number) =>
  userTypeOptions.value.find((item) => Number(item.value) === userType)?.label || '-'

const loadRoles = async () => {
  loading.value = true
  try {
    const res = await getRoleList()
    roles.value = res.data || []
  } catch (error) {
    console.error('加载角色列表失败:', error)
  } finally {
    loading.value = false
  }
}

const dialogVisible = ref(false)
const dialogTitle = ref('')
const submitLoading = ref(false)
const isEdit = ref(false)
const currentEditId = ref<number | null>(null)
const formRef = ref<FormInstance>()

const createEmptyForm = () => ({
  roleCode: '',
  roleName: '',
  description: '',
  userType: 2,
  sortOrder: 0
})

const form = reactive(createEmptyForm())

const formRules: FormRules = {
  roleCode: [{ required: true, message: '请输入角色编码', trigger: 'blur' }],
  roleName: [{ required: true, message: '请输入角色名称', trigger: 'blur' }],
  userType: [{ required: true, message: '请选择用户类型', trigger: 'change' }]
}

const resetForm = () => {
  Object.assign(form, createEmptyForm())
  formRef.value?.clearValidate()
}

const handleAdd = () => {
  isEdit.value = false
  currentEditId.value = null
  dialogTitle.value = '新增角色'
  resetForm()
  dialogVisible.value = true
}

const handleEdit = (row: Role) => {
  isEdit.value = true
  currentEditId.value = row.id
  dialogTitle.value = '编辑角色'
  Object.assign(form, {
    roleCode: row.roleCode,
    roleName: row.roleName,
    description: row.description || '',
    userType: row.userType,
    sortOrder: row.sortOrder ?? 0
  })
  dialogVisible.value = true
}

const handleSubmit = async () => {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  submitLoading.value = true
  try {
    if (isEdit.value && currentEditId.value) {
      // 编码与归属创建后不可改，后端更新接口也不接收
      await updateRole(currentEditId.value, {
        roleName: form.roleName,
        description: form.description,
        userType: form.userType,
        sortOrder: form.sortOrder
      })
      ElMessage.success('更新成功')
    } else {
      await createRole({
        roleCode: form.roleCode,
        roleName: form.roleName,
        description: form.description,
        userType: form.userType,
        sortOrder: form.sortOrder
      })
      ElMessage.success('创建成功')
    }
    dialogVisible.value = false
    loadRoles()
  } catch (error) {
    console.error('保存角色失败:', error)
  } finally {
    submitLoading.value = false
  }
}

const handleDelete = async (row: Role) => {
  try {
    await ElMessageBox.confirm(`确定要删除角色"${row.roleName}"吗？`, '警告', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await deleteRole(row.id)
    ElMessage.success('删除成功')
    loadRoles()
  } catch (error) {
    if (error !== 'cancel') console.error('删除角色失败:', error)
  }
}

// ==================== 分配菜单 ====================

const menuDialogVisible = ref(false)
const menuSubmitLoading = ref(false)
const menuTree = ref<MenuItem[]>([])
const menuTreeRef = ref<InstanceType<typeof ElTree>>()
const currentRoleId = ref<number | null>(null)
// 打开弹窗那一刻的角色版本号：分配菜单是整份替换，提交时带回去做乐观锁
const currentRoleVersion = ref<number | undefined>(undefined)

const handleAssignMenus = async (row: Role) => {
  if (row.builtin === 1) {
    ElMessage.warning('系统内置角色的菜单权限不可修改')
    return
  }
  currentRoleId.value = row.id
  currentRoleVersion.value = row.version
  menuDialogVisible.value = true
  try {
    const [allRes, roleMenuRes] = await Promise.all([getAssignableMenus(), getRoleMenus(row.id)])
    // 两重过滤：用户类型对齐（避免把 C 端菜单给员工角色），作用域对齐
    // （平台角色可授 仅平台/平台与商户，商户角色只能授 平台与商户）
    const allowedScopes = (row.merchantId ?? 0) === 0 ? [1, 2] : [2]
    const matched = (allRes.data || []).filter(
      (menu) =>
        menu.targetUserType === row.userType &&
        (menu.scope == null || allowedScopes.includes(menu.scope))
    )
    menuTree.value = buildTree(matched)
    await nextTick()
    menuTreeRef.value?.setCheckedKeys(collectTreeIds(roleMenuRes.data || []), false)
  } catch (error) {
    console.error('加载角色菜单失败:', error)
  }
}

const handleMenuSubmit = async () => {
  if (!currentRoleId.value) return

  menuSubmitLoading.value = true
  try {
    const checkedKeys = (menuTreeRef.value?.getCheckedKeys() ?? []) as number[]
    await assignRoleMenus(currentRoleId.value, checkedKeys, currentRoleVersion.value)
    ElMessage.success('分配成功')
    menuDialogVisible.value = false
  } catch (error) {
    console.error('分配菜单失败:', error)
  } finally {
    menuSubmitLoading.value = false
  }
}

onMounted(loadRoles)
</script>

<style scoped lang="scss">
.role-container {
  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
  }

  .form-hint {
    margin-top: 4px;
    font-size: 12px;
    line-height: 1.4;
    color: var(--el-text-color-secondary);
  }
}
</style>
