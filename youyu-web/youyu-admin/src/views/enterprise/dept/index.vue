<template>
  <div class="dept-container">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>部门管理</span>
          <el-button v-permission="'dept:create'" type="primary" :icon="Plus" @click="handleAdd()">
            新增部门
          </el-button>
        </div>
      </template>

      <el-table
        v-loading="loading"
        :data="deptTree"
        row-key="id"
        :tree-props="{ children: 'children' }"
        default-expand-all
        border
      >
        <el-table-column prop="deptName" label="部门名称" min-width="220" />
        <el-table-column prop="deptCode" label="部门编码" width="140" />
        <el-table-column prop="leader" label="负责人" width="120" />
        <el-table-column prop="phone" label="联系电话" width="130" />
        <el-table-column prop="email" label="邮箱" min-width="180" show-overflow-tooltip />
        <el-table-column prop="sortOrder" label="排序" width="80" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'">{{ row.status === 1 ? '启用' : '禁用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="240" fixed="right">
          <template #default="{ row }">
            <el-button v-permission="'dept:create'" type="primary" link :icon="Plus" @click="handleAdd(row)">
              新增
            </el-button>
            <el-button v-permission="'dept:update'" type="primary" link :icon="Edit" @click="handleEdit(row)">
              编辑
            </el-button>
            <el-button v-permission="'dept:delete'" type="danger" link :icon="Delete" @click="handleDelete(row)">
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="600px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="100px">
        <el-form-item label="上级部门" prop="parentId">
          <el-tree-select
            v-model="form.parentId"
            :data="deptOptions"
            node-key="id"
            :props="{ label: 'deptName', children: 'children' }"
            check-strictly
            placeholder="请选择上级部门"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="部门名称" prop="deptName">
          <el-input v-model="form.deptName" placeholder="请输入部门名称" />
        </el-form-item>
        <el-form-item label="部门编码" prop="deptCode">
          <el-input v-model="form.deptCode" placeholder="大写字母、数字、下划线" />
        </el-form-item>
        <el-form-item label="负责人" prop="leader">
          <el-input v-model="form.leader" placeholder="请输入负责人" />
        </el-form-item>
        <el-form-item label="联系电话" prop="phone">
          <el-input v-model="form.phone" placeholder="请输入联系电话" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="form.email" placeholder="请输入邮箱" />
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
import { Edit, Delete, Plus } from '@element-plus/icons-vue'
import { getDeptTree, createDept, updateDept, deleteDept } from '@/api/dept'
import { useEnumOptions } from '@/composables/useEnumOptions'
import type { Department } from '@/types'

const { options: statusOptions } = useEnumOptions('enableStatus', 'user')

const deptTree = ref<Department[]>([])
const loading = ref(false)

/** 上级部门下拉：顶层 + 现有部门树 */
const deptOptions = computed<Department[]>(() => [
  { id: 0, parentId: 0, deptName: '顶级部门', sortOrder: 0, status: 1, children: deptTree.value }
])

const loadDepts = async () => {
  loading.value = true
  try {
    const res = await getDeptTree()
    deptTree.value = res.data || []
  } catch (error) {
    console.error('加载部门失败:', error)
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
  deptName: '',
  deptCode: '',
  leader: '',
  phone: '',
  email: '',
  sortOrder: 0,
  status: 1
})

const form = reactive(createEmptyForm())

const formRules: FormRules = {
  deptName: [{ required: true, message: '请输入部门名称', trigger: 'blur' }],
  deptCode: [
    { required: true, message: '请输入部门编码', trigger: 'blur' },
    { pattern: /^[A-Z0-9_]+$/, message: '只允许大写字母、数字和下划线', trigger: 'blur' }
  ],
  phone: [{ pattern: /^1[3-9]\d{9}$/, message: '手机号格式错误', trigger: 'blur' }],
  email: [{ type: 'email', message: '邮箱格式错误', trigger: 'blur' }]
}

const resetForm = () => {
  Object.assign(form, createEmptyForm())
  formRef.value?.clearValidate()
}

const handleAdd = (parent?: Department) => {
  isEdit.value = false
  currentEditId.value = null
  dialogTitle.value = '新增部门'
  resetForm()
  if (parent) form.parentId = parent.id
  dialogVisible.value = true
}

const handleEdit = (row: Department) => {
  isEdit.value = true
  currentEditId.value = row.id
  dialogTitle.value = '编辑部门'
  Object.assign(form, {
    parentId: row.parentId,
    deptName: row.deptName,
    deptCode: row.deptCode || '',
    leader: row.leader || '',
    phone: row.phone || '',
    email: row.email || '',
    sortOrder: row.sortOrder ?? 0,
    status: row.status
  })
  dialogVisible.value = true
}

const handleSubmit = async () => {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  submitLoading.value = true
  try {
    if (isEdit.value && currentEditId.value) {
      await updateDept({
        id: currentEditId.value,
        deptName: form.deptName,
        deptCode: form.deptCode,
        leader: form.leader,
        phone: form.phone,
        email: form.email,
        sortOrder: form.sortOrder,
        status: form.status
      })
      ElMessage.success('更新成功')
    } else {
      await createDept({
        parentId: form.parentId,
        deptName: form.deptName,
        deptCode: form.deptCode,
        leader: form.leader,
        phone: form.phone,
        email: form.email,
        sortOrder: form.sortOrder
      })
      ElMessage.success('创建成功')
    }
    dialogVisible.value = false
    loadDepts()
  } catch (error) {
    console.error('保存部门失败:', error)
  } finally {
    submitLoading.value = false
  }
}

const handleDelete = async (row: Department) => {
  try {
    await ElMessageBox.confirm(`确定要删除部门"${row.deptName}"吗？`, '警告', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await deleteDept(row.id)
    ElMessage.success('删除成功')
    loadDepts()
  } catch (error) {
    if (error !== 'cancel') console.error('删除部门失败:', error)
  }
}

onMounted(loadDepts)
</script>

<style scoped lang="scss">
.dept-container {
  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
  }
}
</style>
