#!/usr/bin/env node
/**
 * memory-capture 采集脚本：把要点追加到 <项目>/.memsearch/memory/YYYY-MM-DD.md 并重建索引。
 * 只做确定性动作：校验项目根 → 取/推导 collection → 建目录/文件 → 追加块 → memsearch index。
 * 不做去重、不判断内容，要点由模型写好传入。
 *
 * 用法：
 *   node capture.mjs --host doubao --text "<要点>" --project <项目目录> [--session <id> --turn <n>] [--source <url>]
 *   node capture.mjs --host doubao --file points.md --project <项目目录>
 *   node capture.mjs --host trae --file - --project <项目目录>     # 从 stdin 读要点
 *   node capture.mjs --project <项目目录> --list-anchors [--days 2] # 看最近几天已有锚点（只读）
 *   node capture.mjs --help
 *
 * 要点文件：每行一条，`- ` 开头（没带 `- ` 的会自动补上）；空行、裸符号行、HTML 注释行、Markdown 标题行忽略。
 * 退出码：0 成功；1 参数/输入错误；2 已写入但索引失败。
 */
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import crypto from 'node:crypto';
import {spawnSync} from 'node:child_process';

const HELP = `memory-capture capture.mjs

选项：
  --text <text>        要点文本（多行，每行一条；推荐，不落临时文件）
  --file <path>        要点文件（每行一条；传 - 表示读 stdin）
  --host <name>        宿主名：trae / doubao（缺省 unknown）
  --session <id>       会话 id（必须与 --turn 同时提供）
  --turn <n>           轮次编号（必须与 --session 同时提供）
  --source <ref>       来源链接或文件路径（可选，拿不到就不传；写入锚点注释便于溯源）
  --project <dir>      项目根目录（必传，建议绝对路径；目录需含 .memsearch 或 .git）
  --init-project       允许在既没有 .memsearch 也没有 .git 的全新目录里新建记忆库
  --collection <name>  手动指定 collection（缺省读 .memsearch/.index-state.json，再按路径公式推导）
  --list-anchors       只列出最近几天 memory 文件里已有的锚点（只读，用于判断增量）
  --days <n>           --list-anchors 往前看几天（缺省 2：今天+昨天）
  --dry-run            只打印将要追加的内容，不写文件、不跑索引
  --no-index           只写文件，不跑 memsearch index（自测用）
  --time HH:MM[:SS]    覆盖当前时间（自测用）
  --help               显示本帮助`;

const VALUE_OPTIONS = new Set(['text', 'file', 'host', 'session', 'turn', 'source', 'project', 'collection', 'time', 'days']);

function parseArgs(argv) {
	const out = {noIndex: false, dryRun: false, listAnchors: false, initProject: false};
	for (let i = 0; i < argv.length; i++) {
		const a = argv[i];
		if (a === '--help' || a === '-h') out.help = true;
		else if (a === '--no-index') out.noIndex = true;
		else if (a === '--dry-run') out.dryRun = true;
		else if (a === '--list-anchors') out.listAnchors = true;
		else if (a === '--init-project') out.initProject = true;
		else if (a.startsWith('--')) {
			const key = a.slice(2);
			const val = argv[++i];
			if (val === undefined || (val.startsWith('--') && VALUE_OPTIONS.has(val.slice(2)))) fail(`选项 ${a} 缺少值`);
			out[key] = val;
		} else fail(`无法识别的参数：${a}`);
	}
	return out;
}

function fail(msg, code = 1) {
	console.error(`ERROR: ${msg}`);
	process.exit(code);
}

function pad2(n) {
	return String(n).padStart(2, '0');
}

function resolveProjectRoot(arg, initProject) {
	if (!arg) fail('缺少 --project <项目目录>：必须显式传当前项目根目录（绝对路径）');
	const root = path.resolve(arg);
	if (!fs.existsSync(root) || !fs.statSync(root).isDirectory()) fail(`--project 目录不存在：${root}`);
	const hasMem = fs.existsSync(path.join(root, '.memsearch'));
	const hasGit = fs.existsSync(path.join(root, '.git'));
	if (!hasMem && !hasGit && !initProject) {
		fail(`--project 目录里既没有 .memsearch 也没有 .git：${root}；若确认要在全新项目里新建记忆库，请加 --init-project`);
	}
	return root;
}

