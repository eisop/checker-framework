---
name: cf-typetools-import
description: Use when importing a typetools Checker Framework release into EISOP, or when comparing a typetools commit with this fork's code. Triggers on "typetools import", "pull typetools 4.x", "cherry-pick from typetools", a typetools-X.Y.Z-merge or -fixes branch, or an import record. Codifies how to compare the two versions of a change, the record of every non-merge commit, and how to divide the work between scripts and agents.
---

# Importing a typetools release

[`docs/developer/README-eisop.md`](../../../docs/developer/README-eisop.md),
section "Updating from a different fork", has the policy and the steps. Read it
first. This skill adds how an assistant does the work.

## Compare, do not discard

**A test that passes on our master is not a reason to drop the typetools
change.** It says only that the symptom is gone here. Read both versions:

1. What does each fix, and which inputs does each handle that the other does
   not? Try those inputs on both versions.
2. Which is closer to the JLS, sounder, simpler, faster?
3. Take the better one, or combine them. If ours changes, delete what the
   typetools version replaces: there must not be two implementations of the
   same logic, nor the same check in two places.

"Ours is older", "ours is already there", and "the tests pass" are not reasons
to keep ours. Neither version is the oracle: if they report different errors,
decide from the JLS and the manual which is right.

Before writing code, look for a helper that exists here (`git grep`, `git log
-S`, `git log --grep`, this repository's issues), under our names: see the
divergence table.

Do not propose to merge the Initialization Checker back into the Nullness
Checker, as typetools has them, to make an import easier: the split is
intentional.

## Record every non-merge commit

A working file for each release, which is not committed, has a row for every
non-merge typetools commit; the README describes the columns, and what to do with
merge commits. Keep it where it survives the session, not in a temporary
directory. Fill in a row when the commit is decided, not from memory at the end.
The reason must let a reader check the decision: name the class or commit here
and the input that decides, such as
"`Resolution#withEqualQualifiers` also handles two equal bounds; theirs misses
`m(null, x)`", not "already fixed".

`skipped` means that we never want the commit. If anything is left to do, the row
is `open`. If parts are taken and parts deliberately stay ours, it is `adapted`,
and the reason names the files that stay ours.

## Divide the work

Use the cheapest means that is reliable.

- **Scripts**: list the commits, start and check the record, run tests, compare
  hunks. Do not have an agent enumerate what `git log` can.
- **Sonnet agents**: sort commits into areas, resolve routine conflicts, adapt
  names and formatting, import tests, and describe the differences between two
  versions of a change.
- **The main model**: type inference, dataflow, the type hierarchy, defaulting,
  anything that changes which errors are reported, and every decision to keep
  our version of a change.
- **A review by the strongest model**: once per release that changes which
  errors are reported, over the whole import. It looks for duplicated logic, two
  fixes that contradict each other, a fix that undoes a deliberate change here,
  and expected errors that no longer match the code.

Rules for the agents:

- To compare commits with our code, give an agent 10 to 20 small commits of one
  area, or one large commit, the README sections that matter for it, and this
  file. It returns rows for the record, with the reason, and a list of what it
  could not decide. "Not sure" is a good answer; a guess is not. Commits depend on
  each other, also across areas: have it say which ones, and which later commit
  fixes an earlier one.
- Take a large or a mechanical commit in two steps. First a read-only agent
  compares: a table with, for every file, whether to take theirs, keep ours, or
  combine them, and the places that only we have and that need the same change.
  Check the table. Then an agent resolves the conflicts with that table. In a
  trial, this worked for "Directly use Java 17 and below Javac APIs" of 4.0.0, with
  77 conflicts in 21 files; each step took under 10 minutes and about 250,000
  tokens. Resolve small commits yourself: that is quicker than writing the
  instructions.
- Commits are cherry-picked one at a time, in the order of the record, also if an
  agent compared several of them before. An agent that changes files gets only the
  current commit, and does not run `cherry-pick --continue`, `--skip`, or
  `import_next`. The main session builds, finishes the commit, and fills in its row
  before it starts the next one.
- Agents that change files work one at a time on the import branch. Agents that
  only read can run at the same time.
- Agents do not run Gradle. Run builds from the main session, one at a time. An
  agent that changes files compiles with plain `javac`; prepare a script with the
  class path for it. That finds missing braces and imports, but not what fails
  only with Error Prone, so run the real build on JDK 21 before the next commit.
  Compiling for JDK 17 can wait until the end.
- Tell an agent that resolves conflicts that git also breaks code outside of them;
  see "Resolving conflicts" in the README.
- Check a sample of each batch against the two sources, and every row that keeps
  our version. If the sample has a wrong row, check the whole batch.
- An agent never edits an expected error to make a test pass. It reports the
  difference.

## Before asking for a review

The README lists the steps for each pull request. Report the output of these
checks, not only that they were done.

First pull request:

1. `git log --merges --oneline FROM..TO`: every merge commit was reviewed.
2. `--range FROM..TO`, `--api-diff TAG`, and `--hunks FROM..TO`, on the import
   branch. A finding is a prompt, not an error; open the files before judging it.
   Add a `file` row to `docs/developer/typetools-divergences.tsv` for a file that
   is named or split differently.
3. The formatting is restored, and no temporary build change is left.
4. `--check-record FILE` passes, the record is not committed, and the description
   lists its `adapted`, `ours`, `skipped`, and `open` rows with their reasons.
5. The code compiles for JDK 17, and `checker-qual.jar` and `checker-util.jar`
   still contain Java 8 class files.
6. No commit has only its test half or only its source half imported, unless its
   row says why.

Second pull request:

1. Every `open` row is done, and every `skipped` row was looked at again.
2. After that, the performance was compared with `master` and with the previous
   and the imported typetools release. All runs were valid and consistent, and
   every regression that a second measurement confirmed is fixed or explained.
3. `--check-record FILE --final` passes, and the description lists the rows that
   changed since the first pull request.
4. This pull request is merged without squashing, so every commit stays in the
   history. If a pushed commit turns out to be wrong, ask for a force push and
   fix it there, instead of adding a commit that undoes it.
