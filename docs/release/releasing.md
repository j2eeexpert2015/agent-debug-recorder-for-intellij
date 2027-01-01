# Releasing (REC-101)

A release is made by hand from `main`. GitHub builds and tests it, then publishes it on the Releases page, marked
**Latest**, with two files:

- `agent-debug-recorder-for-intellij-<version>.zip`: the plugin, for Install Plugin from Disk
- `updatePlugins.xml`: tells IntelliJ which version is the newest and where its zip is

Everyone who added `https://github.com/j2eeexpert2015/agent-debug-recorder-for-intellij/releases/latest/download/updatePlugins.xml`
as a plugin repository (README, Installation) is then offered the release as an update. `releases/latest` always
points at the newest release marked Latest; pre-releases never are, so they are never offered.

## Steps

1. On a work branch from an up-to-date `main`: check that the version in `gradle.properties` is the one to release
   (`0.4.1`, `0.5.0`, ...) and that `CHANGELOG.md` says under `[Unreleased]` what changed, for users. Then run
   ```
   gradlew patchChangelog
   ```
   It renames `[Unreleased]` to `[<version>] - <today>` and starts a new empty `[Unreleased]`. This section becomes the
   release's "What's New" in IntelliJ (Settings > Plugins, and the update offer). Commit, and merge the pull request
   into `main`.
2. GitHub: **Actions > Build > Run workflow**, branch **main**, tick **release**, click **Run workflow**.
3. Wait for the run to go green (about 10 minutes: all tests, then the zip). The release appears on the Releases page.

The run stops at once, before the tests, when:

- it is not on `main` ("A release is made from main only")
- the version is already released ("raise the version in gradle.properties first")

## Versions

| Build | Version | Where |
|---|---|---|
| Push to a work branch | `0.4.0-work.<run>` | the run's Artifacts only |
| Merge into `main` | `0.4.0-build.<run>` | pre-release on the Releases page |
| Release (by hand) | `0.4.0` | release marked Latest, with `updatePlugins.xml` |

After a release, raise the version in `gradle.properties` with the next change, so the next pre-releases build
towards the next version. Their "What's New" then shows `[Unreleased]`, because the new version has no section yet.

## How `updatePlugins.xml` is made

`.github/scripts/update_plugins_xml.py` reads the `plugin.xml` inside the built zip (id, version, since-build, name,
description, change notes) and writes the file in the format of
[Custom plugin repository](https://plugins.jetbrains.com/docs/intellij/custom-plugin-repository.html), with the
download link of the release's zip. It runs on every build and prints the file in the run's log, so a mistake shows
up on a work branch before a release.

## JetBrains Marketplace (REC-303)

Marketplace takes nothing from GitHub by itself. It has only the zips that Ayan uploads, so it can stay on one version
while GitHub moves on.

1. Make the release on GitHub first (above), and use it for a few days.
2. GitHub: **Actions > Build > Run workflow**, tick **verify**. The Plugin Verifier's report (Artifacts) must show no
   compatibility problems and no internal API.
3. Download the release's zip from the Releases page. Not *Source code (zip)*.
4. The first time: [plugins.jetbrains.com](https://plugins.jetbrains.com) > your name > **Upload plugin**. Later: the
   plugin's page > **Upload Update**.

Rules to keep in mind:

- A version number can be uploaded once. A correction needs a new number.
- JetBrains reviews every upload, usually within two business days.
- An update must keep working with the hooks and the skill of an earlier Set Up. If it does not, the changelog says so.
- Work that is not ready (another agent, for example) stays on its own branch: releases are made from `main`.

Signing by us is not set up. Marketplace signs the plugins it offers.
