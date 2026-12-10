# Releasing

Amazon Fire TV plugin for Maestro is a fork of [Maestro](https://github.com/mobile-dev-inc/maestro), maintained by
Amazon's UIAutomator team. This page describes how releases are named, branched and published.

## Versions and tags

- Each release is a git tag named after the Maestro release it is based on. `tv-2.4.0` is the first release on
  Maestro 2.4.0.
- Later releases on the same Maestro base add a fourth number: `tv-2.4.0.1`, `tv-2.4.0.2`, and so on. The first
  release on a new Maestro base is `tv-<Maestro version>`, for example `tv-2.10.0`. These tags don't follow
  Semantic Versioning.
- `maestro --version` prints the Maestro version. The bundled Fire TV commands have their own version, in the name
  of `maestro-firetv-plugins-<version>.jar`. The release notes give both.
- Release tags are annotated, and they are never moved or deleted. Maestro's own `v*` and `cli-*` tags are not
  published here.

## Branches

- `main` is the latest release line and the default branch.
- There is one branch per Maestro base: `maestro-2.4.0`, later `maestro-2.10.0`. Within a base, `main` only moves
  forward to the newest release. Moving to a new Maestro base joins `main` with a merge commit.
- Only the newest base gets fixes. Older base branches stay as they are, read-only.
- Published history is never rewritten: there are no force pushes, and pull requests are merged with a merge commit.

## How a release is made

Until the end of February 2027, development and testing happen in Amazon's internal repository. For each release:

1. The changes are code-reviewed and tested, including on Fire TV devices.
2. Amazon's release QA team, and then the product owner, approve the release candidate.
3. The approved commits are added to the base branch. When CI passes on them, `main` moves to the same commit and
   the release is tagged.
4. A GitHub Release is published with the notes from [CHANGELOG.md](CHANGELOG.md).

Releases come out monthly. A fix for a security issue or a severe bug can be released between monthly releases,
through the same steps. Report security issues as described in [SECURITY.md](SECURITY.md), not in public issues.

From the end of February 2027, development moves to this repository: pull requests run public CI, and releases are
approved here.
