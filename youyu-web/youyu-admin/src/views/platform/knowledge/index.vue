<template>
  <div class="page-container">
    <el-tabs v-model="activeTab">
      <!-- ==================== 知识库管理 ==================== -->
      <el-tab-pane label="知识库" name="bases">
        <el-alert
          type="info"
          :closable="false"
          show-icon
          title="知识库是资料的归属分组：一个知识库可包含多篇资料，删除前需先清空库内资料。"
          description="可见性保持简单：PUBLIC 所有用户可检索；RESTRICTED 仅所有者与授权用户可检索。普通用户问答时只检索自己有权限的知识库；管理端评测与调试为显式范围，不受该限制。"
          style="margin-bottom: 12px"
        />
        <div class="toolbar">
          <el-button v-permission="'ai:knowledge:create'" type="primary" :icon="Plus" @click="openBaseDialog()">新建知识库</el-button>
          <el-button :icon="Refresh" @click="loadBases()">刷新</el-button>
        </div>
        <el-table v-loading="baseLoading" :data="bases" border stripe>
          <el-table-column label="名称" min-width="180">
            <template #default="{ row }">
              <div>{{ row.name }}</div>
              <div class="muted">{{ row.description || "-" }}</div>
            </template>
          </el-table-column>
          <el-table-column label="可见性" width="170">
            <template #default="{ row }">
              <el-tag :type="row.visibility === 'PUBLIC' ? 'success' : 'warning'" size="small">
                {{ row.visibility === 'PUBLIC' ? '所有用户可检索' : '仅所有者与授权用户' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="所有者" width="100">
            <template #default="{ row }">{{ row.ownerId ?? "-" }}</template>
          </el-table-column>
          <el-table-column label="授权用户" min-width="160">
            <template #default="{ row }">
              <span v-if="row.visibility === 'PUBLIC'" class="muted">-</span>
              <span v-else-if="row.grantUserIds.length" class="mono">{{ row.grantUserIds.join(", ") }}</span>
              <span v-else class="muted">仅所有者</span>
            </template>
          </el-table-column>
          <el-table-column label="资料数" width="90" prop="docCount" />
          <el-table-column label="更新时间" width="160">
            <template #default="{ row }">{{ formatDateTime(row.updateTime) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="160" fixed="right">
            <template #default="{ row }">
              <el-button v-permission="'ai:knowledge:update'" link type="primary" @click="openBaseDialog(row)">编辑</el-button>
              <el-button v-permission="'ai:knowledge:delete'" link type="danger" @click="handleDeleteBase(row)">删除</el-button>
            </template>
          </el-table-column>
          <template #empty>
            <div class="empty">
              <p>还没有知识库，先创建一个再上传资料。</p>
              <el-button v-permission="'ai:knowledge:create'" type="primary" :icon="Plus" @click="openBaseDialog()">新建第一个知识库</el-button>
            </div>
          </template>
        </el-table>
      </el-tab-pane>

      <!-- ==================== 资料列表 ==================== -->
      <el-tab-pane label="资料列表" name="docs">
        <el-alert
          type="info"
          :closable="false"
          show-icon
          title="首版仅支持 TXT / Markdown（.md）格式，单文件 ≤ 10MB，归一化后有效字符 ≤ 200000。"
          description="上传后先落 PENDING，由后台轮询异步完成归一化 / 切块 / 向量化；处理中显示已向量化切片数并支持手动停止；切片只在 READY 且向量模型与当前启用的 EMBEDDING 模型一致时参与检索。"
          style="margin-bottom: 12px"
        />
        <el-alert
          v-if="staleCount > 0"
          type="warning"
          :closable="false"
          show-icon
          style="margin-bottom: 12px"
          :title="`已有 ${staleCount} 篇资料基于旧模型，需要重新向量化`"
          description="点击工具栏「重新向量化过期资料」批量处理，或在对应资料行点击「重新向量化」只处理单篇（只重算向量，不重新切块）。"
        />
        <div class="toolbar">
          <el-button v-permission="'ai:knowledge:create'" type="primary" :icon="Upload" @click="openUploadDialog">
            上传资料
          </el-button>
          <el-button :icon="Refresh" @click="loadDocs()">刷新</el-button>
          <el-button v-permission="'ai:knowledge:update'" :icon="RefreshRight" :loading="reembedLoading" @click="handleReembedAll">
            重新向量化过期资料
          </el-button>
          <el-select v-model="kbFilter" clearable placeholder="全部知识库" style="width: 180px" @change="loadDocs()">
            <el-option v-for="base in bases" :key="base.id" :label="base.name" :value="base.id" />
          </el-select>
          <el-select v-model="statusFilter" clearable placeholder="全部状态" style="width: 140px">
            <el-option label="排队中" value="PENDING" />
            <el-option label="处理中" value="PROCESSING" />
            <el-option label="已完成" value="READY" />
            <el-option label="失败" value="FAILED" />
          </el-select>
          <el-checkbox v-model="staleOnly">仅看模型已切换</el-checkbox>
          <span class="hint inline">有 PENDING / PROCESSING 资料时每 2 秒自动刷新状态与进度</span>
        </div>

        <el-table v-loading="loading" :data="filteredDocs" border stripe>
          <el-table-column label="标题" min-width="180">
            <template #default="{ row }">
              <span>{{ row.title }}</span>
              <div class="muted mono">{{ row.fileName }}</div>
            </template>
          </el-table-column>
          <el-table-column label="所属知识库" min-width="150">
            <template #default="{ row }">
              {{ row.kbName || (row.kbId ? `#${row.kbId}` : '-') }}
            </template>
          </el-table-column>
          <el-table-column label="类型" width="80">
            <template #default="{ row }">
              <el-tag size="small" type="info">{{ (row.fileExt || '').toUpperCase() }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="大小" width="100">
            <template #default="{ row }">{{ formatSize(row.fileSize) }}</template>
          </el-table-column>
          <el-table-column label="状态" width="150">
            <template #default="{ row }">
              <el-tag :type="statusTagType(row.status)" size="small">{{ statusText(row) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="切片数" width="80" prop="chunkCount" />
          <el-table-column label="向量模型" min-width="180">
            <template #default="{ row }">
              <span v-if="row.embeddingModel" class="mono">{{ row.embeddingModel }}</span>
              <span v-else class="muted">-</span>
              <el-tag v-if="row.stale" type="warning" size="small" style="margin-left: 6px">模型已切换</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="失败原因" min-width="220">
            <template #default="{ row }">
              <template v-if="row.errorMessage">
                <span class="danger-text">{{ row.errorMessage }}</span>
                <el-button
                  v-if="row.errorCode === 'EMBED_NOT_CONFIGURED'"
                  link
                  type="primary"
                  size="small"
                  @click="goEmbeddingConfig"
                >
                  去配置向量模型
                </el-button>
              </template>
              <span v-else class="muted">-</span>
            </template>
          </el-table-column>
          <el-table-column label="更新时间" width="160">
            <template #default="{ row }">{{ formatDateTime(row.updateTime) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="400" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="openDetail(row)">详情</el-button>
              <el-button
                v-if="row.status === 'PROCESSING'"
                v-permission="'ai:knowledge:update'"
                link
                type="warning"
                @click="handleStop(row)"
              >
                停止
              </el-button>
              <el-button
                v-permission="'ai:knowledge:update'"
                link
                type="primary"
                :disabled="row.status !== 'READY' && row.status !== 'FAILED'"
                @click="handleReprocess(row)"
              >
                重新处理
              </el-button>
              <el-button
                v-permission="'ai:knowledge:update'"
                link
                type="warning"
                :disabled="row.status !== 'READY' && row.status !== 'FAILED'"
                @click="handleReparse(row)"
              >
                重解析
              </el-button>
              <el-button
                v-if="(row.status === 'READY' || row.status === 'FAILED') && row.chunkCount > 0"
                v-permission="'ai:knowledge:update'"
                link
                type="primary"
                @click="handleReembedRow(row)"
              >
                重新向量化
              </el-button>
              <el-button v-permission="'ai:knowledge:delete'" link type="danger" @click="handleDelete(row)">删除</el-button>
            </template>
          </el-table-column>
          <template #empty>
            <div class="empty">
              <template v-if="docs.length === 0">
                <p>还没有知识库资料。</p>
                <el-button v-permission="'ai:knowledge:create'" type="primary" :icon="Upload" @click="openUploadDialog">
                  上传第一份资料
                </el-button>
              </template>
              <p v-else>没有符合筛选条件的资料。</p>
            </div>
          </template>
        </el-table>
      </el-tab-pane>

      <!-- ==================== 检索调试 ==================== -->
      <el-tab-pane label="检索调试" name="debug">
        <el-alert
          type="info"
          :closable="false"
          show-icon
          title="调试台直接走线上同一套检索核心（词项 + 向量 + RRF 融合），返回完整通道明细、不做单资料限 3 条与字符预算裁剪；另给出按 maxPerDoc / maxContextChars 裁剪后的「最终注入片段」预览；两种词项策略都用 PG pdb.jieba 分词，区别仅在排序算法，可在这里临时切换对比；生产检索固定使用服务端配置。"
          style="margin-bottom: 12px"
        />
        <el-alert
          type="warning"
          :closable="false"
          show-icon
          title="调试台不限制调用次数：VECTOR / HYBRID 每次检索都会用当前启用的 EMBEDDING 模型真实调用一次 query embedding，并计入 KNOWLEDGE_QUERY 账本消耗 token；仅词项（LEXICAL）不消耗向量额度。"
          style="margin-bottom: 12px"
        />
        <el-form :model="debugForm" label-width="100px" class="debug-form">
          <el-form-item label="检索内容">
            <el-input
              v-model="debugForm.query"
              type="textarea"
              :rows="2"
              maxlength="500"
              show-word-limit
              placeholder="输入政策问题，如：生鲜可以退吗 / 退货期限是几天"
            />
          </el-form-item>
          <el-form-item label="检索方式">
            <el-radio-group v-model="debugForm.mode">
              <el-radio-button value="HYBRID">HYBRID（默认）</el-radio-button>
              <el-radio-button value="LEXICAL">LEXICAL 仅词项</el-radio-button>
              <el-radio-button value="VECTOR">VECTOR 仅向量</el-radio-button>
            </el-radio-group>
            <span class="hint inline">HYBRID 下向量不可用 / 超时会自动降级为仅词项结果</span>
          </el-form-item>
          <el-form-item label="词项策略">
            <el-radio-group v-model="debugForm.lexicalStrategy">
              <el-radio-button value="">跟随服务端配置</el-radio-button>
              <el-radio-button value="BM25">BM25（BM25 排序）</el-radio-button>
              <el-radio-button value="TS_RANK">TS_RANK（ts_rank_cd 排序）</el-radio-button>
            </el-radio-group>
            <span class="hint inline">两者都用 PG pdb.jieba 分词；生产检索固定按服务端配置执行，这里只用于对比两种排序效果</span>
          </el-form-item>
          <el-form-item label="限定资料">
            <el-select v-model="debugForm.docId" clearable filterable placeholder="全部 READY 资料" style="width: 320px">
              <el-option v-for="doc in readyDocs" :key="doc.id" :label="doc.title" :value="doc.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="限定知识库">
            <el-select v-model="debugForm.kbId" clearable filterable placeholder="全部知识库" style="width: 320px">
              <el-option v-for="base in bases" :key="base.id" :label="base.name" :value="base.id" />
            </el-select>
            <span class="hint inline">管理端调试为显式范围，不受知识库可见性限制；可与限定资料叠加</span>
          </el-form-item>
          <el-form-item label="通道参数">
            <div class="debug-params">
              <span>词项 TopK</span>
              <el-input-number v-model="debugForm.lexicalTopK" :min="1" :max="50" controls-position="right" placeholder="默认 20" />
              <span>向量 TopK</span>
              <el-input-number v-model="debugForm.vectorTopK" :min="1" :max="50" controls-position="right" placeholder="默认 20" />
              <span>融合 TopK</span>
              <el-input-number v-model="debugForm.fusionTopK" :min="1" :max="50" controls-position="right" placeholder="默认 8" />
              <span>最大距离</span>
              <el-input-number v-model="debugForm.maxDistance" :min="0" :max="2" :step="0.05" :precision="2" controls-position="right" placeholder="默认 0.35" />
            </div>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" :icon="Search" :loading="debugLoading" @click="handleDebug">开始检索</el-button>
            <span class="hint inline">留空的通道参数使用服务端配置默认值；最大距离仅 VECTOR / HYBRID 生效</span>
          </el-form-item>
        </el-form>

        <template v-if="debugResult">
          <el-alert v-if="debugResult.degraded" type="warning" :closable="false" show-icon style="margin-bottom: 12px"
            :title="degradedTitle(debugResult)" />
          <el-descriptions :column="4" border size="small" style="margin-bottom: 12px">
            <el-descriptions-item label="检索方式">{{ debugResult.mode }}</el-descriptions-item>
            <el-descriptions-item label="词项策略">{{ debugResult.lexicalStrategy }}</el-descriptions-item>
            <el-descriptions-item label="向量模型">{{ debugResult.embeddingModel || '未启用' }}</el-descriptions-item>
            <el-descriptions-item label="词项 / 向量通道">
              词项 {{ debugResult.lexicalAvailable ? '可用' : '不可用' }} · 向量 {{ debugResult.vectorAvailable ? '可用' : '不可用' }}
            </el-descriptions-item>
            <el-descriptions-item label="耗时">
              总 {{ debugResult.elapsedMs }} ms · 词项 {{ debugResult.lexicalElapsedMs }} ms · 向量 {{ debugResult.vectorElapsedMs }} ms
            </el-descriptions-item>
            <el-descriptions-item label="查询词元" :span="4">
              <el-tag v-for="token in debugResult.queryTokens" :key="token" size="small" type="info" style="margin: 0 4px 4px 0">
                {{ token }}
              </el-tag>
              <span v-if="!debugResult.queryTokens.length" class="muted">无</span>
            </el-descriptions-item>
          </el-descriptions>

          <h4 class="section-title">RRF 融合排序（{{ debugResult.fused.length }} 条）</h4>
          <el-table :data="debugResult.fused" border stripe size="small">
            <el-table-column label="#" type="index" width="50" />
            <el-table-column label="RRF" width="90">
              <template #default="{ row }">{{ row.rrfScore.toFixed(4) }}</template>
            </el-table-column>
            <el-table-column label="向量排名 / 词项排名" width="150">
              <template #default="{ row }">
                向量 {{ row.vectorRank ?? '-' }} / 词项 {{ row.lexicalRank ?? '-' }}
              </template>
            </el-table-column>
            <el-table-column label="资料 / 章节" min-width="200">
              <template #default="{ row }">
                <div>{{ row.title }} <span class="muted">#{{ row.chunkIndex + 1 }}</span></div>
                <div class="muted">{{ row.sectionPath || '-' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="内容" min-width="320">
              <template #default="{ row }"><div class="content-cell">{{ row.content }}</div></template>
            </el-table-column>
          </el-table>

          <h4 class="section-title">最终注入片段（{{ debugResult.selected.length }} 条 · 单资料最多 3 条、总字数不超 3000，不截断正文）</h4>
          <el-table :data="debugResult.selected" border stripe size="small">
            <el-table-column label="#" type="index" width="50" />
            <el-table-column label="RRF" width="90">
              <template #default="{ row }">{{ row.rrfScore.toFixed(4) }}</template>
            </el-table-column>
            <el-table-column label="资料 / 章节" min-width="200">
              <template #default="{ row }">
                <div>{{ row.title }} <span class="muted">#{{ row.chunkIndex + 1 }}</span></div>
                <div class="muted">{{ row.sectionPath || '-' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="内容" min-width="320">
              <template #default="{ row }"><div class="content-cell">{{ row.content }}</div></template>
            </el-table-column>
          </el-table>

          <h4 class="section-title">词项通道命中（{{ debugResult.lexicalHits.length }} 条）</h4>
          <el-table :data="debugResult.lexicalHits" border stripe size="small">
            <el-table-column label="排名" type="index" width="60" />
            <el-table-column :label="debugResult.lexicalStrategy === 'BM25' ? 'BM25 分' : 'ts_rank_cd'" width="100">
              <template #default="{ row }">{{ row.rank.toFixed(4) }}</template>
            </el-table-column>
            <el-table-column label="资料 / 章节" min-width="200">
              <template #default="{ row }">
                <div>{{ row.title }} <span class="muted">#{{ row.chunkIndex + 1 }}</span></div>
                <div class="muted">{{ row.sectionPath || '-' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="内容" min-width="320">
              <template #default="{ row }"><div class="content-cell">{{ row.content }}</div></template>
            </el-table-column>
          </el-table>

          <h4 class="section-title">向量通道命中（{{ debugResult.vectorHits.length }} 条）</h4>
          <el-table :data="debugResult.vectorHits" border stripe size="small">
            <el-table-column label="排名" type="index" width="60" />
            <el-table-column label="余弦距离" width="100">
              <template #default="{ row }">{{ row.distance.toFixed(4) }}</template>
            </el-table-column>
            <el-table-column label="资料 / 章节" min-width="200">
              <template #default="{ row }">
                <div>{{ row.title }} <span class="muted">#{{ row.chunkIndex + 1 }}</span></div>
                <div class="muted">{{ row.sectionPath || '-' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="内容" min-width="320">
              <template #default="{ row }"><div class="content-cell">{{ row.content }}</div></template>
            </el-table-column>
          </el-table>
        </template>
      </el-tab-pane>

      <!-- ==================== 评测与回归 ==================== -->
      <el-tab-pane label="评测与回归" name="evaluation">
        <KnowledgeEvaluationPanel :docs="docs" :bases="bases" />
      </el-tab-pane>
    </el-tabs>

    <!-- 上传登记 -->
    <el-dialog v-model="uploadDialogVisible" title="上传知识库资料" width="560px" destroy-on-close>
      <el-form label-width="100px">
        <el-form-item label="所属知识库" required>
          <el-select v-model="uploadForm.kbId" filterable placeholder="选择知识库" style="width: 100%">
            <el-option
              v-for="base in bases"
              :key="base.id"
              :label="`${base.name}${base.visibility === 'RESTRICTED' ? '（受限）' : ''}`"
              :value="base.id"
            />
          </el-select>
          <div class="hint">同一知识库内相同内容不允许重复上传；还没有知识库请先到「知识库」页签创建</div>
        </el-form-item>
        <el-form-item label="资料标题" required>
          <el-input v-model="uploadForm.title" maxlength="200" show-word-limit placeholder="展示为来源名，默认取文件名" />
        </el-form-item>
        <el-form-item label="选择文件" required>
          <el-upload
            ref="uploadRef"
            :auto-upload="false"
            :limit="1"
            accept=".txt,.md"
            :on-change="handleUploadFileChange"
            :on-remove="handleUploadFileRemove"
            :on-exceed="handleUploadExceed"
          >
            <el-button :icon="Upload">选择 TXT / MD 文件</el-button>
            <template #tip>
              <div class="hint">仅支持 .txt / .md，单文件 ≤ 10MB；选择后标题为空会自动填入文件名</div>
            </template>
          </el-upload>
        </el-form-item>
        <el-form-item label="政策生效时间">
          <el-date-picker
            v-model="uploadForm.effectiveAt"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            placeholder="可留空"
            style="width: 100%"
          />
        </el-form-item>
        <template v-if="uploadIsTxt">
          <el-form-item label="自定义分隔符">
            <el-input
              v-model="uploadForm.txtSeparator"
              maxlength="32"
              placeholder="可选，如 ==== 或 \n\n；按它强制切块边界"
            />
            <div class="hint">按分隔符强制断开切片（切片不跨分隔符）；支持 \n / \t 转义</div>
          </el-form-item>
          <el-form-item label="最大 token">
            <el-input-number
              v-model="uploadForm.maxTokens"
              :min="50"
              :max="2000"
              :step="50"
              controls-position="right"
              placeholder="可选，默认按字符预算"
              style="width: 100%"
            />
            <div class="hint">按 1 token ≈ 2 字符估算换算为单切片上限（50~2000）；留空使用默认值；与目标长度 / 最大长度互斥</div>
          </el-form-item>
        </template>
        <el-form-item label="切块预设">
          <el-select v-model="uploadForm.chunkPreset" style="width: 100%" @change="handleChunkPresetChange">
            <el-option label="默认（目标 400 / 上限 500 / 重叠 60 / 最小 50）" value="default" />
            <el-option label="长条款（目标 600 / 上限 1000 / 重叠 100 / 最小 60）" value="long" />
            <el-option label="短问答 FAQ（目标 200 / 上限 300 / 重叠 0 / 最小 30）" value="faq" />
            <el-option label="表格多（目标 800 / 上限 1200 / 重叠 80 / 最小 80）" value="table" />
            <el-option label="自定义" value="custom" />
          </el-select>
          <div class="hint">切块参数按每篇资料保存，不会随以后调整全局默认值而变化</div>
        </el-form-item>
        <el-form-item label="切块参数">
          <div class="chunk-grid">
            <el-input-number
              v-model="uploadForm.targetChars"
              :min="50"
              :max="2000"
              :step="50"
              controls-position="right"
              placeholder="目标 400"
              :disabled="!uploadChunkEditable"
            />
            <el-input-number
              v-model="uploadForm.maxChars"
              :min="100"
              :max="4000"
              :step="100"
              controls-position="right"
              placeholder="上限 500"
              :disabled="!uploadChunkEditable"
            />
            <el-input-number
              v-model="uploadForm.overlapChars"
              :min="0"
              :max="500"
              :step="10"
              controls-position="right"
              placeholder="重叠 60"
              :disabled="!uploadChunkEditable"
            />
            <el-input-number
              v-model="uploadForm.minChars"
              :min="0"
              :max="500"
              :step="10"
              controls-position="right"
              placeholder="最小 50"
              :disabled="!uploadChunkEditable"
            />
          </div>
          <div class="hint">依次为：单切片目标长度 / 最大长度 / 相邻重叠 / 末片合并最小长度（字）；需满足目标 ≤ 上限、重叠 &lt; 目标、最小 ≤ 目标</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="uploadDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="uploadLoading" @click="handleSubmitUpload">上传并登记</el-button>
      </template>
    </el-dialog>

    <!-- 新建 / 编辑知识库 -->
    <el-dialog v-model="baseDialogVisible" :title="baseForm.id ? '编辑知识库' : '新建知识库'" width="520px" destroy-on-close>
      <el-form label-width="100px">
        <el-form-item label="名称" required>
          <el-input v-model="baseForm.name" maxlength="100" show-word-limit placeholder="如：平台政策知识库" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="baseForm.description" type="textarea" :rows="2" maxlength="500" show-word-limit placeholder="可选" />
        </el-form-item>
        <el-form-item label="可见性" required>
          <el-radio-group v-model="baseForm.visibility">
            <el-radio value="PUBLIC">所有用户可检索</el-radio>
            <el-radio value="RESTRICTED">仅所有者与授权用户</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="baseForm.visibility === 'RESTRICTED'" label="授权用户 ID">
          <el-input v-model="baseForm.userIdsText" placeholder="多个用户 ID 用逗号分隔，如 2,15" />
          <div class="hint">创建者（所有者）始终可见，无需填写；此处为额外授权的用户 ID</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="baseDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="baseSaving" @click="handleSubmitBase">保存</el-button>
      </template>
    </el-dialog>

    <!-- 修改切块参数并重新切块 -->
    <el-dialog v-model="chunkDialogVisible" title="修改切块参数并重新切块" width="520px" destroy-on-close>
      <el-form label-width="110px">
        <el-form-item label="资料标题">
          <span>{{ detail?.title }}</span>
        </el-form-item>
        <el-form-item label="目标长度（字）">
          <el-input-number v-model="chunkEditForm.targetChars" :min="50" :max="2000" :step="50" controls-position="right" style="width: 100%" />
        </el-form-item>
        <el-form-item label="最大长度（字）">
          <el-input-number v-model="chunkEditForm.maxChars" :min="100" :max="4000" :step="100" controls-position="right" style="width: 100%" />
        </el-form-item>
        <el-form-item label="相邻重叠（字）">
          <el-input-number v-model="chunkEditForm.overlapChars" :min="0" :max="500" :step="10" controls-position="right" style="width: 100%" />
        </el-form-item>
        <el-form-item label="末片最小（字）">
          <el-input-number v-model="chunkEditForm.minChars" :min="0" :max="500" :step="10" controls-position="right" style="width: 100%" />
        </el-form-item>
        <div class="hint">提交后用已保存的归一化原文（没有则回源文件）重新切块并重新向量化，成功前保留旧切片；需满足目标 ≤ 上限、重叠 &lt; 目标、最小 ≤ 目标。</div>
      </el-form>
      <template #footer>
        <el-button @click="chunkDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="chunkEditLoading" @click="handleSubmitChunkConfig">提交并重新切块</el-button>
      </template>
    </el-dialog>

    <!-- 资料详情 -->
    <el-drawer v-model="detailVisible" :title="detail?.title || '资料详情'" size="60%">
      <template v-if="detail">
        <el-descriptions :column="3" border size="small">
          <el-descriptions-item label="所属知识库">
            {{ detail.kbName || (detail.kbId ? `#${detail.kbId}` : '-') }}
          </el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="statusTagType(detail.status)" size="small">{{ statusText(detail) }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="切片数">{{ detail.chunkCount }}</el-descriptions-item>
          <el-descriptions-item label="当前可检索">{{ detail.searchable ? '是' : '否' }}</el-descriptions-item>
          <el-descriptions-item label="文件名" :span="2">{{ detail.fileName }}</el-descriptions-item>
          <el-descriptions-item label="大小">{{ formatSize(detail.fileSize) }}</el-descriptions-item>
          <el-descriptions-item label="向量模型" :span="2">
            {{ detail.embeddingModel || '-' }}
            <el-tag v-if="detail.stale" type="warning" size="small" style="margin-left: 6px">模型已切换</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="生效时间">{{ formatDateTime(detail.effectiveAt) }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.errorMessage" label="失败原因" :span="3">
            <span class="danger-text">{{ detail.errorMessage }}</span>
            <el-button
              v-if="detail.errorCode === 'EMBED_NOT_CONFIGURED'"
              link
              type="primary"
              size="small"
              @click="goEmbeddingConfig"
            >
              去配置向量模型
            </el-button>
          </el-descriptions-item>
          <el-descriptions-item
            v-if="detail.fileExt === 'txt' && (detail.txtSeparator || detail.maxTokens)"
            label="TXT 切块选项"
            :span="3"
          >
            <span>分隔符：<span class="mono">{{ formatSeparator(detail.txtSeparator) }}</span></span>
            <span style="margin-left: 16px">最大 token：{{ detail.maxTokens ?? '默认' }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="切块参数" :span="3">
            <span>目标 {{ detail.targetChars }} 字 / 上限 {{ detail.maxChars }} 字 / 重叠 {{ detail.overlapChars }} 字 / 末片最小 {{ detail.minChars }} 字</span>
            <el-button
              v-permission="'ai:knowledge:update'"
              link
              type="primary"
              size="small"
              :disabled="detail.status !== 'READY' && detail.status !== 'FAILED'"
              @click="openChunkConfigDialog"
            >
              修改并重新切块
            </el-button>
          </el-descriptions-item>
        </el-descriptions>

        <h4 class="section-title">归一化 Markdown 预览（前 2000 字）</h4>
        <pre class="md-preview">{{ detail.rawTextPreview || '（尚无归一化结果：资料尚未处理成功）' }}</pre>

        <h4 class="section-title">切片列表（共 {{ detail.chunkTotal }} 片）</h4>
        <el-table :data="detail.chunks" border stripe size="small">
          <el-table-column label="#" width="60">
            <template #default="{ row }">{{ row.chunkIndex + 1 }}</template>
          </el-table-column>
          <el-table-column label="章节路径" min-width="180">
            <template #default="{ row }">{{ row.sectionPath || '-' }}</template>
          </el-table-column>
          <el-table-column label="内容（前 300 字）" min-width="320">
            <template #default="{ row }"><div class="content-cell">{{ row.content }}</div></template>
          </el-table-column>
        </el-table>
        <div class="pager">
          <el-pagination
            v-model:current-page="detailPage"
            v-model:page-size="detailSize"
            :total="detail.chunkTotal"
            :page-sizes="[10, 20, 50, 100]"
            layout="total, sizes, prev, pager, next"
            small
            @current-change="loadDetailChunks"
            @size-change="handleDetailSizeChange"
          />
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type UploadFile, type UploadInstance, type UploadRawFile } from 'element-plus'
import { Plus, Refresh, RefreshRight, Search, Upload } from '@element-plus/icons-vue'
import {
  createKnowledgeBase,
  debugKnowledgeSearch,
  deleteKnowledgeBase,
  deleteKnowledgeDoc,
  getKnowledgeBaseList,
  getKnowledgeDocDetail,
  getKnowledgeDocList,
  reembedKnowledgeDocs,
  reparseKnowledgeDoc,
  reprocessKnowledgeDoc,
  stopKnowledgeDoc,
  updateKnowledgeBase,
  updateKnowledgeChunkConfig,
  uploadKnowledgeDoc,
  type KnowledgeBaseVO,
  type KnowledgeDebugRequest,
  type KnowledgeDebugResult,
  type KnowledgeDetail,
  type KnowledgeDoc
} from '@/api/ai'
import { uploadFile } from '@/api/file'
import KnowledgeEvaluationPanel from './components/KnowledgeEvaluationPanel.vue'

const activeTab = ref<'bases' | 'docs' | 'debug' | 'evaluation'>('bases')
const router = useRouter()

// ==================== 知识库管理 ====================

const bases = ref<KnowledgeBaseVO[]>([])
const baseLoading = ref(false)
const baseSaving = ref(false)
const baseDialogVisible = ref(false)
const kbFilter = ref<number | undefined>(undefined)
const baseForm = reactive({
  id: undefined as number | undefined,
  name: '',
  description: '',
  visibility: 'PUBLIC' as 'PUBLIC' | 'RESTRICTED',
  userIdsText: ''
})

async function loadBases() {
  baseLoading.value = true
  try {
    const res = await getKnowledgeBaseList()
    bases.value = res.data
    if (kbFilter.value != null && !bases.value.some((b) => b.id === kbFilter.value)) {
      kbFilter.value = undefined
    }
  } finally {
    baseLoading.value = false
  }
}

function openBaseDialog(row?: KnowledgeBaseVO) {
  baseForm.id = row?.id
  baseForm.name = row?.name ?? ''
  baseForm.description = row?.description ?? ''
  baseForm.visibility = (row?.visibility === 'RESTRICTED' ? 'RESTRICTED' : 'PUBLIC')
  baseForm.userIdsText = row?.grantUserIds?.join(', ') ?? ''
  baseDialogVisible.value = true
}

function parseUserIds(text: string) {
  const ids = text.split(/[,，\s]+/).map((s) => s.trim()).filter(Boolean).map((s) => Number(s))
  if (ids.some((n) => !Number.isInteger(n) || n <= 0)) return null
  return [...new Set(ids)]
}

async function handleSubmitBase() {
  if (!baseForm.name.trim()) {
    ElMessage.warning('请填写知识库名称')
    return
  }
  let userIds: number[] = []
  if (baseForm.visibility === 'RESTRICTED') {
    const parsed = parseUserIds(baseForm.userIdsText)
    if (!parsed) {
      ElMessage.warning('授权用户 ID 必须是正整数，多个用逗号分隔')
      return
    }
    userIds = parsed
  }
  baseSaving.value = true
  try {
    const payload = {
      ...(baseForm.id ? { id: baseForm.id } : {}),
      name: baseForm.name.trim(),
      description: baseForm.description.trim() || undefined,
      visibility: baseForm.visibility,
      ...(baseForm.visibility === 'RESTRICTED' ? { userIds } : {})
    }
    if (baseForm.id) {
      await updateKnowledgeBase(payload)
      ElMessage.success('知识库已更新')
    } else {
      await createKnowledgeBase(payload)
      ElMessage.success('知识库已创建')
    }
    baseDialogVisible.value = false
    await loadBases()
  } finally {
    baseSaving.value = false
  }
}

async function handleDeleteBase(row: KnowledgeBaseVO) {
  await ElMessageBox.confirm(`删除知识库「${row.name}」？仅当库内没有资料时可删除，授权关系会一并清理。`, '删除知识库', {
    type: 'warning'
  })
  await deleteKnowledgeBase(row.id)
  ElMessage.success('知识库已删除')
  if (kbFilter.value === row.id) kbFilter.value = undefined
  await loadBases()
  await loadDocs()
}

// ==================== 资料列表 ====================

const loading = ref(false)
const reembedLoading = ref(false)
const docs = ref<KnowledgeDoc[]>([])
const statusFilter = ref('')
const staleOnly = ref(false)
let pollTimer: number | undefined

const readyDocs = computed(() => docs.value.filter((d) => d.status === 'READY'))
const staleCount = computed(() => docs.value.filter((d) => d.stale).length)
const filteredDocs = computed(() =>
  docs.value.filter((d) => {
    if (statusFilter.value && d.status !== statusFilter.value) return false
    if (staleOnly.value && !d.stale) return false
    return true
  })
)

async function loadDocs(silent = false) {
  if (!silent) loading.value = true
  try {
    const res = await getKnowledgeDocList(kbFilter.value || undefined)
    docs.value = res.data
  } finally {
    if (!silent) loading.value = false
  }
}

function startPolling() {
  stopPolling()
  pollTimer = window.setInterval(() => {
    if (docs.value.some((d) => d.status === 'PENDING' || d.status === 'PROCESSING')) {
      loadDocs(true).catch(() => {})
    }
  }, 2000)
}

function stopPolling() {
  if (pollTimer) {
    window.clearInterval(pollTimer)
    pollTimer = undefined
  }
}

async function handleReprocess(row: KnowledgeDoc) {
  await ElMessageBox.confirm(
    `重新处理「${row.title}」？切块配置未变化时只重算向量，配置变化或没有切片时按原文重新切块。`,
    '重新处理',
    { type: 'warning' }
  )
  await reprocessKnowledgeDoc(row.id)
  ElMessage.success('已提交，等待后台处理')
  await loadDocs()
}

async function handleStop(row: KnowledgeDoc) {
  await ElMessageBox.confirm(
    `停止处理「${row.title}」？当前批次完成后停止、不写入本次新切片；已有旧切片会保留。`,
    '停止处理',
    { type: 'warning' }
  )
  const res = await stopKnowledgeDoc(row.id)
  ElMessage.success(res.data.status === 'READY' ? '已停止，保留原切片' : '已停止，资料标记为失败')
  await loadDocs()
}

async function handleReparse(row: KnowledgeDoc) {
  await ElMessageBox.confirm(
    `重解析「${row.title}」？将重新读取原始文件、归一化并切块后重新向量化（会覆盖当前切片，失败时保留原切片）。`,
    '重解析',
    { type: 'warning' }
  )
  await reparseKnowledgeDoc(row.id)
  ElMessage.success('已提交，等待后台处理')
  await loadDocs()
}

async function handleReembedAll() {
  await ElMessageBox.confirm(
    '把所有「向量模型与当前启用的 EMBEDDING 模型不一致」的 READY/FAILED 资料重新向量化（只重算向量，不重新切块）？',
    '重新向量化过期资料',
    { type: 'warning' }
  )
  reembedLoading.value = true
  try {
    const res = await reembedKnowledgeDocs(undefined, kbFilter.value || undefined)
    ElMessage.success(res.data.queued > 0 ? `已提交 ${res.data.queued} 份资料` : '没有需要重新向量化的资料')
    await loadDocs()
  } finally {
    reembedLoading.value = false
  }
}

async function handleReembedRow(row: KnowledgeDoc) {
  await ElMessageBox.confirm(
    `只重新计算「${row.title}」的切片向量（不重新切块）？`,
    '重新向量化',
    { type: 'warning' }
  )
  const res = await reembedKnowledgeDocs([row.id])
  ElMessage.success(res.data.queued > 0 ? '已提交，等待后台处理' : '该资料当前不可重新向量化（需为已完成 / 失败且已有切片）')
  await loadDocs()
}

function goEmbeddingConfig() {
  router.push('/platform/ai-provider')
}

async function handleDelete(row: KnowledgeDoc) {
  await ElMessageBox.confirm(`删除资料「${row.title}」及其全部切片（不删除文件服务里的源文件）？`, '删除资料', {
    type: 'warning'
  })
  await deleteKnowledgeDoc(row.id)
  ElMessage.success('已删除')
  await loadDocs()
}

// ==================== 上传登记 ====================

const uploadDialogVisible = ref(false)
const uploadLoading = ref(false)
const uploadRef = ref<UploadInstance>()
const uploadFileObj = ref<File | null>(null)
const CHUNK_PRESETS: Record<string, { targetChars?: number; maxChars?: number; overlapChars?: number; minChars?: number }> = {
  default: {},
  long: { targetChars: 600, maxChars: 1000, overlapChars: 100, minChars: 60 },
  faq: { targetChars: 200, maxChars: 300, overlapChars: 0, minChars: 30 },
  table: { targetChars: 800, maxChars: 1200, overlapChars: 80, minChars: 80 },
  custom: { targetChars: 400, maxChars: 500, overlapChars: 60, minChars: 50 }
}

const uploadForm = reactive({
  kbId: undefined as number | undefined,
  title: '',
  effectiveAt: '' as string,
  txtSeparator: '',
  maxTokens: undefined as number | undefined,
  chunkPreset: 'default' as string,
  targetChars: undefined as number | undefined,
  maxChars: undefined as number | undefined,
  overlapChars: undefined as number | undefined,
  minChars: undefined as number | undefined
})

const uploadIsTxt = computed(() => {
  const name = uploadFileObj.value?.name || ''
  return name.slice(name.lastIndexOf('.') + 1).toLowerCase() === 'txt'
})

const uploadChunkEditable = computed(() => uploadForm.chunkPreset === 'custom')

function handleChunkPresetChange(value: string) {
  const preset = CHUNK_PRESETS[value] || {}
  uploadForm.targetChars = preset.targetChars
  uploadForm.maxChars = preset.maxChars
  uploadForm.overlapChars = preset.overlapChars
  uploadForm.minChars = preset.minChars
}

function openUploadDialog() {
  uploadForm.kbId = kbFilter.value ?? bases.value.find((b) => b.visibility === 'PUBLIC')?.id ?? bases.value[0]?.id
  uploadForm.title = ''
  uploadForm.effectiveAt = ''
  uploadForm.txtSeparator = ''
  uploadForm.maxTokens = undefined
  uploadForm.chunkPreset = 'default'
  handleChunkPresetChange('default')
  uploadFileObj.value = null
  uploadDialogVisible.value = true
}

function handleUploadFileChange(uploadItem: UploadFile) {
  uploadFileObj.value = uploadItem.raw || null
  if (!uploadForm.title && uploadItem.name) {
    uploadForm.title = uploadItem.name.replace(/\.[^.]+$/, '')
  }
}

function handleUploadFileRemove() {
  uploadFileObj.value = null
}

function handleUploadExceed(files: File[]) {
  uploadRef.value?.clearFiles()
  const file = files[0]
  if (!file) return
  uploadRef.value?.handleStart(file as UploadRawFile)
}

async function handleSubmitUpload() {
  if (uploadForm.kbId == null) {
    ElMessage.warning('请先选择所属知识库（还没有知识库请先在「知识库」页签创建）')
    return
  }
  if (!uploadForm.title.trim()) {
    ElMessage.warning('请填写资料标题')
    return
  }
  if (!uploadFileObj.value) {
    ElMessage.warning('请选择 TXT / MD 文件')
    return
  }
  const name = uploadFileObj.value.name
  const ext = name.slice(name.lastIndexOf('.') + 1).toLowerCase()
  if (!['txt', 'md'].includes(ext)) {
    ElMessage.warning('仅支持 .txt / .md 文件')
    return
  }
  if (
    ext === 'txt' &&
    uploadForm.maxTokens != null &&
    (uploadForm.targetChars != null || uploadForm.maxChars != null)
  ) {
    ElMessage.warning('TXT 填写最大 token 时，不要再填写目标长度 / 最大长度')
    return
  }
  uploadLoading.value = true
  try {
    const info = await uploadFile(uploadFileObj.value, 'ai-policy')
    const res = await uploadKnowledgeDoc({
      kbId: uploadForm.kbId,
      title: uploadForm.title.trim(),
      fileId: info.fileId,
      effectiveAt: uploadForm.effectiveAt || undefined,
      ...(ext === 'txt'
        ? {
            txtSeparator: uploadForm.txtSeparator.trim() || undefined,
            maxTokens: uploadForm.maxTokens ?? undefined
          }
        : {}),
      targetChars: uploadForm.targetChars ?? undefined,
      maxChars: uploadForm.maxChars ?? undefined,
      overlapChars: uploadForm.overlapChars ?? undefined,
      minChars: uploadForm.minChars ?? undefined
    })
    ElMessage.success(`已登记（docId=${res.data.docId}），等待后台处理`)
    uploadDialogVisible.value = false
    await Promise.all([loadDocs(), loadBases()])
  } finally {
    uploadLoading.value = false
  }
}

// ==================== 修改切块参数 ====================

const chunkDialogVisible = ref(false)
const chunkEditLoading = ref(false)
const chunkEditForm = reactive({
  targetChars: 400,
  maxChars: 500,
  overlapChars: 60,
  minChars: 50
})

function openChunkConfigDialog() {
  const current = detail.value
  if (!current) return
  chunkEditForm.targetChars = current.targetChars
  chunkEditForm.maxChars = current.maxChars
  chunkEditForm.overlapChars = current.overlapChars
  chunkEditForm.minChars = current.minChars
  chunkDialogVisible.value = true
}

async function handleSubmitChunkConfig() {
  const current = detail.value
  if (!current) return
  if (chunkEditForm.targetChars > chunkEditForm.maxChars) {
    ElMessage.warning('目标长度不能大于最大长度')
    return
  }
  if (chunkEditForm.overlapChars >= chunkEditForm.targetChars) {
    ElMessage.warning('重叠长度必须小于目标长度')
    return
  }
  if (chunkEditForm.minChars > chunkEditForm.targetChars) {
    ElMessage.warning('末片最小长度不能大于目标长度')
    return
  }
  chunkEditLoading.value = true
  try {
    await updateKnowledgeChunkConfig({
      id: current.id,
      targetChars: chunkEditForm.targetChars,
      maxChars: chunkEditForm.maxChars,
      overlapChars: chunkEditForm.overlapChars,
      minChars: chunkEditForm.minChars
    })
    ElMessage.success('已提交，等待后台重新切块')
    chunkDialogVisible.value = false
    await Promise.all([loadDocs(), loadDetailChunks()])
  } finally {
    chunkEditLoading.value = false
  }
}

// ==================== 资料详情 ====================

const detailVisible = ref(false)
const detail = ref<KnowledgeDetail | null>(null)
const detailPage = ref(1)
const detailSize = ref(20)

async function openDetail(row: KnowledgeDoc) {
  currentDetailId.value = row.id
  detailPage.value = 1
  detailSize.value = 20
  detailVisible.value = true
  detail.value = null
  await loadDetailChunks()
}

async function loadDetailChunks() {
  const id = currentDetailId.value
  if (!id || !detailVisible.value) return
  const res = await getKnowledgeDocDetail(id, detailPage.value, detailSize.value)
  detail.value = res.data
}

const currentDetailId = ref<number | undefined>(undefined)

async function handleDetailSizeChange() {
  detailPage.value = 1
  await loadDetailChunks()
}

// ==================== 检索调试 ====================

const debugLoading = ref(false)
const debugResult = ref<KnowledgeDebugResult | null>(null)
const debugForm = reactive({
  query: '',
  mode: 'HYBRID',
  lexicalStrategy: '',
  docId: undefined as number | undefined,
  kbId: undefined as number | undefined,
  lexicalTopK: undefined as number | undefined,
  vectorTopK: undefined as number | undefined,
  fusionTopK: undefined as number | undefined,
  maxDistance: undefined as number | undefined
})

async function handleDebug() {
  if (!debugForm.query.trim()) {
    ElMessage.warning('请输入检索内容')
    return
  }
  const payload: KnowledgeDebugRequest = {
    query: debugForm.query.trim(),
    mode: debugForm.mode
  }
  if (debugForm.lexicalStrategy) payload.lexicalStrategy = debugForm.lexicalStrategy
  if (debugForm.docId != null) payload.docId = debugForm.docId
  if (debugForm.kbId != null) payload.kbId = debugForm.kbId
  if (debugForm.lexicalTopK != null) payload.lexicalTopK = debugForm.lexicalTopK
  if (debugForm.vectorTopK != null) payload.vectorTopK = debugForm.vectorTopK
  if (debugForm.fusionTopK != null) payload.fusionTopK = debugForm.fusionTopK
  if (debugForm.maxDistance != null) payload.maxDistance = debugForm.maxDistance
  debugLoading.value = true
  try {
    const res = await debugKnowledgeSearch(payload)
    debugResult.value = res.data
  } finally {
    debugLoading.value = false
  }
}

// ==================== 展示工具 ====================

const DEGRADE_REASON_LABELS: Record<string, string> = {
  NO_EMBEDDING_MODEL: '未启用向量模型',
  PROVIDER_UNAVAILABLE: '向量模型所属提供商不可用',
  QUERY_EMBED_FAILED: '查询向量化失败（超时 / 异常）',
  VECTOR_SEARCH_FAILED: '向量检索 SQL 执行失败',
  LEXICAL_TOKENIZE_FAILED: '查询分词失败',
  LEXICAL_SEARCH_FAILED: '词项检索 SQL 执行失败'
}

function degradedTitle(result: KnowledgeDebugResult) {
  const parts: string[] = []
  if (result.lexicalError) parts.push(`词项通道不可用（${DEGRADE_REASON_LABELS[result.lexicalError] ?? result.lexicalError}）`)
  if (result.vectorError) parts.push(`向量通道不可用（${DEGRADE_REASON_LABELS[result.vectorError] ?? result.vectorError}）`)
  return parts.length ? `通道降级：${parts.join('；')}` : '通道降级'
}

function statusText(row: Pick<KnowledgeDoc, 'status' | 'processedChunks' | 'totalChunks'>) {
  if (row.status === 'PROCESSING') {
    return row.totalChunks > 0 ? `处理中 ${row.processedChunks}/${row.totalChunks}` : '处理中'
  }
  return statusLabel(row.status)
}

function formatSeparator(value: string | null | undefined) {
  if (!value) return '-'
  return value.replace(/\n/g, '\\n').replace(/\t/g, '\\t').replace(/\r/g, '\\r')
}

function statusLabel(status: string) {
  switch (status) {
    case 'PENDING':
      return '排队中'
    case 'PROCESSING':
      return '处理中'
    case 'READY':
      return '已完成'
    case 'FAILED':
      return '失败'
    default:
      return status
  }
}

function statusTagType(status: string) {
  switch (status) {
    case 'READY':
      return 'success'
    case 'FAILED':
      return 'danger'
    case 'PROCESSING':
      return 'warning'
    default:
      return 'info'
  }
}

function formatDateTime(value?: string | null) {
  return value ? value.replace('T', ' ').slice(0, 19) : '-'
}

function formatSize(size?: number | null) {
  if (!size) return '0 B'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(2)} MB`
}

onMounted(async () => {
  await loadBases()
  await loadDocs()
  startPolling()
})

onBeforeUnmount(() => {
  stopPolling()
})
</script>

<style scoped>
.chunk-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  width: 100%;
}
.page-container {
  padding: 16px;
}

.toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.hint.inline {
  margin-left: 8px;
}

.muted {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}

.danger-text {
  color: var(--el-color-danger);
}

.empty {
  padding: 24px 0;
  color: var(--el-text-color-secondary);
}

.debug-form {
  margin-bottom: 8px;
}

.debug-params {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 13px;
}

.debug-params .el-input-number {
  width: 120px;
}

.section-title {
  margin: 16px 0 8px;
  font-size: 14px;
  font-weight: 600;
}

.content-cell {
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 140px;
  overflow-y: auto;
  font-size: 12px;
  line-height: 1.6;
}

.md-preview {
  max-height: 320px;
  overflow-y: auto;
  padding: 12px;
  background: var(--el-fill-color-light);
  border-radius: 4px;
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 12px;
  line-height: 1.6;
}

.pager {
  margin-top: 12px;
  display: flex;
  justify-content: flex-end;
}
</style>