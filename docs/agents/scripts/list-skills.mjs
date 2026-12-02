#!/usr/bin/env node
/**
 * 扫描 docs/agents/skills/<name>/SKILL.md，输出技能清单并校验 frontmatter 是否合规。
 *
 * 用法：
 *   node docs/agents/scripts/list-skills.mjs             # 表格输出
 *   node docs/agents/scripts/list-skills.mjs --json      # 机器可读，便于别的脚本消费
 *   node docs/agents/scripts/list-skills.mjs --markdown  # 生成 Markdown 目录表
 *   node docs/agents/scripts/list-skills.mjs --full      # description 不截断
 *   node docs/agents/scripts/list-skills.mjs --check     # 只校验，有问题 exit 1（给 CI / pre-commit 用）
 *   node docs/agents/scripts/list-skills.mjs --dir <path> # 扫指定目录（如用户级 ~/.agents/skills）
 *
 * 零依赖，Node 18+ 即可。
 */
import {readdir, readFile} from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(SCRIPT_DIR, '..', '..', '..');                 // 仓库根
const DEFAULT_SKILLS_DIR = path.resolve(SCRIPT_DIR, '..', 'skills');     // docs/agents/skills
const MAX_DESC = 1024;
const NAME_RE = /^[a-z0-9][a-z0-9-]*$/;
const DESC_WIDTH = 72;

const args = new Set(process.argv.slice(2));
const MODE = {
	json: args.has('--json'),
	markdown: args.has('--markdown'),
	check: args.has('--check'),
	full: args.has('--full'),
};

const dirArgIndex = process.argv.indexOf('--dir');
const dirArg = dirArgIndex > -1 ? process.argv[dirArgIndex + 1] : null;
if (dirArgIndex > -1 && (!dirArg || dirArg.startsWith('--'))) {
	console.error('✗ --dir 需要一个目录参数');
	process.exit(2);
}
const SKILLS_DIR = dirArg ? path.resolve(dirArg) : DEFAULT_SKILLS_DIR;

/** 仓库内显示相对路径；仓库外（--dir 指到用户目录）显示绝对路径 */
function toDisplayPath(abs) {
	const rel = path.relative(ROOT, abs);
	if (!rel || rel.startsWith('..') || path.isAbsolute(rel)) return abs.split(path.sep).join('/');
	return rel.split(path.sep).join('/');
}

/** 极简 YAML frontmatter 解析：只处理 `key: value` / 引号 / `|` `>` 块标量 */
function parseFrontmatter(text) {
	const lines = text.replace(/^\uFEFF/, '').split(/\r?\n/);
	let i = 0;
	while (i < lines.length && lines[i].trim() === '') i++;
	if (lines[i] !== undefined && lines[i].trim() !== '---') {
		return {data: {}, body: text, hasFrontmatter: false};
	}
	const data = {};
	let key = null;
	let buf = null;
	let blockMode = null;
	const flush = () => {
		if (key !== null && buf !== null) data[key] = buf;
		key = null;
		buf = null;
		blockMode = null;
	};
	for (i++; i < lines.length; i++) {
		const raw = lines[i];
		if (raw.trim() === '---') {
			flush();
			i++;
			break;
		}
		const m = /^([A-Za-z0-9_-]+):[ \t]*(.*)$/.exec(raw);
		if (m && !/^\s/.test(raw)) {
			flush();
			key = m[1];
			const v = m[2].trim();
			if (/^[|>][+-]?$/.test(v)) {
				blockMode = v;
				buf = '';
			} else {
				buf = v;
			}
			continue;
		}
		if (blockMode && /^\s+\S/.test(raw)) {
			const line = raw.trim();
			buf = blockMode.startsWith('>')
				? (buf ? `${buf} ${line}` : line)
				: (buf ? `${buf}\n${line}` : line);
		}
	}
	return {data, body: lines.slice(i).join('\n'), hasFrontmatter: true};
}

