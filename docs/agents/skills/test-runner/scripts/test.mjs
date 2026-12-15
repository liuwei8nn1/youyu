#!/usr/bin/env node
/**
 * test-runner：并行跑 Maven 测试（零依赖，Node 18+）
 *
 * 用法：
 *   node docs/agents/skills/test-runner/scripts/test.mjs [选项]
 *
 *   -m, --module <a,b>   只跑指定顶层模块（youyu-auth,youyu-common ...）
 *   --changed            只跑 git 改动命中的顶层模块
 *   -j, --jobs <n>       并行模块数，默认 min(4, CPU/2)
 *   --online             允许联网解析依赖（默认先离线跑）
 *   --junit-parallel     同一模块内 JUnit 5 用例级并行（默认关，见下方风险）
 *   --fail-fast          任一模块失败即停（默认 -fae 跑完再汇总）
 *   --keep-going         （默认行为，显式写出来便于读懂）
 *
 * 为什么快：模块级并行（mvn -T）+ 默认离线（跳过 SNAPSHOT 元数据检查）+
 * --changed 只跑改动模块；一份 Maven 进程保证 reactor 依赖顺序不乱。
 *
 * --junit-parallel 的风险：项目里有测试改 System.setProperty、共享静态缓存、
 * 断言日志输出顺序，并发跑会互相污染。只有确认目标模块的测试无共享状态时再用。
 *
 * 退出码：0 全过；1 有测试失败；2 用法 / 环境错误
 */
import { spawn } from 'node:child_process';
import { existsSync } from 'node:fs';
import { readdir, readFile, stat } from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';

const ROOT = process.cwd();
const ROOT_POM = path.join(ROOT, 'pom.xml');
const argv = process.argv.slice(2);

function usage(msg) {
  if (msg) console.error(`✗ ${msg}`);
  console.error(
    [
      '用法: node docs/agents/skills/test-runner/scripts/test.mjs [选项]',
      '  -m, --module <a,b>   只跑指定顶层模块',
      '  --changed            只跑 git 改动命中的顶层模块',
      '  -j, --jobs <n>       并行模块数（默认 min(4, CPU/2)）',
      '  --online             允许联网解析依赖',
      '  --junit-parallel     同一模块内用例级并行（默认关）',
      '  --fail-fast          任一模块失败即停',
    ].join('\n'),
  );
  process.exit(2);
}

function takeValue(flag) {
  const i = argv.indexOf(flag);
  if (i === -1) return null;
  const v = argv[i + 1];
  if (!v || v.startsWith('-')) usage(`${flag} 需要一个参数`);
  return v;
}

const moduleArg = takeValue('-m') ?? takeValue('--module');
const jobsArg = takeValue('-j') ?? takeValue('--jobs');
const ONLY_CHANGED = argv.includes('--changed');
const ONLINE = argv.includes('--online');
const JUNIT_PARALLEL = argv.includes('--junit-parallel');
const FAIL_FAST = argv.includes('--fail-fast');
const CPU = os.availableParallelism?.() ?? os.cpus().length;
const JOBS = jobsArg ? Number(jobsArg) : Math.max(1, Math.min(4, Math.floor(CPU / 2)));

if (!Number.isInteger(JOBS) || JOBS < 1) usage(`--jobs 必须是正整数，收到 ${jobsArg}`);

/** 顶层模块名取自根 pom，避免脚本和 pom 两处维护 */
async function topLevelModules() {
  const text = await readFile(ROOT_POM, 'utf8');
  const modules = [];
  const re = /<module>([^<]+)<\/module>/g;
  let m;
  while ((m = re.exec(text)) !== null) modules.push(m[1].trim());
  return modules;
}

/** 只保留真有测试的模块：聚合模块自身无 src/test，但子模块有 */
async function hasTests(moduleDir) {
  const direct = path.join(ROOT, moduleDir, 'src', 'test', 'java');
  if (existsSync(direct)) return true;
  const childPom = path.join(ROOT, moduleDir, 'pom.xml');
  if (!existsSync(childPom)) return checkSubDirs(path.join(ROOT, moduleDir));
  const text = await readFile(childPom, 'utf8');
  const subs = [...text.matchAll(/<module>([^<]+)<\/module>/g)].map((x) => x[1].trim());
  for (const sub of subs) {
    if (existsSync(path.join(ROOT, moduleDir, sub, 'src', 'test', 'java'))) return true;
  }
  return false;
}

