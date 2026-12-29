# Wizard

Running `jmix` without a command opens the command menu, in this order:

1. `new` — create a new project.
2. `trial` — download the Enterprise+BPM trial project.
3. `agent-toolkit` — add or update the AI Agent Toolkit in an existing project.
4. `login` — sign in, or `logout` — sign out when a local session is saved.
5. `update` — update the CLI.

Descriptions come from the commands' help text, short enough that every row,
numbered ones included, fits an 80-column terminal. The menu checks only the saved
session; it makes no account request. An expired session can therefore still show
`logout` until a command detects the expiry and clears it. Direct command calls
and `--help` bypass the menu, and both `login` and `logout` remain available directly.
Arrow keys and Enter work in raw terminals; other consoles accept a number.
Enter selects `new`. `q` (also `й`) quits; EOF before a choice runs nothing.
After `login` or `logout`, the menu reappears with fresh account details and the
corresponding account command. A failed account action shows an error in the menu
and lets you choose again. Other commands run once and exit. Direct `jmix login`
and `jmix logout` remain one-shot commands; `jmix new` starts the project wizard directly.

The Jmix logo and CLI version belong to the main menu. The top-right account block
uses a header with the region, a name/status row, and an email row when both name
and email are available. Its rows share a left edge inside the right-aligned block.
Wide terminals place it beside the logo; narrow terminals stack it above the artwork.
Signed-out, email-only, name-only and older sessions use two rows, without blanks
or duplicated email. Older sessions without
profile details show `Signed in` and the region until the next sign-in or token refresh.
The account name (or email when there is no name) is bold green, email is gray,
and region is cyan. `Not signed in` is bold yellow. With `NO_COLOR`, the same
information stays readable as plain text. Cropping happens before styling, so
narrow consoles never split color escape sequences.
Short terminals omit the logo first, keeping the account block with the commands.
Each account row is clipped independently. The wordmark stays visible and static;
only the colored logo reveals from left to right once on first opening, over 600 ms. The menu accepts
keys during the reveal. It stays static in plain/legacy consoles, CI, `TERM=dumb`,
or when `NO_COLOR` is set, and does not replay after sign-in or sign-out.

The wizard collects project name, repository, Jmix version, template, package,
project ID, theme, locales, add-ons, location, and a setup checklist (Git
repository and Agent Toolkit, both checked by default). Flags and
template metadata can resolve or hide steps. Back navigation returns to the
previous prompted step and preserves answers that remain valid.
When you return to the repository, Jmix version, template, or theme list, Enter
confirms the previous choice if it is still available. A repository URL or
version entered through **Other...** appears as its own choice on return.
Going back from the first editable step returns to the main menu instead of
quitting: Esc in raw terminals, `<` in line-input consoles. This works for both
menu-launched creation and direct `jmix new`. Reopening creation starts a fresh
draft; templates opened during a cancelled run are closed before returning home.

## Interaction

- A title, stage count, and progress bar track five phases: General,
  Localization, Add-ons, Location and setup, and Finishing up. The indicator follows back
  navigation and skips questions resolved by flags or template defaults.
  It tracks wizard phases, not download percentages or elapsed time.
- Downloads and other slow steps (version list, template jar, add-on catalog,
  generation, Agent Toolkit, JDK) run behind a one-line `StatusReporter`
  indicator: a spinner, a label naming the host or phase, and a bar with byte
  counts when the size is known. Narrow terminals omit the bar and shorten the
  label to keep actual progress visible. Interactive terminals redraw the line in place
  and remove it when the step ends; piped output prints one plain line per phase.
- Raw terminals use one alternate screen with prior choices,
  the current prompt, and keyboard hints. Layout adapts to terminal size.
- Short terminals reduce progress to a title or hide it to preserve the prompt,
  focused entry, and keyboard hints. Line-input consoles print `Step 2/5` once
  per phase; non-interactive generation has no progress header.
