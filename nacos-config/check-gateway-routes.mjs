#!/usr/bin/env node
/**
 * 校验网关 dev / prod 两份路由是否同步（零依赖，Node 18+）
 *
 * 用法：
 *   node nacos-config/check-gateway-routes.mjs
 *
 * 对比项：路由 id 集合、每个 id 的 Path 谓词
 * 不对比 uri（dev 是 localhost，prod 是 lb://），那是预期差异。
 */
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const DIR = path.dirname(fileURLToPath(import.meta.url));
const DEV = path.join(DIR, '..', 'youyu-gateway', 'youyu-gateway-bootstrap', 'src', 'main', 'resources', 'application-dev.yml');
const PROD = path.join(DIR, 'gateway-service.yaml');

function extractRoutes(text) {
  const routes = new Map();
  let current = null;
  for (const line of text.split(/\r?\n/)) {
    const id = /^\s*-\s*id:\s*(\S+)/.exec(line);
    if (id) {
      current = id[1];
      routes.set(current, '');
      continue;
    }
    const p = /^\s*-\s*Path=(.+)$/.exec(line);
    if (p && current) routes.set(current, p[1].trim());
  }
  return routes;
}

const devRoutes = extractRoutes(await readFile(DEV, 'utf8'));
const prodRoutes = extractRoutes(await readFile(PROD, 'utf8'));

// `*-api-docs` 是 dev 专属（本地聚合文档，prod 关闭文档不暴露），不参与一致性对比
for (const id of [...devRoutes.keys()]) if (id.endsWith('-api-docs')) devRoutes.delete(id);
for (const id of [...prodRoutes.keys()]) if (id.endsWith('-api-docs')) prodRoutes.delete(id);

const problems = [];
for (const [id, p] of devRoutes) {
  if (!prodRoutes.has(id)) {
    problems.push(`prod 缺少路由: ${id}（dev Path=${p}）`);
  } else if (prodRoutes.get(id) !== p) {
    problems.push(`路由 ${id} 的 Path 不一致: dev=${p} / prod=${prodRoutes.get(id)}`);
  }
}
for (const id of prodRoutes.keys()) {
  if (!devRoutes.has(id)) problems.push(`dev 缺少路由: ${id}`);
}

console.log(`check-gateway-routes：dev ${devRoutes.size} 条，prod ${prodRoutes.size} 条`);
if (problems.length === 0) {
  console.log('✓ 两份路由一致');
  process.exit(0);
}
for (const p of problems) console.error(`✗ ${p}`);
console.error(`\n共 ${problems.length} 处不一致`);
process.exit(1);
