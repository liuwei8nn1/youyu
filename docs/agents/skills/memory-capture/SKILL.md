---
name: memory-capture
description: 把当前对话中值得长期保留的内容写入 MemSearch 记忆（<项目>/.memsearch/memory/YYYY-MM-DD.md）并重建索引。仅用于没有自动采集插件的宿主（Trae / 豆包）；DSH / Codex / OpenCode / WorkBuddy 已有插件自动记录，不要用。用户说「记一下 / 记住 / 写进 memsearch」时用；或本轮助手给出了有意义的实质正文（方案、解释、排查结论、路径/命令/配置等）时默认记录，仅排除闲聊和试连通性等无实质内容的对话。
---

# memory-capture

把当前对话里值得以后复用的**关键结论**，追加到项目的 MemSearch 记忆并重建索引。
这是 MemSearch 日志采集，不是宿主自带的 memory/config 系统；除追加 `.memsearch/memory/*.md` 和跑 `memsearch index` 外，不改任何东西。

> 本文件是项目内存档版，与用户级技能 `~/.agents/skills/memory-capture/SKILL.md` 保持一致；改一份记得同步另一份。

## 何时触发

- 用户明确要求记录：“记一下 / 记住 / 写进 memsearch / 存到记忆 / 这个结论记下来 / save this to memory”。只给一小段片段也记。
- **默认记有实质内容的回复**：只要助手输出了有意义的正文——方案或决策、解释与原因分析、排查/查询结论、操作步骤、路径 / 命令 / 配置 / 参数 / 数值、代码或接口要点、踩坑与约束、待办——就值得记。不需要你判断它算不算“明确结论”，拿不准就记。
- 长会话或一段讨论收尾时，主动自查一次：本段有有意义的正文就汇总记一次。
- **不写**：纯寒暄闲聊；纯试连通性 / 测试消息（如「在吗」「你好」「测试」「能收到吗」）及无实质内容的空回复；当天已经记过的重复内容。
- **频率**：一段有内容的对话收尾或一个主题落地时写一次（一次可汇总多轮），不需要每轮都写。

## 记什么

- 只记结论、决定和可检索关键词：关键路径、命令、配置项、数值、报错要点、踩坑、待办。不写寒暄，不写“先查了 X 又看了 Y”式过程流水账。
- 不要因为觉得“结论不够明确 / 不够重要”就跳过：只要是有实质内容的正文，挑出其中的关键点记下来即可。
- 现场正文在上下文里，**句子可以精炼，关键词不能省**（文件名、路径、命令、配置项、数值、接口名、锚点）——这份 md 是以后检索时唯一能看到的内容，索引不到原始会话。
- 每条要点一行、以 `- ` 开头，建议不超过 150 字；覆盖本段对话每轮有产出的关键点，条数按内容量增减（一般 3~15 条），不凑数、不设硬上限。
- 去重：写之前看当天文件末尾（必要时看近几天），同一结论或同一 `session:<id> turn:<N>` 锚点已写过就跳过，并告知用户已记录过。

## 适用宿主

- **仅 Trae / 豆包**（没有 memsearch 自动采集插件）。
- DSH / Codex / OpenCode / WorkBuddy 等已有 memsearch 插件自动记录，**不要使用**本 skill。
- memsearch CLI 没有「写入 / 新增记忆」命令（只有 search / expand / index / summarize / transcript / skills / stats / watch / compact / config / reset）。写入 = 追加 Markdown 到当天 memory 文件 + 跑 `memsearch index`。

## 怎么跑

### 1. 找项目根目录（按顺序，取到就停）

1. 当前会话的项目上下文 / 工作区路径（会话上下文直接给出项目目录、且该目录下有 `.memsearch` 时直接用；Trae 看工作区，豆包看对话所属项目）。
2. 从当前工作目录 / cwd 向上找最近的包含 `.memsearch` 目录的祖先目录。
3. 都找不到：问用户写到哪个项目（或是否要初始化），不要自己编路径，也不要写进别的项目。

### 2. 确定 collection

