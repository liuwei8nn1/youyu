import test from 'node:test';
import assert from 'node:assert/strict';
import { processImports } from './optimize-imports.mjs';

const source = (imports, body) => `package p;\n\n${imports.join('\n')}\n\n${body}\n`;

test('多个已有通配符并存时保留同包显式导入用于消歧义', () => {
  const input = source(
    ['import java.sql.*;', 'import java.util.*;', 'import java.util.Date;'],
    'class A { Date date; }'
  );
  const output = processImports(input, { wildcardThreshold: 5 });
  assert.match(output.content, /import java\.sql\.\*;/);
  assert.match(output.content, /import java\.util\.\*;/);
  assert.match(output.content, /import java\.util\.Date;/);
  assert.equal(processImports(output.content, { wildcardThreshold: 5 }).content, output.content, '重复整理结果稳定');
});

test('已有通配符时其他包达到阈值也不合并，避免新增通配符冲突', () => {
  const input = source([
    'import java.sql.*;',
    'import java.util.Date;',
    'import java.util.List;',
    'import java.util.Map;',
    'import java.util.Set;',
    'import java.util.UUID;'
  ], 'class A { Date date; List l; Map m; Set s; UUID u; }');
  const output = processImports(input, { wildcardThreshold: 5 });
  assert.match(output.content, /import java\.sql\.\*;/);
  assert.doesNotMatch(output.content, /import java\.util\.\*;/);
  assert.match(output.content, /import java\.util\.Date;/);
  assert.equal(processImports(output.content, { wildcardThreshold: 5 }).content, output.content, '重复整理结果稳定');
});

test('两个包同时达到阈值时都不合并，避免同时生成多个通配符', () => {
  const input = source([
    'import java.sql.Connection;',
    'import java.sql.DriverManager;',
    'import java.sql.ResultSet;',
    'import java.sql.Statement;',
    'import java.sql.Timestamp;',
    'import java.util.Date;',
    'import java.util.List;',
    'import java.util.Map;',
    'import java.util.Set;',
    'import java.util.UUID;'
  ], 'class A { Date d; List l; Map m; Set s; UUID u; Connection c; DriverManager dm; ResultSet r; Statement st; Timestamp ts; }');
  const output = processImports(input, { wildcardThreshold: 5 });
  assert.doesNotMatch(output.content, /import .*\.\*;/);
  assert.match(output.content, /import java\.util\.Date;/);
  assert.equal(processImports(output.content, { wildcardThreshold: 5 }).content, output.content, '重复整理结果稳定');
});

test('仅一个包达到阈值且无已有通配符时仍正常合并', () => {
  const input = source([
    'import java.util.Date;',
    'import java.util.List;',
    'import java.util.Map;',
    'import java.util.Set;',
    'import java.util.UUID;'
  ], 'class A { Date d; List l; Map m; Set s; UUID u; }');
  const output = processImports(input, { wildcardThreshold: 5 });
  assert.match(output.content, /import java\.util\.\*;/);
  assert.doesNotMatch(output.content, /import java\.util\.Date;/);
});