# Managed File Version Manager

> [English](./README_en.md) | [简体中文](./README.md)

一个 Jenkins 插件，基于 [Config File Provider](https://plugins.jenkins.io/config-file-provider/) 插件提供的托管文件（Managed Files），增加了**版本历史**、**差异对比**、**版本回滚**和**分组管理**功能。

> 适用于 Jenkins `2.568.2` 和 JDK 25。

---

## 功能概述

每次对托管文件执行**创建 / 更新 / 回滚 / 删除**操作时，本插件都会自动记录完整的内容快照及元数据（操作用户、时间戳、SHA-256 校验码、备注信息），并保存为不可变的历史版本。通过管理页面，您可以：

- 查看任意托管文件的**完整历史记录**
- 对**任意两个版本进行对比**（左右并排显示）
- **查看**任意历史版本的原始内容
- 把托管文件（当前内容或任意历史版本）**复制为一个新文件**，可指定新的 ID、名称、描述
- **回滚**到任意历史版本（实际创建新版本，不会修改历史）
- 按自定义分类**分组管理**托管文件，以视图 tab 切换列表

本插件采用非破坏性设计：历史记录仅追加（append-only），元数据文件 `metadata.xml` 为人类可读的 XML 格式。

---

## 快速开始

1. 安装插件（从 `mvn package` 构建生成 `.hpi` 文件，或直接放入 `$JENKINS_HOME/plugins` 目录）。
2. 重启 Jenkins。
3. 进入 **Manage Jenkins → Managed File Versions**。
4. 通过现有的 *Config File Provider* 界面管理文件；本插件会在每次保存时静默捕获版本。

---

## 功能详情

### 版本控制（透明、自动）

通过钩取 Jenkins 的 `SaveableListener`，自动捕获 `GlobalConfigFiles` 的每次保存和删除操作：

| 操作       | 触发时机                         | 存储路径                      |
|------------|----------------------------------|-------------------------------|
| `CREATE`   | 新托管文件的首次保存             | `<id>/1/content` + `metadata.xml` |
| `UPDATE`   | 内容发生变化的保存              | `<id>/<n>/content` + `metadata.xml` |
| `ROLLBACK` | 回滚操作完成后                   | `<id>/<n>/content` + `metadata.xml` |
| `DELETE`   | 托管文件被删除时                | `<id>/<n>/content` + `metadata.xml`（保留） |

版本通过 `SHA-256` 去重：如果连续两次保存但内容未变，不会产生冗余版本记录。

### 差异对比（左右并排）

访问 `/manage/managed-file-versions/diff?id=<id>&from=<v1>&to=<v2>` 可查看两个版本的并排差异，采用自主实现的 Myers LCS 算法（无外部依赖）。

### 复制为新托管文件

把托管文件（当前内容）或它的任意历史版本另存为一个**全新的托管文件**。入口位于文件列表、版本历史、版本查看、回滚预览和差异对比页。

表单需要填写：

| 字段 | 说明 |
|------|------|
| New file ID | 必填且必须唯一；只允许字母、数字、`.`、`_`、`-`。默认建议 `<原ID>-copy`（冲突时自动加 `-2`、`-3`…） |
| New file name | 显示名，默认 `<原名称> (copy)` |
| Description | 备注 / 描述，可留空 |
| Group | 新文件所属分组，默认继承源文件的分组；可改选其它分组，或选 `(no group)` 不分组 |

- 副本保持与源文件相同的 provider 类型，`providerId` 一并复制，因此 Config File Provider 的编辑界面可以正常打开。
- 新文件默认继承源文件的分组，也可在表单中改选其它分组或选择不分组。
- `GlobalConfigFiles.save()` 会触发 `SaveableListener`，插件自动为新文件记录一条 `CREATE` 版本，审计轨迹完整。
- ID 重复、格式非法、分组不存在、源文件不存在或版本内容缺失时，表单原地显示错误并保留已填内容，不会留下半成品。分组在创建文件**之前**校验，避免出现「文件已创建但没分组」的半成品。

### 回滚（两步确认）

访问 `/manage/managed-file-versions/rollback?id=<id>&version=<v>` 首先显示当前版本与目标版本的并排对比确认页面，确认后才执行回滚操作。

回滚会**创建新的版本**（操作为 `ROLLBACK`），而非修改历史，确保审计轨迹完整。

### 分组管理

用户可自定义标签（ID + 显示名 + 描述），每个文件只能属于一个分组。分组以**视图 tab**（仿 Jenkins 任务视图）呈现在列表上方：`All` 加上每个分组各一个 tab，tab 上显示该分组内的文件数，点击即切换，无需「选下拉 + 点 Apply」。切换时搜索词与排序状态会保留在 URL 中。

列表视图支持：

- 按名称搜索（保留当前分组与排序）
- 点击分组 tab 筛选
- 按名称 / ID / 版本数 / 最新时间排序
- 行内分组选择器（选择后自动提交）
- 行内删除（带确认提示）

tab 栏右侧的 `+ New Group` 可跳到下方分组管理表单。分组信息存储在独立的 JSON 文件中，不影响文件提供者自身的存储结构。

### 写操作后重定向回列表页

所有写操作（创建分组、删除分组、分配文件、删除文件）执行后都会重定向回列表页，并把搜索词、分组、排序参数带回 URL。这里**不能**用 `forwardToView` 原地渲染：forward 会让浏览器地址栏停在 POST 端点（如 `/assign`），页面上纯查询串的链接（`?group=...`、`?sort=...`）会被浏览器当成对 `/assign` 的 GET，从而被 Jenkins 的 POST 保护拦截。重定向也顺带避免了 F5 重复提交表单；删除操作仍在浏览器端弹出确认框。

---

## 存储结构

```
$JENKINS_HOME/
└── managed-file-version-manager/
    ├── groups.json              ← 分组定义 + 文件 → 分组映射关系
    └── <fileId>/               ← 每个托管文件对应一个文件夹
        └── <version>/          ← 版本号从 1 开始，单调递增
            ├── content          ← 托管文件的原始文本内容
            └── metadata.xml     ← 版本号、文件ID、文件名、操作用户、
                                    用户ID、时间戳、操作类型、回滚来源版本、
                                    SHA-256 校验码、备注
```

存储路径会显示在管理页面顶部（"Storage: ..."）。

### `groups.json` 格式

```json
{
  "groups": [
    { "id": "production", "name": "Production", "description": "生产环境配置" }
  ],
  "assignments": {
    "my-config-id": "production"
  }
}
```

采用手写的 JSON 解析器，保持依赖最小化（无 Jackson 等第三方库）。

---

## 界面布局

```
Manage Jenkins → Managed File Versions
├── [+ 新建托管文件]
├── 分组视图 tab: [All (n)] [Production (3)] ... [+ New Group]
├── 工具栏: 搜索名称 [________] [应用] [重置]
├── 托管文件列表 (n)
│   └── 表格: 名称 | ID | 分组 | 版本数 | 描述 | 最新时间 | 操作
└── 分组管理
    ├── 创建表单（ID、名称、描述）
    └── 表格: ID | 名称 | 描述 | 操作
```

文件表格的「名称」列本身就是链接，点击直接打开 Config File Provider 的编辑页面；Actions 列提供 `历史记录`、`复制`、`删除` 和行内分组下拉选择器（不再单列 `编辑` 按钮）。

版本内容页（查看版本 / 回滚预览）提供 `Copy as new file`，差异对比页提供 `Save V<n> as a new file`；文件列表与版本历史每行也有 `Copy`。这些入口都进入表单填写新文件的 ID、名称与描述。

文件列表的「描述」列显示托管文件自身的描述（`Config.comment`，即 Config File Provider 编辑页里的 Description 字段），过长时截断、鼠标悬停查看全文，为空则显示 `—`。

所有时间列按 `yyyy-MM-dd HH:mm:ss`（Jenkins 服务器本地时区）显示，鼠标悬停可查看原始 UTC 时间（ISO-8601）。

分组表格每一行提供 `删除` 操作（带确认提示）。

---

## 架构设计

```
listener/   ManagedFileSaveListener     ← @Extension，钩取 SaveableListener.onChange / onDeleted
service/   ManagedFileVersionService   ← 快照对比，决定 CREATE / UPDATE / DELETE / ROLLBACK
store/     VersionStore                ← 磁盘 I/O，单文件锁，SHA-256 去重
store/     GroupStore                 ← 分组及分配的 JSON 存储
model/     ManagedFileVersion, Operation, Group, ConfigSnapshot, SimpleConfig
util/      Sha256Util, DiffUtil, ConfigCloner       ← 轻量工具类，无外部依赖
action/    ManagedFileVersionsAction   ← @Extension，ManagementLink，主页面 + 分组 POST 处理
action/    ManagedFileHistoryAction    ← 单文件历史视图
action/    ManagedFileDiffAction       ← 左右并排差异对比
action/    ManagedFileRollbackAction  ← 两步确认回滚
action/    ManagedFileViewVersionAction← 单版本原始内容查看
action/    ManagedFileCopyAction       ← 复制为新文件的表单模型
```

### 编辑操作的数据流

```
用户保存托管文件
        │
        ▼
SaveableListener.onChange
        │
        ▼
ManagedFileVersionService.recordSnapshot
        │  （内存中的快照映射与 GlobalConfigFiles 当前状态对比）
        ▼
VersionStore.saveVersion
        │
        ▼
<fileId>/<n>/{content, metadata.xml}
```

### 回滚操作的数据流

```
POST /rollback（id, version）
        │
        ▼
ManagedFileRollbackAction.doConfirm
        ├── 从 VersionStore 加载目标内容
        ├── 通过反射 / provider.newConfig 修改配置
        ├── ManagedFileVersionService.recordRollback  ── 直接写入 ROLLBACK 版本
        └── GlobalConfigFiles.save                    ── 触发 SaveableListener，
                                                       但 rememberSnapshot() 已预加载
                                                       快照映射，避免重复创建 UPDATE 版本
```

---

## 接口列表

| URL                                              | 方法 | 功能说明                   |
|--------------------------------------------------|------|--------------------------|
| `/manage/managed-file-versions/`                 | GET  | 列表展示 + 筛选           |
| `/manage/managed-file-versions/history?id=<fileId>` | GET  | 完整版本历史              |
| `/manage/managed-file-versions/view?id=<fileId>&version=<n>` | GET  | 查看单版本原始内容         |
| `/manage/managed-file-versions/diff?id=<fileId>&from=<v1>&to=<v2>` | GET  | 左右并排差异对比          |
| `/manage/managed-file-versions/rollback?id=<fileId>&version=<n>` | GET  | 回滚确认页面              |
| `/manage/managed-file-versions/rollback/doConfirm` | POST | 执行回滚操作              |
| `/manage/managed-file-versions/createGroup`       | POST | 创建分组（原地刷新）       |
| `/manage/managed-file-versions/deleteGroup`       | POST | 删除分组（原地刷新）       |
| `/manage/managed-file-versions/assign`            | POST | 分配/取消分配文件到分组    |
| `/manage/managed-file-versions/deleteConfig`     | POST | 删除托管文件（原地刷新）    |
| `/manage/managed-file-versions/copy?id=<fileId>&version=<n>` | GET | 复制为新文件的表单（`version` 省略或 0 = 当前内容） |
| `/manage/managed-file-versions/copyConfig`        | POST | 执行复制，创建新托管文件    |

> 「复制为新文件」由上面两个端点完成：GET 渲染表单，POST 执行创建。

---

## 权限说明

根据项目决策，权限检查已被移除——所有接口均开放。（参见 `ManagedFileDiffAction.checkPermission` 和 `ManagedFileViewVersionAction.checkPermission`）

如环境需要，可重新添加 `Jenkins.ADMINISTER` 权限检查。

---

## 构建

```bash
mvn -B clean package
```

构建产物为 `target/managed-file-version-manager.hpi`。需要 JDK 25。

本地运行带插件的 Jenkins：

```bash
mvn hpi:run
```

---

## 开发说明

- **快照初始化**（`ManagedFileVersionService.initialiseSnapshot`）在插件启动时执行，确保已存在的托管文件在首次保存后不会产生多余的 `CREATE` 记录。
- **回滚快照同步**：`ManagedFileRollbackAction` 在 `GlobalConfigFiles.save` **之后**调用 `recordRollback`，确保快照映射与新内容保持一致。另一种做法（先写版本，然后由 SaveableListener 触发 `UPDATE`）已被明确避免。
- **无外部差异库**：`DiffUtil` 是自主实现的 Myers LCS 算法，适用于小规模托管文件。对于数兆字节的大型配置文件，建议切换到 `java-diff-utils`。
- **手写 JSON**：`GroupStore` 手动解析和序列化 `groups.json`，保持依赖最小化。JSON 结构刻意保持简单，任何超出标准格式的内容都会被拒绝。
- **写操作重定向**：`ManagedFileVersionsAction.redirectBack()` 用根相对绝对路径（`<contextPath>/manage/managed-file-versions/`）重定向回列表页，并保留 `q/group/sort/dir`。早期版本用 `forwardToView` 原地渲染，会让地址栏停在 POST 端点，导致 tab / 排序这类纯 `?` 查询链接被当成对 POST 端点的 GET 而遭拦截，现已弃用；重定向也顺带消除了 F5 重复提交。
- **样式**：全部集中在 `webapp/css/mfvm.css`，颜色只取自 Jenkins 主题变量（`--card-background`、`--jenkins-border-color`、`--pre-background`、`--success-color` 等），浅色 / 深色主题自动适配，页面里不再有硬编码色值；差异行的绿 / 红 / 黄用 `color-mix()` 半透明叠加。样式表通过 `<l:header>` 注入 `<head>`——它必须是 `<l:layout>` 的直接子节点，嵌在 `<l:main-panel>` 内时 `mode='header'` 不会渲染它——以此避免样式闪屏。
- **复制为新文件**：`doCopyConfig` 校验新 ID（格式 + 唯一性）后，通过 `ConfigCloner`（XStream 序列化 → 改 `<id>/<name>/<comment>/<content>` → 反序列化）生成副本，**保持源 Config 的具体类型与全部 provider 专属字段**（凭据映射、开关等），再用 `GlobalConfigFiles.save()` 落盘。这一点很关键：`Config.getProvider()` 是按 `getClass()` 找 descriptor 的，早期版本猜 4/5 参数构造函数、失败回退 `SimpleConfig` 的做法会让副本没有 descriptor，Config File Provider 编辑页一打开就抛 `AssertionError: ... is missing its descriptor`；而且部分 provider（如 `MavenSettingsConfig` / `PropertiesConfig`）只有带 Boolean + List 的 6 参数构造，根本猜不中。这里**不能**用 `ConfigProvider.newConfig(String, String, String, String)`：其默认实现会调用未实现的 `newConfig(String)` 并抛 `AbstractMethodError`（官方 `ConfigFilesManagement.doAddConfig` 也用 `Util.isOverridden` 规避了这一点）。`save()` 触发 `SaveableListener`，自动记录一条 `CREATE` 版本；副本的分组由表单字段 `newGroupId` 决定，默认继承源文件分组，也可改选或不分组（分组在 `save()` 之前校验，避免出现「文件已创建但没分组」的半成品）。

---

## 项目结构

```
managed-file-version-manager/
├── pom.xml
└── src/main/
    ├── java/com/example/jenkins/managedfile/
    │   ├── action/       ← 6 个 Stapler Action + ManagementLink
    │   ├── listener/     ← SaveableListener @Extension
    │   ├── model/        ← 不可变 POJO + Operation 枚举
    │   ├── service/      ← 快照对比和编排
    │   ├── store/        ← VersionStore + GroupStore
    │   └── util/         ← SHA-256 + 差异算法
    ├── webapp/
    │   └── css/mfvm.css                            ← 统一主题样式（Jenkins CSS 变量）
    └── resources/
        ├── index.jelly                                ← 插件描述页面
        └── com/example/jenkins/managedfile/action/
            ├── ManagedFileVersionsAction/index.jelly  ← 管理页面
            ├── ManagedFileHistoryAction/index.jelly
            ├── ManagedFileDiffAction/index.jelly
            ├── ManagedFileRollbackAction/index.jelly
            ├── ManagedFileViewVersionAction/index.jelly
            └── ManagedFileCopyAction/index.jelly      ← 复制为新文件的表单
```

---

## 许可证

内部 / 项目许可证——请参阅项目的 `LICENSE` 文件。
