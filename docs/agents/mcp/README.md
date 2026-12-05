# MCP 配置

> 配置模板：同目录 [`mcp.json.example`](./mcp.json.example)。各 MCP 能做什么、工具清单，以运行时返回的工具 schema 为准，本文只记「怎么配、参数填什么」。

## 使用（三步）

1. 复制模板到仓库根（`.mcp.json` 已 gitignore，本机路径不入库）：
   ```bash
   cp docs/agents/mcp/mcp.json.example .mcp.json
   ```
2. 把 `<you>` 占位符改成自己机器的真实路径，见下方清单表
3. 按所用工具的规则放到它读取的位置，**重启工具才生效**

## 格式差异

模板是通用 `mcpServers` 格式（`command` 字符串 + `args` + `env`）。opencode 原生用 `mcp`：`command` 是数组、环境变量叫 `environment`、另需 `type: "local"` / `enabled: true`——值不变、字段改名即可。

## MCP 清单

| MCP | 功能（一句话） | 参数怎么填 |
|-----|--------------|-----------|
| `dbx` | 查数据库连接 / 库表结构、执行 SQL | `command` 指向 `dbx-mcp` 可执行文件；数据库连接配在 DBX 客户端里，**别把凭据写进 `.mcp.json`** |
| `java-class-analyzer` | 扫 Maven 依赖建类索引、看类结构、反编译第三方库源码 | `MAVEN_REPO` 本地仓库根（默认 `~/.m2/repository`；`~/.m2/settings.xml` 里改过 `localRepository` 就填那个值）；`JAVA_HOME` 指向实际 JDK；前置依赖：`npm i -g java-class-analyzer-mcp` + JDK |

## 常见坑

- Windows 路径在 JSON 里要写双反斜杠 `\`。
- 报 ENOENT / 找不到命令：Windows 全局 npm 装的是 `.cmd` shim，部分客户端 spawn 时不走 shell——
  改用 `"command": "cmd", "args": ["/c", "java-class-analyzer-mcp", "start"]`。
- 找不到类：`MAVEN_REPO` 指错，或没先跑 `scan_dependencies`。
- 启动即退出：`JAVA_HOME` 无效，或没全局安装；终端手动跑一遍看报错。
- 改了 `.mcp.json` 不生效：配置不热加载，重启 IDE / 工具。
