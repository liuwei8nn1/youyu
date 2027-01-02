<template>
  <div class="ai-config-container">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>AI 模型配置</span>
          <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        </div>
      </template>

      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="这里改的是线上正在用的模型配置：保存即广播到所有 AI 服务节点，下一次调用就生效。"
        description="密钥只在新增/编辑时传入，保存后接口只回掩码。改动前先点「测试」确认能通（测试使用该提供商下第一个启用的 CHAT 模型），别让整个 AI 链路跟着一个错配置挂掉。"
        style="margin-bottom: 12px"
      />

      <el-tabs v-model="activeTab">
        <el-tab-pane label="提供商" name="provider">
          <el-table v-loading="loading" :data="providers" border stripe>
            <el-table-column label="编码" prop="providerCode" width="140" />
            <el-table-column label="名称" prop="displayName" min-width="130" />
            <el-table-column label="厂商" width="110">
              <template #default="{ row }">{{ row.vendorDisplayName || row.vendor }}</template>
            </el-table-column>
            <el-table-column label="排序" width="80">
              <template #default="{ row }">{{ row.sortOrder }}</template>
            </el-table-column>
            <el-table-column label="接口地址" prop="baseUrl" min-width="200" show-overflow-tooltip />
            <el-table-column label="密钥" width="150">
              <template #default="{ row }">
                <span class="mono">{{ row.hasApiKey ? row.maskedApiKey : '未配置' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="启用" width="80">
              <template #default="{ row }">
                <el-tag :type="row.enabled === 1 ? 'success' : 'info'" size="small">
                  {{ row.enabled === 1 ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="连通性" width="120">
              <template #default="{ row }">
                <el-tag :type="healthTagType(row.healthStatus)" size="small">{{ healthLabel(row.healthStatus) }}</el-tag>
                <div class="muted">{{ row.lastCheckTime || '-' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="超时/重试" width="130">
              <template #default="{ row }">{{ row.timeoutMs }}ms / {{ row.maxRetries }} 次</template>
            </el-table-column>
            <el-table-column label="操作" width="180" fixed="right">
              <template #default="{ row }">
                <el-button v-permission="'ai:provider:update'" type="primary" link :icon="Edit" @click="handleEditProvider(row)">
                  编辑
                </el-button>
                <el-button
                  v-permission="'ai:provider:test'"
                  type="primary"
                  link
                  :loading="testingId === row.id"
                  @click="handleTestProvider(row)"
                >
                  测试
                </el-button>
                <el-button v-permission="'ai:provider:delete'" type="danger" link @click="handleDeleteProvider(row)">
                  删除
                </el-button>
              </template>
            </el-table-column>
            <template #empty>
              <div class="empty">
                <p>还没有配置任何提供商，AI 接口会返回「AI 尚未配置」。</p>
                <el-button v-permission="'ai:provider:create'" type="primary" @click="handleCreateProvider">
                  新增提供商
                </el-button>
              </div>
            </template>
          </el-table>
          <div v-if="providers.length" class="table-footer">
            <el-button v-permission="'ai:provider:create'" type="primary" :icon="Plus" @click="handleCreateProvider">
              新增提供商
            </el-button>
          </div>
        </el-tab-pane>

        <el-tab-pane label="模型配置" name="model">
          <el-alert
            type="info"
            :closable="false"
            show-icon
            title="不同模型的上下文长度与单价不同：摘要压缩阈值、保留轮数、请求历史条数和输入/输出单价都按模型单独配置。"
            description="H5 聊天只展示启用且所属提供商可用的模型；未指定模型时按场景路由指定的模型执行，未配置路由则取排序第一的启用 CHAT 模型。"
            style="margin-bottom: 12px"
          />

          <el-table v-loading="loading" :data="models" border stripe>
            <el-table-column label="提供商" prop="providerCode" width="130" />
            <el-table-column label="类型" width="110">
              <template #default="{ row }">
                <el-tag :type="row.modelType === 'EMBEDDING' ? 'warning' : 'primary'" size="small">
                  {{ row.modelType === 'EMBEDDING' ? 'EMBEDDING' : 'CHAT' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="名称" min-width="140">
              <template #default="{ row }">
                <span>{{ row.displayName }}</span>
                <div class="muted mono">{{ row.modelCode }}</div>
              </template>
            </el-table-column>
            <el-table-column label="排序/权重" width="100">
              <template #default="{ row }">{{ row.sortOrder }} / {{ row.weight }}</template>
            </el-table-column>
            <el-table-column label="单价（分/千 token）" width="150">
              <template #default="{ row }">
                <template v-if="row.modelType === 'EMBEDDING'">向量 {{ row.inputPricePer1k }}</template>
                <template v-else>入 {{ row.inputPricePer1k }} / 出 {{ row.outputPricePer1k }}</template>
              </template>
            </el-table-column>
            <el-table-column label="上下文窗口" width="120">
              <template #default="{ row }">
                {{ row.modelType === 'EMBEDDING' ? '-' : `${row.contextWindowTokens} token` }}
              </template>
            </el-table-column>
            <el-table-column label="请求历史条数" width="120">
              <template #default="{ row }">
                {{ row.modelType === 'EMBEDDING' ? '-' : (row.contextMessages === 0 ? '不限' : row.contextMessages) }}
              </template>
            </el-table-column>
            <el-table-column label="最多模型调用" width="120">
              <template #default="{ row }">
                {{ row.modelType === 'EMBEDDING' ? '-' : row.maxModelCallsPerRun }}
              </template>
            </el-table-column>
            <el-table-column label="摘要压缩 / 向量参数" width="220">
              <template #default="{ row }">
                <template v-if="row.modelType === 'EMBEDDING'">
                  维度 {{ row.embeddingDimension }}
                  <div class="muted">全局仅启用一个</div>
                </template>
                <template v-else-if="row.summaryEnabled === 1">
                  触发 {{ row.summaryTriggerTokens }} token / 保留 {{ row.summaryKeepMessages }} 条
                  <div class="muted">字符/token ≈ {{ row.summaryCharsPerToken }}</div>
                </template>
                <el-tag v-else type="info" size="small">未启用</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="启用" width="80">
              <template #default="{ row }">
                <el-tag :type="row.enabled === 1 ? 'success' : 'info'" size="small">
                  {{ row.enabled === 1 ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="140" fixed="right">
              <template #default="{ row }">
                <el-button v-permission="'ai:provider:update'" type="primary" link :icon="Edit" @click="handleEditModel(row)">
                  编辑
                </el-button>
                <el-button v-permission="'ai:provider:delete'" type="danger" link @click="handleDeleteModel(row)">
                  删除
                </el-button>
              </template>
            </el-table-column>
            <template #empty>
              <div class="empty">
                <p>还没有配置模型，H5 聊天与场景路由都没有可用模型。</p>
                <el-button v-permission="'ai:provider:create'" type="primary" :disabled="!providers.length" @click="handleCreateModel">
                  新增模型
                </el-button>
              </div>
            </template>
          </el-table>
          <div v-if="models.length" class="table-footer">
            <el-button v-permission="'ai:provider:create'" type="primary" :icon="Plus" :disabled="!providers.length" @click="handleCreateModel">
              新增模型
            </el-button>
          </div>
        </el-tab-pane>

        <el-tab-pane label="场景路由" name="route">
          <el-alert
            type="info"
            :closable="false"
            show-icon
            title="场景路由为场景指定首选模型；未配置的场景走 DEFAULT 路由，仍没有配置（或路由模型当前不可用）时按排序取第一个启用 CHAT 模型。"
            description="单轮失败不自动降级：H5 重试同一轮时，自动模式会重新解析路由；用户显式指定的模型只在原模型上重试，可自行切换模型。"
            style="margin-bottom: 12px"
          />

          <el-table v-loading="loading" :data="routes" border stripe>
            <el-table-column label="场景" min-width="180">
              <template #default="{ row }">
                <span>{{ row.sceneName }}</span>
                <span class="muted">（{{ row.sceneCode }}）</span>
              </template>
            </el-table-column>
            <el-table-column label="路由模型" min-width="220">
              <template #default="{ row }">{{ modelLabel(row.modelId) }}</template>
            </el-table-column>
            <el-table-column label="温度" width="80">
              <template #default="{ row }">{{ row.temperature ?? '-' }}</template>
            </el-table-column>
            <el-table-column label="最大 token" width="100">
              <template #default="{ row }">{{ row.maxTokens ?? '默认' }}</template>
            </el-table-column>
            <el-table-column label="日额度" width="100">
              <template #default="{ row }">{{ row.dailyQuota ?? '不限' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="130" fixed="right">
              <template #default="{ row }">
                <el-button v-permission="'ai:route:update'" type="primary" link :icon="Edit" @click="handleEditRoute(row)">
                  编辑
                </el-button>
                <el-button v-permission="'ai:route:delete'" type="danger" link @click="handleDeleteRoute(row)">
                  删除
                </el-button>
              </template>
            </el-table-column>
            <template #empty>
              <div class="empty">
                <p>还没有配置场景路由，所有场景按排序第一的启用 CHAT 模型兜底。</p>
                <el-button v-permission="'ai:route:update'" type="primary" :disabled="!chatModels.length" @click="handleCreateRoute">新增路由</el-button>
              </div>
            </template>
          </el-table>
          <div v-if="routes.length" class="table-footer">
            <el-button
              v-permission="'ai:route:update'"
              type="primary"
              :icon="Plus"
              :disabled="!chatModels.length"
              @click="handleCreateRoute"
            >
              新增路由
            </el-button>
          </div>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 提供商新增/编辑 -->
    <el-dialog v-model="providerDialogVisible" :title="providerForm.id ? '编辑提供商' : '新增提供商'" width="640px" destroy-on-close>
      <el-form ref="providerFormRef" :model="providerForm" :rules="providerRules" label-width="120px">
        <el-form-item label="编码" prop="providerCode">
          <el-input v-model="providerForm.providerCode" :disabled="!!providerForm.id" placeholder="小写字母/数字/下划线/中划线，如 dashscope" />
          <div class="hint">编码是场景路由和日志里的标识，创建后不可修改。</div>
        </el-form-item>
        <el-form-item label="厂商" prop="vendor">
          <el-select v-model="providerForm.vendor" :disabled="!!providerForm.id" placeholder="选择厂商" style="width: 100%">
            <el-option v-for="item in vendorOptions" :key="item.code" :label="item.displayName" :value="item.code" />
          </el-select>
          <div class="hint">厂商决定内置的接口地址与思考内容提取策略，创建后不可修改；非预置厂商选「自定义」。</div>
        </el-form-item>
        <el-form-item label="名称" prop="displayName">
          <el-input v-model="providerForm.displayName" placeholder="如 阿里百炼" />
        </el-form-item>
        <el-form-item label="接口地址" prop="baseUrl">
          <el-input v-model="providerForm.baseUrl" placeholder="https://dashscope.aliyuncs.com/compatible-mode" />
          <div class="hint">OpenAI 兼容地址，不带 /v1/chat/completions。</div>
        </el-form-item>
        <el-form-item label="API Key" prop="apiKey">
          <el-input
            v-model="providerForm.apiKey"
            type="password"
            show-password
            autocomplete="new-password"
            :placeholder="providerForm.id ? '留空表示不修改' : '粘贴明文密钥，保存后加密落库'"
          />
          <div class="hint">明文只在这一次请求里出现，保存后接口只回掩码。</div>
        </el-form-item>
        <el-form-item label="超时（毫秒）">
          <el-input-number v-model="providerForm.timeoutMs" :min="1000" :max="300000" :step="1000" controls-position="right" />
        </el-form-item>
        <el-form-item label="最大重试">
          <el-input-number v-model="providerForm.maxRetries" :min="0" :max="5" disabled controls-position="right" />
          <span class="hint inline">预留字段，暂未生效（当前使用 OpenAI SDK 默认重试策略）</span>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="providerForm.sortOrder" :min="0" :max="9999" controls-position="right" />
          <span class="hint inline">升序，数值小的排前面</span>
        </el-form-item>
        <el-form-item label="厂商参数">
          <VendorParamsEditor v-model="providerForm.vendorParams" :vendor="providerForm.vendor" mode="provider" />
        </el-form-item>
        <el-form-item v-if="!providerForm.id && vendorPresets.length" label="快捷加模型">
          <el-select v-model="providerForm.presetModels" multiple filterable placeholder="勾选预置模型，保存时一并创建" style="width: 100%">
            <el-option v-for="item in vendorPresets" :key="item.modelCode" :label="item.displayName" :value="item.modelCode" />
          </el-select>
          <div class="hint">只创建模型配置（默认启用，单价取预置值）；也可以保存后再到「模型配置」里单独加。</div>
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="providerForm.enabled" />
          <span class="hint inline">停用的提供商不参与模型调用</span>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="providerForm.remark" type="textarea" :rows="2" maxlength="255" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="providerDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmitProvider">保存</el-button>
      </template>
    </el-dialog>

    <!-- 模型配置新增/编辑 -->
    <el-dialog v-model="modelDialogVisible" :title="modelForm.id ? '编辑模型配置' : '新增模型配置'" width="680px" destroy-on-close>
      <el-form ref="modelFormRef" :model="modelForm" :rules="modelRules" label-width="140px">
        <el-form-item label="模型类型" prop="modelType">
          <el-select v-model="modelForm.modelType" :disabled="!!modelForm.id" style="width: 220px">
            <el-option label="对话模型（CHAT）" value="CHAT" />
            <el-option label="向量模型（EMBEDDING）" value="EMBEDDING" />
          </el-select>
          <div class="hint">EMBEDDING 仅用于知识库向量化，不出现在 H5 模型选择器；全局只能启用一个。创建后类型不可修改。</div>
        </el-form-item>
        <el-form-item label="所属提供商" prop="providerId">
          <el-select v-model="modelForm.providerId" :disabled="!!modelForm.id" placeholder="选择提供商" style="width: 100%">
            <el-option v-for="item in providers" :key="item.id" :label="`${item.displayName}（${item.providerCode}）`" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="模型编码" prop="modelCode">
          <el-input v-model="modelForm.modelCode" :disabled="!!modelForm.id" placeholder="API 实际模型名，如 qwen-plus / deepseek-chat / text-embedding-v3" />
          <div class="hint">提供商 + 模型编码唯一，创建后不可修改（换模型请新建配置）。</div>
        </el-form-item>
        <el-form-item label="展示名称" prop="displayName">
          <el-input v-model="modelForm.displayName" :placeholder="modelForm.modelType === 'EMBEDDING' ? '如 通义 Embedding v3' : 'H5 模型选择器里显示的名称，如 通义千问 Plus'" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="modelForm.sortOrder" :min="0" :max="9999" controls-position="right" />
          <span class="hint inline">升序，影响模型列表与自动路由候选顺序</span>
        </el-form-item>
        <el-form-item label="权重">
          <el-input-number v-model="modelForm.weight" :min="0" :max="100" controls-position="right" />
          <span class="hint inline">同排序时权重高优先（0-100），参与自动选路兜底</span>
        </el-form-item>
        <template v-if="modelForm.modelType === 'CHAT'">
          <el-form-item label="输入单价" prop="inputPricePer1k">
            <el-input-number v-model="modelForm.inputPricePer1k" :min="0" :max="1000000" controls-position="right" />
            <span class="hint inline">分 / 千 token，用于成本统计</span>
          </el-form-item>
          <el-form-item label="输出单价" prop="outputPricePer1k">
            <el-input-number v-model="modelForm.outputPricePer1k" :min="0" :max="1000000" controls-position="right" />
            <span class="hint inline">分 / 千 token</span>
          </el-form-item>
        </template>
        <el-form-item v-else label="向量单价" prop="inputPricePer1k">
          <el-input-number v-model="modelForm.inputPricePer1k" :min="0" :max="1000000" controls-position="right" />
          <span class="hint inline">分 / 千 token，用于知识库 embedding 账本计费</span>
        </el-form-item>
        <el-form-item label="厂商参数">
          <VendorParamsEditor
            v-model="modelForm.vendorParams"
            :vendor="modelProviderVendor"
            :inherited-params="modelInheritedVendorParams"
            mode="model"
          />
        </el-form-item>
        <template v-if="modelForm.modelType === 'CHAT'">
        <el-form-item label="上下文窗口（token）" prop="contextWindowTokens">
          <el-input-number v-model="modelForm.contextWindowTokens" :min="1024" :max="2000000" :step="1000" controls-position="right" />
          <span class="hint inline">用于校验摘要阈值与展示，不按 token 自动截断请求</span>
        </el-form-item>
        <el-form-item label="请求历史条数上限">
          <el-input-number v-model="modelForm.contextMessages" :min="0" :max="200" controls-position="right" />
          <span class="hint inline">每次请求最多带多少条历史消息（不含本轮提问），0 表示不限</span>
        </el-form-item>
        <el-form-item label="单次提问最多模型调用">
          <el-input-number v-model="modelForm.maxModelCallsPerRun" :min="1" :max="50" controls-position="right" />
          <span class="hint inline">工具循环每多一轮工具就多一次模型调用，不是会话轮数上限；小于 2 时本轮不启用商品查询工具</span>
        </el-form-item>
        <el-form-item label="启用摘要压缩">
          <el-switch v-model="modelForm.summaryEnabled" />
          <span class="hint inline">历史估算 token 达到阈值时先把较早对话压成摘要</span>
        </el-form-item>
        <template v-if="modelForm.summaryEnabled">
          <el-form-item label="摘要触发阈值" prop="summaryTriggerTokens">
            <el-input-number
              v-model="modelForm.summaryTriggerTokens"
              :min="1"
              :max="1000000"
              :step="1000"
              controls-position="right"
              @change="summaryTriggerTouched = true"
            />
            <span class="hint inline">估算 token，达到后触发压缩；未手动修改时默认取上下文窗口的一半（当前建议 {{ suggestedSummaryTrigger }}）</span>
          </el-form-item>
          <el-form-item label="保留最近消息条数">
            <el-input-number v-model="modelForm.summaryKeepMessages" :min="1" :max="100" controls-position="right" />
            <span class="hint inline">按整轮对齐后可能略多；6 条约等于最近 3 轮</span>
          </el-form-item>
          <el-form-item label="字符/token 估算">
            <el-input-number v-model="modelForm.summaryCharsPerToken" :min="1" :max="10" controls-position="right" />
            <span class="hint inline">中文按 2 字符 ≈ 1 token 估算更保守</span>
          </el-form-item>
        </template>
        </template>
        <template v-else>
          <el-form-item label="向量维度" prop="embeddingDimension">
            <el-input-number v-model="modelForm.embeddingDimension" :min="1024" :max="1024" controls-position="right" disabled />
            <span class="hint inline">固定 1024（与 pgvector 列一致，改维度需要数据库迁移）</span>
          </el-form-item>
        </template>
        <el-form-item label="启用">
          <el-switch v-model="modelForm.enabled" />
          <span class="hint inline">{{ modelForm.modelType === 'EMBEDDING' ? '全局只能启用一个向量模型，启用前需先停用其他向量模型' : '停用后 H5 不展示该模型，也不能被指定调用' }}</span>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="modelForm.remark" type="textarea" :rows="2" maxlength="255" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="modelDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmitModel">保存</el-button>
      </template>
    </el-dialog>

    <!-- 场景路由新增/编辑 -->
    <el-dialog v-model="routeDialogVisible" :title="routeForm.id ? '编辑场景路由' : '新增场景路由'" width="560px" destroy-on-close>
      <el-form ref="routeFormRef" :model="routeForm" :rules="routeRules" label-width="110px">
        <el-form-item label="场景" prop="sceneCode">
          <el-select v-model="routeForm.sceneCode" :disabled="!!routeForm.id" placeholder="选择场景" style="width: 100%">
            <el-option v-for="item in sceneOptions" :key="item.code" :label="`${item.name}（${item.code}）`" :value="item.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="路由模型" prop="modelId">
          <el-select v-model="routeForm.modelId" placeholder="选择 CHAT 模型" filterable style="width: 100%">
            <el-option v-for="item in chatModels" :key="item.id" :label="modelOptionLabel(item)" :value="item.id" />
          </el-select>
          <div class="hint">只能选择 CHAT 模型；模型停用或对应提供商不可用时，自动模式按排序取下一个可用模型。</div>
        </el-form-item>
        <el-form-item label="温度">
          <el-input-number v-model="routeForm.temperature" :min="0" :max="1" :step="0.1" :precision="2" controls-position="right" />
          <span class="hint inline">0-1，留空不传 temperature（由模型默认）</span>
        </el-form-item>
        <el-form-item label="最大 token">
          <el-input-number v-model="routeForm.maxTokens" :min="1" :max="8192" controls-position="right" />
          <span class="hint inline">留空用默认值</span>
        </el-form-item>
        <el-form-item label="日额度">
          <el-input-number v-model="routeForm.dailyQuota" :min="0" disabled controls-position="right" />
          <span class="hint inline">预留字段，暂未生效（C 端配额限流后续接入）</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="routeDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmitRoute">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Edit, Plus, Refresh } from '@element-plus/icons-vue'
import {
  createAiModel,
  createAiProvider,
  deleteAiModel,
  deleteAiProvider,
  deleteAiSceneRoute,
  getAiModelList,
  getAiProviderList,
  getAiSceneOptions,
  getAiSceneRouteList,
  getAiVendorOptions,
  getAiVendorPresetModels,
  saveAiSceneRoute,
  testAiProvider,
  updateAiModel,
  updateAiProvider,
  type AiModel,
  type AiModelPayload,
  type AiProvider,
  type AiProviderPayload,
  type AiSceneOption,
  type AiSceneRoute,
  type AiSceneRoutePayload,
  type AiVendorOption,
  type AiVendorPresetModel
} from '@/api/ai'
import VendorParamsEditor from './components/VendorParamsEditor.vue'

const activeTab = ref<'provider' | 'model' | 'route'>('provider')
const loading = ref(false)
const providers = ref<AiProvider[]>([])
const models = ref<AiModel[]>([])
const routes = ref<AiSceneRoute[]>([])
const sceneOptions = ref<AiSceneOption[]>([])
const vendorOptions = ref<AiVendorOption[]>([])
const vendorPresets = ref<AiVendorPresetModel[]>([])
const testingId = ref<number | null>(null)

const healthLabelMap: Record<string, string> = {
  OK: '正常',
  FAIL: '失败',
  UNKNOWN: '未测试'
}

function healthLabel(health: string) {
  return healthLabelMap[health] || health
}

function healthTagType(health: string) {
  if (health === 'OK') return 'success'
  if (health === 'FAIL') return 'danger'
  return 'info'
}

async function load() {
  loading.value = true
  try {
    const [providerRes, modelRes, routeRes, sceneRes, vendorRes] = await Promise.all([
      getAiProviderList(),
      getAiModelList(),
      getAiSceneRouteList(),
      getAiSceneOptions(),
      getAiVendorOptions()
    ])
    providers.value = providerRes.data || []
    models.value = modelRes.data || []
    routes.value = routeRes.data || []
    sceneOptions.value = sceneRes.data || []
    vendorOptions.value = vendorRes.data || []
  } finally {
    loading.value = false
  }
}

// ==================== 提供商 ====================

const providerDialogVisible = ref(false)
const submitLoading = ref(false)
const providerFormRef = ref<FormInstance>()

const emptyProviderForm = () => ({
  id: undefined as number | undefined,
  providerCode: '',
  displayName: '',
  baseUrl: '',
  vendor: 'CUSTOM',
  vendorParams: '{}',
  sortOrder: 0,
  presetModels: [] as string[],
  apiKey: '',
  enabled: true,
  timeoutMs: 30000,
  maxRetries: 2,
  remark: ''
})

const providerForm = reactive(emptyProviderForm())

/** 切换厂商：新增时自动带出默认接口地址，并加载该厂商的预置模型供勾选 */
watch(
  () => providerForm.vendor,
  async (vendor) => {
    const option = vendorOptions.value.find((item) => item.code === vendor)
    if (!providerForm.id && option?.defaultBaseUrl) {
      providerForm.baseUrl = option.defaultBaseUrl
    }
    vendorPresets.value = []
    providerForm.presetModels = []
    if (!providerForm.id) {
      providerForm.vendorParams = '{}'
    }
    if (!providerForm.id && vendor) {
      const res = await getAiVendorPresetModels(vendor)
      vendorPresets.value = res.data || []
    }
  }
)

/** 新增时必须填密钥；编辑时留空代表不改，所以校验跟着 id 走 */
const validateApiKey = (_rule: unknown, value: string, callback: (error?: Error) => void) => {
  if (!providerForm.id && (!value || !value.trim())) {
    callback(new Error('新增时必须填写 API Key'))
    return
  }
  callback()
}

const providerRules: FormRules = {
  providerCode: [
    { required: true, message: '请填写编码', trigger: 'blur' },
    { pattern: /^[a-z0-9_-]{1,64}$/, message: '只允许小写字母、数字、下划线、中划线', trigger: 'blur' }
  ],
  displayName: [{ required: true, message: '请填写名称', trigger: 'blur' }],
  baseUrl: [
    { required: true, message: '请填写接口地址', trigger: 'blur' },
    {
      validator: (_rule: unknown, value: string, callback: (error?: Error) => void) => {
        if (value && !/^https?:\/\//.test(value)) {
          callback(new Error('必须以 http:// 或 https:// 开头'))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ],
  apiKey: [{ validator: validateApiKey, trigger: 'blur' }]
}

function resetProviderForm(row?: AiProvider) {
  Object.assign(providerForm, emptyProviderForm())
  if (row) {
    providerForm.id = row.id
    providerForm.providerCode = row.providerCode
    providerForm.displayName = row.displayName
    providerForm.baseUrl = row.baseUrl
    providerForm.enabled = row.enabled === 1
    providerForm.vendor = row.vendor || 'CUSTOM'
    providerForm.vendorParams = row.vendorParams || '{}'
    providerForm.sortOrder = row.sortOrder ?? 0
    providerForm.timeoutMs = row.timeoutMs
    providerForm.maxRetries = row.maxRetries
    providerForm.remark = row.remark || ''
  }
}

function handleCreateProvider() {
  resetProviderForm()
  providerDialogVisible.value = true
}

function handleEditProvider(row: AiProvider) {
  resetProviderForm(row)
  providerDialogVisible.value = true
}

async function handleSubmitProvider() {
  const valid = await providerFormRef.value?.validate().catch(() => false)
  if (!valid) return

  const payload: AiProviderPayload = {
    displayName: providerForm.displayName,
    baseUrl: providerForm.baseUrl,
    enabled: providerForm.enabled,
    timeoutMs: providerForm.timeoutMs,
    maxRetries: providerForm.maxRetries,
    vendorParams: providerForm.vendorParams || undefined,
    sortOrder: providerForm.sortOrder,
    remark: providerForm.remark || undefined
  }
  // 编辑时留空 = 不改密钥，空串会把库里的原值覆盖掉
  if (providerForm.apiKey && providerForm.apiKey.trim()) {
    payload.apiKey = providerForm.apiKey.trim()
  }

  submitLoading.value = true
  try {
    if (providerForm.id) {
      await updateAiProvider({ ...payload, id: providerForm.id })
    } else {
      await createAiProvider({
        ...payload,
        providerCode: providerForm.providerCode,
        vendor: providerForm.vendor,
        presetModels: providerForm.presetModels,
        apiKey: providerForm.apiKey.trim()
      })
    }
    ElMessage.success('保存成功')
    providerDialogVisible.value = false
    await load()
  } finally {
    submitLoading.value = false
  }
}

async function handleTestProvider(row: AiProvider) {
  testingId.value = row.id
  try {
    const res = await testAiProvider(row.id)
    const latest = res.data
    ElMessage.success(latest ? `测试通过（${healthLabel(latest.healthStatus)}）` : '测试通过')
    await load()
  } finally {
    testingId.value = null
  }
}

async function handleDeleteProvider(row: AiProvider) {
  await ElMessageBox.confirm(
    `删除「${row.displayName}」？被场景路由引用时后端会拒绝，删除后不可恢复。`,
    '删除提供商',
    { type: 'warning' }
  )
  await deleteAiProvider(row.id)
  ElMessage.success('已删除')
  await load()
}

// ==================== 模型配置 ====================

const modelDialogVisible = ref(false)
const modelFormRef = ref<FormInstance>()

const DEFAULT_MAX_MODEL_CALLS_PER_RUN = 10

const emptyModelForm = () => ({
  id: undefined as number | undefined,
  providerId: null as number | null,
  modelCode: '',
  displayName: '',
  modelType: 'CHAT',
  enabled: true,
  sortOrder: 0,
  weight: 100,
  vendorParams: '{}',
  contextWindowTokens: 32000,
  contextMessages: 20,
  maxModelCallsPerRun: DEFAULT_MAX_MODEL_CALLS_PER_RUN,
  summaryEnabled: true,
  summaryTriggerTokens: 16000,
  summaryKeepMessages: 6,
  summaryCharsPerToken: 2,
  embeddingDimension: 1024,
  inputPricePer1k: 0,
  outputPricePer1k: 0,
  remark: ''
})

const modelForm = reactive(emptyModelForm())
const summaryTriggerTouched = ref(false)

const selectedModelProvider = computed(() => providers.value.find((item) => item.id === modelForm.providerId))
const modelProviderVendor = computed(() => selectedModelProvider.value?.vendor || 'CUSTOM')
const modelInheritedVendorParams = computed(() => selectedModelProvider.value?.vendorParams || '{}')

function suggestedTriggerOf(contextWindow: number) {
  if (!contextWindow || contextWindow <= 2) return 1
  return Math.min(Math.max(1024, Math.floor(contextWindow / 2)), contextWindow - 1)
}

const suggestedSummaryTrigger = computed(() => suggestedTriggerOf(modelForm.contextWindowTokens))

watch(
  () => modelForm.contextWindowTokens,
  (value) => {
    if (modelDialogVisible.value && modelForm.modelType === 'CHAT' && !summaryTriggerTouched.value && value) {
      modelForm.summaryTriggerTokens = suggestedTriggerOf(value)
    }
  }
)

const modelRules: FormRules = {
  providerId: [{ required: true, message: '请选择提供商', trigger: 'change' }],
  modelCode: [{ required: true, message: '请填写模型编码', trigger: 'blur' }],
  displayName: [{ required: true, message: '请填写展示名称', trigger: 'blur' }],
  summaryTriggerTokens: [
    {
      validator: (_rule: unknown, value: number, callback: (error?: Error) => void) => {
        if (
          modelForm.modelType === 'CHAT' &&
          modelForm.summaryEnabled &&
          value != null &&
          modelForm.contextWindowTokens &&
          value >= modelForm.contextWindowTokens
        ) {
          callback(new Error('摘要触发阈值必须小于上下文窗口'))
          return
        }
        callback()
      },
      trigger: 'change'
    }
  ]
}

function resetModelForm(row?: AiModel) {
  Object.assign(modelForm, emptyModelForm())
  summaryTriggerTouched.value = !!row
  if (row) {
    modelForm.id = row.id
    modelForm.providerId = row.providerId
    modelForm.modelCode = row.modelCode
    modelForm.displayName = row.displayName
    modelForm.modelType = row.modelType || 'CHAT'
    modelForm.enabled = row.enabled === 1
    modelForm.sortOrder = row.sortOrder ?? 0
    modelForm.weight = row.weight ?? 100
    modelForm.vendorParams = row.vendorParams || '{}'
    modelForm.contextWindowTokens = row.contextWindowTokens
    modelForm.contextMessages = row.contextMessages
    modelForm.maxModelCallsPerRun = row.maxModelCallsPerRun ?? DEFAULT_MAX_MODEL_CALLS_PER_RUN
    modelForm.summaryEnabled = row.summaryEnabled === 1
    modelForm.summaryTriggerTokens = row.summaryTriggerTokens
    modelForm.summaryKeepMessages = row.summaryKeepMessages
    modelForm.summaryCharsPerToken = row.summaryCharsPerToken
    modelForm.embeddingDimension = row.embeddingDimension || 1024
    modelForm.inputPricePer1k = row.inputPricePer1k ?? 0
    modelForm.outputPricePer1k = row.outputPricePer1k ?? 0
    modelForm.remark = row.remark || ''
  }
}

function handleCreateModel() {
  resetModelForm()
  modelDialogVisible.value = true
}

function handleEditModel(row: AiModel) {
  resetModelForm(row)
  modelDialogVisible.value = true
}

async function handleSubmitModel() {
  const valid = await modelFormRef.value?.validate().catch(() => false)
  if (!valid) return

  const payload: AiModelPayload = {
    providerId: modelForm.providerId as number,
    modelCode: modelForm.modelCode,
    displayName: modelForm.displayName,
    modelType: modelForm.modelType,
    enabled: modelForm.enabled,
    sortOrder: modelForm.sortOrder,
    weight: modelForm.weight,
    vendorParams: modelForm.vendorParams || undefined,
    contextWindowTokens: modelForm.contextWindowTokens,
    contextMessages: modelForm.contextMessages,
    maxModelCallsPerRun: modelForm.maxModelCallsPerRun,
    summaryEnabled: modelForm.summaryEnabled,
    summaryTriggerTokens: modelForm.summaryTriggerTokens,
    summaryKeepMessages: modelForm.summaryKeepMessages,
    summaryCharsPerToken: modelForm.summaryCharsPerToken,
    embeddingDimension: modelForm.embeddingDimension,
    inputPricePer1k: modelForm.inputPricePer1k,
    outputPricePer1k: modelForm.modelType === 'EMBEDDING' ? 0 : modelForm.outputPricePer1k,
    remark: modelForm.remark || undefined
  }

  submitLoading.value = true
  try {
    if (modelForm.id) {
      await updateAiModel({ ...payload, id: modelForm.id })
    } else {
      await createAiModel(payload)
    }
    ElMessage.success('保存成功')
    modelDialogVisible.value = false
    await load()
  } finally {
    submitLoading.value = false
  }
}

async function handleDeleteModel(row: AiModel) {
  await ElMessageBox.confirm(
    `删除模型「${row.displayName}」（${row.modelCode}）？被场景路由引用时后端会拒绝；删除后不可恢复。`,
    '删除模型配置',
    { type: 'warning' }
  )
  await deleteAiModel(row.id)
  ElMessage.success('已删除')
  await load()
}

// ==================== 场景路由 ====================

const routeDialogVisible = ref(false)
const routeFormRef = ref<FormInstance>()

/** 场景路由候选：只展示 CHAT 模型 */
const chatModels = computed(() => models.value.filter((item) => item.modelType !== 'EMBEDDING'))

function modelOptionLabel(item: AiModel) {
  return `${item.displayName}（${item.providerCode} / ${item.modelCode}）`
}

function modelLabel(modelId: number | null) {
  if (!modelId) return '-'
  const model = models.value.find((item) => item.id === modelId)
  return model ? modelOptionLabel(model) : `#${modelId}`
}

const emptyRouteForm = () => ({
  id: undefined as number | undefined,
  sceneCode: '',
  modelId: null as number | null,
  temperature: null as number | null,
  maxTokens: null as number | null,
  dailyQuota: null as number | null
})

const routeForm = reactive(emptyRouteForm())

const routeRules: FormRules = {
  sceneCode: [{ required: true, message: '请选择场景', trigger: 'change' }],
  modelId: [{ required: true, message: '请选择路由模型', trigger: 'change' }]
}

function resetRouteForm(row?: AiSceneRoute) {
  Object.assign(routeForm, emptyRouteForm())
  if (row) {
    routeForm.id = row.id
    routeForm.sceneCode = row.sceneCode
    routeForm.modelId = row.modelId
    routeForm.temperature = row.temperature
    routeForm.maxTokens = row.maxTokens
    routeForm.dailyQuota = row.dailyQuota
  }
}

function handleCreateRoute() {
  resetRouteForm()
  routeDialogVisible.value = true
}

function handleEditRoute(row: AiSceneRoute) {
  resetRouteForm(row)
  routeDialogVisible.value = true
}

async function handleSubmitRoute() {
  const valid = await routeFormRef.value?.validate().catch(() => false)
  if (!valid) return

  const payload: AiSceneRoutePayload = {
    modelId: routeForm.modelId as number,
    temperature: routeForm.temperature,
    maxTokens: routeForm.maxTokens,
    dailyQuota: routeForm.dailyQuota
  }

  submitLoading.value = true
  try {
    if (routeForm.id) {
      await saveAiSceneRoute({ ...payload, id: routeForm.id })
    } else {
      await saveAiSceneRoute({ ...payload, sceneCode: routeForm.sceneCode })
    }
    ElMessage.success('保存成功')
    routeDialogVisible.value = false
    await load()
  } finally {
    submitLoading.value = false
  }
}

async function handleDeleteRoute(row: AiSceneRoute) {
  await ElMessageBox.confirm(`删除「${row.sceneName}」的路由？删除后该场景回到 DEFAULT 路由或排序第一的启用 CHAT 模型。`, '删除场景路由', {
    type: 'warning'
  })
  await deleteAiSceneRoute(row.id)
  ElMessage.success('已删除')
  await load()
}

onMounted(load)
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.table-footer {
  margin-top: 12px;
}

.empty {
  padding: 12px 0;
  color: var(--el-text-color-secondary);
}

.muted {
  color: var(--el-text-color-placeholder);
  font-size: 12px;
}

.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}

.hint {
  margin-top: 4px;
  color: var(--el-text-color-placeholder);
  font-size: 12px;
  line-height: 1.5;
}

.hint.inline {
  margin-top: 0;
  margin-left: 8px;
}
</style>