function unquote(v) {
	if (v == null) return '';
	const s = String(v).trim();
	if (s.length >= 2 && ((s.startsWith('"') && s.endsWith('"')) || (s.startsWith("'") && s.endsWith("'")))) {
		return s.slice(1, -1);
	}
	return s;
}

function firstHeading(body) {
	const m = /^#\s+(.+)$/m.exec(body ?? '');
	return m ? m[1].trim() : '';
}

async function countFiles(dir) {
	try {
		const entries = await readdir(dir, {withFileTypes: true});
		let n = 0;
		for (const e of entries) {
			if (e.isDirectory()) n += await countFiles(path.join(dir, e.name));
			else if (e.isFile()) n += 1;
		}
		return n;
	} catch {
		return 0;
	}
}

/** 中文/全角按 2 列宽计算，保证表格在终端里对齐 */
function displayWidth(s) {
	let w = 0;
	for (const ch of s) {
		const c = ch.codePointAt(0);
		w += (c >= 0x1100 && c <= 0x115f) || (c >= 0x2e80 && c <= 0xa4cf) || (c >= 0xac00 && c <= 0xd7a3)
		|| (c >= 0xf900 && c <= 0xfaff) || (c >= 0xfe30 && c <= 0xfe6f) || (c >= 0xff00 && c <= 0xff60)
		|| (c >= 0xffe0 && c <= 0xffe6) || c >= 0x1f300 ? 2 : 1;
	}
	return w;
}

function clamp(s, width) {
	const oneLine = s.replace(/\s+/g, ' ').trim();
	if (MODE.full) return oneLine;
	if (displayWidth(oneLine) <= width) return oneLine;
	let out = '';
	let w = 0;
	for (const ch of oneLine) {
		w += displayWidth(ch);
		if (w > width - 1) break;
		out += ch;
	}
	return `${out}…`;
}

function pad(s, width) {
	return s + ' '.repeat(Math.max(0, width - displayWidth(s)));
}

async function collect() {
	let dirs;
	try {
		dirs = (await readdir(SKILLS_DIR, {withFileTypes: true}))
			.filter((e) => e.isDirectory() && !e.name.startsWith('.') && !e.name.startsWith('_'))
			.map((e) => e.name)
			.sort((a, b) => a.localeCompare(b));
	} catch (err) {
		if (err.code === 'ENOENT') {
			console.error(`✗ 找不到技能目录：${toDisplayPath(SKILLS_DIR)}`);
			console.error('  默认目录是 docs/agents/skills，可用 --dir 指定其他目录');
			process.exit(2);
		}
		throw err;
	}

	const skills = [];
	const problems = [];

	for (const dir of dirs) {
		const abs = path.join(SKILLS_DIR, dir);
		const file = path.join(abs, 'SKILL.md');
		const rel = toDisplayPath(abs);
		const item = {dir, path: rel, name: '', description: '', title: '', references: 0, scripts: 0, errors: []};

		let text;
		try {
			text = await readFile(file, 'utf8');
		} catch {
			item.errors.push('缺少 SKILL.md');
			problems.push(`[${dir}] 缺少 SKILL.md`);
			skills.push(item);
			continue;
		}

		const {data, body, hasFrontmatter} = parseFrontmatter(text);
		item.name = unquote(data.name);
		item.description = unquote(data.description);
		item.title = firstHeading(body);
		item.references = await countFiles(path.join(abs, 'references'));
		item.scripts = await countFiles(path.join(abs, 'scripts'));

		if (!hasFrontmatter) {
			item.errors.push('缺少 frontmatter');
			problems.push(`[${dir}] 没有 --- 包裹的 frontmatter`);
		}
		if (!item.name) {
			item.errors.push('缺 name');
			problems.push(`[${dir}] frontmatter 缺 name`);
		} else {
			if (!NAME_RE.test(item.name)) {
				item.errors.push('name 格式非法');
				problems.push(`[${dir}] name "${item.name}" 不符合小写字母/数字/连字符`);
			}
			if (item.name !== dir) {
				item.errors.push('name 与目录名不一致');
				problems.push(`[${dir}] name "${item.name}" 与目录名不一致`);
			}
		}
		if (!item.description) {
			item.errors.push('缺 description');
			problems.push(`[${dir}] frontmatter 缺 description`);
		} else if (item.description.length > MAX_DESC) {
			item.errors.push('description 超长');
			problems.push(`[${dir}] description ${item.description.length} 字符，超过 ${MAX_DESC}`);
		}

		skills.push(item);
	}

	// 重名（目录不同但 name 相同）
	const byName = new Map();
	for (const s of skills) {
		if (!s.name) continue;
		byName.set(s.name, [...(byName.get(s.name) ?? []), s.path]);
	}
	for (const [name, paths] of byName) {
		if (paths.length > 1) problems.push(`name "${name}" 重复：${paths.join(', ')}`);
	}

	return {skills, problems};
}

