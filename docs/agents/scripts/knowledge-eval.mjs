#!/usr/bin/env node
import { spawn } from 'node:child_process';
import { existsSync } from 'node:fs';
import { resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { writeArtifacts } from './knowledge-eval-report.mjs';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../../..');
const args = process.argv.slice(2);
const options = { mode: 'retrieval' };
for (let i = 0; i < args.length; i++) {
  if (args[i] === '--help') {
    console.log('Usage: node docs/agents/scripts/knowledge-eval.mjs [--mode smoke|retrieval|planned|chat|all] [--cases id,id] [--output directory] [--compare report.json]');
    process.exit(0);
  }
  const key = args[i].slice(2);
  if (!args[i].startsWith('--') || !['mode', 'cases', 'output', 'compare'].includes(key) || !args[i + 1]) {
    throw new Error(`Invalid argument: ${args[i]}`);
  }
  options[key] = args[++i];
}
if (!['smoke', 'retrieval', 'planned', 'chat', 'all'].includes(options.mode)) throw new Error('Invalid mode');
if (options.cases && !/^[a-z0-9,-]+$/i.test(options.cases)) throw new Error('Invalid case IDs');
if (existsSync(resolve(root, '.env'))) process.loadEnvFile(resolve(root, '.env'));
const output = options.output ? resolve(options.output)
  : resolve(root, 'youyu-ai/youyu-ai-bootstrap/target/knowledge-eval', new Date().toISOString().replaceAll(':', '-'));
console.log(`Knowledge evaluation: ${options.mode}\nReport: ${output}`);
if (existsSync(resolve(output, 'report.json'))) throw new Error('Output already contains a report; choose a new directory');
const mavenArgs = ['-B', '-o', '-pl', 'youyu-ai/youyu-ai-impl,youyu-ai/youyu-ai-bootstrap',
  'test', '-Dtest=KnowledgeEvaluationIT', '-Dsurefire.failIfNoSpecifiedTests=false'];
// Windows 的 .cmd 通过 cmd 显式调用；所有 shell 参数是固定值，用户输入只经环境变量传递。
const command = process.platform === 'win32' ? (process.env.ComSpec ?? 'cmd.exe') : 'mvn';
const commandArgs = process.platform === 'win32' ? ['/d', '/s', '/c', 'mvn ' + mavenArgs.join(' ')] : mavenArgs;
const child = spawn(command, commandArgs, {
  cwd: root, windowsHide: true, stdio: 'inherit',
  env: { ...process.env, KNOWLEDGE_EVAL_ENABLED: 'true', KNOWLEDGE_EVAL_MODE: options.mode,
    KNOWLEDGE_EVAL_CASES: options.cases ?? '', KNOWLEDGE_EVAL_OUTPUT: output, KNOWLEDGE_EVAL_ROOT: root },
});
child.on('error', error => { console.error(error.message); process.exitCode = 1; });
child.on('close', code => {
  try {
    if (!existsSync(resolve(output, 'report.json'))) throw new Error('No report was written; inspect Maven startup errors');
    const report = writeArtifacts(output, options.compare);
    const failed = Object.values(report.summary).some(s => s.executionErrors.length || s.transportFailures.length
      || s.degradedCases.length || (s.recallAt8 != null && s.recallAt8 < 0.85));
    console.log(JSON.stringify(report.summary, null, 2));
    console.log('Report: ' + resolve(output, 'report.md') + '\nSemantic review: pending');
    const cleanupFailed = Object.keys(report.manifest).some(key => key.startsWith('cleanupError:'));
    process.exitCode = code || (!report.manifest.completed || cleanupFailed || failed || report.comparison?.passed === false ? 1 : 0);
  } catch (error) {
    console.error(error.message);
    process.exitCode = 1;
  }
});
