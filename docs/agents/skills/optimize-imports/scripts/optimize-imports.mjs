#!/usr/bin/env node
/**
 * Java 导包优化脚本（对齐 IntelliJ IDEA Optimize Imports）
 * 功能：删除未使用/重复/同包/java.lang 冗余导入，同包超阈值合并为通配符，按 OpenIDE / IDEA 默认布局分组排序
 * 布局：其他导入 → 空行 → javax/java（javax 在前）→ 空行 → static
 * 不做通配符展开（识别不出 pkg.* 实际用到哪些类），已有 pkg.* 保持原样
 * 零外部依赖，Node 18+ 即可运行
 */

import fs from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..', '..', '..');

/**
 * 导入整理配置（唯一调整入口，改这里即可）
 * 阈值对应 OpenIDEA 内置 java-analyzer LSP 的 `.editorconfig` 键（`> N` 不是 IDE 语义）：
 * - wildcardThreshold:        `ij_java_class_count_to_use_import_on_demand`，同一包用到的类「达到」阈值即合并为 `*`
 * - staticWildcardThreshold:  `ij_java_names_count_to_use_static_import_on_demand`，同一个类用到的静态成员「达到」阈值即合并
 * 0 表示不合并为通配符。
 */
export const IMPORT_CONFIG = {
	wildcardThreshold: 5,
	staticWildcardThreshold: 5
};

// 分组优先级：数字越小越靠前（对齐 OpenIDE / IDEA 默认导入布局：其他导入 → 空行 → javax/java → 空行 → 静态导入）
export function groupPriority(importPath) {
	if (importPath.startsWith('java.') || importPath.startsWith('javax.')) return 2;
	return 1; // 其他所有导入（第三方 + 项目内部）排在最前
}

// 组内排序：javax.* 排在 java.* 之前，其余按完整路径码点序（稳定，不受 locale 影响）
export function compareImportPath(a, b) {
	const aJavax = a.startsWith('javax.');
	const bJavax = b.startsWith('javax.');
	if (aJavax !== bJavax) return aJavax ? -1 : 1;
	return a < b ? -1 : a > b ? 1 : 0;
}

// 解析单个 import 语句
// 返回 { type: 'normal'|'static', path: 'pkg.Class', isWildcard: true/false, raw: 'original line', lineNum: n }
export function parseImport(line, lineNum) {
	const staticMatch = line.match(/^\s*import\s+static\s+([\w.]+(\.\*)?)\s*;/);
	if (staticMatch) {
		const full = staticMatch[1];
		return {
			type: 'static',
			path: full,
			isWildcard: full.endsWith('.*'),
			raw: line.trim(),
			lineNum
		};
	}
	const normalMatch = line.match(/^\s*import\s+([\w.]+(\.\*)?)\s*;/);
	if (normalMatch) {
		const full = normalMatch[1];
		return {
			type: 'normal',
			path: full,
			isWildcard: full.endsWith('.*'),
			raw: line.trim(),
			lineNum
		};
	}
	return null;
}

// 提取包前缀：com.youyu.user.domain.model.User -> com.youyu.user.domain.model
export function getPackagePrefix(fullPath) {
	const idx = fullPath.lastIndexOf('.');
	return idx > 0 ? fullPath.slice(0, idx) : '';
}

// 提取最后一段（类名 / 静态成员名）
export function getSimpleName(fullPath) {
	const idx = fullPath.lastIndexOf('.');
	return idx >= 0 ? fullPath.slice(idx + 1) : fullPath;
}

