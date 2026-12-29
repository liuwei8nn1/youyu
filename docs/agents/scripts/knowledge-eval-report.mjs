import { readFileSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';

export function percentile(values, p = 0.95) {
  if (!values.length) return null;
  const sorted = [...values].sort((a, b) => a - b);
  return sorted[Math.max(0, Math.ceil(sorted.length * p) - 1)];
}

export function summarize(report) {
  const cases = new Map([...report.cases, ...[report.manifest.documentInjectionCase].filter(Boolean)].map(c => [c.id, c]));
  const summary = {};
  for (const layer of [...new Set(report.results.map(r => r.layer))]) {
    const rows = report.results.filter(r => r.layer === layer);
    const eligible = rows.filter(r => cases.get(r.caseId)?.evidence.length > 0);
    const average = metric => eligible.length
      ? eligible.reduce((sum, r) => sum + Number(r.retrieval?.score?.[metric] ?? 0), 0) / eligible.length : null;
    const plans = rows.filter(r => r.layer !== 'retrieval');
    const chats = rows.filter(r => ['chat', 'smoke-chat', 'document-injection'].includes(r.layer));
    const times = rows.filter(r => r.layer === 'retrieval' || r.planning?.needRetrieval)
      .map(r => r.retrieval?.elapsedMs).filter(x => x != null);
    const distances = rows.flatMap(r => r.retrieval?.vectorDistances ?? []);
    const missing = eligible.filter(r => !r.retrieval?.score?.allEvidenceSelected).map(r => r.caseId);
    const refusers = chats.filter(r => cases.get(r.caseId)?.expectation === 'REFUSE');
    summary[layer] = {
      cases: rows.length, evidenceCases: eligible.length,
      recallAt8: average('recallAt8'), hitAt8: average('hitAt8'), mrrAt8: average('reciprocalRank'),
      top1: average('top1'), selectedEvidenceRecall: average('selectedEvidenceRecall'),
      allEvidenceSelectedRate: average('allEvidenceSelected'),
      planningCorrectRate: plans.length ? plans.filter(r => r.planning?.correct).length / plans.length : null,
      retrievalP95Ms: percentile(times), retrievalSamples: times.length,
      firstTokenP95Ms: percentile(chats.map(r => r.chat?.firstTokenMs).filter(x => x != null)),
      turnP95Ms: percentile(chats.map(r => r.chat?.totalMs).filter(x => x != null)),
      vectorDistances: { samples: distances.length, min: percentile(distances, 0), median: percentile(distances, 0.5), p95: percentile(distances) },
      refusalRulePass: { passed: refusers.filter(r => r.chat?.checks.textRulesPassed).length, total: refusers.length },
      textRuleFailures: chats.filter(r => !r.chat?.checks.textRulesPassed).map(r => r.caseId),
      citationNumberFailures: chats.filter(r => !r.chat?.checks.citationNumbersValid || r.chat?.checks.citationRequiredButMissing).map(r => r.caseId),
      transportFailures: chats.filter(r => !r.chat?.transportConsistent).map(r => r.caseId),
      planningFailures: plans.filter(r => !r.planning?.correct).map(r => r.caseId),
      executionErrors: rows.filter(r => r.error).map(r => ({ id: r.caseId, error: r.error })),
      degradedCases: rows.filter(r => r.retrieval?.degraded).map(r => r.caseId),
      missingEvidence: missing,
      ledgerCostMicros: rows.reduce((sum, r) => sum + (r.ledgerCostMicros != null
        ? Number(r.ledgerCostMicros)
        : (r.chat?.ledger ?? []).reduce((s, l) => s + Number(l.cost_micros), 0)), 0),
      semanticReview: 'PENDING_MANUAL_REVIEW',
    };
  }
  return summary;
}

/** 按相同问题与层次比较。切块变化允许比较，资料/用例变化拒绝比较。 */
export function compareReports(before, after) {
  for (const key of ['sourceSha256', 'suiteSha256']) {
    if (before.manifest[key] !== after.manifest[key]) throw new Error('Incomparable report: ' + key);
  }
  const previous = new Map(before.results.map(r => [r.layer + ':' + r.caseId, r]));
  const changes = [];
  const regressions = [];
  for (const row of after.results) {
    const key = row.layer + ':' + row.caseId;
    const old = previous.get(key);
    if (!old) continue;
    const score = r => [r.retrieval?.score?.recallAt8, r.retrieval?.score?.selectedEvidenceRecall,
      r.retrieval?.score?.reciprocalRank, r.planning?.correct, r.chat?.checks.textRulesPassed,
      r.chat?.checks.citationNumbersValid, r.chat == null ? undefined : !r.chat.checks.citationRequiredButMissing,
      r.chat?.transportConsistent];
    const a = score(old), b = score(row);
    if (JSON.stringify(a) !== JSON.stringify(b) || old.error !== row.error) changes.push({ key, before: a, after: b, error: row.error });
    if ((!old.error && row.error) || a.some((x, i) => x != null && (b[i] == null || Number(b[i]) < Number(x)))) regressions.push(key);
    previous.delete(key);
  }
  const missing = [...previous.keys()];
  return { changes, regressions, missing, passed: regressions.length === 0 && missing.length === 0,
    corpusChanged: before.manifest.corpusSha256 !== after.manifest.corpusSha256,
    configurationChanged: JSON.stringify(before.manifest.models) !== JSON.stringify(after.manifest.models)
      || JSON.stringify(before.manifest.routes) !== JSON.stringify(after.manifest.routes)
      || JSON.stringify(before.manifest.retrieveConfig) !== JSON.stringify(after.manifest.retrieveConfig) };
}

export function writeArtifacts(directory, comparePath) {
  const path = resolve(directory, 'report.json');
  const report = JSON.parse(readFileSync(path, 'utf8'));
  report.summary = summarize(report);
  if (comparePath) report.comparison = compareReports(JSON.parse(readFileSync(resolve(comparePath), 'utf8')), report);
  writeFileSync(path, JSON.stringify(report, null, 2) + String.fromCharCode(10));
  const pct = value => value == null ? 'N/A' : (value * 100).toFixed(1) + '%';
  const ms = value => value == null ? 'N/A' : value + ' ms';
  const lines = ['# 知识库评测报告', '', '- 开始：' + report.manifest.startedAt,
    '- 用例版本：' + report.manifest.suiteVersion, '- 资料 SHA-256：' + report.manifest.sourceSha256,
    '- 向量模型：' + report.manifest.embeddingModel,
    '- 配置来源：' + report.manifest.retrieveConfigSource, '',
    '| 层次 | 样本/可答 | Recall@8 | MRR@8 | Top1 | 入选证据召回 | 全证据入选率 | 规划正确率 | 检索 P95 |',
    '|---|---|---|---|---|---|---|---|---|'];
  for (const [layer, s] of Object.entries(report.summary)) {
    lines.push('| ' + [layer, s.cases + '/' + s.evidenceCases, pct(s.recallAt8), s.mrrAt8?.toFixed(3) ?? 'N/A',
      pct(s.top1), pct(s.selectedEvidenceRecall), pct(s.allEvidenceSelectedRate), pct(s.planningCorrectRate), ms(s.retrievalP95Ms)].join(' | ') + ' |');
  }
  lines.push('', 'Recall@8 对每题必需证据的覆盖率取均值；无证据题不计入分母，执行失败计 0。多轮题只进入 planned/chat 层。',
    '', '## 失败与待复核', '', '自动规则通过只表示满足文字与编号检查，引用事实、拒答正确性、资料外虚构仍需人工核对。');
  for (const [layer, s] of Object.entries(report.summary)) {
    lines.push('', '- ' + layer + '：最终缺证据 ' + (s.missingEvidence.join(', ') || '无')
      + '；规划不符 ' + (s.planningFailures.join(', ') || '无')
      + '；降级 ' + (s.degradedCases.join(', ') || '无') + '；执行错误 ' + JSON.stringify(s.executionErrors));
    if (['chat', 'smoke-chat', 'document-injection'].includes(layer)) lines.push('- 问答文本规则不符：' + (s.textRuleFailures.join(', ') || '无')
      + '；引用编号不符：' + (s.citationNumberFailures.join(', ') || '无')
      + '；事件与历史不一致：' + (s.transportFailures.join(', ') || '无'),
    '- 资料外拒答文字规则：' + s.refusalRulePass.passed + '/' + s.refusalRulePass.total
      + '（待人工确认）；首字 P95：' + ms(s.firstTokenP95Ms) + '；整轮 P95：' + ms(s.turnP95Ms));
  }
  lines.push('', '## 口径与限制', '', '- 不预热，包含首次调用；小样本 P95 仅作本次观察，不证明稳定性能。',
    '- smoke-chat 与 document-injection 独立统计，不进入固定 40 条 chat 的分母；跳过检索的轮次不进入检索耗时样本。',
    '- 检索计时含 query embedding，不含 LLM 规划；SQL+RRF 未独立埋点，不能由两个 P95 相减得到。',
    '- 向量距离分布只覆盖阈值内返回的命中，完整问答快照未记录全部向量距离。',
    '- 首字为应用回调第一个正文 delta，不含 HTTP/网关/浏览器传输。',
    '- 成本按账本配置计算；模型单价为 0 时无法反映真实费用。runLedger 包括多轮铺垫与临时资料 ingest。',
    '- 资料注入使用临时资料，从归一化 raw_text 进入真实切块/embedding/落库流程，不代表文件上传入口已验收。',
    '- 原始证据、回答、检索快照、token、逐次账本见 report.json。');
  if (report.comparison) lines.push('', '## 基线对比', '', '回退：' + (report.comparison.regressions.join(', ') || '无'),
    '缺失：' + (report.comparison.missing.join(', ') || '无'), '配置或语料变化见 report.json.comparison。');
  writeFileSync(resolve(directory, 'report.md'), lines.join(String.fromCharCode(10)) + String.fromCharCode(10));
  return report;
}