function normalizeAbsPath(root) {
	let abs = root.replace(/\\/g, '/').replace(/\/+$/, '');
	// Windows 盘符统一大写，避免 E:\ 与 e:\ 推导出不同 collection
	if (/^[a-z]:\//.test(abs)) abs = abs[0].toUpperCase() + abs.slice(1);
	return abs;
}

function deriveCollection(root) {
	const abs = normalizeAbsPath(root);
	let leaf = path.basename(root).toLowerCase().replace(/[^a-z0-9]/g, '_').replace(/_+/g, '_').replace(/^_+|_+$/g, '');
	leaf = leaf.slice(0, 40);
	const hex = crypto.createHash('sha256').update(abs, 'utf8').digest('hex').slice(0, 8);
	return `ms_${leaf}_${hex}`;
}

function resolveCollection(root, override) {
	if (override) return {collection: override.trim(), from: '--collection'};
	const stateFile = path.join(root, '.memsearch', '.index-state.json');
	if (fs.existsSync(stateFile)) {
		try {
			const state = JSON.parse(fs.readFileSync(stateFile, 'utf8').replace(/^\uFEFF/, ''));
			if (state && typeof state.collection === 'string' && state.collection.trim()) {
				return {collection: state.collection.trim(), from: '.index-state.json'};
			}
		} catch {
			// state 文件损坏时退回公式推导
		}
	}
	return {collection: deriveCollection(root), from: 'formula'};
}

function readPoints(args) {
	let raw;
	if (args.text !== undefined) raw = String(args.text);
	else if (args.file === '-') raw = fs.readFileSync(0, 'utf8');
	else if (args.file) {
		if (!fs.existsSync(args.file)) fail(`要点文件不存在：${args.file}`);
		raw = fs.readFileSync(args.file, 'utf8');
	} else if (!process.stdin.isTTY) raw = fs.readFileSync(0, 'utf8');
	else fail('缺少要点：用 --text "<要点>" / --file <要点文件> / --file - 从 stdin 传入');

	const bullets = [];
	for (const line of raw.replace(/^\uFEFF/, '').split(/\r?\n/)) {
		const t = line.trim();
		if (!t) continue;
		if (t.startsWith('<!--')) continue;
		// 只跳过 Markdown 标题（# 后跟空格），不误伤 `#1 问题` 这类要点
		if (/^#{1,6}(\s|$)/.test(t)) continue;
		// 裸符号行（只有 - / * / •）直接忽略，避免写成 `- -`
		if (/^[-*•]$/.test(t)) continue;
		const m = /^[-*•]\s+(.*)$/.exec(t);
		if (m) {
			if (m[1].trim()) bullets.push(`- ${m[1].trim()}`);
		} else {
			bullets.push(`- ${t}`);
		}
	}
	if (bullets.length === 0) fail('要点为空：文件里没有可写入的 `- ` 行');
	return bullets;
}

function findMemsearchCandidates() {
	const list = [];
	if (process.env.MEMSEARCH_BIN) list.push(process.env.MEMSEARCH_BIN);
	const exe = process.platform === 'win32' ? 'memsearch.exe' : 'memsearch';
	list.push(exe);
	list.push(path.join(os.homedir(), '.local', 'bin', exe));
	if (exe !== 'memsearch') list.push(path.join(os.homedir(), '.local', 'bin', 'memsearch'));
	return [...new Set(list)];
}

function runIndex(memoryDir, collection) {
	const args = ['index', memoryDir, '--collection', collection];
	let lastErr = '';
	for (const bin of findMemsearchCandidates()) {
		let binErr = '';
		for (let attempt = 1; attempt <= 2; attempt++) {
			let res;
			try {
				res = spawnSync(bin, args, {encoding: 'utf8', timeout: 600000});
			} catch (err) {
				binErr = `${bin}: ${err && err.message ? err.message : err}`;
				continue;
			}
			if (res.error) {
				if (res.error.code === 'ENOENT') {
					lastErr = `${bin}: 未找到可执行文件`;
					binErr = '';
					break; // 换下一个候选二进制
				}
				binErr = `${bin}: ${res.error.message || res.error}`;
				continue; // 同一二进制重试一次
			}
			const out = `${res.stdout || ''}\n${res.stderr || ''}`.trim();
			if (res.status === 0) {
				const m = /Indexed\s+(\d+)\s+chunks?/i.exec(out);
				return {ok: true, chunks: m ? Number(m[1]) : null, out, bin};
			}
			binErr = `${bin} exit ${res.status}: ${out.split(/\r?\n/).slice(-6).join(' | ')}`;
			// 同一二进制重试一次
		}
		if (binErr) return {ok: false, chunks: null, out: binErr};
	}
	return {ok: false, chunks: null, out: lastErr || '未找到 memsearch 可执行文件（可设环境变量 MEMSEARCH_BIN）'};
}

function listAnchors(memoryDir, baseDate, days) {
	const re = /<!--[ \t]*(session:.*?)[ \t]*-->/g;
	for (let i = 0; i < days; i++) {
		const d = new Date(baseDate.getFullYear(), baseDate.getMonth(), baseDate.getDate() - i);
		const ds = `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
		const file = path.join(memoryDir, `${ds}.md`);
		if (!fs.existsSync(file)) {
			if (i === 0) console.log(`ANCHORS ${file}: (none)`);
			continue;
		}
		const text = fs.readFileSync(file, 'utf8');
		const found = [];
		re.lastIndex = 0;
		let m;
		while ((m = re.exec(text)) !== null) found.push(m[1].trim());
		console.log(`ANCHORS ${file}: ${found.length ? '' : '(none)'}`);
		for (const a of found) console.log(a);
	}
}

function main() {
	const args = parseArgs(process.argv.slice(2));
	if (args.help) {
		console.log(HELP);
		return;
	}
	if (!!args.session !== !!args.turn) fail('--session 和 --turn 必须同时提供，或都不传（锚点自动用时间戳）');
	if (args.session && !String(args.session).trim()) fail('--session 不能为空');
	if (args.turn && !String(args.turn).trim()) fail('--turn 不能为空');

	const host = (args.host || 'unknown').trim();
	const root = resolveProjectRoot(args.project, args.initProject);

	const now = new Date();
	const date = `${now.getFullYear()}-${pad2(now.getMonth() + 1)}-${pad2(now.getDate())}`;
	const tm = args.time ? /^(\d{2}):(\d{2})(?::(\d{2}))?$/.exec(args.time) : null;
	const hh = tm ? Number(tm[1]) : now.getHours();
	const mm = tm ? Number(tm[2]) : now.getMinutes();
	const ss = tm && tm[3] !== undefined ? Number(tm[3]) : tm ? 0 : now.getSeconds();
	const time = `${pad2(hh)}:${pad2(mm)}`;
	const timeCompact = `${pad2(hh)}${pad2(mm)}${pad2(ss)}`;
	const dateCompact = date.replace(/-/g, '');
	const memoryDir = path.join(root, '.memsearch', 'memory');
	const memoryFile = path.join(memoryDir, `${date}.md`);

	if (args.listAnchors) {
		let days = 2;
		if (args.days !== undefined) {
			days = Number(args.days);
			if (!Number.isInteger(days) || days < 1) fail('--days 必须是正整数');
		}
		listAnchors(memoryDir, now, days);
		return;
	}

	const {collection, from} = resolveCollection(root, args.collection);
	const bullets = readPoints(args);

	const anchorBase =
		args.session && args.turn
			? `session:${String(args.session).trim()} turn:${String(args.turn).trim()} manual:1`
			: `session:${host}-${dateCompact}-${timeCompact} manual:1`;
	const source = args.source ? String(args.source).replace(/[\r\n]+/g, ' ').replace(/-->/g, '->').trim() : '';
	const anchor = `<!-- ${anchorBase}${source ? ` source:${source}` : ''} -->`;

	const isNew = !fs.existsSync(memoryFile);
	const lines = ['', `## Session ${time}`, '', `### ${time}`, anchor, ...bullets];
	if (isNew) lines.unshift(`# ${date}`);

	const base = `${root} -> ${memoryFile}: ${bullets.length} 条 | collection=${collection} (${from}) | anchor=${anchor.replace(/^<!--\s*|\s*-->$/g, '')}`;

	if (args.dryRun) {
		console.log(`DRY_RUN: ${base}`);
		console.log(lines.join('\n'));
		return;
	}

	fs.mkdirSync(memoryDir, {recursive: true});
	fs.appendFileSync(memoryFile, `${lines.join('\n')}\n`, 'utf8');

	if (args.noIndex) {
		console.log(`OK (no-index): ${base}`);
		return;
	}

	const idx = runIndex(memoryDir, collection);
	if (!idx.ok) {
		console.log(`WRITE_OK INDEX_FAILED: ${base}`);
		console.error(`ERROR: memsearch index 失败：${idx.out}`);
		process.exit(2);
	}
	const chunks = idx.chunks === null ? '' : `${idx.chunks} chunks`;
	console.log(`OK: ${base} | Indexed ${chunks}`.replace(/\s+\| Indexed\s*$/, ''));
}

main();