function escapeRegExp(str) {
	return str.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

// 判断标识符是否在文本中作为独立单词出现过（Java 标识符允许 字母/数字/_/$，含 Unicode 字母）
const identifierRegexCache = new Map();
export function isIdentifierReferenced(name, text) {
	if (!name) return false;
	let regex = identifierRegexCache.get(name);
	if (!regex) {
		regex = new RegExp(`(?<![\\p{L}\\p{N}_$])${escapeRegExp(name)}(?![\\p{L}\\p{N}_$])`, 'u');
		identifierRegexCache.set(name, regex);
	}
	return regex.test(text);
}

// 读取文件声明的包名（没有 package 声明时返回 null）
function getDeclaredPackage(lines) {
	for (const line of lines) {
		const m = line.match(/^\s*package\s+([\w.$]+)\s*;/);
		if (m) return m[1];
	}
	return null;
}

// java.lang 下的普通导入冗余（如 import java.lang.String / import java.lang.*），嵌套类 java.lang.Thread.State 不算
function isJavaLangRedundant(imp) {
	if (imp.type !== 'normal') return false;
	if (imp.path === 'java.lang.*') return true;
	if (imp.isWildcard) return false;
	return imp.path.startsWith('java.lang.') && !imp.path.slice('java.lang.'.length).includes('.');
}

// 处理单个文件的导入块
export function processImports(content, options) {
	const lines = content.split(/\r?\n/);
	const imports = [];
	let importBlockStart = -1;
	let importBlockEnd = -1;
	let inImportBlock = false;

	// 第一遍：定位 import 块、收集 import 语句
	for (let i = 0; i < lines.length; i++) {
		const line = lines[i];
		const trimmed = line.trim();

		const parsed = parseImport(line, i);
		if (parsed) {
			if (!inImportBlock) {
				importBlockStart = i;
				inImportBlock = true;
			}
			imports.push(parsed);
			importBlockEnd = i;
			continue;
		}

		// import 块结束条件：已经进入 import 块，遇到非空、非注释、非 import 的行
		if (inImportBlock) {
			if (trimmed === '' || trimmed.startsWith('//')) {
				continue;
			}
			break;
		}
	}

	if (imports.length === 0) {
		return {
			content,
			changed: false,
			diff: '',
			stats: {removed: 0, added: 0, merged: 0, reordered: 0}
		};
	}

	// 安全保护：import 块内有注释/非 import 行时，不自动重排（避免丢注释）
	for (let i = importBlockStart; i <= importBlockEnd; i++) {
		const trimmed = lines[i].trim();
		if (trimmed !== '' && !parseImport(lines[i], i)) {
			return {
				content,
				changed: false,
				diff: '',
				stats: {removed: 0, added: 0, merged: 0, reordered: 0},
				skipped: 'import block contains comments'
			};
		}
	}

	// import 块以外的全文（含注释/Javadoc），用于判断导入是否被引用
	const bodyText = [
		...lines.slice(0, importBlockStart),
		...lines.slice(importBlockEnd + 1)
	].join('\n');
	const packageName = getDeclaredPackage(lines);

	// 分离普通导入和静态导入
	const normalImports = imports.filter(i => i.type === 'normal');
	const staticImports = imports.filter(i => i.type === 'static');

	// 处理普通导入
	const {processed: processedNormal, stats: normalStats} = processImportGroup(normalImports, {
		...options,
		isStatic: false,
		bodyText,
		packageName
	});
	// 处理静态导入
	const {processed: processedStatic, stats: staticStats} = processImportGroup(staticImports, {
		...options,
		isStatic: true,
		bodyText,
		packageName
	});

	// 合并统计
	const stats = {
		removed: normalStats.removed + staticStats.removed,
		added: normalStats.added + staticStats.added,
		merged: normalStats.merged + staticStats.merged,
		reordered: (normalStats.reordered || 0) + (staticStats.reordered || 0)
	};

	// 重新构建导入块
	const newImportLines = buildImportBlock(processedNormal, processedStatic);

	// 替换原 import 块，保留原文件的换行风格（CRLF / LF）
	const eol = content.includes('\r\n') ? '\r\n' : '\n';
	const newLines = [
		...lines.slice(0, importBlockStart),
		...newImportLines,
		...lines.slice(importBlockEnd + 1)
	];

	const newContent = newLines.join(eol);
	const changed = newContent !== content;

	let diff = '';
	if (changed && options.dryRun) {
		diff = generateDiff(content, newContent, path.basename(options.filePath || 'input'));
	}

	return {content: newContent, changed, diff, stats};
}

// 处理一组导入（普通或静态）
export function processImportGroup(imports, options) {
	if (imports.length === 0) return {processed: [], stats: {removed: 0, added: 0, merged: 0, reordered: 0}};

	const isStatic = options.isStatic === true;
	const prefix = isStatic ? 'import static ' : 'import ';
	const threshold = isStatic
		? (options.staticWildcardThreshold ?? IMPORT_CONFIG.staticWildcardThreshold)
		: (options.wildcardThreshold ?? IMPORT_CONFIG.wildcardThreshold);
	const keepExplicit = options.keepExplicit === true;
	const bodyText = typeof options.bodyText === 'string' ? options.bodyText : null;
	const packageName = options.packageName || null;

	const seen = new Set();
	const candidates = [];
	let removed = 0;

	for (const imp of imports) {
		// 1. 去掉完全相同的重复导入行（保留第一次出现）
		const key = `${imp.type}|${imp.path}`;
		if (seen.has(key)) {
			removed++;
			continue;
		}
		seen.add(key);

		// 2. 普通导入：与当前文件同包 -> 冗余
		if (!isStatic && packageName && getPackagePrefix(imp.path) === packageName) {
			removed++;
			continue;
		}

		// 3. 普通导入：java.lang 下的直接类 / java.lang.* -> 冗余
		if (isJavaLangRedundant(imp)) {
			removed++;
			continue;
		}

		// 4. 未使用的具体导入：简单名在 import 块以外全文没有作为独立标识符出现过
		//    通配符不判断（不知道包里有哪些类）；找不到 => 一定未使用，直接删
		if (!imp.isWildcard && bodyText !== null) {
			const simpleName = getSimpleName(imp.path);
			if (!isIdentifierReferenced(simpleName, bodyText)) {
				removed++;
				continue;
			}
		}

		candidates.push(imp);
	}

	// 按包前缀分组
	const byPackage = new Map(); // prefix -> { wildcards: [], specifics: [] }
	for (const imp of candidates) {
		const pkg = getPackagePrefix(imp.path);
		if (!byPackage.has(pkg)) {
			byPackage.set(pkg, {wildcards: [], specifics: []});
		}
		const group = byPackage.get(pkg);
		if (imp.isWildcard) {
			group.wildcards.push(imp);
		} else {
			group.specifics.push(imp);
		}
	}

	const result = [];
	let added = 0;
	let merged = 0;
	// 同一组导入内跨包的通配符数量：多个通配符并存时，简单类名可能冲突，
	// 无法从静态文本判断包内容，保守保留显式导入并跳过多包合并。
	const wildcardPackageCount = new Set(candidates.filter(imp => imp.isWildcard).map(imp => imp.path)).size;
	// 本轮会合并为通配符的包数量也要纳入判断：即使原文件没有通配符，
	// 两个包同时达到阈值也会生成多个通配符，可能让 Date 之类的简单类名产生歧义。
	const mergeEligiblePackageCount = [...byPackage.values()].filter(group =>
		group.wildcards.length === 0 && threshold > 0 && group.specifics.length >= threshold && !keepExplicit
	).length;
	const canMergeToWildcard = threshold > 0 && !keepExplicit
		&& wildcardPackageCount === 0 && mergeEligiblePackageCount === 1;

	for (const [pkg, group] of byPackage) {
		const {wildcards, specifics} = group;

		if (wildcards.length > 0) {
			// 已有通配符：保留一个通配符及其他重复通配符；存在其他包通配符时保留同包显式导入用于消歧义
			result.push({...wildcards[0], raw: `${prefix}${pkg}.*;`});
			removed += wildcards.length - 1;
			if (wildcardPackageCount > 1) {
				for (const sp of specifics) result.push(sp);
			} else {
				removed += specifics.length;
			}
		} else if (canMergeToWildcard && specifics.length >= threshold) {
			// 同一包具体导入数量「达到」阈值：合并为通配符（与 OpenIDEA java-analyzer 的 >= 语义一致）
			result.push({
				type: isStatic ? 'static' : 'normal',
				path: `${pkg}.*`,
				isWildcard: true,
				raw: `${prefix}${pkg}.*;`,
				lineNum: -1
			});
			merged += 1;
			removed += specifics.length;
			added += 1;
		} else {
			for (const sp of specifics) result.push(sp);
		}
	}

	// 分组排序：其他导入一组，java/javax 一组（组间空行）；组内 javax 在 java 前，其余按完整路径码点序
	const preSortPaths = result.map(i => i.path);
	const grouped = new Map();
	for (const imp of result) {
		const pri = groupPriority(imp.path);
		if (!grouped.has(pri)) grouped.set(pri, []);
		grouped.get(pri).push(imp);
	}
	for (const [, arr] of grouped) {
		arr.sort((a, b) => compareImportPath(a.path, b.path));
	}
	const sorted = [];
	for (const pri of [1, 2]) {
		if (grouped.has(pri)) sorted.push(...grouped.get(pri));
	}

	// 与排序前顺序比较（只比较路径，删除/合并过的不算重排因素：改变顺序才计）
	const sortedPaths = sorted.map(i => i.path);
	const reordered = JSON.stringify(preSortPaths) !== JSON.stringify(sortedPaths);

	return {
		processed: sorted,
		stats: {removed, added, merged, reordered: reordered ? 1 : 0}
	};
}

// 构建导入块文本行（对齐 OpenIDE / IDEA 默认导入布局：其他导入 → 空行 → javax/java（javax 在前）→ 空行 → static）
function buildImportBlock(normalImports, staticImports) {
	const lines = [];

	let lastGroup = -1;
	for (const imp of normalImports) {
		const pri = groupPriority(imp.path);
		if (lastGroup !== -1 && pri !== lastGroup) {
			lines.push(''); // 组间空行
		}
		lines.push(imp.raw);
		lastGroup = pri;
	}

	if (normalImports.length > 0 && staticImports.length > 0) {
		lines.push('');
	}

	const sortedStatic = [...staticImports].sort((a, b) => compareImportPath(a.path, b.path));
	for (const imp of sortedStatic) {
		lines.push(imp.raw);
	}

	return lines;
}

// 生成简单的 diff 文本（基于导入序列对比，显示增删和重排）
function generateDiff(oldContent, newContent, fileName) {
	function extractImportSequence(content) {
		const lines = content.split(/\r?\n/);
		const imports = [];
		let inImportBlock = false;
		for (const line of lines) {
			const trimmed = line.trim();
			if (trimmed.startsWith('import ')) {
				inImportBlock = true;
				imports.push(trimmed);
			} else if (inImportBlock) {
				if (trimmed === '' || trimmed.startsWith('//')) {
					continue;
				} else {
					break;
				}
			}
		}
		return imports;
	}

	const oldImports = extractImportSequence(oldContent);
	const newImports = extractImportSequence(newContent);

	const oldSet = new Set(oldImports);
	const newSet = new Set(newImports);
	const reordered = JSON.stringify(oldImports.filter(x => newSet.has(x))) !== JSON.stringify(newImports.filter(x => oldSet.has(x)));

	const ops = lcsDiff(oldImports, newImports);
	const diffLines = [`=== ${fileName} ===`, '--- diff ---'];
	for (const op of ops) {
		diffLines.push(`${op.type === 'equal' ? ' ' : op.type === 'delete' ? '-' : '+'}${op.line}`);
	}

	const removedCount = ops.filter(op => op.type === 'delete').length;
	const addedCount = ops.filter(op => op.type === 'insert').length;
	let summary = `${removedCount} removed, ${addedCount} added`;
	if (reordered) summary += ', reordered';
	diffLines.push(`Summary: ${summary}`);

	if (removedCount === 0 && addedCount === 0) {
		diffLines.push(`(no import changes)`);
	}
	return diffLines.join('\n');
}

// 基于最长公共子序列的导入行 diff（O(n*m)，导入语句通常很少）
function lcsDiff(a, b) {
	const n = a.length, m = b.length;
	const dp = Array.from({length: n + 1}, () => new Uint32Array(m + 1));
	for (let i = n - 1; i >= 0; i--) {
		for (let j = m - 1; j >= 0; j--) {
			dp[i][j] = a[i] === b[j] ? dp[i + 1][j + 1] + 1 : Math.max(dp[i + 1][j], dp[i][j + 1]);
		}
	}
	const ops = [];
	let i = 0, j = 0;
	while (i < n && j < m) {
		if (a[i] === b[j]) {
			ops.push({type: 'equal', line: a[i]});
			i++;
			j++;
		} else if (dp[i + 1][j] >= dp[i][j + 1]) {
			ops.push({type: 'delete', line: a[i++]});
		} else {
			ops.push({type: 'insert', line: b[j++]});
		}
	}
	while (i < n) ops.push({type: 'delete', line: a[i++]});
	while (j < m) ops.push({type: 'insert', line: b[j++]});
	return ops;
}

// 查找所有 .java 文件
export async function findJavaFiles(dir) {
	const files = [];

	async function walk(d) {
		const entries = await fs.promises.readdir(d, {withFileTypes: true});
		for (const e of entries) {
			const full = path.join(d, e.name);
			if (e.isDirectory()) {
				if (!e.name.startsWith('.') && e.name !== 'node_modules' && e.name !== 'target' && e.name !== 'build') {
					await walk(full);
				}
			} else if (e.isFile() && e.name.endsWith('.java')) {
				files.push(full);
			}
		}
	}

	await walk(dir);
	return files;
}

function parseThreshold(value, fallback) {
	const n = parseInt(value, 10);
	return Number.isFinite(n) && n >= 0 ? n : fallback;
}

// 主入口
async function main() {
	const args = process.argv.slice(2);
	const options = {
		filePath: null,
		dryRun: true,
		write: false,
		check: false,
		wildcardThreshold: IMPORT_CONFIG.wildcardThreshold,
		staticWildcardThreshold: IMPORT_CONFIG.staticWildcardThreshold,
		keepExplicit: false,
		stdin: false,
		stdout: false,
		encoding: 'utf8'
	};

	// 简易参数解析
	for (let i = 0; i < args.length; i++) {
		const a = args[i];
		if (a === '--dry-run') options.dryRun = true;
		else if (a === '--write') {
			options.write = true;
			options.dryRun = false;
		} else if (a === '--check') options.check = true;
		else if (a === '--keep-explicit') options.keepExplicit = true;
		else if (a === '--stdin') options.stdin = true;
		else if (a === '--stdout') options.stdout = true;
		else if (a.startsWith('--wildcard-threshold=')) {
			options.wildcardThreshold = parseThreshold(a.split('=')[1], IMPORT_CONFIG.wildcardThreshold);
		} else if (a === '--wildcard-threshold') {
			options.wildcardThreshold = parseThreshold(args[++i], IMPORT_CONFIG.wildcardThreshold);
		} else if (a.startsWith('--static-wildcard-threshold=')) {
			options.staticWildcardThreshold = parseThreshold(a.split('=')[1], IMPORT_CONFIG.staticWildcardThreshold);
		} else if (a === '--static-wildcard-threshold') {
			options.staticWildcardThreshold = parseThreshold(args[++i], IMPORT_CONFIG.staticWildcardThreshold);
		} else if (a.startsWith('--encoding=')) {
			options.encoding = a.split('=')[1];
		} else if (a === '--encoding') {
			options.encoding = args[++i] || 'utf8';
		} else if (!a.startsWith('-')) {
			options.filePath = a;
		}
	}

	// stdin 模式
	if (options.stdin) {
		const input = await new Promise(resolve => {
			let data = '';
			process.stdin.setEncoding(options.encoding);
			process.stdin.on('data', chunk => data += chunk);
			process.stdin.on('end', () => resolve(data));
		});
		options.filePath = options.filePath || 'stdin';
		const result = processImports(input, options);
		if (options.stdout) {
			process.stdout.write(result.content);
		} else {
			if (result.diff) console.log(result.diff);
		}
		process.exit(options.check && result.changed ? 1 : 0);
		return;
	}

	if (!options.filePath) {
		console.error('用法: node optimize-imports.mjs [options] <file|dir>');
		console.error('  --check                     仅检查（文件整理后是否还有变化，或是否存在未使用/冗余/待合并/待排序），exit 1=有问题');
		console.error('  --write                     原地修改文件');
		console.error('  --dry-run                   只显示 diff（默认）');
		console.error(`  --wildcard-threshold=N      普通导入：同一包具体导入「达到」N 个合并为 *，默认 ${IMPORT_CONFIG.wildcardThreshold}，0=不合并`);
		console.error(`  --static-wildcard-threshold=N 静态导入：同一类「达到」N 个成员合并为 *，默认 ${IMPORT_CONFIG.staticWildcardThreshold}，0=不合并`);
		console.error('  --keep-explicit             不合并为通配符（仍会删未使用/冗余/去重/排序）');
		console.error('  --stdin --stdout            管道模式');
		process.exit(2);
	}

	const absPath = path.resolve(process.cwd(), options.filePath);
	let stats = {totalFiles: 0, changedFiles: 0, totalRemoved: 0, totalAdded: 0, totalMerged: 0};
	let checkIssues = [];

	async function processFile(file) {
		options.filePath = file;
		const content = await fs.promises.readFile(file, options.encoding);
		const result = processImports(content, options);

		if (result.skipped) {
			console.error(`[skip] ${path.relative(process.cwd(), file)}: ${result.skipped}`);
			stats.totalFiles++;
			return;
		}

		// --check 与 --write 使用同一套判定：整理后无变化才算通过（已有 pkg.* 不展开，也不会被当成问题）
		const hasIssues = result.changed;

		if (options.check) {
			if (hasIssues) {
				const parts = [];
				if (result.stats.removed) parts.push(`${result.stats.removed} removed`);
				if (result.stats.merged) parts.push(`${result.stats.merged} merged -> *`);
				if (result.stats.reordered) parts.push('reordered');
				checkIssues.push(`${file}: ${parts.join(', ') || 'imports need optimization'}`);
				stats.changedFiles++;
				stats.totalRemoved += result.stats.removed;
				stats.totalAdded += result.stats.added;
				stats.totalMerged += result.stats.merged;
			}
		} else if (options.write) {
			if (result.changed) {
				await fs.promises.writeFile(file, result.content, options.encoding);
				console.log(`[write] ${path.relative(process.cwd(), file)}`);
				stats.changedFiles++;
				stats.totalRemoved += result.stats.removed;
				stats.totalAdded += result.stats.added;
				stats.totalMerged += result.stats.merged;
			}
		} else if (result.changed && result.diff) {
			console.log(result.diff);
			stats.changedFiles++;
			stats.totalRemoved += result.stats.removed;
			stats.totalAdded += result.stats.added;
			stats.totalMerged += result.stats.merged;
		}
		stats.totalFiles++;
	}

	const stat = await fs.promises.stat(absPath);
	if (stat.isDirectory()) {
		const files = await findJavaFiles(absPath);
		for (const f of files) await processFile(f);
	} else {
		await processFile(absPath);
	}

	if (options.check) {
		if (checkIssues.length > 0) {
			console.error(`[check] ${checkIssues.length} file(s) with import issues:`);
			for (const iss of checkIssues) console.error(`  ${iss}`);
			process.exit(1);
		} else {
			process.exit(0);
		}
	}

	// 汇总
	if (stats.totalFiles > 1) {
		console.log(`\n=== Summary ===`);
		console.log(`Files scanned: ${stats.totalFiles}`);
		console.log(`Files changed: ${stats.changedFiles}`);
		console.log(`Imports removed: ${stats.totalRemoved}`);
		console.log(`Imports added: ${stats.totalAdded}`);
		console.log(`Merged to wildcard: ${stats.totalMerged}`);
	}
}

// 仅作为入口脚本直接运行时执行 main()，被其他模块 import 时不自动执行
const scriptFile = fileURLToPath(import.meta.url);
const runAsCli = process.argv[1] && path.resolve(process.argv[1]).toLowerCase() === scriptFile.toLowerCase();
if (runAsCli) {
	main().catch(e => {
		console.error(`ERROR: ${e.message}`);
		process.exit(1);
	});
}