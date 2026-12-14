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

  if (problems.length === 0) {
    console.log(`✓ form-annotation-check（${formCount} 个 Form 实现，${formTypes.size} 个参数类型）`);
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
