/**
 * 知识库评测自定义用例导入：模板下载、Excel（.xlsx）解析全部在浏览器完成，
 * 后端仍然只接收既有的 suiteJson 字符串（不新增文件上传与解析接口）。
 */
import { sha256 as nobleSha256 } from '@noble/hashes/sha256'

export interface ChatHistoryTurnPayload {
  userContent: string
  assistantContent: string
}

export interface EvaluationEvidencePayload {
  sections: string[]
  quotes: string[]
}

export interface EvaluationSuiteCasePayload {
  id: string
  category: string
  question: string
  history: ChatHistoryTurnPayload[]
  expectedIntents: string[]
  needRetrieval: boolean
  expectation: string
  evidence: EvaluationEvidencePayload[]
  answerPatterns: string[]
  forbiddenPatterns: string[]
}

export interface ImportedEvaluationCase extends EvaluationSuiteCasePayload {
  /** Excel 行号（表头第 1 行，数据从第 2 行开始），仅用于预览与错误提示 */
  rowNo: number
}

export interface ImportedEvaluationSuite {
  version: string
  source: string
  /** 模板可留空；提交时按评测范围自动补全 */
  sourceSha256: string
  cases: ImportedEvaluationCase[]
  errors: string[]
}

export interface BuildSuiteOptions {
  /** DOC 单篇评测时传当前所选资料的 contentHash，用于自动回填 sourceSha256 */
  docContentHash?: string | null
}

const HEADERS = {
  id: ['用例ID', '用例id', 'id'],
  category: ['分类', 'category'],
  question: ['问题', 'question'],
  history: ['历史对话', 'history'],
  expectedIntents: ['期望意图', 'expectedIntents'],
  needRetrieval: ['需要检索', 'needRetrieval'],
  expectation: ['期望结果', 'expectation'],
  evidence: ['证据标注', '证据', 'evidence'],
  answerPatterns: ['回答正则', 'answerPatterns'],
  forbiddenPatterns: ['禁止正则', 'forbiddenPatterns']
}

const TEMPLATE_HEADERS = [
  '用例ID',
  '分类',
  '问题',
  '历史对话',
  '期望意图',
  '需要检索',
  '期望结果',
  '证据标注',
  '回答正则',
  '禁止正则'
]

const CASE_ID_PATTERN = /^[a-z0-9-]+$/
const SHA256_PATTERN = /^[a-f0-9]{64}$/
const EXPECTATIONS = ['ANSWER', 'REFUSE', 'GENERAL']

function normalizeHeader(value: string): string {
  return value
    .replace(/[*＊]/g, '')
    .replace(/[（(][^）)]*[）)]/g, '')
    .replace(/\s+/g, '')
    .trim()
    .toLowerCase()
}

function pickColumn(raw: Record<string, unknown>, aliases: string[]): string {
  const entries = Object.entries(raw)
  for (const alias of aliases) {
    const target = normalizeHeader(alias)
    const hit = entries.find(([key]) => normalizeHeader(key) === target)
    if (hit) {
      const value = hit[1]
      return value === null || value === undefined ? '' : String(value).trim()
    }
  }
  return ''
}

function splitList(value: string): string[] {
  return value
    .split(/[,，、;；\s]+/)
    .map((item) => item.trim())
    .filter(Boolean)
}

function splitPipeList(value: string): string[] {
  return value
    .split(/[|｜]/)
    .map((item) => item.trim())
    .filter(Boolean)
}

function parseBoolean(value: string, fallback: boolean): { value: boolean; error?: string } {
  if (!value) return { value: fallback }
  const normalized = value.trim().toLowerCase()
  if (['是', 'true', '1', 'yes', 'y'].includes(normalized)) return { value: true }
  if (['否', 'false', '0', 'no', 'n'].includes(normalized)) return { value: false }
  return { value: fallback, error: `需要检索只能填 是/否（当前为“${value}”）` }
}

function parseHistory(value: string): { turns: ChatHistoryTurnPayload[]; error?: string } {
  if (!value.trim()) return { turns: [] }
  const turns: ChatHistoryTurnPayload[] = []
  for (const rawLine of value.split(/\r?\n/)) {
    const line = rawLine.trim()
    if (!line || /^[-—=]{2,}$/.test(line)) continue
    const userMatch = line.match(/^(用户|user)\s*[:：]\s*(.*)$/i)
    if (userMatch) {
      turns.push({ userContent: userMatch[2].trim(), assistantContent: '' })
      continue
    }
    const assistantMatch = line.match(/^(助手|assistant)\s*[:：]\s*(.*)$/i)
    if (assistantMatch) {
      if (!turns.length) return { turns: [], error: '历史对话必须先写“用户：...”再写“助手：...”' }
      const last = turns[turns.length - 1]
      last.assistantContent = last.assistantContent
        ? `${last.assistantContent}\n${assistantMatch[2].trim()}`
        : assistantMatch[2].trim()
      continue
    }
    // 没有前缀的行视为上一条消息的换行续写
    if (!turns.length) return { turns: [], error: '历史对话需以“用户：...”开头，每轮包含用户提问与助手回答' }
    const last = turns[turns.length - 1]
    if (last.assistantContent) {
      last.assistantContent = `${last.assistantContent}\n${line}`
    } else {
      last.userContent = last.userContent ? `${last.userContent}\n${line}` : line
    }
  }
  if (!turns.length) return { turns: [], error: '历史对话格式不正确，需以“用户：...”开头' }
  return { turns }
}

