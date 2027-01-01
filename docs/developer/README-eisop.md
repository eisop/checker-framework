# EISOP Development Notes

## Updating from a different fork

To update EISOP with the changes of a different Checker Framework fork (usually a typetools release),
use two pull requests: the first contains the external changes and nothing else, the second contains
the eisop-specific fixes.  Each typetools release is imported by itself, in release order.

### Policy

- Import **everything** that typetools changed, including CI configuration, WPI, Markdown lint, and
  the "Prep for release" commits.  A commit that does nothing in our tree, because we are newer or
  already did the same, needs no empty commit: its row in the record of the import (see below) says
  so.  A skipped commit is never offered again by the next release's range, and every skipped file
  makes later imports harder.
- Skip only what we do not want at all: dependency downgrades where we are newer, changes to JDK
  selection, removal of our test-parallelism settings, and `.claude/settings.json`, which would give
  an assistant permissions on the machine of everybody who works on this repository.  Give the reason
  for each skip in the record of the import (see below) and in the description of the pull request.
- The first pull request adapts a commit only as far as it needs to compile and to pass its tests in
  our code.  Everything else, such as improvements to our own code, renamings, and clean-up, is for
  the second pull request.
- Compare every typetools change with our code, also if we already fixed the problem and typetools'
  tests pass here.  If the two versions differ, study both and keep the better one, or combine them.
  See [Comparing the two versions of a change](#comparing-the-two-versions-of-a-change).
- Do not keep two implementations of the same logic.
- Take typetools' tests even if we keep our version of the source change.  A test comes in the same
  pull request as the code that makes it pass; see
  [Which pull request a change belongs in](#which-pull-request-a-change-belongs-in).
- Do not add typetools' features to our sections of `docs/CHANGELOG.md`; typetools' own sections
  describe them.  Our sections describe only what differs here.

#### Typetools 4.x and the JDK

Typetools requires JDK 17 since 4.0.0 and uses the Java 17 language in its code.  So do we from
the import of 4.0.0 on: the Checker Framework runs on JDK 17 or later.  It still checks code that
is compiled for older Java versions.  Build and test an import on JDK 21, the main JDK of our CI.
Gradle itself needs JDK 21, so also compile with `ORG_GRADLE_PROJECT_useJdkVersion=17`, which finds
uses of a newer API.  If Gradle does not find a JDK 17, add
`-Porg.gradle.java.installations.paths=/path/to/jdk17`.

Users' programs contain `checker-qual` and `checker-util`, which therefore keep running on Java 8;
typetools' versions need Java 11.  This includes `checker-qual-android`, a copy of `checker-qual`:

- Where typetools' `build.gradle` sets `options.release = 11` for these projects, set it to 8.
  Bytecode for Java 8 is not enough: `sourceCompatibility` 1.8 accepts `List.of` when it compiles on
  a newer JDK, and only `--release 8` rejects it.
- `checker-qual.jar` also contains a `module-info.class`, for Java 9, which Java 8 ignores.  JSpecify's
  jar has the same layout.  Keep the task `compileJava9` in `checker-qual/build.gradle`, which
  compiles it and which typetools' "Produce Java 17 bytecodes" (1889b659ea) removes: `--release 8`
  cannot compile a `module-info.java`, so set the release to 8 for every other task but not for this
  one.
- Do not take uses of a newer Java version, also not in annotations: `@Deprecated(forRemoval = true)`
  and `@Deprecated(since = "...")` need Java 9.  If a typetools change needs a newer Java version in
  these projects, ask the maintainers instead of deciding.
- After an import, `checker-qual.jar` and `checker-util.jar` still have class files of version 52:

  ```bash
  for jar in checker-qual checker-util; do
    unzip -l checker/dist/$jar.jar | grep -o 'org/.*\.class' | sed 's/\.class$//' |
      xargs javap -v -cp checker/dist/$jar.jar | grep 'major version' | sort | uniq -c
  done
  ```

Raising the source level to 17 also turns on Error Prone checks that suggest newer syntax, such as
`StatementSwitchToExpressionSwitch`, `PatternMatchingInstanceof`, and `StringConcatToTextBlock`.  Turn
them off in the first pull request; whether to follow them is a decision for later.

### Steps

1. Pull in eisop/master and make sure you don't have any uncommitted files.

1. Create a new branch, named e.g. `typetools-3.18.0-fixes`, and push to eisop, without any changes.

1. Create a new branch, named e.g. `typetools-3.18.0-merge`.

1. If necessary, change to consistent formatting:
   - In `build.gradle`, temporarily change
     `eisopFormatting = true || project.hasProperty("eisopFormatting")` to `eisopFormatting = false`.
     This selects typetools' indentation and import order.
   - Temporarily use the version of google-java-format that `gradle/libs.versions.toml` has in the
     imported release.  Different versions format some code differently, which causes conflicts.
   - Run `./gradlew spotlessApply` and commit results as e.g. `Change to typetools formatting`.

   Run this step, and the one that restores the formatting, on JDK 25: on an older JDK, Spotless
   skips the `java22` and `java25` test directories.  Spotless does not change the indentation of
   Gradle and Groovy files, which is 4 spaces here and 2 in typetools.  `-Xignore-space-change`
   (below) ignores that difference; resolve what is left by hand.

   This step makes the conflicts small, not rare.  In a trial with 4.0.0,
   each of the 28 commits applied to `master` by itself, 91 files conflict with it and 105 without
   it, but with it the conflicts show mostly real differences.

1. Look up the commit IDs for the range you want to include, e.g. previous and current releases
   (tags `checker-framework-X.Y.Z`).  Fetch them: `git fetch typetools --tags`.  List the merge
   commits in the range, which are not cherry-picked and need a
   [review of their own](#merge-commits-in-the-range):

   ```bash
   git log --merges --oneline fromID..toID
   ```

1. Start the record of the import, which has a row for every non-merge commit.  It is a working file:
   keep it outside of the working tree, and do not commit it.

   ```bash
   checker/bin-devel/typetools-import-check.py --start-record fromID..toID \
     > ../typetools-X.Y.Z.tsv
   ```

   See [The record of an import](#the-record-of-an-import).

1. Try the release's tests on our master, to know where the two forks differ before the first
   conflict.  In a temporary worktree of master, check out the test files that the release adds or
   changes, as they are in the imported release, and run them.  Do not commit anything; remove the
   worktree afterwards.  A test that fails shows a problem to fix or an intended difference.  A test
   that passes does not decide anything: the commit is still compared with our code.  Some tests
   cannot run before the import, for example those of a new checker.

1. Cherry-pick all non-merge commits, one at a time, in the order of the rows of the record.  Define
   these functions; `import_next` cherry-picks the commit of the first `todo` row, and fails with
   `bad revision ''` when there is none left:

   ```bash
   import_git() {
     git -c merge.conflictStyle=diff3 -c rerere.enabled=true -c core.hooksPath=/dev/null "$@"
   }
   import_next() {
     import_git cherry-pick -Xignore-space-change \
       "$(awk -F '\t' '$2 == "todo" { print $1; exit }' ../typetools-X.Y.Z.tsv)"
   }
   ```

   The options show what the commit changed next to both versions, reuse a conflict resolution if you
   have to start over, and turn off the pre-commit hook, which fails because `-Xignore-space-change`
   leaves lines with our old indentation.  The step that restores the formatting fixes those.

   For each commit:

   1. Run `import_next`.
   1. If it stops with a conflict, resolve it and `git add` the files.  If nothing is left of the
      commit, also if `import_next` stops because the cherry-pick is empty, run
      `import_git cherry-pick --skip` and go to the last step.
   1. If the commit changes Java files, run `./gradlew compileJava compileTestJava`.  Fix what fails,
      and `git add` the fixes.
   1. Finish the commit: `import_git cherry-pick --continue` after a conflict, or
      `import_git commit --amend --no-edit` if `import_next` made the commit and you fixed something.
   1. Fill in the row of the commit.  Only then does `import_next` go on to the next commit.

   To resume after an interruption, run `git status`.  If a cherry-pick is in progress, continue with
   its conflict or its compilation.  Otherwise, compare the last commit with that of the first `todo`
   row.  The subject alone is not enough, because two commits can have the same one:

   ```bash
   git show -s --format='%an|%ad|%s' HEAD COMMIT_OF_THE_ROW
   ```

   If both lines are the same, the commit is already here: compile it and fill in its row.  If not, run
   `import_next`.

   Resolve conflicts toward typetools' text, but keep eisop's identity: eisop URLs and
   organizations, `io.github.eisop` coordinates, and our release scripts.  In code that we changed
   a lot, above all type inference, do not resolve line by line: understand what the commit does,
   and make that change in our code, as described in
   [Comparing the two versions of a change](#comparing-the-two-versions-of-a-change).  See
   [Resolving conflicts](#resolving-conflicts) for what goes wrong.

   A commit that makes one mechanical change in many files, such as a conversion to switch
   expressions or a renaming, is easier to repeat than to merge: apply the same transformation to our
   tree in that commit, also to files that typetools does not have, and then compare the result with
   typetools' diff for the changes that are not mechanical.

1. Review the [merge commits in the range](#merge-commits-in-the-range).

1. Check that no non-merge commit was dropped by mistake.  Compare authors and subjects, because two
   commits can have the same subject:

   ```bash
   git log --no-merges --format='%an|%s' fromID..toID | LC_ALL=C sort > upstream.txt
   git log --no-merges --format='%an|%s' master..HEAD | LC_ALL=C sort > ours.txt
   LC_ALL=C comm -23 upstream.txt ours.txt
   ```

   Every commit printed must have a row that says why nothing of it is here: `nothing`, `ours`,
   `skipped`, or `open`.  Also search the tree for conflict markers, and handle the findings of
   `--range`, `--api-diff`, and `--hunks`; see
   [Naming divergences from typetools](#naming-divergences-from-typetools) and
   [Comparing the hunks of an import](#comparing-the-hunks-of-an-import).

1. If you changed the formatting, restore it:
   - Change `eisopFormatting` in `build.gradle` back.
   - Change the version of google-java-format back to the one on `master`, unless the imported
     release has a newer one, which we keep.
   - Run `./gradlew spotlessApply` and commit the results by themselves, as
     `Change back to AOSP formatting`.
   - Check that no temporary change is left: every difference that the following command shows must
     come from the import.

     ```bash
     git diff master -- build.gradle buildSrc/src/main/groovy/cf-spotless.gradle gradle/libs.versions.toml
     ```

1. Check that the record is complete:

   ```bash
   checker/bin-devel/typetools-import-check.py --check-record ../typetools-X.Y.Z.tsv
   ```

1. Open a pull request (against eisop) merging `typetools-3.18.0-merge` into `typetools-3.18.0-fixes`.
   The description lists the `adapted`, `ours`, `skipped`, and `open` rows of the record, with their
   reasons, the comments about merge commits, and, as the only trailers, one `Co-authored-by:` line for
   each typetools author, computed from `git log` rather than typed from memory.  Once this looks OK,
   squash and merge titled `typetools/checker-framework x.y.z release`, making sure to keep all authors.
   The body of the squashed commit contains only the `Co-authored-by:` lines, not the rest of the
   description.

1. Go through all changes in more detail and clean up any problems.
   This two-step process gives us one commit with the external changes and separate commits with
   eisop-specific changes and enhancements.  Typical clean-up:
   - Files that typetools deleted but our checks still use (for example `.ruff.toml`).
   - Names that typetools changed that we prefer to keep, so that our fork stays closer to its history.
   - References to typetools repositories that must point to eisop repositories (for example
     `eisop/jdk` in `docs/manual`).
   - CHANGELOG sections: take typetools' text if the words are identical apart from formatting, and
     keep sections with eisop edits.
   - Anything that makes `make style-check` or `./gradlew spotlessCheck` fail, and what
     `checker/bin-devel/test-misc.sh` reports for missing or wrong Javadoc.  CI reports that only for
     changed lines; `./gradlew requireJavadoc javadocDoclintAll` by themselves also fail on `master`.
   - What `./gradlew checkNullness checkInterning` reports about our own code, such as a warning
     suppression that is no longer needed.  The tests do not find that.

1. Finish the record of the import:
   - Do the work of every `open` row, each in a commit of its own, and change the row to its final
     status and reason.
   - Look at every `skipped` row again.  Either the reason still holds, and the row says why we never
     want the commit, or import the commit now and change the row.

1. [Compare the performance](#comparing-the-performance) with `master` and with typetools.  Do this
   after the previous step, which can change the performance, too.

1. Check the record.  This must pass before the pull request is merged:

   ```bash
   checker/bin-devel/typetools-import-check.py --check-record ../typetools-X.Y.Z.tsv --final
   ```

1. Open a pull request (against eisop) merging `typetools-3.18.0-fixes` into `master` and
   merge **without** squashing, with a merge commit titled
   `typetools/checker-framework x.y.z release (#NNNN)` and an empty body.  The description lists the
   rows of the record that changed since the first pull request, with their final status and reason.

### Resolving conflicts

- **Read the whole method, not only the conflict.**  Around a conflict, git merges what it can.  It
  silently removes a closing brace, an `else`, an early `return`, or an import that only our code
  needs.  A file without conflict markers can be broken.
- **Compile every commit that changes Java files**, with `./gradlew compileJava compileTestJava`,
  before you cherry-pick the next one, also if there was no conflict.  Plain `javac` is not enough: our
  build uses `-Werror` and stricter Error Prone checks than typetools.  Typetools' commits do not all
  compile by themselves.  If typetools' own code fails, look whether a later commit of the range fixes
  it: `git log --oneline COMMIT..toID -- FILE`.  If so, make only the part of that fix that this commit
  needs.  The later commit is still cherry-picked in its turn.
- **Newly deprecated or removed methods:** `git grep` our tree for each one.  A use of a method that is
  deprecated `forRemoval` fails our build, and typetools changed only its own uses.  No script lists
  ours.  Change them in the same commit.  If code that only we have is in a class that typetools
  deprecates, move it first.
- **A file in which the conflicts do not line up**, so that one side repeats what is outside of the
  conflict: start from ours, `git show :2:FILE > FILE`, and make the changes of the commit by hand.  Do
  not use `git checkout --conflict` or `git checkout --merge`: they merge again without
  `-Xignore-space-change`, and the whole file conflicts.
- **`docs/CHANGELOG.md`:** keep ours in every commit.  At the end, insert typetools' finished section
  from the release tag, and mark the rows of these commits `applied`.
- **Release scripts, `release.gradle`, and version numbers in the documentation:** keep ours.  Read the
  commit first: a problem that it fixes in the release process can exist here, too.
- **Files that one side deleted:** git leaves the version of the other side in the tree.  Remove a file
  that we do not want (`git rm`), for example `.claude/settings.json`.
- **A new dependency that replaces code we have:** compare the library with our version first, also the
  performance.  For example, 4.0.0 replaces the `javacparse` package by `org.plumelib:javac-parse`, but
  ours reuses the parser.  If the comparison needs more time, keep ours and mark the row `open`.
- **The build files:** ours differ so much that a commit such as "Remove support for Java 8 from scripts
  and build scripts" has to be done again by hand.  Search for everything that it makes obsolete here,
  such as `isJava8` and `javacJar`.

### Merge commits in the range

Cherry-picking the non-merge commits one after the other brings in everything except what a merge
commit itself changes, usually to resolve a conflict.  For each merge commit, look for such changes:

```bash
git show --remerge-diff <merge commit>
```

- If there is no diff, the merge changes nothing itself and there is nothing to do.
- If there is a diff, compare the result of the merge with our code.  The commits of both sides are
  cherry-picked one after the other, so the same conflict usually came up there and is already
  resolved.  Make by hand what is still missing, in a commit of its own.
- In both cases, add a comment to the record, below its header:
  `# merge <commit>: <"no changes", or what it changes itself and how that was imported>`.  A merge
  commit has no row, and `--check-record` does not check these comments.

Do not cherry-pick a merge commit with `-m 1`: that applies the commits of the merged branch again.

### Comparing the two versions of a change

Both forks fix many of the same problems, often differently.  For a typetools commit whose code we
have changed or whose problem we have fixed ourselves:

1. Find our version: search for the method, the message key, the test, and the issue, also with
   `git log -S` and `git log --grep`.
1. Read both versions and find inputs that they treat differently.  Run them.
1. Decide which is better: correct according to the JLS, sound, simple, and fast.  That a change is
   already here, or that typetools' tests pass, does not make our version better.
1. Keep the better version or combine them, and remove what it replaces.
1. If typetools' tests expect other errors than we report, find out which is right.  Do not just
   edit the expected errors.  An intended difference gets a comment in the test and a reason in the
   record.
1. Write the decision and the reason into the record.

### Which pull request a change belongs in

- **First:** what a commit needs to compile and to pass its tests here, including the choice between
  the two versions, if that is a small change.  If we keep our version and it passes typetools' test,
  the test is imported here, too.
- **Second:** an improvement to our code that the import does not need, and a typetools change that
  needs a substantial adaptation.  In that case, leave out that change and the tests that fail without
  it, import the rest of the commit, and mark the row `open`, with a reason that names what was left
  out.  The change and its tests then come together in the second pull request.

Do not import a test that fails, change its expected errors just to make it pass, or drop it silently.

### The record of an import

The record is a file that keeps track of the work during an import, across both pull requests.  It is
not committed.  What a reader may want to know later is in the descriptions of the two pull requests,
and a lasting difference in names or files is in the
[table of divergences](#naming-divergences-from-typetools).

The record has a row for every non-merge commit.  Its columns, separated by tabs, are the typetools
commit, the status, the reason, and the subject of the commit.  The statuses are:

- `todo`: not decided yet.
- `applied`: imported as it is, except for names and formatting.
- `adapted`: its change was made differently here, or our version was combined with it.
- `ours`: compared with our version, which is better and unchanged.
- `repeated`: a mechanical change that was applied to our tree again.
- `nothing`: it changes nothing here, for example because we have the same text or a newer version.
- `skipped`: deliberately not imported, for good.  Work that is only postponed is `open`.
- `open`: work is left for the second pull request: a part of the commit that was not imported yet, or
  an improvement to our code.

A commit of which we take only a part is `adapted`, with a reason that names the files that stay as
they are, or `open` if a part is still to be done.

Every status except `todo`, `applied`, and `repeated` needs a reason.  `--check-record` fails for a
non-merge commit without a row, a `todo` row, a missing reason, and a subject that is not that of the
commit, and lists the `open` rows.  `--check-record FILE --final`, for the second pull request, also
fails for an `open` row.  It cannot tell whether a status or a reason is right.

### Comparing the performance

On the libraries that we measured, the Nullness Checker of this fork is much faster than that of
typetools; see [`performance-notes.md`](performance-notes.md#comparison-with-typetools).  An import
can undo that without failing a test, for example by bringing back a copy that we removed or by
replacing a method that we optimized.  On the `-fixes` branch, when no `open` row is left:

1. Build `master` and the branch in two worktrees with `./gradlew assembleForJavac`, and unzip the
   imported and the previous typetools release.
1. Download the sources and dependencies of the libraries:

   ```bash
   .claude/skills/cf-performance/fetch-libraries.sh LIBRARIES
   ```

1. For each library, run the Nullness Checker of all four versions, with nothing else running on the
   machine:

   ```bash
   .claude/skills/cf-performance/compare-versions.sh \
     -c "$(echo LIBRARIES/guava/deps/*.jar | tr ' ' :)" LIBRARIES/guava/src \
     MASTER_WORKTREE FIXES_WORKTREE PREVIOUS_TYPETOOLS IMPORTED_TYPETOOLS
   ```

1. First look at whether the numbers can be compared.  If the script reports a failed run or
   inconsistent runs, it exits with 1: find out why, and measure again.  If a typetools release
   crashes on a library, leave it out for that library, and say so in the results.  Also measure
   again, with more rounds, if a spread is more than about 10% of its median.  If `master` and the branch
   report different numbers of diagnostics, find out which commits cause that; checking more, or
   crashing less, can take longer for a good reason.

1. Compare the branch with `master`:
   - **Allocation** hardly varies between runs of the same version.  Look into an increase of more
     than 2% that is also larger than both spreads.  The 2% are a rule of thumb for what is worth the
     time, not a limit up to which an increase is fine: note a smaller one that repeats.
   - **Wall clock** varies more.  The spread is the slowest minus the fastest run of a version.  If
     the medians differ by less than the larger spread, the measurement does not show a difference.
     A larger difference is a reason to measure again, not yet a result.
   - Confirm an apparent regression before you look for its cause: run the script again for only
     `master` and the branch, with more rounds (`-n 7 -a 3`).  It is confirmed if the second
     measurement shows it, too.

1. For a confirmed regression, find the commit that causes it, and fix it in this pull request.  If
   the cost is the price of a correct result, keep it, and say so in the reason of the commit's row
   and in the pull request.
1. If the imported typetools release is faster than the previous one, look for the change that did
   it, and whether it helps here, too.
1. Add the results to `performance-notes.md`.

### Naming divergences from typetools

Where this fork names or defines something differently from typetools, the table below records it, so
that a cherry-picked line that uses typetools' name is recognized as needing adaptation.  The source
is `docs/developer/typetools-divergences.tsv`; regenerate the table with
`checker/bin-devel/typetools-import-check.py --markdown`.  While importing, run
`checker/bin-devel/typetools-import-check.py --range FROM..TO` to list the added lines that use a
name from the table, and `--api-diff TAG` to find typetools-only method names nobody has written down.
Rows of kind `file` record a typetools file whose code is in other files here, for example because
this fork split a class, so that a hunk for that file is applied to the right files; `--hunks`
(below) uses them.

<!-- BEGIN typetools-divergences (generated by typetools-import-check.py) -->

| Kind | Scope | Typetools | EISOP | Since | Why |
| --- | --- | --- | --- | --- | --- |
| collision | AnnotatedTypeMirror | `getAnnotation(` | `getEffectiveAnnotation(` | 3.55.0 | typetools 3.55.0 (#7594) renamed getEffectiveAnnotation*, hasEffectiveAnnotation*, getEffectiveAnnotations to getAnnotation*, hasAnnotation*, getAnnotations. Here getAnnotation*, hasAnnotation*, and getAnnotations() keep meaning the annotations on that type itself, as in javac. |
| collision | AnnotatedTypeMirror | `getAnnotations()` | `getEffectiveAnnotations()` | 3.55.0 | See getAnnotation(: the plain name means the annotations on the type itself, as in javac. |
| collision | AnnotatedTypeMirror | `hasAnnotation(` | `hasEffectiveAnnotation(` | 3.55.0 | See getAnnotation(. |
| rename | AnnotatedTypeMirror | `getPrimaryAnnotation(` | `getAnnotation(` | 3.36.0 | Typetools named the annotations on the type itself getPrimaryAnnotation*; this fork undid that renaming in October 2023 to stay close to javac. |
| rename | AnnotatedTypeMirror | `getPrimaryAnnotations(` | `getAnnotations(` | 3.36.0 | See getPrimaryAnnotation(. |
| rename | AnnotatedTypeMirror | `hasPrimaryAnnotation(` | `hasAnnotation(` | 3.36.0 | See getPrimaryAnnotation(. |
| rename | AnnotatedTypeMirror | `getPrimaryAnnotationInHierarchy(` | `getAnnotationInHierarchy(` | 3.36.0 | See getPrimaryAnnotation(. |
| api | AnnotatedTypeFactory | `canonicalAnnotation(` | `canonicalAnnotation(` | 3.54.0 | Both return their argument when it is not an alias (this fork adopted typetools 3.54.0 semantics and removed its own canonicalAnnotationOrWritten, which was never released). |
| api | TestDiagnostic | `error key in [brackets]` | `error key in (parentheses) or [brackets]` | 3.54.0 | Typetools 3.54.0 writes expected error keys as [key]; the test harness here accepts both forms, so the brackets need not be converted; for the keys themselves see [assignment]. Typetools' rework of TestDiagnostic (message to key, -Aonelinemsg instead of -Anomsgtext) is not imported. |
| api | messages.properties | `[assignment]` | `(assignment.type.incompatible)` | 3.39.0 | Typetools shortened many message keys; this fork keeps the longer ones, which users' @SuppressWarnings and -AsuppressWarnings mention. In a test from typetools, replace each short key, such as [argument], [return], [method.invocation], and [override.param], by the key in our messages.properties. |
| api | build.gradle | `CloneOrUpdateRelatedTask` | `CloneOrUpdateRelatedTask` | 3.54.0 | Adopted, with eisop as the default organization and the root directory as a task property for the configuration cache. |
| rename | AnnotatedTypeMirror | `*Primary*` | `the same name without "Primary"` | 3.36.0 | The whole family of typetools methods with Primary in the name; see getPrimaryAnnotation(. |
| api | javacutil, dataflow, framework | `@Deprecated(since = "date")` | `@Deprecated // date` | 3.55.0 | The modules are compiled for Java 8, where the since element does not exist; typetools' #7572 converted the comments to it. Write the date as a comment. From the import of 4.0.0 on, this holds only for checker-qual and checker-util, which stay on Java 8. |
| rename | SystemUtil | `dotSplitter, commaSplitter, colonSplitter, pathSeparatorSplitter` | `DOT_SPLITTER, COMMA_SPLITTER, COLON_SPLITTER, PATH_SEPARATOR_SPLITTER` | 3.39.0-eisop1 | This fork names constants in upper case. |
| rename | javacutil | `org.plumelib.util.IPair, org.plumelib.util.DeepCopyable` | `org.checkerframework.javacutil.Pair, org.checkerframework.javacutil.DeepCopyable` | 3.55.1-eisop1 | Our jars relocate org.plumelib, so our public API must not mention its types; checkPublicApiNoRelocatedTypes fails otherwise. |
| api | Node | `setIsLoopCondition(boolean), getIsLoopCondition()` | `same` | 3.55.0 | Adopted with typetools' Value Checker widening. The flag costs no memory (it fits in the padding of the object header) and nothing at run time; computing it from tree paths in ValueTransfer would cost more. |
| api | ValueTransfer | `try/catch (Exception) around values for -Acfgviz=...,verbose` | `-` | 3.55.0 | Not adopted: typetools' workarounds catch every exception; the crash does not occur here (112 Value and 70 Index test files run with verbose cfgviz). |
| api | docs | `docs/.htaccess` | `(removed)` | 3.55.1 | Apache redirects for checkerframework.org on the CSE web server; eisop.github.io is on GitHub Pages and ignores .htaccess. |
| api | checker/tests/nullness-extra | `issue502 on all JDKs` | `issue502 on JDK 17 and later` | 3.55.1 | Its expected javap output holds a constant-pool index that differs between JDK 8, 11, and 17+. |
| file | Initialization Checker | `checker/src/main/java/org/checkerframework/checker/initialization/InitializationAnnotatedTypeFactory.java` | `InitializationParentAnnotatedTypeFactory.java, InitializationAnnotatedTypeFactory.java, InitializationFieldAccessTreeAnnotator.java` | 3.39.0-eisop1 | This fork split the class when it separated the Initialization Checker from the Nullness Checker. The abstract superclass InitializationParentAnnotatedTypeFactory, shared with the field-access subchecker, holds the type and tree annotators, the qualifier hierarchy, and the type-frame helpers; the subclass InitializationAnnotatedTypeFactory holds the parts that use the flow analysis; InitializationFieldAccessTreeAnnotator types field accesses. Typetools' field-invariant methods have no counterpart. The import of typetools 3.51.1 dropped the source hunk of fc3a55d3521b because of this split. |
| file | Nullness Checker | `checker/src/main/java/org/checkerframework/checker/nullness/NullnessAnalysis.java` | `NullnessNoInitAnalysis.java` | 3.39.0-eisop1 | Renamed when the Initialization Checker became a separate checker: the Nullness Checker runs NullnessNoInitSubchecker, which checks nullness without initialization. |
| file | Nullness Checker | `checker/src/main/java/org/checkerframework/checker/nullness/NullnessAnnotatedTypeFactory.java` | `NullnessNoInitAnnotatedTypeFactory.java` | 3.39.0-eisop1 | See NullnessAnalysis.java. |
| file | Nullness Checker | `checker/src/main/java/org/checkerframework/checker/nullness/NullnessStore.java` | `NullnessNoInitStore.java` | 3.39.0-eisop1 | See NullnessAnalysis.java. |
| file | Nullness Checker | `checker/src/main/java/org/checkerframework/checker/nullness/NullnessTransfer.java` | `NullnessNoInitTransfer.java` | 3.39.0-eisop1 | See NullnessAnalysis.java. |
| file | Nullness Checker | `checker/src/main/java/org/checkerframework/checker/nullness/NullnessValue.java` | `-` | 3.55.1-eisop1 | Removed here; the Nullness Checker uses CFValue. Whether the current invocation instantiates @PolyNull as @Nullable is tracked by NullnessNoInitStore and applied to each value by NullnessNoInitTransfer; the @NonNull flag has no counterpart. |
| file | Nullness Checker | `checker/src/main/java/org/checkerframework/checker/nullness/NullnessVisitor.java` | `NullnessNoInitVisitor.java` | 3.39.0-eisop1 | See NullnessAnalysis.java. |
| file | Nullness Checker | `checker/src/main/java/org/checkerframework/checker/nullness/NullnessAnnotatedTypeFormatter.java` | `-` | 3.49.5-eisop1 | Removed here when the type of the null literal became NullType; this fork prints null literals with their annotations. |
| file | Report Checker | `framework/src/main/java/org/checkerframework/common/util/count/report/` | `framework/src/main/java/org/checkerframework/common/util/report/` | 3.42.0-eisop1 | Typetools moved the Report Checker to common.util.count.report; this fork keeps it in common.util.report. |
| file | Report Checker | `checker-qual/src/main/java/org/checkerframework/common/util/count/report/qual/` | `checker-qual/src/main/java/org/checkerframework/common/util/report/qual/` | 3.42.0-eisop1 | See the Report Checker row above. |
| file | TypeInformationPresenter | `framework/src/main/java/org/checkerframework/framework/util/TypeInformationPresenter.java` | `framework/src/main/java/org/checkerframework/framework/util/visualize/` | 3.42.0-eisop3 | This fork made the class reusable: an interface TypeInformationPresenter, the implementation in AbstractTypeInformationPresenter, and the message kind and range as TypeOccurrenceKind and TypeOccurrenceRange. |
| file | AnnotationFormatter | `javacutil/src/main/java/org/checkerframework/javacutil/AnnotationFormatter.java` | `framework/src/main/java/org/checkerframework/framework/util/AnnotationFormatter.java` | 3.21.2-eisop1 | This fork moved the annotation formatters from javacutil to framework/util; typetools keeps them in javacutil. |
| file | AnnotationFormatter | `javacutil/src/main/java/org/checkerframework/javacutil/DefaultAnnotationFormatter.java` | `framework/src/main/java/org/checkerframework/framework/util/DefaultAnnotationFormatter.java` | 3.21.2-eisop1 | See AnnotationFormatter.java. |

<!-- END typetools-divergences -->

#### Comparing the hunks of an import

`--range` sees only names on added lines, so it misses a typetools hunk that an import drops
silently.  That happens when the code of the hunk's file is elsewhere here: git applies the hunk to
a file of the same path, or to none, and the import shows no conflict.  Typetools commit
fc3a55d3521b of 3.51.1 deleted a `shouldCache = false; ... shouldCache = oldShouldCache;` toggle in
`InitializationAnnotatedTypeFactory`; here that code is in `InitializationParentAnnotatedTypeFactory`,
which this fork split off, so the import of 3.51.1 brought the test change of that commit and not
the source change.

Before opening a typetools import, run on the import branch, with the previous and the imported
release,

```sh
checker/bin-devel/typetools-import-check.py --hunks checker-framework-3.51.0..checker-framework-3.51.1
```

For each non-merge commit of the range and each Java, stub, or `messages.properties` file it
touches, the script finds the files here that hold the file's code (by a `file` row of the table,
by the same path, or by the same file name) and lists, with the typetools commit:

- a file with no counterpart here and no `file` row;
- a hunk none of whose context or removed lines occur here, so its code may have moved;
- a removed line that typetools no longer has at the end of the range and that is still here;
- an added line that typetools still has at the end of the range and that is not here.

For fc3a55d3521b it reports the three toggle lines as removed in typetools and still in
`InitializationParentAnnotatedTypeFactory.java`; without the `file` row, it reports the hunk as not
found in `InitializationAnnotatedTypeFactory.java`.

Lines are compared after collapsing whitespace (so a line wrapped differently still matches),
mapping the method names of the `collision` and `rename` rows, and writing `[key]` and
`@Deprecated(since = ...)` as this fork does.  Blank lines, braces, imports, comments, and very
short lines are ignored.  Build files, CI configuration, scripts, and documentation are not
compared: they differ on purpose in too many places, and the import procedure above reviews them.

The findings are prompts for review, not errors; the script exits with 0 unless the arguments are
invalid.  Handle each finding, or give the reason for not doing so in the record of the import or in
a new row of the table.

What it cannot detect: a hunk whose lines this fork has rewritten, so that neither the old nor the
new lines occur here; a semantic change that needs code elsewhere to be adapted; a method renamed
inside code that moved to another file (add a `file` row once the move is known); and changes to
the files it does not compare.  It compares with the working tree, so run it on the import branch:
run on a later `master`, it also reports what later commits changed.

### Companion repositories

Some changes need a matching change in another repository.  CI clones the companion repository
with the same branch name as the pull request, falling back to `master`: `eisop/jdk`
(`typetools/jdk` changes), `eisop-codespecs/daikon`, and the `eisop-plume-lib` repositories.
Create the branches under the same name, merge in the order Daikon, then Checker Framework, then JDK,
and expect a failure in a companion job to be real.

Link the companion pull request at the top of the description: the job of the Checker Framework pull
request passes only because the branch of the same name exists.  Merge the pull requests right after
one another, once all of them are ready; otherwise `master` fails until the second one is merged.

`eisop/jdk` `master` stays on JDK 17.  Do not merge `typetools/jdk` `master` into it, because that is
JDK 21; merge it into the `jdk-21` branch instead.

### CI

- With `fail-fast`, one failing job cancels most of the others; look for the single job that
  failed.
- A Maven Central HTTP 429 is a flake; re-run the job.
- Do not force-push, and do not rewrite pushed commits, without an explicit OK.

## Changelog

Each entry goes under the next release section of
[`docs/CHANGELOG.md`](../CHANGELOG.md), in the same PR as the change it
describes. A PR that closes an issue adds its number to that section's
`### Closed issues` list, rather than leaving it for a later backfill.

In a section with many entries, group them by topic under `####` headings, and
add a new entry under the heading that fits rather than at the end. Say what
changes for a user in one to three sentences, with at most one example; details
belong in the pull request. If an entry supersedes one of the same release,
change that one instead of adding another. An entry that can cause new errors
goes under "Newly reported". `release_build.py` sets the date of the section.

While a release is unreleased, that list is written **one issue per line**:

````text
eisop#2089
eisop#2095
typetools#399
typetools#3203
````

Adding a number then touches only the line it adds, so two PRs in flight merge
cleanly unless they happen to insert at the very same point. Written as a
filled paragraph, adding one number reflows the whole paragraph and *every*
concurrent pair conflicts -- which, in one busy week, meant resolving the same
conflict by hand seven times.

`release_build.py` reflows the list of the version it releases into filled
lines, separated by commas and ending with a period, in the release commit.

Entries stay in ascending numeric order, `eisop#NNNN` before `typetools#NNNN`.
Refer to another project's issue in prose as plain text -- "typetools issue
2816" -- never as a link or as `typetools/checker-framework#2816`, both of
which make GitHub post a cross-reference into that project's tracker.

## Release process

See [`maven-central-publishing.md`](maven-central-publishing.md) for how
publishing is wired, how `release_push.py` publishes a release on Maven Central,
and how nightly snapshots are published.

See [`release/README-release-process.html`](release/README-release-process.html) for the
release process.

Without using the release scripts, you can make a Maven Central release using:

````bash
./gradlew publish -Prelease=true --no-parallel --console=plain
````

The build signs releases and refuses to publish unsigned ones.  Any maintainer
may sign with their own key: put `signing.gnupg.keyName=<your key id or email>`
in `~/.gradle/gradle.properties`, next to your `SONATYPE_NEXUS_USERNAME` and
`SONATYPE_NEXUS_PASSWORD` Portal tokens.  The publish fails with an explicit
message if that property is unset.  See
[`maven-central-publishing.md`](maven-central-publishing.md#signing-any-maintainer-can-sign-a-release)
for what a new releaser has to set up.

That uploads to a staging repository. The release is **not** live until the
upload is moved to the Central Portal, with the request in
[`maven-central-publishing.md`](maven-central-publishing.md), and published
there: open <https://central.sonatype.com/publishing/deployments>, wait until the
deployment is VALIDATED, and click Publish.  The release scripts do not use this
path: `release_build.py` checks the signed artifacts in the local Maven
repository, and `release_push.py` uploads exactly those, and asks before it
publishes.

The version is `releaseVersion` in `release.gradle`.  A build's version is
`releaseVersion` followed by `-SNAPSHOT`, unless Gradle is run with
`-Prelease=true` as above; so `./gradlew publish` without it publishes a
snapshot.

A release also updates the version in files other than `release.gradle` --
the front page, the quick-start page, and several places in the manual -- so
that what readers are told to depend on is the version just released.  That is
done by the Gradle task `updateVersionNumbers` in `release.gradle`, which lists
the files it rewrites and fails if one of them has moved.  The
`docs/examples/` versions are bumped by Renovate once the release is on Maven
Central.

If there are problems with the configuration cache, pass `--no-configuration-cache`.

You may need to run `gpg-agent` first and enter the GPG password when prompted.

Use `--warning-mode all` to see gradle deprecation warnings.
