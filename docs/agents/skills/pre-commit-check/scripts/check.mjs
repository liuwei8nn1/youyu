#!/usr/bin/env node
/**
 * pre-commit-check：提交前统一检查（零依赖，Node 18+）
 *
 * 用法：
 *   node docs/agents/skills/pre-commit-check/scripts/check.mjs [选项]
 *
 *   --skip-build        跳过后端编译
 *   --skip-frontend     跳过前端 type-check
 *   --incremental       编译不 clean（增量，改少量类时最快；怀疑产物陈旧时别用）
 *   -j, --jobs <n>      Maven 并行线程数，默认 min(4, CPU/2)
 *
 * 三个静态校验（表单注解 / i18n / 建表）并行跑，全部通过后才进入编译；
 * 编译默认 `mvn -T <n> clean install -DskipTests`。
 *
 * 退出码：0 全部通过；1 有步骤失败；2 用法错误
 */
import { spawn } from 'node:child_process';
import { existsSync } from 'node:fs';
import { readdir, readFile } from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const argv = process.argv.slice(2);
const flags = new Set(argv.filter((a) => a.startsWith('-')));
const SKIP_BUILD = flags.has('--skip-build');
const SKIP_FRONTEND = flags.has('--skip-frontend');
const INCREMENTAL = flags.has('--incremental');
const jobsIndex = argv.findIndex((a) => a === '-j' || a === '--jobs');
const CPU = os.availableParallelism?.() ?? os.cpus().length;
const JOBS = jobsIndex > -1 ? Number(argv[jobsIndex + 1]) : Math.max(1, Math.min(4, Math.floor(CPU / 2)));
if (!Number.isInteger(JOBS) || JOBS < 1) {
  console.error('✗ --jobs 需要一个正整数');
  process.exit(2);
}

const ROOT = process.cwd();
const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url));
const SKILLS_DIR = path.resolve(SCRIPT_DIR, '..', '..');

/** 实时输出型命令：编译 / 前端，输出直接透传 */
function run(name, command, commandArgs, cwd = ROOT, useShell = true) {
  console.log(`\n▶ ${name}`);
  console.log(`  $ ${command} ${commandArgs.join(' ')}`);
  return new Promise((resolve) => {
    const child = spawn(command, commandArgs, { cwd, stdio: 'inherit', shell: useShell });
    child.on('error', (err) => {
      console.error(`✗ ${name} 启动失败：${err.message}`);
      resolve(false);
    });
    child.on('close', (code) => {
      if (code !== 0) {
        console.error(`✗ ${name} 失败`);
        resolve(false);
      } else {
        console.log(`✓ ${name}`);
        resolve(true);
      }
    });
  });
}

/** 采集型命令：静态校验，先收输出，全部结束后按固定顺序打印，避免并发刷屏交错 */
function capture(name, command, commandArgs, cwd = ROOT) {
  return new Promise((resolve) => {
    const chunks = [];
    const child = spawn(command, commandArgs, { cwd });
    child.stdout.on('data', (d) => chunks.push(d));
    child.stderr.on('data', (d) => chunks.push(d));
    child.on('error', (err) => resolve({ name, ok: false, output: String(err) }));
    child.on('close', (code) => resolve({ name, ok: code === 0, output: Buffer.concat(chunks).toString() }));
  });
}

/**
 * 表单校验自检（静态扫源码，不启动 Spring）：
 * 1. 实现 Form 的类必须自己标 @CheckForm —— 接口上不能标，漏标则 @Valid 根本不触发校验
 * 2. Controller 里实现 Form 的参数必须带 @Valid —— 漏写就是「整张表单静默不校验」，
 *    这是框架唯一没法在运行时自证的地方（校验通过和不校验看起来完全一样）
 * 3. 参与校验的字段必须能解析到文案：@Check 没写 key 时按 validate.field.<字段名> 推导，
 *    漏配时用户会看到裸 key（youyu.i18n.missing{key} 也能抓到，但提交前拦掉更便宜）
 *
 * 注意：字段带规则注解（@NotEmpty / @Size / @Email ...）**不再**需要额外标 @Check ——
 * 校验器已经把「带任意 @Rule 注解的字段」自动纳入校验，@Check 只用来覆盖 required / key。
 */