function parseEvidence(value: string): { evidence: EvaluationEvidencePayload[]; error?: string } {
  if (!value.trim()) return { evidence: [] }
  const evidence: EvaluationEvidencePayload[] = []
  for (const rawLine of value.split(/\r?\n/)) {
    const line = rawLine.trim()
    if (!line) continue
    const match = line.match(/^(.+?)\s*(?:=>|->|→)\s*(.+)$/)
    if (!match) {
      return { evidence: [], error: `证据标注格式应为“章节1|章节2 => 原文1|原文2”（当前行：${line}）` }
    }
    const sections = splitPipeList(match[1])
    const quotes = splitPipeList(match[2])
    if (!sections.length || !quotes.length) {
      return { evidence: [], error: `证据标注的章节与原文不能为空（当前行：${line}）` }
    }
    evidence.push({ sections, quotes })
  }
  return { evidence }
}

function parsePatterns(value: string): { patterns: string[]; error?: string } {
  const patterns: string[] = []
  for (const rawLine of value.split(/\r?\n/)) {
    const pattern = rawLine.trim()
    if (!pattern) continue
    try {
      // 浏览器先校验一次，避免录错正则直到后端启动前才报错
      new RegExp(pattern)
      patterns.push(pattern)
    } catch {
      return { patterns: [], error: `正则表达式不合法：${pattern}` }
    }
  }
  return { patterns }
}

/** 读取“套件信息”sheet：A 列字段、B 列值。字段缺省时返回空串，提交前再补默认值。 */
function parseMetaSheet(rows: unknown[][]): Record<string, string> {
  const meta: Record<string, string> = {}
  for (const row of rows) {
    if (!Array.isArray(row)) continue
    const key = String(row[0] ?? '').trim()
    const value = String(row[1] ?? '').trim()
    if (!key || ['字段', 'field', 'key'].includes(key.toLowerCase())) continue
    meta[key.toLowerCase()] = value
  }
  return meta
}

function findCaseSheetName(sheetNames: string[]): string | undefined {
  return sheetNames.find((name) => name.trim() === '用例')
    ?? sheetNames.find((name) => name.trim().toLowerCase() !== '套件信息' && name.trim().toLowerCase() !== '填写说明')
}

function toCaseRow(raw: Record<string, unknown>, rowNo: number, errors: string[]): ImportedEvaluationCase | null {
  const rowErrors: string[] = []
  const id = pickColumn(raw, HEADERS.id)
  const category = pickColumn(raw, HEADERS.category) || 'CUSTOM'
  const question = pickColumn(raw, HEADERS.question)
  const historyText = pickColumn(raw, HEADERS.history)
  const expectedIntents = splitList(pickColumn(raw, HEADERS.expectedIntents))
  const needRetrievalText = pickColumn(raw, HEADERS.needRetrieval)
  const expectation = pickColumn(raw, HEADERS.expectation).toUpperCase()
  const evidenceText = pickColumn(raw, HEADERS.evidence)
  const answerPatternsText = pickColumn(raw, HEADERS.answerPatterns)
  const forbiddenPatternsText = pickColumn(raw, HEADERS.forbiddenPatterns)

  if (!id) rowErrors.push('用例ID为空')
  else if (!CASE_ID_PATTERN.test(id)) rowErrors.push(`用例ID只能包含小写字母、数字和连字符（${id}）`)
  if (!question) rowErrors.push('问题为空')
  if (!expectedIntents.length) rowErrors.push('期望意图为空（如 POLICY，多个用逗号分隔）')
  if (!EXPECTATIONS.includes(expectation)) {
    rowErrors.push(`期望结果必须是 ANSWER / REFUSE / GENERAL（当前为“${expectation || '空'}”）`)
  }

  const parsedExpectation = EXPECTATIONS.includes(expectation) ? expectation : 'ANSWER'
  const retrievalEnabled = parseBoolean(needRetrievalText, parsedExpectation === 'ANSWER')
  if (retrievalEnabled.error) rowErrors.push(retrievalEnabled.error)

  const history = parseHistory(historyText)
  if (history.error) rowErrors.push(history.error)

  const evidence = parseEvidence(evidenceText)
  if (evidence.error) rowErrors.push(evidence.error)

  const answerPatterns = parsePatterns(answerPatternsText)
  if (answerPatterns.error) rowErrors.push(`回答${answerPatterns.error}`)

  const forbiddenPatterns = parsePatterns(forbiddenPatternsText)
  if (forbiddenPatterns.error) rowErrors.push(`禁止${forbiddenPatterns.error}`)

  if (parsedExpectation === 'ANSWER') {
    if (!retrievalEnabled.value) rowErrors.push('期望结果为 ANSWER 时需要检索必须为“是”')
    if (!evidence.evidence.length) rowErrors.push('期望结果为 ANSWER 时证据标注必填')
  }

  if (rowErrors.length) {
    errors.push(`第 ${rowNo} 行（${id || '无用例ID'}）：${rowErrors.join('；')}`)
    return null
  }

  return {
    rowNo,
    id,
    category,
    question,
    history: history.turns,
    expectedIntents,
    needRetrieval: retrievalEnabled.value,
    expectation: parsedExpectation,
    evidence: evidence.evidence,
    answerPatterns: answerPatterns.patterns,
    forbiddenPatterns: forbiddenPatterns.patterns
  }
}

