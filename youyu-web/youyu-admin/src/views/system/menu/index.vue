<template>
  <div class="menu-container">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>菜单管理</span>
          <el-button v-permission="'menu:create'" type="primary" :icon="Plus" @click="handleAdd()">
            新增菜单
          </el-button>
        </div>
      </template>

      <el-table
        v-loading="loading"
        :data="menuTree"
        row-key="id"
        :tree-props="{ children: 'children' }"
        default-expand-all
        border
      >
        <el-table-column prop="name" label="菜单名称" min-width="200" />
        <el-table-column prop="icon" label="图标" width="80">
          <template #default="{ row }">
            <el-icon v-if="row.icon"><component :is="row.icon" /></el-icon>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="90">
          <template #default="{ row }">
            <el-tag :type="typeTagType(row.type)">{{ typeLabel(row.type) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="path" label="路由路径" min-width="170" show-overflow-tooltip />
        <el-table-column prop="component" label="组件路径" min-width="180" show-overflow-tooltip />
        <el-table-column prop="permissionCode" label="权限码" min-width="160" show-overflow-tooltip />
        <el-table-column label="目标用户" width="100">
          <template #default="{ row }">{{ userTypeLabel(row.targetUserType) }}</template>
        </el-table-column>
        <el-table-column label="归属" width="100">
          <template #default="{ row }">{{ scopeLabel(row.scope) }}</template>
        </el-table-column>
        <el-table-column prop="sortOrder" label="排序" width="80" />
        <el-table-column label="可见" width="80">
          <template #default="{ row }">
            <el-tag :type="row.visible === 1 ? 'success' : 'info'">{{ row.visible === 1 ? '显示' : '隐藏' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'">{{ row.status === 1 ? '启用' : '禁用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'menu:create'" type="primary" link :icon="Plus" @click="handleAdd(row)">
              新增
            </el-button>
            <el-button v-permission="'menu:update'" type="primary" link :icon="Edit" @click="handleEdit(row)">
              编辑
            </el-button>
            <el-button v-permission="'menu:delete'" type="danger" link :icon="Delete" @click="handleDelete(row)">
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="640px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="100px">
        <el-form-item label="上级菜单" prop="parentId">
          <el-tree-select
            v-model="form.parentId"
            :data="parentOptions"
            node-key="id"
            :props="{ label: 'name', children: 'children' }"
            check-strictly
            placeholder="请选择上级菜单"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="菜单类型" prop="type">
          <el-radio-group v-model="form.type">
            <el-radio v-for="item in menuTypeOptions" :key="item.value" :value="Number(item.value)">
              {{ item.label }}
            </el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="菜单名称" prop="name">
          <el-input v-model="form.name" placeholder="请输入菜单名称" />
        </el-form-item>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="路由路径" prop="path">
              <el-input v-model="form.path" placeholder="如 system/role/index" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="组件路径" prop="component">
              <el-input v-model="form.component" placeholder="如 system/role/index" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="权限码" prop="permissionCode">
              <el-input v-model="form.permissionCode" placeholder="如 role:view" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="图标" prop="icon">
              <el-input v-model="form.icon" placeholder="Element Plus 图标名" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="目标用户" prop="targetUserType">
              <el-select v-model="form.targetUserType" placeholder="请选择" style="width: 100%">
                <el-option
                  v-for="item in userTypeOptions"
                  :key="item.value"
                  :label="item.label"
                  :value="Number(item.value)"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="归属" prop="scope">
              <el-select v-model="form.scope" placeholder="请选择" style="width: 100%">
                <el-option
                  v-for="item in menuScopeOptions"
                  :key="item.value"
                  :label="item.label"
                  :value="Number(item.value)"
                />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="排序" prop="sortOrder">
              <el-input-number v-model="form.sortOrder" :min="0" :max="999" style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="是否显示" prop="visible">
              <el-radio-group v-model="form.visible">
                <el-radio :value="1">显示</el-radio>
                <el-radio :value="0">隐藏</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="状态" prop="status">
              <el-radio-group v-model="form.status">
                <el-radio v-for="item in statusOptions" :key="item.value" :value="Number(item.value)">
                  {{ item.label }}
                </el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="重定向" prop="redirect">
          <el-input v-model="form.redirect" placeholder="目录型菜单的默认子路由，可留空" />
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
import { getAllMenus, createMenu, updateMenu, deleteMenu } from '@/api/menu'
import { useEnumOptions } from '@/composables/useEnumOptions'
import { buildTree } from '@/utils/tree'
import type { MenuItem } from '@/types'

const { options: menuTypeOptions } = useEnumOptions('menuType')
const { options: userTypeOptions } = useEnumOptions('userType')
const { options: statusOptions } = useEnumOptions('enableStatus')

/** 菜单归属：与 RoleScope 取值一致，但标签按菜单语境展示 */
/**
 * 菜单归属只有两态：能不能授给商户，是个布尔，没有「通用」这第三档。
 * 新增菜单默认「仅平台」，对商户开放必须显式选「平台与商户」。
 */
const menuScopeOptions = [
  { label: '仅平台', value: 1 },
  { label: '平台与商户', value: 2 }
]

const allMenus = ref<MenuItem[]>([])
const loading = ref(false)

const menuTree = computed(() => buildTree(allMenus.value))

/** 上级菜单下拉：只允许挂到目录/菜单下 */
const parentOptions = computed<MenuItem[]>(() => [
  { id: 0, parentId: 0, name: '顶级菜单', type: 1, targetUserType: 2, visible: 1, status: 1, sortOrder: 0 },
  ...buildTree(allMenus.value.filter((menu) => menu.type !== 3))
])

const typeLabel = (type?: number) => menuTypeOptions.value.find((item) => Number(item.value) === type)?.label || '-'
const userTypeLabel = (userType?: number) =>
  userTypeOptions.value.find((item) => Number(item.value) === userType)?.label || '-'
const scopeLabel = (scope?: number) =>
  menuScopeOptions.find((item) => item.value === scope)?.label || '-'
const typeTagType = (type?: number) => (type === 1 ? 'warning' : type === 2 ? 'success' : 'info')

const loadMenus = async () => {
  loading.value = true
  try {
    const res = await getAllMenus()
    allMenus.value = res.data || []
  } catch (error) {
    console.error('加载菜单失败:', error)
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
  parentId: 0,
  type: 2,
  name: '',
  path: '',
  component: '',
  permissionCode: '',
  icon: '',
  targetUserType: 2,
  scope: 1,
  visible: 1,
  status: 1,
  sortOrder: 0,
  redirect: ''
})

const form = reactive(createEmptyForm())

const formRules: FormRules = {
  name: [{ required: true, message: '请输入菜单名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择菜单类型', trigger: 'change' }]
}

const resetForm = () => {
  Object.assign(form, createEmptyForm())
  formRef.value?.clearValidate()
}

const handleAdd = (parent?: MenuItem) => {
  isEdit.value = false
  currentEditId.value = null
  dialogTitle.value = '新增菜单'
  resetForm()
  if (parent) {
    form.parentId = parent.id
    // 父节点下新增时沿用父节点的目标用户与归属，避免菜单树上下不一致
    form.targetUserType = parent.targetUserType
    form.scope = parent.scope ?? 1
  }
  dialogVisible.value = true
}

const handleEdit = (row: MenuItem) => {
  isEdit.value = true
  currentEditId.value = row.id
  dialogTitle.value = '编辑菜单'
  Object.assign(form, {
    parentId: row.parentId,
    type: row.type,
    name: row.name,
    path: row.path || '',
    component: row.component || '',
    permissionCode: row.permissionCode || '',
    icon: row.icon || '',
    targetUserType: row.targetUserType,
    scope: row.scope ?? 1,
    visible: row.visible,
    status: row.status,
    sortOrder: row.sortOrder ?? 0,
    redirect: row.redirect || ''
  })
  dialogVisible.value = true
}

const handleSubmit = async () => {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  submitLoading.value = true
  try {
    if (isEdit.value && currentEditId.value) {
      await updateMenu(currentEditId.value, {
        name: form.name,
        path: form.path,
        component: form.component,
        icon: form.icon,
        permissionCode: form.permissionCode,
        targetUserType: form.targetUserType,
        scope: form.scope,
        visible: form.visible,
        status: form.status,
        sortOrder: form.sortOrder,
        redirect: form.redirect
      })
      ElMessage.success('更新成功')
    } else {
      await createMenu({
        parentId: form.parentId,
        name: form.name,
        path: form.path,
        component: form.component,
        icon: form.icon,
        permissionCode: form.permissionCode,
        type: form.type,
        targetUserType: form.targetUserType,
        scope: form.scope,
        visible: form.visible,
        sortOrder: form.sortOrder,
        redirect: form.redirect
      })
      ElMessage.success('创建成功')
    }
    dialogVisible.value = false
    loadMenus()
  } catch (error) {
    console.error('保存菜单失败:', error)
  } finally {
    submitLoading.value = false
  }
}

const handleDelete = async (row: MenuItem) => {
  try {
    await ElMessageBox.confirm(
      `确定要删除菜单"${row.name}"吗？存在子菜单时不允许删除。`,
      '警告',
      { confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning' }
    )
    await deleteMenu(row.id)
    ElMessage.success('删除成功')
    loadMenus()
  } catch (error) {
    if (error !== 'cancel') console.error('删除菜单失败:', error)
  }
}

onMounted(loadMenus)
</script>

<style scoped lang="scss">
.menu-container {
  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
  }
}
</style>