async function checkSubDirs(dir) {
  let entries;
  try {
    entries = await readdir(dir, { withFileTypes: true });
  } catch {
    return false;
  }
  for (const e of entries) {
    if (!e.isDirectory() || e.name.startsWith('.') || e.name === 'target') continue;
    if (existsSync(path.join(dir, e.name, 'src', 'test', 'java'))) return true;
  }
  return false;
}

function git(args) {
  return new Promise((resolve) => {
    const child = spawn('git', args, { cwd: ROOT });
    let out = '';
    child.stdout.on('data', (d) => (out += d));
    child.on('error', () => resolve(''));
    child.on('close', () => resolve(out));
  });
}

/** 改动路径的首段目录即顶层模块名 */
async function changedModules(all) {
  const outputs = await Promise.all([
    git(['status', '--porcelain']),
    git(['diff', '--name-only', 'HEAD']),
  ]);
  const paths = new Set();
  for (const block of outputs) {
    for (const line of block.split(/\r?\n/)) {
      if (!line.trim()) continue;
      // porcelain 前两列是状态位，第三列是空格；非 porcelain 输出没有状态位
      const p = /^..\s/.test(line) ? line.slice(3) : line;
      paths.add(p.replace(/^"|"$/g, '').replace(/\\/g, '/'));
    }
  }
  const hit = new Set();
  for (const p of paths) {
    const seg = p.split('/')[0];
    if (all.includes(seg)) hit.add(seg);
  }
  return hit;
}

async function runMaven(selected) {
  const args = ['-B', '-Dstyle.color=never', '-T', String(JOBS)];
  if (!ONLINE) args.push('-o');
  args.push(FAIL_FAST ? '-ff' : '-fae');
  if (selected) args.push('-pl', selected.join(','));
  if (JUNIT_PARALLEL) {
    args.push(
      '-Djunit.jupiter.execution.parallel.enabled=true',
      '-Djunit.jupiter.execution.parallel.mode.default=concurrent',
      '-Djunit.jupiter.execution.parallel.mode.classes.default=concurrent',
    );
  }
  args.push('test');

  const startedAt = Date.now();
  const output = await new Promise((resolve) => {
    const child = spawn(mvnCommand(), args, {
      cwd: ROOT,
      shell: process.platform === 'win32',
    });
    let buffer = '';
    child.stdout.on('data', (d) => {
      buffer += d;
      process.stdout.write(d);
    });
    child.stderr.on('data', (d) => {
      buffer += d;
      process.stderr.write(d);
    });
    child.on('error', (err) => resolve({ code: 127, buffer: String(err) }));
    child.on('close', (code) => resolve({ code, buffer }));
  });

  return { ...output, startedAt, elapsed: (Date.now() - startedAt) / 1000, args };
}

function mvnCommand() {
  return process.platform === 'win32' ? 'mvn.cmd' : 'mvn';
}

/** 只收本次运行写出的 surefire 报告，避免把上次的旧结果算进来 */
async function collectReports(sinceMs) {
  const rows = [];
  const failures = [];

  async function visit(dir) {
    let entries;
    try {
      entries = await readdir(dir, { withFileTypes: true });
    } catch {
      return;
    }
    if (path.basename(dir) === 'surefire-reports') {
      for (const e of entries) {
        if (!e.name.startsWith('TEST-') || !e.name.endsWith('.xml')) continue;
        const file = path.join(dir, e.name);
        const st = await stat(file);
        if (st.mtimeMs < sinceMs) continue;
        const xml = await readFile(file, 'utf8');
        const m = /<testsuite\b[^>]*>/.exec(xml);
        if (!m) continue;
        const attr = (name) => Number((new RegExp(`${name}="(\\d+)"`).exec(m[0]) ?? [])[1] ?? 0);
        const cls = (/<testsuite\b[^>]*name="([^"]+)"/.exec(m[0]) ?? [])[1] ?? e.name;
        rows.push({
          cls,
          tests: attr('tests'),
          failures: attr('failures'),
          errors: attr('errors'),
          skipped: attr('skipped'),
          time: Number((/time="([\d.]+)"/.exec(m[0]) ?? [])[1] ?? 0),
        });
        for (const fm of xml.matchAll(/<testcase\b[^>]*name="([^"]+)"[^>]*>\s*<(failure|error)\b[^>]*message="([^"]*)"/g)) {
          failures.push(`${cls}.${fm[1]}\n    ${fm[3].slice(0, 300)}`);
        }
      }
      return;
    }
    for (const e of entries) {
      if (!e.isDirectory() || e.name === 'node_modules' || e.name.startsWith('.')) continue;
      const child = path.join(dir, e.name);
      // 只往 target（找 surefire-reports）和子模块（有 pom.xml）里走，不遍历 src
      if (e.name === 'target' || e.name === 'surefire-reports' || existsSync(path.join(child, 'pom.xml'))) {
        await visit(child);
      }
    }
  }

  for (const m of await topLevelModules()) await visit(path.join(ROOT, m));
  return { rows, failures };
}

