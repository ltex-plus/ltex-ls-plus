#!/usr/bin/python3

# Copyright (C) 2019-2025
# Julian Valentin, Daniel Spitzer, LTeX+ Development Community
#
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at https://mozilla.org/MPL/2.0/.

"""Check the commits of a pull request for AI agents named as authors.

GitHub adds the author of a commit, and every address in a
`Co-authored-by:` trailer that belongs to a GitHub account, to the list
of contributors on the repository's front page. An AI agent is named in
an `Assisted-by:` trailer without an email address instead.

For each commit in BASE..HEAD, the script reports
- an `Assisted-by:` line that contains an email address,
- a `Co-authored-by:` line whose email address belongs to an AI agent,
- an author whose email address belongs to an AI agent.

It exits with status 1 if it reports anything.
"""

import argparse
import os
import re
import subprocess
import sys

# Email addresses that AI agents write into commits. Each pattern is matched
# against the address alone, case-insensitively.
AI_EMAIL_PATTERNS = [
  # Vendors' own domains, e.g. noreply@anthropic.com (Claude Code),
  # amp@ampcode.com (Amp), cursoragent@cursor.com (Cursor).
  r"@(.+\.)?anthropic\.com$",
  r"@(.+\.)?openai\.com$",
  r"@(.+\.)?cursor\.(com|sh)$",
  r"@(.+\.)?ampcode\.com$",
  r"@(.+\.)?aider\.chat$",
  r"@(.+\.)?codeium\.com$",
  r"@(.+\.)?windsurf\.com$",
  r"@(.+\.)?opencode\.ai$",
  r"@(.+\.)?devin\.ai$",
  r"@(.+\.)?cognition\.ai$",
  # GitHub accounts of agents, e.g. 12345+Copilot@users.noreply.github.com
  # and 12345+claude[bot]@users.noreply.github.com.
  r"^(\d+\+)?copilot@users\.noreply\.github\.com$",
  r"^(\d+\+)?[\w-]*(claude|copilot|cursor|codex|openai|gemini|jules|devin)"
    r"[\w-]*\[bot\]@users\.noreply\.github\.com$",
]

AI_EMAIL_REGEX = re.compile("|".join(f"(?:{p})" for p in AI_EMAIL_PATTERNS), re.IGNORECASE)
EMAIL_REGEX = re.compile(r"[^\s<>]+@[^\s<>]+")
TRAILER_REGEX = re.compile(r"^\s*(assisted-by|co-authored-by)\s*:(.*)$", re.IGNORECASE)



def isAiEmail(email: str) -> bool:
  return AI_EMAIL_REGEX.search(email.strip()) is not None



def git(*args: str) -> str:
  return subprocess.run(["git", *args], check=True, capture_output=True, text=True).stdout



def checkCommit(commit: str) -> list[str]:
  problems = []
  authorEmail = git("show", "-s", "--format=%ae", commit).strip()
  if isAiEmail(authorEmail):
    problems.append(f"the author's email address <{authorEmail}> belongs to an AI agent")

  for line in git("show", "-s", "--format=%B", commit).splitlines():
    match = TRAILER_REGEX.match(line)
    if match is None: continue
    key = match.group(1).lower()
    emails = EMAIL_REGEX.findall(match.group(2))

    if (key == "assisted-by") and (len(emails) > 0):
      problems.append(f"'{line.strip()}' contains an email address")
    elif (key == "co-authored-by") and any(isAiEmail(email) for email in emails):
      problems.append(f"'{line.strip()}' names an AI agent as co-author")

  return problems



def main() -> None:
  parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
  parser.add_argument("base", help="Commit that the pull request is based on")
  parser.add_argument("head", help="Last commit of the pull request")
  args = parser.parse_args()

  commits = git("rev-list", "--reverse", f"{args.base}..{args.head}").split()
  inGitHubActions = (os.environ.get("GITHUB_ACTIONS") == "true")
  failed = False

  for commit in commits:
    subject = git("show", "-s", "--format=%h %s", commit).strip()

    for problem in checkCommit(commit):
      failed = True
      message = f"Commit {subject}: {problem}."
      print(f"::error::{message}" if inGitHubActions else message)

  if failed:
    print("Name an AI agent in an 'Assisted-by:' trailer without an email address, "
        "e.g. 'Assisted-by: Claude Opus 5.5'.")
    sys.exit(1)

  print(f"Checked {len(commits)} commit(s).")



if __name__ == "__main__":
  main()
