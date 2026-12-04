#!/usr/bin/env node
/**
 * 从 Nacos 导出配置到本目录（文件名 = Data ID，零依赖，Node 18+）
 *
 * 用法：
 *   node nacos-config/export-configs.mjs
 *
 * 环境变量：
 *   NACOS_SERVER_ADDR  默认 127.0.0.1:8848
 *   NACOS_NAMESPACE    默认 youyu-cloud_prod
 *   NACOS_GROUP        默认 DEFAULT_GROUP
 *
 * 说明：
 *   - 只覆盖当前目录下与 Data ID 同名的文件；Nacos 上不存在的 Data ID 会跳过
 *   - 导出内容可能含敏感值，提交前检查是否已使用 ${ENV} 占位
 */
import { writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const DIR = path.dirname(fileURLToPath(import.meta.url));
const SERVER = process.env.NACOS_SERVER_ADDR || '127.0.0.1:8848';
const NAMESPACE = process.env.NACOS_NAMESPACE || 'youyu-cloud_prod';
const GROUP = process.env.NACOS_GROUP || 'DEFAULT_GROUP';

const DATA_IDS = [
  'common-db.yaml',
  'common-redis.yaml',
  'common-rocketmq.yaml',
  'common-sentinel.yaml',
  'common-xxl-job.yaml',
  'common-jwt.yaml',
  'gateway-sentinel.yaml',
  'gateway-service.yaml',
  'auth-service.yaml',
  'user-service.yaml',
  'basics-service.yaml',
  'product-service.yaml',
  'order-service.yaml',
  'youyu-seckill.yaml',
  'ai-service.yaml',
];

let exported = 0;

for (const dataId of DATA_IDS) {
  const url =
    `http://${SERVER}/nacos/v1/cs/configs?dataId=${encodeURIComponent(dataId)}` +
    `&group=${encodeURIComponent(GROUP)}&tenant=${encodeURIComponent(NAMESPACE)}`;
  let res;
  try {
    res = await fetch(url);
  } catch (err) {
    console.error(`✗ 无法连接 Nacos（${SERVER}）：${err.message}`);
    process.exit(2);
  }
  if (!res.ok) {
    console.log(`- 跳过 ${dataId}（Nacos 返回 ${res.status}）`);
    continue;
  }
  const text = await res.text();
  if (!text.trim()) {
    console.log(`- 跳过 ${dataId}（内容为空）`);
    continue;
  }
  await writeFile(path.join(DIR, dataId), text, 'utf8');
  console.log(`✓ ${dataId}`);
  exported += 1;
}

console.log(`\n完成：导出 ${exported} 个配置到 ${DIR}`);
console.log('提交前检查：敏感值是否已使用 ${ENV} 占位。');