function renderTable(skills) {
	const rows = skills.map((s) => ({
		name: s.name || `(${s.dir})`,
		desc: clamp(s.description || '(无 description)', DESC_WIDTH),
		extra: `${s.references}/${s.scripts}`,
		path: s.path,
	}));
	const wName = Math.max(4, ...rows.map((r) => displayWidth(r.name)));
	// --full 只关闭截断，不把整张表撑到最长 description 的宽度
	const wDesc = Math.max(11, ...rows.map((r) => Math.min(displayWidth(r.desc), DESC_WIDTH)));

	const header = `${pad('技能', wName)}  ${pad('用途（description）', wDesc)}  ${pad('ref/script', 10)}  目录`;
	const lines = [header, `${'-'.repeat(wName)}  ${'-'.repeat(wDesc)}  ${'-'.repeat(10)}  ${'-'.repeat(12)}`];
	for (const r of rows) {
		lines.push(`${pad(r.name, wName)}  ${pad(r.desc, wDesc)}  ${pad(r.extra, 10)}  ${r.path}`);
	}
	return lines.join('\n');
}

function renderMarkdown(skills) {
	const lines = ['| 技能 | 用途 | 目录 |', '| --- | --- | --- |'];
	for (const s of skills) {
		const desc = (s.description || '').replace(/\|/g, '\\|').replace(/\s+/g, ' ').trim();
		lines.push(`| \`${s.name || s.dir}\` | ${desc} | \`${s.path}\` |`);
	}
	return lines.join('\n');
}

const {skills, problems} = await collect();
const EMPTY_HINT = `${toDisplayPath(SKILLS_DIR)} 下没有技能。新增时放 <name>/SKILL.md，frontmatter 至少要有 name 和 description。`;

if (MODE.json) {
	console.log(JSON.stringify({count: skills.length, skills, problems}, null, 2));
} else if (MODE.markdown) {
	if (skills.length === 0) console.error(EMPTY_HINT);
	console.log(renderMarkdown(skills));
} else if (MODE.check) {
	if (skills.length === 0) {
		console.log(`⚠ 0 个技能。${EMPTY_HINT}`);
	} else if (problems.length === 0) {
		console.log(`✓ ${skills.length} 个技能，frontmatter 全部合规`);
	} else {
		for (const p of problems) console.error(`✗ ${p}`);
		console.error(`\n共 ${problems.length} 处问题（扫描 ${skills.length} 个技能）`);
		process.exit(1);
	}
} else {
	if (skills.length === 0) {
		console.log(EMPTY_HINT);
	} else {
		console.log(renderTable(skills));
		const bad = skills.filter((s) => s.errors.length);
		if (bad.length) {
			console.log('');
			for (const b of bad) console.log(`⚠ ${b.dir}: ${b.errors.join('；')}`);
		}
	}
}