优先读 `<项目>/.memsearch/.index-state.json` 的 `collection` 字段；没有才按公式推导 `ms_<项目目录名>_<路径 SHA-256 前 8 位>`（路径用正斜杠、无尾斜杠、保持大小写；目录名小写、非字母数字换 `_`、合并连续 `_`、去首尾 `_`、最多 40 字符）：

```powershell
$dir = "E:/path/to/project"   # 项目绝对路径：正斜杠、无尾斜杠、保持原大小写
$leaf = ((Split-Path $dir -Leaf).ToLower() -replace '[^a-z0-9]', '_' -replace '_+', '_').Trim('_')
if ($leaf.Length -gt 40) { $leaf = $leaf.Substring(0, 40) }
$bytes = [Text.Encoding]::UTF8.GetBytes($dir)
$hex = -join ([Security.Cryptography.SHA256]::Create().ComputeHash($bytes)[0..3] | ForEach-Object { $_.ToString('x2') })
"ms_${leaf}_${hex}"
```

调用 `memsearch index` 时**必须带 `--collection`**，否则会落到全局默认 `memsearch_chunks`。

### 3. 追加条目

追加到 `<项目>/.memsearch/memory/YYYY-MM-DD.md`（本地日期）。只追加，不重写、不删除。当天文件不存在时先建带 `# YYYY-MM-DD` 标题的文件，再追加：

```markdown
## Session HH:MM

### HH:MM
<!-- session:<会话id> turn:<轮次> manual:1 -->
- 要点
- 要点
```

- **锚点**：能拿到会话 id / 轮次时必写 `<!-- session:<会话id> turn:<轮次> manual:1 -->`；拿不到才退回 `<!-- session:<宿主>-YYYYMMDD-HHMM manual:1 -->`（`trae` 或 `doubao`），时间戳锚点不唯一、去重作用弱。始终保留 `manual:1`，便于和插件自动写入的条目区分。
- 锚点是 HTML 注释，`memsearch index` 分块时不会把它当正文索引——它只用于去重 / 审计，真正能被检索到的是 `- ` 要点正文。
- 用 `[System.IO.File]::AppendAllLines` 逐行追加，UTF-8 **无 BOM**，Windows PowerShell 5.1 和 7 行为一致。首个元素留空字符串，保证与上一条之间有空行：

  ```powershell
  $f = "<项目>\.memsearch\memory\YYYY-MM-DD.md"
  $lines = @('', '## Session HH:MM', '', '### HH:MM', '<!-- session:<会话id> turn:<轮次> manual:1 -->', '- 要点一', '- 要点二')
  if (-not (Test-Path -LiteralPath $f)) { $lines = @('# YYYY-MM-DD') + $lines }  # 新文件先补标题（$lines 首元素已含空行）
  [System.IO.File]::AppendAllLines($f, [string[]]$lines, (New-Object System.Text.UTF8Encoding($false)))
  ```

  数组每个元素就是一行，不要给元素再额外加前导空格（`## Session` 缩进 4 空格以上会被当成代码块、分块失效）。

### 4. 重建索引

用 `memsearch`（PATH 中没有时，Windows 常见位置是 `%USERPROFILE%\.local\bin\memsearch.exe`）：

```powershell
memsearch index "<项目>\.memsearch\memory" --collection <collection>
```

- 不要加 `--force`：默认增量索引只处理新增 / 改动的文件，加 `--force` 会整库重跑。
- 成功标准：退出码 0 且输出含 `Indexed` / `OK`。失败重试一次；仍失败把关键错误行原样告诉用户。不要手改 `.index-state.json`、`state.json` 或任何锁文件。

### 5. 汇报

一行：写到哪个项目 / 文件、几条要点、索引成功还是失败。

## 边界与风险

- 仅用于 Trae / 豆包；DSH / Codex / OpenCode / WorkBuddy 等不要用。
- 只追加 `.memsearch/memory/*.md` 和跑 `memsearch index`；不碰代码、配置、`PROJECT.md`、`USER.md`、`.memsearch` 状态文件和其他项目目录。
- 记忆条目里不写任何凭据、token、密钥。
- 若同一项目还有其它同步脚本 / 插件并行写入，可能重复写入同一轮次（各自按自己的 state 去重，不读 md 里的 `manual:1` 锚点）；发现重复时提醒用户即可，不要自行改别的脚本或状态文件。
