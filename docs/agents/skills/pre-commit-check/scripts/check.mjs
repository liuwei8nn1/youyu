#!/usr/bin/env node
/**
 * pre-commit-check：提交前统一检查（零依赖，Node 18+）
 *
 * 用法：
 *   node docs/agents/skills/pre-commit-check/scripts/check.mjs [--skip-build] [--skip-frontend]
 *
 * 退出码：0 全部通过；1 有步骤失败；2 用法错误
 */
import { spawnSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const args = new Set(process.argv.slice(2));
const SKIP_BUILD = args.has('--skip-build');
const SKIP_FRONTEND = args.has('--skip-frontend');
const ROOT = process.cwd();
const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url));

function run(name, command, commandArgs, cwd = ROOT, useShell = true) {
  console.log(`\n▶ ${name}`);
  console.log(`  $ ${command} ${commandArgs.join(' ')}`);
  const result = spawnSync(command, commandArgs, { cwd, stdio: 'inherit', shell: useShell });
  if (result.status !== 0) {
    console.error(`✗ ${name} 失败`);
    return false;
  }
  console.log(`✓ ${name}`);
  return true;
}

const failed = [];

if (
  !run(
    'i18n-check',
    process.execPath,
    [path.join(SCRIPT_DIR, '..', '..', 'i18n-check', 'scripts', 'check.mjs')],
    ROOT,
    false,
  )
) {
  failed.push('i18n-check');
}

if (
  !run(
    'db-init-check',
    process.execPath,
    [path.join(SCRIPT_DIR, '..', '..', 'db-init-check', 'scripts', 'check.mjs')],
    ROOT,
    false,
  )
) {
  failed.push('db-init-check');
}

if (!SKIP_BUILD) {
  if (!run('后端全量编译', 'mvn', ['clean', 'install', '-DskipTests'])) failed.push('mvn');
}

if (!SKIP_FRONTEND) {
  const frontend = path.join(ROOT, 'youyu-web', 'youyu-admin');
  if (existsSync(frontend)) {
    if (!run('前端 type-check', 'npm', ['run', 'type-check'], frontend)) failed.push('frontend');
  } else {
    console.log('\n- 跳过前端：找不到 youyu-web/youyu-admin');
  }
}

if (failed.length > 0) {
  console.error(`\n✗ 未通过：${failed.join(', ')}`);
  process.exit(1);
}
console.log('\n✓ 全部检查通过');
