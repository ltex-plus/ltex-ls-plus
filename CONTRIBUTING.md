<!--
   - Copyright (C) 2019-2025
   - Julian Valentin, Daniel Spitzer, LTeX+ Development Community
   -
   - This Source Code Form is subject to the terms of the Mozilla Public
   - License, v. 2.0. If a copy of the MPL was not distributed with this
   - file, You can obtain one at https://mozilla.org/MPL/2.0/.
   -->

# Contributing

## Ways of Contribution

Thank you for considering contributing to LT<sub>E</sub>X+. There are many ways to do so:

- You can [report bugs](#how-to-report-bugs) to help make LT<sub>E</sub>X+ better.
- You can [request features](#how-to-request-features) to make LT<sub>E</sub>X+ more powerful.
- You can [contribute code](#how-to-contribute-code) to accelerate the pace of LT<sub>E</sub>X+'s development.
- You can [test pre-release versions](#how-to-test-pre-releases) to help find bugs before they affect thousands of users.
- You can [edit the documentation](#how-to-edit-the-documentation) to make LT<sub>E</sub>X+ easier to use.
- You can [translate the user interface](#how-to-translate-the-user-interface) into your mother tongue to make LT<sub>E</sub>X+ more accessible.

If you like LT<sub>E</sub>X+, but are not able to contribute in any of these ways, there are still some quick and simple alternatives to show your gratitude:

- You can star the [repository on GitHub](https://github.com/ltex-plus/ltex-ls-plus).
- You can write a positive review of vscode-ltex-plus on the [Visual Studio Marketplace](https://marketplace.visualstudio.com/items?itemName=ltex-plus.vscode-ltex-plus).

## How to Report Bugs

1. Make sure that your issue is really an LT<sub>E</sub>X+ bug.
2. Make sure that your issue can neither be found in the list of known issues below nor in the [list of all open and closed GitHub issues](https://github.com/ltex-plus/ltex-ls-plus/issues?q=is%3Aissue).
3. Create a minimal example document for which the bug occurs. To do so, take your original document, for which the bug occurs, and delete roughly half of it. If the bug does not occur anymore, undo the deletion and delete the other half instead. If the bug occurs, repeat by deleting half of the remaining half etc., until you arrive at a very small document, for which the bug still occurs. This is the minimal example document.
4. Create a minimal example configuration for which the bug occurs. To do so, proceed as for the minimal example document, except that you delete half of your settings.
5. Set the setting `"ltex.trace.server": "verbose"`.
6. [Open an issue on GitHub](https://github.com/ltex-plus/ltex-ls-plus/issues/new/choose), select the `Bug Report` template, and fill in as much info as you can. This will help us reproduce the issue.

**Important:** Please follow the issue template. Issues that don't follow the template or that don't contain the vital information requested in the template (especially minimal example document and settings) may be immediately closed as invalid.

### Known Issues and Limitations

- The LaTeX parser is not perfect. False positives are sometimes reported as errors. However, it is impossible to fully parse LaTeX's output without compiling the source. This follows from the [Turing-completeness of TeX](https://en.wikipedia.org/w/index.php?title=TeX&oldid=979062806#Typesetting_system) and the [halting problem](https://en.wikipedia.org/w/index.php?title=Halting_problem&oldid=979261081).
- Initial checking might take a while (up to two minutes), depending on the length of the document. [This is a limitation of LanguageTool.](https://ltex-plus.github.io/ltex-plus/faq.html#why-does-ltex-have-such-a-high-cpu-load)

## How to Request Features

1. Make sure that your feature is actually about LT<sub>E</sub>X+ (not about LanguageTool, for example).
2. Make sure that your feature is not in the [list of all open and closed GitHub issues](https://github.com/ltex-plus/ltex-ls-plus/issues?q=is%3Aissue).
3. [Open an issue on GitHub](https://github.com/ltex-plus/ltex-ls-plus/issues/new/choose) and select the `Feature Request` template.
4. Enter a summary of the feature in the title field and fill out the template in the description field. Fill in as much info as you can. Using actual real-world examples that explain why you and many other users would benefit from the feature increases the request's chances of being implemented.

**Important:** Please follow the issue template. Issues that don't follow the template or that don't contain vital information requested in the template may be immediately closed as invalid.

## How to Set Up the Project

[As explained in the FAQ](https://ltex-plus.github.io/ltex-plus/faq.html#whats-the-difference-between-vscode-ltex-ltex-ls-and-languagetool), LT<sub>E</sub>X+ consists of two components: [vscode-ltex-plus](https://github.com/ltex-plus/vscode-ltex-plus) and [ltex-ls-plus](https://github.com/ltex-plus/ltex-ls-plus). This guide is only about the ltex-ls-plus part. If you want to change vscode-ltex-plus as well, [be sure to read and follow the contribution guidelines of vscode-ltex-plus](https://ltex-plus.github.io/ltex-plus/vscode-ltex-plus/contributing.html).

1. Install Java 21 JDK, Python, Git, and Apache Maven.
2. Fork ltex-ls-plus on GitHub.
3. Clone the fork: `git clone https://github.com/<YOUR_USERNAME>/ltex-ls-plus.git`
4. Build the project: `cd ltex-ls-plus && mvn verify`

## How to Contribute Code

1. [Set up the project.](#how-to-set-up-the-project)
2. Implement your changes.
3. Commit them as described in [Commits](#commits).
4. Check if the project builds: `mvn verify`.
5. Open a pull request with the `develop` branch as the target branch, described as in [Pull request description](#pull-request-description).
6. If the GitHub Actions CI reports any errors, fix them.
7. Wait until a maintainer reviews your PR.

### One topic per pull request

A pull request makes one change: it fixes one bug or adds one feature. Changes that are only loosely related go into separate pull requests, even if you made them together. A maintainer can then review, discuss, merge or turn down each of them on its own.

When one change builds on another, open them as a [stack of pull requests](https://docs.github.com/en/pull-requests/get-started/about-stacked-prs): the first targets `develop`, and each of the others targets the branch of the one below it. Each pull request then shows only its own changes, and GitHub merges them from the bottom up. All branches of a stack must be in the same repository.

### Commits

When a pull request has several parts that belong together, commit each part separately: for example, a fix in one commit, and a change to an existing test that the fix needs in another. A reviewer can then read the parts one at a time, and a maintainer can take a single commit into another branch.

Write commit messages in the following form: first line in imperative, first letter upper case, no trailing period, maximum 50 characters. Second line is blank. Additional information (if any) is in the third and following lines. If the change is related to an issue, use `See #1234.` or `Fixes #1234.` as a separate final paragraph.

### Pull request description

The description is the first thing a maintainer reads, and it decides how fast your pull request can be reviewed. Write it following these principles:

- **Begin with a short summary.** Two or three sentences at the top say what the pull request changes for the user. A maintainer who comes back to the pull request later, who reviews several at once, as in a stack, or who looks at one that another maintainer reviewed can then tell what it is about without reading all of it.
- **Do not retell the code in English.** The diff already shows what the code does. The description explains the problem and the solution in prose that a reader understands without opening the diff.
- **Describe the problem as the user experiences it:** what they see in the editor, or what they cannot do, and how to reproduce it, for example with a short document and the settings that show it. Do not describe it in terms of classes, functions or variables.
- **Explain the cause in plain words.** Explain any concept the reader needs.
- **Describe the solution by what changes for the user,** then how your change achieves it, again in plain words.
- **Add references to the code where they help,** such as a class, a function or a setting, so that a reviewer can find the place. A reference goes next to the explanation and does not replace it.
- **Mark technical sections as such.** A section written mainly for a code review, by a person or an AI agent, such as a list of changed functions or details of the tests, says so in its heading, for example "Technical details (for code review)". A reader who wants to understand the change can then skip it.

Before you open the pull request, read the description yourself, also if an AI assistant or a similar tool drafted it. Every section that is not marked as technical must be understandable without reading code: it gives the context a reader needs, and you can follow and explain everything it states. You don't need to have reviewed every line of the code to meet this, but you need to understand what the description says. The maintainers will read it carefully.

### Use of AI tools

You may use AI tools to write code and to draft descriptions, as long as a person reviews the result and stands behind it. Pull requests and issues created by an AI tool without a person in the loop will be closed.

Do not name an AI tool as author or co-author of a commit with an email address, as in `Co-Authored-By: Claude <noreply@anthropic.com>`: GitHub would list the company among the contributors of the project. We encourage you to state the use of the tool with a trailer without an email address, as the last line of the commit message:

```
Assisted-by: Claude Opus 5.5
```

`git log` and GitHub's search find this line. A CI check fails a pull request whose commits name an AI tool by email as author or co-author.

## How to Test Pre-Releases

You can help find bugs before they affect thousands of LT<sub>E</sub>X+ users by testing pre-releases.

1. Check whether a pre-release is available on the [releases pages of ltex-ls-plus](https://github.com/ltex-plus/ltex-ls-plus/releases) (pre-releases, if there are any, are at the top of the page).
2. Download and extract the pre-release.
3. Check if all currently listed changes in the [changelog on the `develop` branch](https://github.com/ltex-plus/ltex-ls-plus/blob/develop/changelog.xml) work as announced.

The availability of pre-releases varies. Pre-releases are only available if a pre-release tag (a tag with the name of a version number with a dash in it, e.g., `8.0.0-alpha.3`) has been pushed to the repository. Pre-releases are only available for a limited time; they will be deleted once the regular release has been taken place.

Of course, pre-releases are not for productive work, they even may be harmful.

## How to Edit the Documentation

You can improve the [documentation](https://ltex-plus.github.io/ltex-plus):

1. Check whether the page you want to edit is listed in the table below.
   - If yes, then follow the corresponding link to the source.
   - If no, then click on “Edit me on GitHub” at the bottom of the page you want to edit.
2. Implement your changes.
3. [Use commit messages in the form described in Commits.](#commits)
4. Open a pull request with the `develop` branch as the target branch.
5. If the GitHub Actions CI reports any errors, fix them.
6. Wait until a maintainer reviews your PR.

| Page | Sources |
| ---- | ------- |
| [Settings](https://ltex-plus.github.io/ltex-plus/settings.html) | [`package.json`](https://github.com/ltex-plus/vscode-ltex-plus/blob/develop/package.json), [`package.nls.json`](https://github.com/ltex-plus/vscode-ltex-plus/blob/develop/package.nls.json) |
| [Code of Conduct](https://ltex-plus.github.io/ltex-plus/code-of-conduct.html) | [`CODE_OF_CONDUCT.md`](https://github.com/ltex-plus/vscode-ltex-plus/blob/develop/CODE_OF_CONDUCT.md) |
| [ltex-ls-plus → Changelog](https://ltex-plus.github.io/ltex-plus/ltex-ls-plus/changelog.html) | [`ltex-ls-plus/changelog.xml`](https://github.com/ltex-plus/ltex-ls-plus/blob/develop/changelog.xml) |
| [ltex-ls-plus → Contributing](https://ltex-plus.github.io/ltex-plus/ltex-ls-plus/contributing.html) | [`ltex-ls-plus/CONTRIBUTING.md`](https://github.com/ltex-plus/ltex-ls-plus/blob/develop/CONTRIBUTING.md) |

## How to Translate the User Interface

The user interface of LT<sub>E</sub>X+ is currently available in the following languages:

- English
- German

You're welcome to help extend this list. To do so, only fluent proficiency (CEFR C1-level) in the target language is required, no programming skills.

1. Duplicate [`src/main/resources/LtexLsMessagesBundle_de.properties`](https://github.com/ltex-plus/ltex-ls-plus/blob/develop/src/main/resources/LtexLsMessagesBundle_de.properties), replacing `de` with the [ISO 639-1 language code](https://en.wikipedia.org/wiki/List_of_ISO_639-1_codes) of your language.
2. For each of the entries in the duplicated file: Look up the English original of the entry in the corresponding English file, and replace the German translation with the translation into your language.
3. [Use commit messages in the form described in Commits.](#commits)
4. Open a pull request with the `develop` branch as the target branch.
5. If the GitHub Actions CI reports any errors, fix them.
6. Wait until a maintainer reviews your PR.

Of course, it's also possible to duplicate the English language files instead, but you only need to translate the strings that are shown in the user interface (the other ones are for logging, debugging, etc.). The German language files already provide the correct subset of strings.