- Lists use arrows to move, Space to toggle, Enter to confirm, Esc to go back,
  and `q` to quit. Text prompts use Ctrl+Q to quit; plain `q` is ordinary input.
  Quit shortcuts also accept the Russian-layout `й/Й` equivalents, including
  Ctrl+Й when the terminal reports Ctrl. Plain `й` remains text in prompts and search.
- [Add-on selection](add-ons.md) supports `/` search. Enter leaves search editing;
  another Enter confirms the selection. Ctrl+U clears the query, Esc leaves
  search editing before navigating back, and Ctrl+Q quits while editing.
- Without raw terminal support, use numbered lists and line input. Searchable
  lists accept `/query`, comma-separated toggle numbers, Enter to confirm,
  `<` to go back, and `q` to quit. Preserve locked and hidden selections.
- The project name, package, project ID, and custom locale codes follow the
  [input rules](project-generation.md#behavior-to-preserve). An invalid answer
  shows the reason and repeats the question. The package suggested from the
  project name is checked too: with a Kotlin template, the name `fun` suggests
  `com.company.fun`, which has to be changed.
- Locale choices default to English, list Russian second, and allow custom codes
  of any language, such as `de`, `pt_BR`, or `zh-Hans`.
  Matching translation add-ons are suggested in the next step and remain optional.
- The setup checklist offers Git initialization and the Agent Toolkit together.
  `--no-git` and `--no-agents-toolkit` remove an entry; when both are decided the
  step is skipped. Without raw mode each entry becomes a yes/no question;
  completed answers are preserved when navigating back.
- Location choices include a project subdirectory, the current directory,
  `~/IdeaProjects/<name>`, and a custom path with completion.
- If the selected folder for `jmix new` is non-empty, the location step asks
  whether to continue and possibly overwrite files at matching paths. The
  default is No. Declining returns to the location picker. If `--path` was
  given, declining exits with a message to choose a different path. EOF at
  the confirmation stops generation. Use `--force` to allow overwriting
  matching files without a prompt.
- Commercial add-on credential conflicts offer keeping the existing settings,
  replacing them, or saving the account credentials separately. Keeping is the
  default, including on EOF; `--non-interactive` keeps the file unchanged without
  prompting. Every successful save explicitly reports the properties file.
- `jmix trial` shares the location picker and post-creation open/run checklist. Its
  location is the parent for the archive's project folder. The run action also asks
  which demo module to start; Back returns to the checklist. `--path` skips location
  selection, and non-interactive trial runs skip both interactive steps.
- `jmix agent-toolkit` asks only what its arguments and options leave open, in this
  order: the project directory (unless `--path` is given), the Jmix version when
  it is not detected, the steps, and with `mcp` the MCP servers and the AI
  agents. The project list starts with the current directory when it is a
  Gradle project, then lists the Jmix projects one level below it and in
  `~/IdeaProjects`, and ends with `Other...`; going back to it keeps the chosen
  project selected. Back from a typed directory shows the list again with
  `Other...` selected; when `Other...` is the only entry, the list is skipped
  and Back leaves the question. The steps checklist lists `skills`,
  `guidelines`, and `mcp` with the state of each; the steps that are up to date
  start unchecked, and `--servers` or `--agents` keep `mcp` checked. Confirming
  it empty runs nothing. The two MCP checklists show the toolkit's labels with
  every entry checked. Confirming an empty MCP checklist repeats the question
  with the reason. Back to the version question offers the version typed
  before. The MCP lists keep their earlier choice after Back, through the steps
  checklist too while `mcp` stays checked.
- In `jmix agent-toolkit`, Back (Esc, or `<` in line-input consoles) returns to the
  previous question that was asked, and from the first one to the command menu.
  This works for both a menu-launched and a direct `jmix agent-toolkit`. `q` quits
  from a list. Text questions use Ctrl+Q in raw terminals and have no quit key
  in line-input consoles. When the input ends before the questions are
  answered, nothing is set up and the command fails with
  `No input to answer the questions, so nothing was set up. Use --non-interactive, or pass the answers as arguments and options.`
  The project line (the directory alone until its version is known)
  and the answers stay above the current question; raw terminals print them
  again above the result. A run that asks nothing does not open the alternate
  screen.
- Without raw mode the `agent-toolkit` project list is a numbered list, the steps
  checklist is a numbered checklist (numbers toggle, Enter confirms), and each MCP
  checklist becomes one text question in the syntax of `--servers` and
  `--agents`, not one yes/no question per entry. Enter keeps the ids shown (every
  offered id, or the earlier answer after Back), an unknown id repeats the
  question with the valid values, and `<` goes back.
  See the [toolkit command](environment-and-toolkit.md#toolkit-command).

## Code

- [JmixCli.kt](../../src/main/kotlin/io/jmix/cli/command/JmixCli.kt) — root command and command menu.
- [NewCommand.kt](../../src/main/kotlin/io/jmix/cli/command/NewCommand.kt) — step state and transitions.
- [ProjectInteraction.kt](../../src/main/kotlin/io/jmix/cli/command/ProjectInteraction.kt) — shared location, next steps, opening, and running.
- [ToolkitCommand.kt](../../src/main/kotlin/io/jmix/cli/command/ToolkitCommand.kt) — `agent-toolkit` questions and Back.
- [Prompts.kt](../../src/main/kotlin/io/jmix/cli/wizard/Prompts.kt) — rendering, input, and fallbacks.
- [StatusReporter.kt](../../src/main/kotlin/io/jmix/cli/wizard/StatusReporter.kt) — activity indicator for slow steps.
- [wizard](../../src/main/kotlin/io/jmix/cli/wizard) — banner and path completion.
- [Validation.kt](../../jmix-project-generator/src/main/kotlin/io/jmix/generator/Validation.kt) — checks of typed answers.

## Verification and demo

Run `./gradlew :test --tests 'io.jmix.cli.wizard.*'` and
`./gradlew :jmix-project-generator:test --tests 'io.jmix.generator.ValidationTest'`, and exercise the real CLI in
both terminal modes. Cover back/forward navigation, English/Russian quit shortcuts,
text and search containing `q` and `й`, selection retention, template-included add-ons
omitted, and narrow/resized terminals.

The README demo is rendered from a film page kept outside the repository. It
opens on the install card, then shows two features, each opened by a title card
with the command and one line about it. `jmix new` recreates a real session in an 80×21 terminal with the
CLI's own strings, colors, clipping, and step order: the command menu, the
wizard's name, version, add-on search, and setup checklist (the other answers
stay in the history), the generation progress, and the printed summary with the
reproducible command. `jmix agent-toolkit` recreates the menu, the project
list, the steps checklist with each step's state, the MCP lists, and the
toolkit's report in an existing project. The sessions are condensed, and the
paths are illustrative. Keep pauses long enough to read; keep search and
keyboard hints in place. Show the purple `[$]` badges and the secondary
`[$] - commercial add-on` legend below the picker heading in the catalog.

When these screens change, capture them again in an 80×21 terminal (from 21
rows the command menu keeps its banner), update the film's texts, and render
every frame at 800 px wide and 25 fps. The README shows `docs/demo.avif` in
browsers that support AVIF and falls back to `docs/demo.gif`; build both from
the same frames. Encode the AVIF with SVT-AV1 at CRF 22 in 4:2:0 with BT.709
color tags (about 1 MB, without the GIF's 256-color dithering). Build the GIF
with one FFmpeg palette and Bayer dithering, optimize it with `gifsicle -O3`
(lossy compression grains the background glow), and inspect both at the
README's displayed width. At the end the install card builds again, so the
last frames equal the first one and the loop has no seam.