export async function parseEvaluationSuiteFile(file: File): Promise<ImportedEvaluationSuite> {
  const empty: ImportedEvaluationSuite = { version: '', source: '', sourceSha256: '', cases: [], errors: [] }
  if (!/\.xlsx$/i.test(file.name)) {
    return { ...empty, errors: ['仅支持 .xlsx 文件，请基于下载的模板填写后导入'] }
  }
  const XLSX = await import('xlsx')
  let workbook: ReturnType<typeof XLSX.read>
  try {
    const buffer = await file.arrayBuffer()
    workbook = XLSX.read(buffer, { type: 'array' })
  } catch {
    return { ...empty, errors: ['文件解析失败，请确认是有效的 Excel（.xlsx）文件'] }
  }

  const caseSheetName = findCaseSheetName(workbook.SheetNames)
  if (!workbook.SheetNames.length || !caseSheetName) {
    return { ...empty, errors: ['文件里没有可读的工作表'] }
  }

  const metaSheetName = workbook.SheetNames.find((name) => name.trim() === '套件信息')
  let meta: Record<string, string> = {}
  if (metaSheetName) {
    const metaRows = XLSX.utils.sheet_to_json<unknown[]>(workbook.Sheets[metaSheetName], {
      header: 1,
      defval: ''
    })
    meta = parseMetaSheet(metaRows)
  }

  const caseSheet = workbook.Sheets[caseSheetName]
  const rawRows = XLSX.utils.sheet_to_json<Record<string, unknown>>(caseSheet, {
    defval: '',
    raw: false
  })
  const errors: string[] = []
  if (!rawRows.length) {
    errors.push('用例工作表没有数据行')
  }

  const cases: ImportedEvaluationCase[] = []
  const seenIds = new Map<string, number>()
  rawRows.forEach((raw, index) => {
    const rowNo = index + 2
    const item = toCaseRow(raw, rowNo, errors)
    if (!item) return
    const previousRow = seenIds.get(item.id)
    if (previousRow != null) {
      errors.push(`第 ${rowNo} 行：用例ID重复（${item.id}，首次出现在第 ${previousRow} 行）`)
      return
    }
    seenIds.set(item.id, rowNo)
    cases.push(item)
  })

  const version = meta.version || ''
  const source = meta.source || ''
  const sourceSha256 = (meta.sourcesha256 || meta.source_sha256 || '').toLowerCase()
  if (sourceSha256 && !SHA256_PATTERN.test(sourceSha256)) {
    errors.push('套件信息.sourceSha256 必须是 64 位小写十六进制字符串，或留空由前端自动补全')
  }
  if (!rawRows.length && !errors.length) {
    errors.push('没有解析到用例数据')
  }

  return { version, source, sourceSha256, cases, errors }
}

export function sha256Hex(text: string): string {
  const bytes = nobleSha256(new TextEncoder().encode(text))
  return Array.from(bytes)
    .map((byte) => byte.toString(16).padStart(2, '0'))
    .join('')
}

export function normalizeImportedSuite(imported: ImportedEvaluationSuite): ImportedEvaluationSuite {
  return {
    ...imported,
    version: imported.version.trim() || 'custom-v1',
    source: imported.source.trim() || '手工整理'
  }
}

/**
 * 生成后端既有 suiteJson 字符串。
 * sourceSha256 留空时：单篇评测取所选资料哈希，其他范围取用例内容 SHA-256 占位。
 */
