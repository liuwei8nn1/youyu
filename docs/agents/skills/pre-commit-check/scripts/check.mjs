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
import { readdir, readFile } from 'node:fs/promises';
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

/**
 * 表单注解自检（静态扫源码，不启动 Spring）：
 * 1. 实现 Form 的类必须自己标 @CheckForm —— 接口上不能标，漏标则 @Valid 根本不触发校验
 * 2. 带规则注解（@NotEmpty / @Size / @Email ...）的字段必须标 @Check ——
 *    这些是自定义 @Rule 标记，不是 jakarta @Constraint，漏标就是「静默不校验」
 */
async function formAnnotationCheck() {
  console.log('\n▶ form-annotation-check');
  const SKIP_DIRS = new Set(['node_modules', 'target', '.git', 'dist', '.idea']);
  const RULES = [
    'NotEmpty', 'Size', 'Range', 'Email', 'Phone', 'RealName',
    'RegExp', 'XssCheck', 'TimeRange', 'EnumSet', 'StrSet', 'IntSet', 'IntBool',
  ];
  const ruleRe = new RegExp(`^\\s*@(${RULES.join('|')})\\b`);
  const problems = [];

  async function walk(dir, out = []) {
    let entries;
    try {
      entries = await readdir(dir, { withFileTypes: true });
    } catch {
      return out;
    }
    for (const e of entries) {
      if (e.isDirectory()) {
        if (!SKIP_DIRS.has(e.name)) await walk(path.join(dir, e.name), out);
      } else if (e.name.endsWith('.java')) {
        out.push(path.join(dir, e.name));
      }
    }
    return out;
  }

  let formCount = 0;
  for (const file of await walk(ROOT)) {
    const text = await readFile(file, 'utf8');
    if (!/implements\s+[^{]*\bForm\b/.test(text)) continue;
    const rel = path.relative(ROOT, file).split(path.sep).join('/');
    formCount++;
    if (!text.includes('@CheckForm')) {
      problems.push(`${rel} 实现 Form 却没有标 @CheckForm`);
      continue;
    }
    const lines = text.split(/\r?\n/);
    for (let i = 0; i < lines.length; i++) {
      if (!ruleRe.test(lines[i])) continue;
      // 只看紧邻上方连续的一段注解行：固定回看 N 行会跨过上一个字段，造成漏报
      const block = [];
      for (let j = i - 1; j >= 0 && lines[j].trim().startsWith('@'); j--) {
        block.push(lines[j].trim());
      }
      if (!block.some((line) => /^@Check\b/.test(line))) {
        problems.push(`${rel}:${i + 1} ${lines[i].trim()} 所在字段缺少 @Check`);
      }
    }
  }

  if (problems.length === 0) {
    console.log(`✓ form-annotation-check（${formCount} 个 Form 实现）`);
    return true;
  }
  for (const p of problems) console.error(`✗ ${p}`);
  console.error(`\nform-annotation-check 失败：${problems.length} 处`);
  return false;
}

if (!(await formAnnotationCheck())) {
  failed.push('form-annotation-check');
}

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
