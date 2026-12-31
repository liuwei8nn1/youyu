---
name: memory-capture
description: "把当前对话中有实质内容的结论写入项目 MemSearch 记忆（<项目>/.memsearch/memory/YYYY-MM-DD.md）并重建索引。仅用于没有 memsearch 自动采集插件的宿主（Trae / 豆包），DSH / Codex / OpenCode / WorkBuddy 等已有插件的宿主不要用。用户说『记一下 / 记住 / 写进 memsearch』或本轮给出了有意义的正文时触发；只记增量（上次记录之后的新进展），排除闲聊和试连通性对话。"
---

# memory-capture

把当前对话里值得以后复用的内容，追加到项目的 MemSearch 记忆并重建索引。
这是 MemSearch 日志采集，不是宿主自带的 memory/config 系统；除追加
`.memsearch/memory/*.md` 和跑 `memsearch index` 外，不改任何东西。

- **适用宿主**：仅 Trae / 豆包（没有 memsearch 自动采集插件）。DSH / Codex /
  OpenCode / WorkBuddy 等已有插件自动记录，不要使用本 skill。
- **写入方式**：memsearch CLI 没有「写入/新增记忆」命令。写入 = 追加 Markdown 到
  当天 memory 文件 + 跑 `memsearch index`；这些确定性步骤由本 skill 的
  `scripts/capture.mjs`（零依赖 Node）完成，模型只负责写要点。

## 何时写

- 用户明确要求记录：“记一下 / 记住 / 写进 memsearch / 存到记忆 / 这个结论记下来 /
  save this to memory”。只给一小段片段也记。
- **默认记有实质内容的回复**：只要助手输出了有意义的正文——方案或决策、解释与原因
  分析、排查 / 查询结论、操作步骤、路径 / 命令 / 配置 / 参数 / 数值、代码或接口要点、
  踩坑与约束、待办——就值得记。不需要判断它算不算“明确结论”，拿不准就记。
- **长会话或一段讨论收尾时，主动自查一次**：这段有有意义的正文就汇总记一次。
- **频率**：一段有内容的对话收尾或一个主题落地时写一次；每轮都有实质内容时每轮都写
  也可以，不必刻意攒。**同一轮只写一次**——一轮里可能有很多次工具调用，过程不用记，
  等这一轮的答复落定后一次性写；下一轮有新内容再追加下一块。
- **不写**：纯寒暄闲聊；纯试连通性 / 测试消息（如“在吗”“你好”“测试”“能收到吗”）；
  无实质内容的空回复（只回“好的 / 收到”之类）；无依据的猜测。

## 记什么

- 只记结论、决定和可检索关键词：关键路径、命令、配置项、数值、报错要点、踩坑、
  待办。不写寒暄，不写“先查了 X 又看了 Y”式过程流水账。
- **一轮可以写多条要点**：一轮复杂、工具调用多、信息量大时，拆成多条 `- ` 要点
  （5 条、10 条都行），不要把复杂的一轮压成一行。每条讲清一个独立结论或事实。
- 每条一行、以 `- ` 开头，建议单条不超过 150 字；一条说不完就拆成多条，别为了字数
  砍掉关键词。
- **关键词不能省**（文件名、路径、命令、配置项、数值、接口名、锚点）——这份 md 是
  以后检索时唯一能看到的内容，索引不到原始会话，漏掉关键词等于这段记忆找不回来。
- 不追求把完整操作步骤写下来——完整流程留待以后复用性强时由 `memory-to-skill`
  提炼成 skill；这里只要记到“以后看到能少走弯路”的关键点即可。
- 不写猜测、未验证的推断、凭据 / token / 密钥。
- **只记增量，只按锚点判重**：本次只写“上次记录之后的新内容”。写入前用
  `--list-anchors`（默认查今天和昨天，或直接看当天/昨天文件）查本会话已有的
  `session:<id> turn:<N>` 锚点，取已记录的最大 turn（**按数字大小比较**，`turn:10` 大于
  `turn:9`，别按字符串比），只写 turn 更大的轮次；拿不到 turn 就以“上次写入之后 / 对话里
  已经记过的部分之后”为界。只按锚点结构判断，不做语义级逐条比对；同一轮只写一次，重复
  写入视为提示词 / 判断问题，宁可重复也不要漏掉新增内容。
- **续记的锚点是下一轮的依据**：能拿到会话 id / turn 就一定要传，丢了 turn 下次就没法
  判断记到哪了。

## 步骤

1. **准备要点**：每行一条、`- ` 开头，复杂的一轮就多写几条，一条一个独立结论。推荐
   直接用 `--text` 传多行文本入参，**不用落临时文件**。PowerShell 里先赋给单引号
   here-string 变量再传（这是关键：不要在内联双引号字符串里拼要点，否则 `$`、反引号、
   引号、`; | > &` 等会被 shell 解析）。下面代码块**顶格复制**，`'@` 必须在行首：

```powershell
$points = @'
- 要点一，保留路径/命令/数值等关键词
- 要点二
'@
node "<skill目录>\scripts\capture.mjs" --host doubao --text $points --project "<项目目录>" [--session <会话id> --turn <轮次>] [--source "<来源链接或路径>"]
```

   单引号 here-string 里除行首 `'@` 结束符外，双引号、单引号、反引号、`$`、`; | > < & %`、
   反斜杠、中文、emoji、`--` 开头的行都原样保留（已实测）。只有要点超长（Windows 命令行
   约 32K 字符上限）、含行首 `'@` 或宿主对多行参数支持不好时，才退回 `--file "<文件>"`
   指到系统临时目录的临时文件（Windows `$env:TEMP\...`，Linux/macOS `/tmp/...`，不要写
   项目工作区）或 `--file -` 从 stdin 传。

