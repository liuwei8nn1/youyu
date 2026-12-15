#!/usr/bin/env node
/**
 * i18n-check：国际化资源一致性校验（零依赖，Node 18+）
 *
 * 用法：
 *   node docs/agents/skills/i18n-check/scripts/check.mjs [--root <仓库根>] [--timing]
 *
 * 目录遍历与文件读取走有界并发（默认 min(32, CPU×4)），
 * 解析与比对在内存里同步做，问题按文件路径排序输出，两次运行结果稳定。
 *
 * 退出码：0 通过；1 有问题；2 用法错误
 */
import { readdir, readFile } from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';

const startedAt = Date.now();
const args = process.argv.slice(2);
const rootIndex = args.indexOf('--root');
if (rootIndex > -1 && !args[rootIndex + 1]) {
  console.error('✗ --root 需要一个目录参数');
  process.exit(2);
}
const ROOT = rootIndex > -1 ? path.resolve(args[rootIndex + 1]) : process.cwd();
const TIMING = args.includes('--timing');
const SKIP_DIRS = new Set(['node_modules', 'target', '.git', 'dist', '.idea']);
const CONCURRENCY = Math.max(
  4,
  Math.min(32, (os.availableParallelism?.() ?? os.cpus().length) * 4),
);

function rel(p) {
  const r = path.relative(ROOT, p);
  return r.startsWith('..') ? p : r.split(path.sep).join('/');
}

/**
 * 有界并发遍历：readdir 并发发起，队列空且无在途任务才结束。
 * 串行递归在 Windows 上每次 readdir 都有固定开销，仓库越大差距越明显。
 */
async function walk(root) {
  const files = [];
  const queue = [root];
  let active = 0;

  await new Promise((resolve) => {
    const pump = () => {
      if (queue.length === 0) {
        if (active === 0) resolve();
        return;
      }
      while (active < CONCURRENCY && queue.length > 0) {
        const dir = queue.pop();
        active++;
        readdir(dir, { withFileTypes: true })
          .then((entries) => {
            for (const e of entries) {
              if (e.isDirectory()) {
                if (!SKIP_DIRS.has(e.name)) queue.push(path.join(dir, e.name));
              } else {
                files.push(path.join(dir, e.name));
              }
            }
          })
          .catch(() => {})
          .finally(() => {
            active--;
            pump();
          });
      }
    };
    pump();
  });

  return files;
}

/** 极简 .properties 解析：忽略注释 / 空行，key 取第一个 = 或 : 之前 */
function parseProperties(text) {
  const map = new Map();
  const duplicates = [];
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith('#') || line.startsWith('!')) continue;
    const idx = line.search(/[=:]/);
    if (idx <= 0) continue;
    const key = line.slice(0, idx).trim();
    if (map.has(key)) duplicates.push(key);
    map.set(key, line.slice(idx + 1).trim());
  }
  return { map, duplicates };
}

function localeOf(file) {
  const name = path.basename(file);
  if (name.includes('_zh_CN')) return 'zh';
  if (name.includes('_en')) return 'en';
  return 'default';
}

function baseNameOf(file) {
  return path.basename(file).replace(/_zh_CN|_en(?=\.properties$)/, '');
}

const files = await walk(ROOT);
const resourcesMarker = `${path.sep}src${path.sep}main${path.sep}resources${path.sep}`;
const propFiles = files
  .filter((f) => f.endsWith('.properties') && f.includes(resourcesMarker))
  .sort();
const keyConstFiles = files.filter((f) => f.endsWith('I18nKey.java')).sort();

const problems = [];
const allKeys = new Set();
const groups = new Map();

// 并发读全部资源文件，再按文件名顺序合并，保证输出与并发度无关
const propTexts = await Promise.all(propFiles.map((file) => readFile(file, 'utf8')));

for (let i = 0; i < propFiles.length; i++) {
  const file = propFiles[i];
  const { map, duplicates } = parseProperties(propTexts[i]);
  for (const k of map.keys()) allKeys.add(k);
  for (const k of duplicates) problems.push(`${rel(file)} 重复 key: ${k}`);

  const groupKey = path.join(path.dirname(file), baseNameOf(file));
  if (!groups.has(groupKey)) groups.set(groupKey, new Map());
  groups.get(groupKey).set(localeOf(file), { file, map });
}

for (const [, locales] of groups) {
  const base = locales.get('default');
  if (!base) continue;

  const zh = locales.get('zh');
  if (!zh) {
    problems.push(`${rel(base.file)} 缺少对应的 _zh_CN 资源文件`);
  }
  for (const loc of ['zh', 'en']) {
    const other = locales.get(loc);
    if (!other) continue;
    const missingInOther = [...base.map.keys()].filter((k) => !other.map.has(k));
    const missingInBase = [...other.map.keys()].filter((k) => !base.map.has(k));
    if (missingInOther.length) {
      problems.push(
        `${rel(other.file)} 缺少 ${missingInOther.length} 个 key（默认资源有）: ` +
          `${missingInOther.slice(0, 5).join(', ')}${missingInOther.length > 5 ? ' …' : ''}`,
      );
    }
    if (missingInBase.length) {
      problems.push(
        `${rel(base.file)} 缺少 ${missingInBase.length} 个 key（${loc} 有）: ` +
          `${missingInBase.slice(0, 5).join(', ')}${missingInBase.length > 5 ? ' …' : ''}`,
      );
    }
  }
}

const KEY_RE = /public\s+static\s+final\s+String\s+\w+\s*=\s*"([^"]+)"/g;
const keyTexts = await Promise.all(keyConstFiles.map((file) => readFile(file, 'utf8')));
for (let i = 0; i < keyConstFiles.length; i++) {
  const file = keyConstFiles[i];
  const re = new RegExp(KEY_RE.source, 'g');
  let m;
  while ((m = re.exec(keyTexts[i])) !== null) {
    if (!allKeys.has(m[1])) {
      problems.push(`${rel(file)} 引用的 key 在资源文件中不存在: ${m[1]}`);
    }
  }
}

console.log(`i18n-check：扫描 ${propFiles.length} 个资源文件、${keyConstFiles.length} 个 I18nKey 常量类`);
if (TIMING) console.log(`  并发度 ${CONCURRENCY}，耗时 ${Date.now() - startedAt} ms`);
if (problems.length === 0) {
  console.log('✓ 通过');
  process.exit(0);
}
for (const p of problems) console.error(`✗ ${p}`);
console.error(`\n共 ${problems.length} 处问题`);
process.exit(1);