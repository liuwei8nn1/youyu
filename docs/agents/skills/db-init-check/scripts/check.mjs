#!/usr/bin/env node
/**
 * db-init-check：建表 DDL 规范静态校验（零依赖，Node 18+）
 *
 * 用法：
 *   node docs/agents/skills/db-init-check/scripts/check.mjs [--root <仓库根>]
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

/** 去掉整行 `--` 注释，避免注释里的 TIMESTAMP 等词造成误报 */
function stripLineComments(text) {
  return text
    .split(/\r?\n/)
    .filter((line) => !line.trim().startsWith('--'))
    .join('\n');
}

function blocks(text) {
  const out = [];
  const re = /CREATE\s+TABLE[\s\S]*?;/gi;
  let m;
  while ((m = re.exec(text)) !== null) out.push(m[0]);
  return out;
}

const files = await walk(ROOT);
const sqlFiles = files.filter((f) => {
  const normalized = f.split(path.sep).join('/');
  return normalized.includes('/sql/') && f.endsWith('.sql');
});

const problems = [];
let tableCount = 0;

/**
 * 第三方库托管的表：表名与 DDL 细节（外键、TIMESTAMP 等）由依赖库硬编码，本项目不可控，
 * 不适用 yy_ 前缀 / 禁外键等规范。豁免清单只收「改名就跑不起来」的表，业务表禁止借用。
 * 目前：SAA（spring-ai-alibaba-graph-core）MysqlSaver 按 `GRAPH_THREAD` / `GRAPH_CHECKPOINT`
 * 字面量建表与查询，其自带 DDL 含外键级联与 TIMESTAMP。
 */
const THIRD_PARTY_TABLES = new Set(['GRAPH_THREAD', 'GRAPH_CHECKPOINT']);

for (const file of sqlFiles) {
  const text = stripLineComments(await readFile(file, 'utf8'));
  for (const block of blocks(text)) {
    const nameMatch = /CREATE\s+TABLE\s+(?:IF\s+NOT\s+EXISTS\s+)?`?([A-Za-z0-9_]+)`?/i.exec(block);
    if (!nameMatch) continue;
    tableCount += 1;
    const table = nameMatch[1];
    if (THIRD_PARTY_TABLES.has(table)) continue;
    const where = `${rel(file)} [${table}]`;

    if (!/^yy_/.test(table)) problems.push(`${where} 表名缺少 yy_ 前缀`);
    if (!/^[a-z][a-z0-9_]*$/.test(table)) problems.push(`${where} 表名应为小写字母/数字/下划线`);

    if (!/PRIMARY\s+KEY/i.test(block)) problems.push(`${where} 缺少 PRIMARY KEY`);
    if (/FOREIGN\s+KEY|REFERENCES/i.test(block)) problems.push(`${where} 使用了外键（规范禁止）`);
    if (/\bTIMESTAMP\b/i.test(block)) problems.push(`${where} 使用了 TIMESTAMP（应改 DATETIME）`);
    if (!/ENGINE\s*=\s*InnoDB/i.test(block)) problems.push(`${where} 引擎不是 InnoDB`);
    if (!/CHARSET\s*=\s*utf8mb4/i.test(block)) problems.push(`${where} 字符集不是 utf8mb4`);

    const tableComment = /\)[^;]*COMMENT\s*=\s*'([^']*)'/i.exec(block);
    if (!tableComment || !tableComment[1].trim()) problems.push(`${where} 缺少表 COMMENT`);

    const keyRe = /^\s*(?:UNIQUE\s+)?KEY\s+`?([A-Za-z0-9_]+)`?/gim;
    let keyMatch;
    while ((keyMatch = keyRe.exec(block)) !== null) {
      const keyName = keyMatch[1];
      if (!/^(uk_|idx_)/.test(keyName)) {
        problems.push(`${where} 索引名 "${keyName}" 应以 uk_ 或 idx_ 开头`);
      }
    }

    const deleteTime = /`delete_time`\s+([^,\n]+)/i.exec(block);
    if (deleteTime) {
      const def = deleteTime[1];
      if (!/BIGINT/i.test(def) || !/NOT\s+NULL/i.test(def) || !/DEFAULT\s+0/i.test(def)) {
        problems.push(`${where} delete_time 必须是 BIGINT NOT NULL DEFAULT 0`);
      }
    }
  }
}

console.log(`db-init-check：扫描 ${sqlFiles.length} 个 SQL 文件、${tableCount} 张表`);
if (problems.length === 0) {
  console.log('✓ 通过');
  process.exit(0);
}
for (const p of problems) console.error(`✗ ${p}`);
console.error(`\n共 ${problems.length} 处问题`);
process.exit(1);