2. **脚本参数**（`<skill目录>` = 本 SKILL.md 所在目录）：

   - `--host`：`trae` 或 `doubao`，**建议必传**（不传会用缺省 `unknown` 生成
     `session:unknown-...` 锚点）。
   - `--project`：**必传**，传当前项目根目录的绝对路径，且目录里必须已有 `.memsearch`
     或 `.git`（防止传错目录/家目录/临时目录时静默造出孤儿记忆库）；都不存在时脚本报
     `ERROR`，确认确实是全新项目才加 `--init-project`。目录里没有 `.memsearch/memory`
     时脚本会自动创建，不报错。只拿得到项目名没路径时，先在本机常见位置按目录名找到
     同名目录，拿到路径再调脚本；仍找不到就问用户项目路径。
   - `--session` + `--turn`：**要么都传，要么都不传**（只传一个会报 `ERROR`）。都传时
     锚点写 `session:<id> turn:<n> manual:1`；都不传自动用
     `session:<host>-YYYYMMDD-HHMMSS manual:1`（精确到秒，避免同一分钟写两次锚点相撞）。
   - `--source`：可选，来源链接或文件路径（如会话链接、原始文档地址）。当前会话能拿到
     就传，拿不到就不传；脚本把它写进锚点注释 `source:<ref>`，以后可据此溯源。
   - `--list-anchors`：只读，默认列出**今天和昨天** memory 文件里已有的锚点（跨天续记
     不漏，`--days N` 可往前多看几天），不写入、不索引；同样要求传有效的 `--project`。
   - `--collection`：一般不用传。脚本先读 `<项目>/.memsearch/.index-state.json` 的
     `collection`，没有再按公式推导 `ms_<项目目录名>_<路径 SHA-256 前 8 位>`（目录名
     小写、非字母数字换 `_`、合并 `_`、去首尾 `_`、≤40 字符；路径正斜杠、无尾斜杠、
     Windows 盘符统一大写）。新项目首次 `memsearch index` 会自动建 collection。
   - `--dry-run`：只打印将追加的块，不写文件不索引；`--no-index`：只写文件不索引（自测用）。

3. **看输出**（一行结果 + 退出码）：

   | 输出 | 含义 | 处理 |
   |------|------|------|
   | `OK: ... \| Indexed N chunks` | 已写入并索引成功 | 完成 |
   | `WRITE_OK INDEX_FAILED: ...` + `ERROR: ...` | 已写入但 `memsearch index` 失败（已重试一次） | 把 `ERROR:` 关键行原样告诉用户；不要手改 `.index-state.json` 等状态文件 |
   | `ERROR: ...` | 参数 / 要点文件 / 目录校验问题（此时还没写文件，修正后可重试） | 修正后重试一次 |
   | `Indexed 0 chunks` | 这次写了新要点但索引为空 | 核对 `--project` 是否指对、memory 是否在索引范围内 |
   | `ANCHORS ...` | `--list-anchors` 的只读输出（含 `(none)`；可能多个日期文件） | 按锚点判断增量（turn 按数字比较） |
   | `DRY_RUN: ...` / `OK (no-index): ...` | 自测 / 预览，未索引 | 正常，不算失败 |

   - 脚本自动找 `memsearch`：环境变量 `MEMSEARCH_BIN` → PATH 里的 `memsearch` →
     `%USERPROFILE%\.local\bin\memsearch.exe`；不加 `--force`。
   - 脚本负责：建目录、首建文件加 `# YYYY-MM-DD` 标题、按格式追加（`## Session HH:MM`
     / `### HH:MM` / 锚点 HTML 注释 / 多条 `- ` 要点）、UTF-8 无 BOM、调用索引。
     不要自己再拼 PowerShell `AppendAllLines` 或重复跑 `memsearch index`；宿主没有 node
     或脚本不可用时，才按同样格式手工追加并跑 `memsearch index`。

### 需要全量重建索引时（少见，手动执行）

日常写入永远走上面的增量索引（不带 `--force`）。只有确认索引和 md 不一致时才考虑全量：
例如手动改过/删过 memory md、`Indexed 0 chunks` 但确认路径无误、或迁移/换了 collection。
全量会重新嵌入整个 memory 目录，慢且吃 CPU / 内存，**先征得用户同意再跑**：

```powershell
memsearch index "<项目>\.memsearch\memory" --collection <collection> --force
```

- 仍必须带 `--collection`（与 .index-state.json 里的 collection 一致），否则会灌进默认
  `memsearch_chunks`。
- 不要因为“刚写完没搜到”就上 `--force`：先确认 `--project` 是否指对、等索引跑完再搜。

4. **汇报**：
   - 用户明确要求记录时：汇报一行（写到哪个项目 / 文件、几条要点、索引成功还是失败）。
   - 自动触发（模型自行判断）时：静默写入，不额外附汇报；失败时才告知用户。

## 护栏

- 仅用于 Trae / 豆包；DSH / Codex / OpenCode / WorkBuddy 等不要用。
- 只追加 `.memsearch/memory/*.md` 和跑 `memsearch index`；不碰代码、配置、
  `PROJECT.md`、`USER.md`、`.memsearch` 状态文件和其他项目目录。
- 记忆条目里不写任何凭据、token、密钥。
- 不把猜测、未验证的推断写进记忆。