async function formAnnotationCheck() {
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

  async function loadKeys(relPath) {
    const keys = new Set();
    try {
      const text = await readFile(path.join(ROOT, relPath), 'utf8');
      for (const line of text.split(/\r?\n/)) {
        const m = /^([A-Za-z0-9_.-]+)\s*=/.exec(line.trim());
        if (m) keys.add(m[1]);
      }
    } catch {
      // 文件不存在就当没有 key，检查会报出来
    }
    return keys;
  }

  const baseKeys = new Set([
    ...(await loadKeys('youyu-common/src/main/resources/base.properties')),
    ...(await loadKeys('youyu-common/src/main/resources/base_zh_CN.properties')),
  ]);

  const files = await walk(ROOT);
  const formTypes = new Set();
  let formCount = 0;

  for (const file of files) {
    const text = await readFile(file, 'utf8');
    if (!/implements\s+[^{]*\bForm\b/.test(text)) continue;
    const rel = path.relative(ROOT, file).split(path.sep).join('/');
    formCount++;
    const cls = /(?:class|record)\s+(\w+)/.exec(text);
    if (cls) formTypes.add(cls[1]);
    if (!text.includes('@CheckForm')) {
      problems.push(`${rel} 实现 Form 却没有标 @CheckForm`);
      continue;
    }
    const lines = text.split(/\r?\n/);
    for (let i = 0; i < lines.length; i++) {
      const isCheck = /^\s*@Check\b/.test(lines[i]);
      if (!isCheck && !ruleRe.test(lines[i])) continue;
      // 只看紧邻上方连续的一段注解行：固定回看 N 行会跨过上一个字段，造成漏报
      const block = [lines[i].trim()];
      for (let j = i - 1; j >= 0 && lines[j].trim().startsWith('@'); j--) {
        block.push(lines[j].trim());
      }
      const checkLine = block.find((line) => /^@Check\b/.test(line));
      const explicit = checkLine && /key\s*=\s*"([^"]+)"/.exec(checkLine);
      const fieldDecl = /^\s*(?:private|protected|public)?\s*[\w<>,\[\]. ]+\s+(\w+)\s*;/.exec(lines[i + 1] ?? '');
      const fieldName = fieldDecl ? fieldDecl[1] : null;
      if (!explicit && !fieldName) continue;
      const key = explicit ? explicit[1] : `validate.field.${fieldName}`;
      if (!baseKeys.has(key)) {
        problems.push(`${rel}:${i + 1} 字段文案 key 未配置：${key}`);
      }
    }
  }

  // 方法自己的注解块里有没有 @XxxMapping：从参数行往上走，遇到空行或 } 就停，
  // 这样不会把上一个方法的 @PostMapping 误当成这个方法的
  function hasMappingAnnotationAbove(lines, idx) {
    const annotations = [];
    let k = idx - 1;
    while (k >= 0 && lines[k].trim().startsWith('@')) {
      annotations.push(lines[k].trim());
      k--;
    }
    // 多行签名：签名行本身不以 @ 开头时，继续往上找首个注解块
    while (k >= 0 && idx - k <= 15) {
      const t = lines[k].trim();
      if (t === '' || t.endsWith('}') || t.endsWith(';')) break;
      if (t.startsWith('@')) annotations.push(t);
      k--;
    }
    return annotations.some((line) => /@(Get|Post|Put|Delete|Patch|Request)Mapping\b/.test(line));
  }

  // Controller 参数漏 @Valid：类型是实现 Form 的 DTO，但参数前没有 @Valid
  for (const file of files) {
    const text = await readFile(file, 'utf8');
    if (!text.includes('@RestController')) continue;
    const rel = path.relative(ROOT, file).split(path.sep).join('/');
    const lines = text.split(/\r?\n/);
    for (let i = 0; i < lines.length; i++) {
      for (const type of formTypes) {
        const re = new RegExp(`(^|[^\\w.])${type}\\s+\\w+`);
        if (!re.test(lines[i])) continue;
        // 只看真正的入口方法：Sentinel blockHandler / 私有辅助方法同样带请求 DTO，但不是 HTTP 参数
        if (!hasMappingAnnotationAbove(lines, i)) continue;
        // @Valid 可能和参数写在同一行（@Valid @RequestBody XxxRequest req），也可能单独一行
        if (!/(^|[\s(,])@Valid\b/.test(lines[i])) {
          const block = [];
          for (let j = i - 1; j >= 0 && lines[j].trim().startsWith('@'); j--) {
            block.push(lines[j].trim());
          }
          if (block.some((line) => /^@Valid\b/.test(line))) continue;
          problems.push(`${rel}:${i + 1} 参数类型 ${type} 实现 Form 但缺少 @Valid，整张表单不会被校验`);
        }
      }
    }
  }

  if (problems.length > 0) {
    return {
      ok: false,
      output: `${problems.map((p) => `✗ ${p}`).join('\n')}\nform-annotation-check 失败：${problems.length} 处`,
    };
  }
  return {
    ok: true,
    output: `✓ form-annotation-check（${formCount} 个 Form 实现，${formTypes.size} 个参数类型）`,
  };
}

const failed = [];

// 三个静态校验互不依赖，并行跑；输出等全部结束再按顺序打，失败判定不受打印顺序影响
const staticJobs = [
  formAnnotationCheck().catch((err) => ({ ok: false, output: `form-annotation-check 异常：${err.message}` })),
  capture('i18n-check', process.execPath, [path.join(SKILLS_DIR, 'i18n-check', 'scripts', 'check.mjs')]),
  capture('db-init-check', process.execPath, [path.join(SKILLS_DIR, 'db-init-check', 'scripts', 'check.mjs')]),
];

const staticStarted = Date.now();
const staticResults = await Promise.all(staticJobs);
const formResult = staticResults[0];
const named = [
  { name: 'form-annotation-check', ...formResult },
  ...staticResults.slice(1),
];
for (const r of named) {
  console.log(`\n▶ ${r.name}`);
  if (r.output.trim()) console.log(r.output.trimEnd());
  if (!r.ok) failed.push(r.name);
}
console.log(`\n（静态校验合计 ${((Date.now() - staticStarted) / 1000).toFixed(1)}s）`);

if (!SKIP_BUILD) {
  const mvnArgs = ['-T', String(JOBS), '-B'];
  if (!INCREMENTAL) mvnArgs.push('clean');
  mvnArgs.push('install', '-DskipTests');
  if (!(await run(`后端编译（并行 ${JOBS}${INCREMENTAL ? '，增量' : ''}）`, 'mvn', mvnArgs))) {
    failed.push('mvn');
  }
}

if (!SKIP_FRONTEND) {
  const frontend = path.join(ROOT, 'youyu-web', 'youyu-admin');
  if (existsSync(frontend)) {
    if (!(await run('前端 type-check', 'npm', ['run', 'type-check'], frontend))) failed.push('frontend');
  } else {
    console.log('\n- 跳过前端：找不到 youyu-web/youyu-admin');
  }
}

if (failed.length > 0) {
  console.error(`\n✗ 未通过：${failed.join(', ')}`);
  process.exit(1);
}
console.log('\n✓ 全部检查通过');