export function buildEvaluationSuiteJson(imported: ImportedEvaluationSuite, options: BuildSuiteOptions = {}): string {
  const normalized = normalizeImportedSuite(imported)
  const cases = normalized.cases.map(({ rowNo: _rowNo, ...item }) => item)
  const suiteContent = { version: normalized.version, source: normalized.source, cases }
  const docHash = options.docContentHash?.trim().toLowerCase()
  const sourceSha256 = normalized.sourceSha256
    || (docHash && SHA256_PATTERN.test(docHash) ? docHash : sha256Hex(JSON.stringify(suiteContent)))
  return JSON.stringify({ ...suiteContent, sourceSha256 })
}

/** 前端直接生成 Excel 模板（含示例行与填写说明），不经过后端下载文件。 */
export async function downloadEvaluationSuiteTemplate(): Promise<void> {
  const XLSX = await import('xlsx')
  const workbook = XLSX.utils.book_new()

  const caseRows = [
    TEMPLATE_HEADERS,
    [
      'sample-1',
      'POLICY',
      '人工客服每天几点上班？',
      '',
      'POLICY',
      '是',
      'ANSWER',
      '1.2 服务时间 => 08:00 至 22:00',
      '08[:：]00|8\\s*点',
      ''
    ],
    [
      'sample-2',
      'MULTI_TURN',
      '那生鲜呢？',
      '用户：平台退货政策是什么？\n助手：普通商品支持七日无理由退货；生鲜有单独的售后规则。\n用户：那定制商品呢？\n助手：定制商品不适用七日无理由退货。',
      'POLICY',
      '是',
      'ANSWER',
      '2.2 生鲜商品售后规则 => 24 小时内',
      '24\\s*小时|二十四小时',
      ''
    ]
  ]
  const caseSheet = XLSX.utils.aoa_to_sheet(caseRows)
  caseSheet['!cols'] = [
    { wch: 14 },
    { wch: 14 },
    { wch: 34 },
    { wch: 46 },
    { wch: 16 },
    { wch: 10 },
    { wch: 12 },
    { wch: 40 },
    { wch: 28 },
    { wch: 24 }
  ]
  XLSX.utils.book_append_sheet(workbook, caseSheet, '用例')

  const metaRows = [
    ['字段', '值', '说明'],
    ['version', 'custom-v1', '自定义用例版本，必填；会展示在评测记录中'],
    ['source', '手工整理', '用例来源说明，必填'],
    [
      'sourceSha256',
      '',
      '可选：单篇资料评测时自动取所选资料哈希，留空即可；知识库/全库评测留空时自动用用例内容指纹占位'
    ]
  ]
  const metaSheet = XLSX.utils.aoa_to_sheet(metaRows)
  metaSheet['!cols'] = [{ wch: 16 }, { wch: 22 }, { wch: 80 }]
  XLSX.utils.book_append_sheet(workbook, metaSheet, '套件信息')

  const instructionRows = [
    ['填写说明'],
    ['1. 仅支持 .xlsx 导入；请基于本模板填写，解析在浏览器完成，后端只接收 JSON。'],
    ['2. 必填列：用例ID、问题、期望意图、期望结果；期望结果为 ANSWER 时，证据标注必填。'],
    ['3. 用例ID：只能包含小写字母、数字、连字符（如 p01、policy-1），且不能重复。'],
    ['4. 期望意图：多个用逗号分隔，如 POLICY 或 POLICY,ORDER。'],
    ['5. 需要检索：填 是/否；留空时 ANSWER 默认“是”，REFUSE/GENERAL 默认“否”。'],
    ['6. 期望结果：ANSWER（应回答）/ REFUSE（应拒答）/ GENERAL（通用闲聊）。'],
    ['7. 历史对话：每轮写“用户：...”与“助手：...”，可按“用例”工作表 sample-2 的写法录多轮；助手回答可留空。'],
    ['8. 证据标注：每行一条证据，格式“章节1|章节2 => 原文1|原文2”；多项必需证据换行填写。'],
    ['9. 回答正则 / 禁止正则：每行一个 Java 正则表达式；留空表示不校验。'],
    ['10. 套件信息工作表：version / source 留空时默认 custom-v1 / 手工整理；sourceSha256 可留空。'],
    ['11. 模板自带 sample-1、sample-2 示例行，正式使用前请替换或删除。']
  ]
  const instructionSheet = XLSX.utils.aoa_to_sheet(instructionRows)
  instructionSheet['!cols'] = [{ wch: 110 }]
  XLSX.utils.book_append_sheet(workbook, instructionSheet, '填写说明')

  XLSX.writeFile(workbook, '知识库评测用例模板.xlsx')
}