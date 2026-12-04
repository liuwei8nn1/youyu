#!/usr/bin/env node
/**
 * i18n-check：国际化资源一致性校验（零依赖，Node 18+）
 *
 * 用法：
 *   node docs/agents/skills/i18n-check/scripts/check.mjs [--root <仓库根>]
 *
 * 退出码：0 通过；1 有问题；2 用法错误
 */
import { readdir, readFile } from 'node:fs/promises';
import path from 'node:path';

const args = process.argv.slice(2);
const rootIndex = args.indexOf('--root');
if (rootIndex > -1 && !args[rootIndex + 1]) {
  console.error('✗ --root 需要一个目录参数');
  process.exit(2);
}
const ROOT = rootIndex > -1 ? path.resolve(args[rootIndex + 1]) : process.cwd();
const SKIP_DIRS = new Set(['node_modules', 'target', '.git', 'dist', '.idea']);

function rel(p) {
  const r = path.relative(ROOT, p);
  return r.startsWith('..') ? p : r.split(path.sep).join('/');
}

async function walk(dir, files = []) {
  let entries;
  try {
    entries = await readdir(dir, { withFileTypes: true });
  } catch {
    return files;
  }
  for (const e of entries) {
    if (e.isDirectory()) {
      if (SKIP_DIRS.has(e.name)) continue;
      await walk(path.join(dir, e.name), files);
    } else {
      files.push(path.join(dir, e.name));
    }
  }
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
const propFiles = files.filter((f) => f.endsWith('.properties') && f.includes(resourcesMarker));
const keyConstFiles = files.filter((f) => f.endsWith('I18nKey.java'));

const problems = [];
const allKeys = new Set();
const groups = new Map();

for (const file of propFiles) {
  const { map, duplicates } = parseProperties(await readFile(file, 'utf8'));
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

for (const file of keyConstFiles) {
  const text = await readFile(file, 'utf8');
  const re = /public\s+static\s+final\s+String\s+\w+\s*=\s*"([^"]+)"/g;
  let m;
  while ((m = re.exec(text)) !== null) {
    if (!allKeys.has(m[1])) {
      problems.push(`${rel(file)} 引用的 key 在资源文件中不存在: ${m[1]}`);
    }
  }
}

console.log(`i18n-check：扫描 ${propFiles.length} 个资源文件、${keyConstFiles.length} 个 I18nKey 常量类`);
if (problems.length === 0) {
  console.log('✓ 通过');
  process.exit(0);
}
for (const p of problems) console.error(`✗ ${p}`);
console.error(`\n共 ${problems.length} 处问题`);
process.exit(1);
