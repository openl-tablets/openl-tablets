# Workspace Project Metainfo Registry

Every project opened in a user workspace of OpenL Studio is described by one record in the per-user
**metainfo registry**. The record links the local project copy to its source repository project and keeps the
per-file baselines of the last synchronization. Project folders contain only project files.

The registry is **authoritative**: a copy of a project exists in the workspace exactly when it has a record. A folder
without a record is garbage and is deleted when the workspace is loaded. A project edited in place has neither a
record nor a folder in the workspace; see
[Projects Edited in Place](changes-made-outside.md#projects-edited-in-place).

## On-Disk Layout

```
${user.workspace.home}/
├── .locks/                                  # lock files, shared across users
└── {userId}/
    ├── .metainfo/
    │   └── {projectFolderName}.properties   # one record per project
    ├── .history/
    │   └── {projectFolderName}/**           # local edit history of the project modules
    └── {projectFolderName}/                 # project files only, nothing else
```

- Top-level folders of a user workspace whose name starts with `.` are service folders. Listings of the
  local repository skip them by this single rule; project names cannot start with a dot (`NameChecker`).
- The record file name equals the project folder name, so the mapping needs no extra key.
- The `{userId}` folder exists only while it holds something, normally an opened copy. Signing in creates nothing;
  the first open creates it. Closing or deleting a copy, and the [reconciliation](#reconciliation), delete the
  service folders left empty, and then the `{userId}` folder when nothing is left in it.

## Record Format

```properties
format-version=1
repository-id=design
path-in-repository=DESIGN/rules/Example 1 - Bank Rating
branch=main
version=8b5f3a9
author=jsmith
modified-at-long=1751980000000
size=12345
comment=Project copied from Example 1
file.unique-id./rules/Main.xlsx=9f3c1a7e
file.size./rules/Main.xlsx=54321
file.modified-at-long./rules/Main.xlsx=1751979000000
```

- Project-level keys describe the last synchronized project revision. The link is complete when the
  `version` and `modified-at-long` are known; the `author` is display metadata and may be absent.
- A genuinely local project has `repository-id=local` and no revision keys.
- Per-file baseline keys use the `file.<attribute>.<path>` shape. The attribute set is closed
  (`unique-id`, `size`, `modified-at-long`, `source-stamp`), and the arbitrary user content (the path) is the
  key tail, so parsing is unambiguous. `unique-id` is the file revision id in the source repository and is
  absent when the repository does not provide one. `source-stamp` is the size and the modification time the
  file had in the source repository (`size:modified-at`), kept for a folder on the file system, which provides
  no revision id: a different stamp means another program changed the file there since.
- No `modified` state is stored at any level — it is derived (see below).

## Record Lifecycle

```mermaid
stateDiagram-v2
    [*] --> Present: open / open version (atomic write)
    Present --> Present: project save (atomic rewrite)
    Present --> [*]: close / delete (record removed)
    note right of Present
        Editing project files never
        touches the record
    end note
```

- Only three coarse-grained operations write the whole record: open, save, close. Besides them, a file written
  back as the synchronized revision holds it gets a new baseline (see
  [Local-Changes Detection](#local-changes-detection)). They run under a per-project
  in-JVM lock inside the registry. The open holds the lock for the whole operation — the file copy and
  the record write — so a reconciliation running in parallel cannot meet the half-copied folder.
- Evicting an opened copy removes its record, project folder, edit history, and lock. Local changes do
  not prevent the eviction.
- Records are written atomically (temp file + rename), so a crash cannot leave a partially written record.
- The record write is the commit point of the open operation: project files are copied first, and a crash
  before the record is written leaves a folder without a record, which the reconciliation removes.

## Local-Changes Detection

- **Per file, on the read path.** File listings already carry the actual size and modification time.
  A file is changed when these differ from the recorded baseline or when it has no baseline. A changed
  file is reported without a repository revision id (`uniqueId` is `null`), which drives the incremental
  save into a repository that provides the ids, such as Git.
- **Changes since the last synchronization.** `MetainfoRegistry.localChanges` (`RulesProject.getLocalChanges`)
  lists the files added, modified and deleted against the baselines, without reading the source repository. They
  are the pending changes of the project status, whatever the repository: the baselines are the revision opened,
  and a repository without file revision ids — a folder on the file system, JDBC, AWS S3 — could not tell it. A
  folder on the file system is written by other programs as well, such as an IDE or a build, so a save into it
  writes only these changes: a file another program changed, added or deleted there after the open stays as it is.
  A save that would overwrite such a change — a file changed or added on both sides, or changed on one side and
  deleted on the other — is refused with the list of those files (`ChangedOutsideException`, `409`), and nothing
  is written. The source stamp of a file the save leaves as it is stays the one its workspace copy was taken from,
  so a change made there before an earlier save is still told apart. A project whose folder was deleted or moved
  there is written whole again.
- **File replacements in a working copy.** The files API checks permissions, the file version and the content.
  Unless the workbook requires formatting, the API compares the upload with the file in the working copy.
  If the bytes match and the file needs no formatting, the API skips the write.
  The comparison does not read the design repository.
  If another program deleted a file that the project still lists, the upload restores it.
  Other read errors stop the upload.
- **Folder and ZIP uploads in a working copy.** The API writes new files, changed files and workbooks that
  require formatting.
  A full replacement checks each target path before it reads the stored file name.
  The API rejects paths outside the working copy and paths that contain symbolic links.
  If the file system ignores case, a full replacement uses the stored names of folders and files.
  On a case-sensitive file system, `Notes.txt` and `notes.txt` identify different files.
  For a full replacement, the API reads the current file list from the working copy.
  It checks the user's permission to delete each unprotected file that the upload omits.
  It deletes those files even if all uploaded files match the working copy.
- **Uploads without changes.** If the API neither writes nor deletes files, it takes no edit lock.
  The project keeps its compiled session, execution results, baseline and pending changes.
- **Per project, on the status path.** An in-memory dirty-set is fed by every save and delete going through
  the local repository, so the project `modified` status is an O(1) lookup without IO.
- **Reconstruction.** When the registry is loaded, the dirty-set is rebuilt by comparing project files
  against the baselines: a size or time mismatch, an extra file, or a missing baseline file means the
  project has local changes.
- **Writes past the local repository.** A restore of a module from the local edit history writes the workbook
  straight to disk, so no notification reaches the dirty-set. It asks `RulesProject.settleLocalChanges`
  afterwards, which rebuilds the state of that project from its files (`MetainfoRegistry.settle`). A file written
  back as the synchronized revision holds it is no change: each changed file that kept its baseline size is
  compared with the revision of the record — read from the source repository at that revision, or as it is now
  from a repository without versions. An equal file gets a new baseline with its actual size and modification
  time and the same revision id and source stamp, so it is no local change, now and after a restart; the project
  is clean when no other file is changed. A file whose revision cannot be read stays changed, and a local project,
  which has no revision, compares nothing. A file written again between the comparison and the new baseline keeps
  the baseline it has, and so does every file of a project saved or opened again meanwhile: the comparison carries
  the revision of the record it read, and a record that names another one takes no new baseline. A restore whose
  check fails still succeeds and leaves the project modified.
- **Baseline-collision guard.** If a save produces the same size and modification time as the baseline
  (possible only for programmatic edits within the same millisecond), the local repository bumps the file
  modification time forward so the derivation stays reliable across restarts.

## In-Memory Registry and Concurrency

- **One registry instance per `userId`, never per session.** `LocalWorkspaceManagerImpl` owns a
  `Map<userId, MetainfoRegistry>` and hands the instance to every `LocalWorkspace` and `LocalRepository`
  created for that user. All channels of a user (browser tabs, REST, MCP) share it. The user workspace
  itself is shared the same way and released only when its last holder ends
  (`MultiUserWorkspaceManager.releaseUserWorkspace`); the registry outlives even that, so the dirty-set and the
  per-project locks are never forked.
- The instance is created lazily on the first access (the disk read and the dirty-set reconstruction happen
  once per JVM) and is retained for the JVM lifetime.
- The registry is cached write-through; all hot readers (statuses, `getRealPath`, ACL, lock operations,
  refresh) are served from memory. The OpenL Studio process is the only writer of
  `${user.workspace.home}`, so no cross-process invalidation is needed.
- The editing hot path performs no metainfo IO. Reporting a change takes the in-JVM project lock only
  for the insertion into the dirty-set, so a concurrent reconciliation cannot lose the notification.

## Reconciliation

The registry reconciles the disk state at two moments:

- **On load** — once per JVM, at the first access to the user workspace after the start, before the
  workspace projects are exposed.
- **On every interactive sign-in of the user** — the login listener cleans up the registry and
  recomputes the local-changes state of the opened projects. The reconciliation runs in the
  background, so the sign-in latency does not depend on the workspace size. Stateless requests
  (Basic authentication, personal access tokens) do not trigger it.

The outcomes are the same in both cases:

- a record without a project folder is dropped;
- a project folder without a record is deleted;
- an unreadable or unparseable record is dropped together with its folder;
- a leftover of an interrupted record write is deleted;
- the local-changes state of every remaining project is recomputed from the baselines;
- the service folders left empty are deleted, and then the `{userId}` folder when nothing is left in it.

Every state has exactly one outcome, so a damaged entry cannot break or pollute the workspace load.

The sign-in reconciliation runs on a live registry: every project is reconciled under its project lock,
and a project locked by an operation in progress (an open, a save, a folder rename) is skipped — the
operation rewrites the project state anyway, and the sign-in must not stall behind it.

## Unmatched Projects

An opened copy is evicted regardless of local changes in each of these cases:

- **Project deleted**: OpenL Studio no longer identifies the project as existing.
- **Branch deleted**: the branch used by the opened copy no longer exists.
- **Read access revoked (Studio ACL)**: the user no longer has read access to the project.
- **Repository removed from the configuration**: the source repository is no longer configured in
  OpenL Studio.

Other unmatched projects are handled as follows:

- **Repository unavailable** (an outage, a wrong URL, lost credentials): the opened copies stay linked and
  keep their last known state, reconstructed from the records. When the repository recovers, the copies
  match their design counterparts again as if nothing happened.
- A genuinely local project (`repository-id=local`) is served as is.

## Local Project Identity and Actions

A local-only project has two names with different purposes when the `<name>` in `rules.xml` differs from its folder:

- Its project id is computed from the repository `local` and its workspace folder
  ([Stable Project Ids](project-ids.md)). The folder identifies the project in the workspace and keeps REST links
  stable and resolvable.
- Project dependencies use the logical name declared in `rules.xml`. OpenL Studio matches a dependency by that name,
  displays it, and attaches the folder-based id of the project it resolved. The Overview links
  therefore open the target instead of treating the folder name as a logical name.
- Legacy Editor hash routes identify a project by that logical name. Every project and module breadcrumb route
  therefore uses the name declared in `rules.xml`, while REST links keep using the folder-based project id.

The local project is its own working copy, so its files can be edited, exported as an archive and the project can
be deleted. It has no Design repository revision to commit, so the project capabilities do not offer **Save**.
Publishing it uses the exported archive with **Create Project > From archive**. The local project counts as an
opened project of that name, so the imported one stays closed until the local project is deleted.

## Local Edit History

- The module edit history lives outside the project folder: `{userId}/.history/{project}/<module root>`
  (`FolderHelper.resolveHistoryFolder`).
- A project edited in place keeps it in `{userId}/.history/.in-place/{repository id}/{project path}/<module root>`:
  its path is unique only within its repository, and a copy in the workspace never has a folder name starting with a
  dot.
- Deleting the project root in the local repository removes the record and the project history together
  with the folder.

## Upgrade from `.studioProps`

Workspaces created before the registry keep the metainfo in a `.studioProps` folder inside each project.
A `Migrator` step converts them:

- a project with a repository link in `.studioProps/.version` gets a registry record with the link and the
  per-file baselines; the legacy `.studioProps` folder and the in-project edit history are deleted;
- a folder with a missing or unreadable link gets no record — a link that does not exist cannot be
  restored, and the reconciliation deletes such folders at the first workspace load;
- the step is idempotent: a project that already has a record is skipped, so a repeated run cannot degrade
  it. Downgrade is not supported.

The conversion is not guarded by the installation version. An env-var or default installation keeps no
dynamic settings file, so the recorded from-version reads as the running build and a version guard would
skip the conversion — the reconciliation would then delete every unconverted legacy folder as a stray one
and destroy uncommitted work. Because the step is idempotent and touches only folders with a legacy link,
it runs on every start.

A single-user installation upgraded from before EPBDS-16213 also has its workspace directory moved: the
single user defaulted to `DEFAULT` and now defaults to the OS account, so the folder is renamed to the
resolved user name before the conversion above records its projects. Without the rename 6.4.0 would read a
fresh empty workspace while the previous one is abandoned — and, once the renamed folder is read, the
unconverted projects in it would be deleted as strays. The move runs only when the legacy folder exists and
the target does not, so it never overwrites an existing workspace.

## Implementation Map

- `MetainfoRegistry`, `ProjectMetainfo` (`org.openl.rules.project.impl.local`) — the record model, atomic
  IO, write-through cache, per-project locks, reconciliation, and the dirty-set.
- `ProjectState` — the per-project facade over the registry used by the workspace and the web layers.
- `LocalRepository` — reports saves and deletes to the registry, enriches file listings with the baseline
  revision ids, hides top-level service folders, applies the baseline-collision guard.
- `LocalWorkspaceImpl` / `LocalWorkspaceManagerImpl` — load projects from the registry and own the
  per-user registry instances; `refreshMetainfoRegistry` serves the sign-in reconciliation.
- `UserWorkspaceImpl` — matches the opened copies against the design repositories on refresh and
  applies the unmatched-project outcomes: evicts copies when their project or branch is deleted, read
  access is revoked, or their repository is removed from the configuration; keeps copies of an
  unavailable repository.
- `WorkspaceRegistryReconciler` (`org.openl.studio.security`) — triggers the reconciliation on every
  interactive sign-in.
- `RulesProject` — captures the synchronization snapshot (project link + file baselines) on open and save,
  lists the local changes against it, saves only them into a folder on the file system, and settles them after a
  write past the local repository.
- `Migrator` — the `.studioProps` conversion and the single-user workspace rename, run unconditionally on
  every start.
- `FolderHelper`, `ProjectHistoryService` — the edit-history location and its maintenance.