function summarize({ rows, failures }) {
  if (rows.length === 0) {
    console.log('\n（没有解析到本次的 surefire 报告）');
    return;
  }
  const total = rows.reduce(
    (a, r) => ({
      tests: a.tests + r.tests,
      failures: a.failures + r.failures,
      errors: a.errors + r.errors,
      skipped: a.skipped + r.skipped,
      time: a.time + r.time,
    }),
    { tests: 0, failures: 0, errors: 0, skipped: 0, time: 0 },
  );

  console.log('\n──── 测试汇总 ────');
  console.log(
    `类 ${rows.length} 个，用例 ${total.tests} 个，失败 ${total.failures}，错误 ${total.errors}，跳过 ${total.skipped}，用例耗时合计 ${total.time.toFixed(1)}s`,
  );

  if (failures.length > 0) {
    console.log('\n失败用例：');
    for (const f of failures) console.log(`  ✗ ${f}`);
  }

  const slow = [...rows].filter((r) => r.time >= 2).sort((a, b) => b.time - a.time).slice(0, 5);
  if (slow.length > 0) {
    console.log('\n最慢的测试类：');
    for (const r of slow) console.log(`  ${r.time.toFixed(1)}s  ${r.cls}`);
  }
}

const all = await topLevelModules();
const withTests = [];
for (const m of all) if (await hasTests(m)) withTests.push(m);

let selected = withTests;
if (moduleArg) {
  const wanted = moduleArg.split(',').map((s) => s.trim()).filter(Boolean);
  const unknown = wanted.filter((m) => !withTests.includes(m));
  if (unknown.length) usage(`未知或没有测试的模块：${unknown.join(', ')}`);
  selected = wanted;
} else if (ONLY_CHANGED) {
  const hit = await changedModules(all);
  selected = withTests.filter((m) => hit.has(m));
  if (selected.length === 0) {
    console.log('没有改动命中任何带测试的模块，退出。');
    process.exit(0);
  }
}

console.log(`▶ 并行跑测试：${selected.length} 个模块，并行度 ${JOBS}，${ONLINE ? '在线' : '离线'}`);
console.log(`  ${selected.join(', ')}`);

let result = await runMaven(selected.length === withTests.length ? null : selected);
if (result.code !== 0 && !ONLINE && /offline mode|has not been downloaded|Cannot access/i.test(result.buffer)) {
  console.log('\n⚠ 离线解析失败，联网重跑一次\n');
  const online = await new Promise((resolve) => {
    const child = spawn(mvnCommand(), ['-B', '-T', String(JOBS), '-fae', 'test'], {
      cwd: ROOT,
      shell: process.platform === 'win32',
    });
    let buffer = '';
    child.stdout.on('data', (d) => {
      buffer += d;
      process.stdout.write(d);
    });
    child.stderr.on('data', (d) => {
      buffer += d;
      process.stderr.write(d);
    });
    child.on('close', (code) => resolve({ code, buffer }));
  });
  result = { ...online, startedAt: result.startedAt, elapsed: (Date.now() - result.startedAt) / 1000 };
}

const reports = await collectReports(result.startedAt - 2000);
summarize(reports);

console.log(`\n总耗时 ${result.elapsed.toFixed(1)}s（mvn ${result.args.join(' ')}）`);
if (result.code !== 0) {
  console.error('✗ 测试未通过');
  process.exit(1);
}
console.log('✓ 测试通过');