import test from 'node:test';
import assert from 'node:assert/strict';
import { summarize, compareReports, percentile } from './knowledge-eval-report.mjs';

const make = results => ({ manifest: { sourceSha256: 'source', suiteSha256: 'suite' },
  cases: [{ id: 'answer', evidence: [{}] }, { id: 'failed', evidence: [{}] }, { id: 'outside', evidence: [] }], results });
const passed = { caseId: 'answer', layer: 'retrieval', retrieval: { elapsedMs: 30,
  score: { recallAt8: 1, selectedEvidenceRecall: 1, reciprocalRank: 1, top1: true, hitAt8: true, allEvidenceSelected: true } } };

test('execution failures count as zero, outside policy does not enter recall denominator', () => {
  const summary = summarize(make([passed, { caseId: 'failed', layer: 'retrieval', error: 'IOError' },
    { caseId: 'outside', layer: 'retrieval' }])).retrieval;
  assert.equal(summary.evidenceCases, 2);
  assert.equal(summary.recallAt8, 0.5);
  assert.deepEqual(summary.missingEvidence, ['failed']);
  assert.equal(summary.retrievalSamples, 1);
});

test('missing samples remain N/A and nearest-rank P95 uses ordered values', () => {
  assert.equal(percentile([]), null);
  assert.equal(percentile([9, 1, 5, 2]), 9);
  assert.equal(summarize(make([{ caseId: 'outside', layer: 'retrieval' }])).retrieval.recallAt8, null);
});

test('comparison catches regression and missing cases rather than silently accepting a subset', () => {
  const before = make([passed]);
  const after = make([{ ...passed, retrieval: { score: { ...passed.retrieval.score, selectedEvidenceRecall: 0 } } }]);
  assert.deepEqual(compareReports(before, after).regressions, ['retrieval:answer']);
  assert.deepEqual(compareReports(before, make([])).missing, ['retrieval:answer']);
  assert.equal(compareReports(before, before).passed, true);
  const cited = make([{ ...passed, layer: 'chat', chat: { checks: { citationRequiredButMissing: false } } }]);
  const uncited = make([{ ...passed, layer: 'chat', chat: { checks: { citationRequiredButMissing: true } } }]);
  assert.deepEqual(compareReports(cited, uncited).regressions, ['chat:answer']);
});

test('different source or annotations cannot be compared as a parameter experiment', () => {
  const a = make([passed]), b = make([passed]);
  b.manifest.suiteSha256 = 'different';
  assert.throws(() => compareReports(a, b), /Incomparable/);
});

test('smoke and injection chats have separate denominators and skipped retrieval has no latency sample', () => {
  const chat = { ...passed, layer: 'chat', planning: { correct: true, needRetrieval: true },
    chat: { firstTokenMs: 80, totalMs: 100, checks: { textRulesPassed: true, citationNumbersValid: true },
      transportConsistent: true } };
  const report = make([chat, { ...chat, layer: 'smoke-chat' }, { ...chat, layer: 'document-injection' },
    { ...chat, caseId: 'outside', planning: { correct: true, needRetrieval: false }, retrieval: { elapsedMs: 0 } }]);
  const summary = summarize(report);
  assert.equal(summary.chat.cases, 2);
  assert.equal(summary.chat.evidenceCases, 1);
  assert.equal(summary.chat.retrievalSamples, 1);
  assert.equal(summary.chat.retrievalP95Ms, 30);
  assert.equal(summary['smoke-chat'].cases, 1);
  assert.equal(summary['document-injection'].turnP95Ms, 100);
  assert.deepEqual(summary['document-injection'].transportFailures, []);
});
