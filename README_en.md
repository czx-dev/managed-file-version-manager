# Managed File Version Manager

> [English](./README_en.md) | [简体中文](./README.md)

A Jenkins plugin that adds **version history**, **diff**, **rollback**, and **grouping** on top of
Managed Files provided by the [Config File Provider](https://plugins.jenkins.io/config-file-provider/)
plugin.

> Built for Jenkins `2.568.2` and JDK 25.

---

## What it does

Every time a Managed File is **created / updated / rolled back / deleted**, this plugin captures the
full content plus metadata (user, timestamp, sha-256, comment) and stores it as an immutable
version. From the management page you can then:

- View the **full history** of any managed file
- **Diff** any two versions (side-by-side)
- **View** the raw content of any historical version
- **Duplicate** a managed file (current content or any historical version) into a new file, with a new id, name and description
- **Rollback** to any prior version (creates a new version, never mutates history)
- **Group** managed files under user-defined categories and switch the list via view tabs

The plugin is intentionally non-destructive: history is append-only, and `metadata.xml` is
human-readable XML.

---

## Quick start

1. Install the plugin (`.hpi` from your `mvn package` build, or drop it into `$JENKINS_HOME/plugins`).
2. Restart Jenkins.
3. Open **Manage Jenkins → Managed File Versions**.
4. Manage Files through the existing *Config File Provider* UI; this plugin will silently capture
   every save.

---

## Features

### Versioning (transparent, automatic)

Hooks into Jenkins' `SaveableListener` so every save/delete of `GlobalConfigFiles` is captured:

| Operation | When recorded | Storage path |
|-----------|---------------|--------------|
| `CREATE`  | First save of a new managed file | `<id>/1/content` + `metadata.xml` |
| `UPDATE`  | Subsequent saves with content change | `<id>/<n>/content` + `metadata.xml` |
| `ROLLBACK`| After a rollback completes | `<id>/<n>/content` + `metadata.xml` |
| `DELETE`  | When a managed file is removed | `<id>/<n>/content` + `metadata.xml` (kept) |

Versions are deduplicated by `sha-256`: if you click Save twice without changing anything, no
spurious new version is recorded.

### Diff (side-by-side)

`/manage/managed-file-versions/diff?id=<id>&from=<v1>&to=<v2>` renders a paired old/new diff
using a hand-rolled Myers LCS implementation (no external diff library).

### Duplicate as a new managed file

Save the current content of a managed file, or any one of its historical versions, as a **brand new
managed file**. Entry points live on the file list, version history, view-version, rollback preview
and diff pages.

The form asks for:

| Field | Notes |
|-------|-------|
| New file ID | Required and unique; letters, digits, `.`, `_`, `-` only. Suggested as `<sourceId>-copy` (auto-suffixed `-2`, `-3`, ... on collision) |
| New file name | Display name, suggested as `<source name> (copy)` |
| Description | Optional comment |
| Group | Group for the new file, defaulting to the source file's group; pick another one or `(no group)` to leave it unassigned |

- The copy keeps the source file's concrete Config type and `providerId`, so Config File Provider's
  edit page keeps working.
- The new file defaults to the source file's group, but the form lets you change it or leave the
  copy unassigned.
- `GlobalConfigFiles.save()` fires `SaveableListener`, so the plugin records a `CREATE` version for
  the new file automatically — the audit trail stays intact.
- Duplicate/invalid IDs, an unknown group, a missing source file or missing version content
  re-render the form with an error and the entered values, without creating a partial file. The
  group is validated **before** the file is created, so a copy is never left half-configured.

### Rollback (two-stage confirmation)

`/manage/managed-file-versions/rollback?id=<id>&version=<v>` first renders a confirmation page
with current vs. target content side-by-side, then POSTs to actually perform the rollback. The
rollback creates a **new** version (operation = `ROLLBACK`) instead of mutating history, so the
audit trail stays intact.

### Groups

User-defined labels (id + display name + description). Files can be assigned to one group. Groups
are surfaced as a **view tab bar** (Jenkins-views style) above the list: an `All` tab plus one tab
per group, each showing its file count. Clicking a tab switches the view instantly — no dropdown +
Apply. The current search term and sort order are preserved in the tab URL.

The list view supports:

- Search by name (keeps the active group and sort)
- Switch groups via the view tabs
- Sort by name / id / version count / latest time
- Inline group selector (auto-submits on change)
- Inline delete with confirmation

`+ New Group` on the right of the tab bar jumps to the group form below. Group membership is stored
in a sidecar JSON file; it is purely metadata and never touches the file provider's own storage.

### Redirect after writes

Every write action (create group, delete group, assign file, delete file) redirects back to the
list page, carrying the search term, group and sort in the URL. We deliberately do **not** forward
the view in place: a forward leaves the address bar on the POST endpoint (e.g. `/assign`), so
query-only links on the page (`?group=...`, `?sort=...`) are sent as a GET to that POST-only URL
and get blocked by Jenkins' crumb/POST guard. Redirecting also prevents F5 from re-submitting the
form. Delete actions still prompt for confirmation in the browser.

---

## Storage layout

```
$JENKINS_HOME/
└── managed-file-version-manager/
    ├── groups.json              ← group definitions + file → group assignments
    └── <fileId>/               ← one folder per managed file
        └── <version>/          ← versions start at 1, monotonically increasing
            ├── content         ← raw text of the managed file
            └── metadata.xml    ← version, fileId, fileName, user, userId, timestamp,
                                  operation, rollbackFromVersion, sha256, comment
```

The exact storage path is shown at the top of the management page ("Storage: ...").

### `groups.json` format

```json
{
  "groups": [
    { "id": "production", "name": "Production", "description": "live configs" }
  ],
  "assignments": {
    "my-config-id": "production"
  }
}
```

Hand-rolled JSON parser keeps the dependency footprint flat (no Jackson).

---

## UI tour

```
Manage Jenkins → Managed File Versions
├── [+ New Managed File]
├── Group view tabs: [All (n)] [Production (3)] ... [+ New Group]
├── Toolbar: Search name [________] [Apply] [Reset]
├── Managed Files (n)
│   └── table: Name | ID | Group | Versions | Description | Latest Time | Actions
└── Groups
    ├── Create form (ID, Name, Description)
    └── table: ID | Name | Description | Actions
```

The `Name` cell is itself a link that opens the file directly in Config File Provider's edit page.
Each row's Actions cell exposes `History`, `Copy`, `Delete`, and an inline group `<select>` — the
standalone `Edit` button is gone because the name now serves that purpose.

Content views (view version / rollback preview) expose `Copy as new file`; the diff page exposes
`Save V<n> as a new file` links. The file list and version history also have a `Copy` link per row.
All of them lead to the form for the new id, name and description.

The `Description` column shows the managed file's own description (`Config.comment`, the Description
field in Config File Provider's edit page); long values are clipped with the full text in a hover
tooltip, and empty values render as `—`.

Time columns are rendered as `yyyy-MM-dd HH:mm:ss` in the Jenkins server's local time zone; hover to
see the raw ISO-8601 UTC timestamp.

Each row in the groups table exposes `Delete` (with confirm).

---

## Architecture

```
listener/   ManagedFileSaveListener     ← @Extension, hooks SaveableListener.onChange / onDeleted
service/    ManagedFileVersionService   ← snapshot diff, decides CREATE / UPDATE / DELETE / ROLLBACK
store/      VersionStore                ← disk I/O, per-file locks, sha-256 dedup
store/      GroupStore                  ← sidecar JSON for groups + assignments
model/      ManagedFileVersion, Operation, Group, ConfigSnapshot, SimpleConfig
util/       Sha256Util, DiffUtil, ConfigCloner        ← tiny helpers, no external deps
action/     ManagedFileVersionsAction   ← @Extension, ManagementLink, index page + group POSTs
action/     ManagedFileHistoryAction    ← per-file history view
action/     ManagedFileDiffAction       ← side-by-side diff
action/     ManagedFileRollbackAction   ← two-stage rollback
action/     ManagedFileViewVersionAction← raw content of a single version
action/     ManagedFileCopyAction      ← backing model for the duplicate form
```

### Data flow for an edit

```
User saves a Managed File
        │
        ▼
SaveableListener.onChange
        │
        ▼
ManagedFileVersionService.recordSnapshot
        │  (in-memory snapshot map compared to current GlobalConfigFiles state)
        ▼
VersionStore.saveVersion
        │
        ▼
<fileId>/<n>/{content, metadata.xml}
```

### Data flow for a rollback

```
POST /rollback (id, version)
        │
        ▼
ManagedFileRollbackAction.doConfirm
        ├── load target content from VersionStore
        ├── mutate Config via reflection / provider.newConfig
        ├── ManagedFileVersionService.recordRollback  ── writes the ROLLBACK version directly
        └── GlobalConfigFiles.save                    ── triggers SaveableListener,
                                                       but rememberSnapshot() pre-loads
                                                       the snapshot map so no duplicate
                                                       UPDATE version is created
```

---

## Endpoints

| URL                                                                                | Method | Purpose                           |
|------------------------------------------------------------------------------------|--------|-----------------------------------|
| `/manage/managed-file-versions/`                                                   | GET    | List + filter                     |
| `/manage/managed-file-versions/history?id=<fileId>`                                | GET    | Full version history              |
| `/manage/managed-file-versions/view?id=<fileId>&version=<n>`                       | GET    | Raw content of one version        |
| `/manage/managed-file-versions/diff?id=<fileId>&from=<v1>&to=<v2>`                 | GET    | Side-by-side diff                 |
| `/manage/managed-file-versions/rollback?id=<fileId>&version=<n>`                   | GET    | Confirmation page                 |
| `/manage/managed-file-versions/rollback/doConfirm`                                 | POST   | Perform rollback                  |
| `/manage/managed-file-versions/createGroup`                                        | POST   | Create a group (in-place)         |
| `/manage/managed-file-versions/deleteGroup`                                        | POST   | Delete a group (in-place)         |
| `/manage/managed-file-versions/assign`                                             | POST   | Assign / unassign file → group    |
| `/manage/managed-file-versions/deleteConfig`                                       | POST   | Delete managed file (in-place)    |
| `/manage/managed-file-versions/copy?id=<fileId>&version=<n>`                       | GET    | Duplicate form (omit version / 0 = current content) |
| `/manage/managed-file-versions/copyConfig`                                        | POST   | Create the new managed file      |

> "Duplicate as a new file" is handled by the two endpoints above: GET renders the form, POST
> performs the creation.

---

## Permissions

Permission checks were intentionally removed per project decision — endpoints are open. (See
`ManagedFileDiffAction.checkPermission` and `ManagedFileViewVersionAction.checkPermission`.)
You can re-add `Jenkins.ADMINISTER` checks if your environment requires them.

---

## Build

```bash
mvn -B clean package
```

Produces `target/managed-file-version-manager.hpi`. Requires JDK 25.

To run a local Jenkins with the plugin installed:

```bash
mvn hpi:run
```

---

## Development notes

- **Snapshot initialization** (`ManagedFileVersionService.initialiseSnapshot`) is run at plugin
  start-up so that an existing Managed File does not get a spurious `CREATE` entry on the first
  save after a restart.
- **Rollback snapshot sync**: `ManagedFileRollbackAction` calls `recordRollback` *after*
  `GlobalConfigFiles.save`, so the snapshot map stays consistent with the new content. The
  alternative (writing the version first and then having the SaveableListener trigger another
  `UPDATE`) is explicitly avoided.
- **No external diff library**: `DiffUtil` is a Myers LCS implementation sized for small
  Managed Files. For multi-megabyte configs you may want to switch to `java-diff-utils`.
- **Hand-rolled JSON**: `GroupStore` parses and serialises `groups.json` by hand to keep the
  dependency surface flat. The schema is intentionally trivial; anything beyond the canonical
  shape is rejected.
- **Redirect after writes**: `ManagedFileVersionsAction.redirectBack()` returns a 302 to the
  root-relative list URL (`<contextPath>/manage/managed-file-versions/`) with `q/group/sort/dir`
  preserved. An earlier `forwardToView` approach left the address bar on the POST endpoint, which
  made query-only tab/sort links resolve as GETs against `/assign` and get blocked; it is retired.
- **Styling**: all CSS lives in `webapp/css/mfvm.css` and uses only Jenkins theme variables
  (`--card-background`, `--jenkins-border-color`, `--pre-background`, `--success-color`, ...) rather
  than hard-coded colours, so light and dark themes both work. Added/removed/modified diff rows use
  `color-mix()` to lay translucent tints over the current background. The stylesheet is injected via
  `<l:header>` — it must be a direct child of `<l:layout>` (nesting it inside `<l:main-panel>` means
  it never renders in `mode='header'`) — which avoids a flash of unstyled content.
- **Duplicating a file**: `doCopyConfig` validates the new id (`VersionStore.validateFileId` plus a
  uniqueness check), then clones the source Config via `ConfigCloner` (an XStream round-trip that
  keeps the same concrete class and all provider-specific fields, replacing only id/name/comment/
  content) and persists it via `GlobalConfigFiles.save()`. Cloning is essential: `getProvider()`
  resolves the provider from the concrete class, so the earlier `SimpleConfig` fallback had no
  descriptor and broke the edit page; some providers only expose a 6-arg constructor with a Boolean
  and a List, which constructor-guessing cannot match. We deliberately avoid
  `ConfigProvider.newConfig(String, String, String, String)`: its default implementation calls
  `newConfig(String)`, which throws `AbstractMethodError` for providers that do not override it —
  Config File Provider's own `doAddConfig` guards this with `Util.isOverridden`. The save fires
  `SaveableListener` (producing a `CREATE` version automatically). The copy's group comes from the
  form field `newGroupId` — defaulting to the source group but freely changeable — and the group is
  validated before `save()` so a copy is never left half-configured.

---

## Project layout

```
managed-file-version-manager/
├── pom.xml
└── src/main/
    ├── java/com/example/jenkins/managedfile/
    │   ├── action/       ← 6 Stapler actions + ManagementLink
    │   ├── listener/     ← SaveableListener @Extension
    │   ├── model/        ← immutable POJOs + Operation enum
    │   ├── service/      ← snapshot diff & orchestration
    │   ├── store/        ← VersionStore + GroupStore
    │   └── util/         ← Sha256 + Diff
    ├── webapp/
    │   └── css/mfvm.css                            ← shared theme-aware styles
    └── resources/
        ├── index.jelly                                ← plugin descriptor body
        └── com/example/jenkins/managedfile/action/
            ├── ManagedFileVersionsAction/index.jelly  ← management page
            ├── ManagedFileHistoryAction/index.jelly
            ├── ManagedFileDiffAction/index.jelly
            ├── ManagedFileRollbackAction/index.jelly
            ├── ManagedFileViewVersionAction/index.jelly
            └── ManagedFileCopyAction/index.jelly      ← duplicate form
```

---

## License

Internal / project license — see your project's `LICENSE`.
