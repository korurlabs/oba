package guardrail

// guardrailHelp explains how to write a guardrail and what each provider makes of it. It states the
// conversion of Skills' release renderers as text, as the command calls no server.
const guardrailHelp = `A guardrail is a file at .agents/rules/guardrails/<name>.md that Skills turns into what Claude
Code and Codex enforce. Write it once, without any provider's spelling: Skills spells it per
provider in every release. The frontmatter says what to enforce; the text below it is the reason,
which Claude Code loads in every session. 'oba skills guardrail new' writes the file, and
'oba skills propose' sends it for review.

Frontmatter

  type         PERMISSION or HOOK (required)
  category     SECURITY, LANGUAGE, QUALITY, DATA or OTHER (required)
  description  what the guardrail protects, shown on the Guardrails page (optional)

  A PERMISSION decides on the calls its patterns match:
  guardType    COMMAND, FILE or DOMAIN: what every pattern of this guardrail names (required)
  decision     ALLOW (no prompt), ASK (the user approves) or DENY (refused) (required)
  patterns     1 to 20 unique patterns, each at most 500 characters, as plain values:
                 COMMAND  a shell command; * matches anything, and :* at the very end means
                          "any further words": git push *
                 FILE     a gitignore path: //absolute, ~/home, /from-the-repository-root or
                          relative: **/.env
                 DOMAIN   an exact lower-case host, no scheme, path, port or wildcard: evil.io
               Never a provider's spelling: write git push *, not Bash(git push *); **/.env, not
               Read(**/.env); no mcp__server__tool.

  A HOOK runs a script on an event:
  event        PRE_TOOL_USE, POST_TOOL_USE, PERMISSION_REQUEST, USER_PROMPT_SUBMIT,
               SESSION_START, SESSION_END, STOP, SUBAGENT_START, SUBAGENT_STOP, PRE_COMPACT or
               POST_COMPACT: the events both providers raise (required). Both providers' hook
               files write the event in another spelling: PRE_TOOL_USE becomes
               PreToolUse, SESSION_START becomes SessionStart, and so on.
  matcher      what the hook runs for (optional). For the tool events PRE_TOOL_USE,
               POST_TOOL_USE and PERMISSION_REQUEST it names tools joined by |, such as Bash
               or Edit|Write; empty or * means every tool. For SESSION_START it names how the
               session started: startup, resume, clear or compact. The other events are not
               about tools and ignore it.
  script       the script below .agents/hooks/, ending in .sh or .py (required)

How Skills converts it

  Claude Code, in the generated .claude/settings.json:
    COMMAND p   Bash(p)
    FILE p      Read(p) and Edit(p)
    DOMAIN p    WebFetch(domain:p)
    decision    ALLOW, ASK, DENY go to permissions.allow, permissions.ask, permissions.deny
    HOOK        hooks.<Event>: a group with the matcher that runs
                "$CLAUDE_PROJECT_DIR"/.agents/hooks/<script>

  Codex:
    COMMAND p   prefix_rule(pattern=[the words of p], decision=..., justification=<file>) in
                .codex/rules/permissions.rules; a last word * or a trailing :* is dropped, as a
                prefix rule already matches any further words
    decision    ASK gives decision="prompt", DENY gives decision="forbidden"
    HOOK        the same group in .codex/hooks.json, running
                "$(git rev-parse --show-toplevel)"/.agents/hooks/<script>

What Codex does not map

  Codex enforces none of these; Claude Code still does. The Guardrails page shows the reason for
  each. For a PERMISSION pattern, the rules file also says "# not mapped: <pattern> (<reason>)".
  A HOOK that Codex cannot run is simply left out of .codex/hooks.json.
    FILE        Codex limits files by sandbox profile in config.toml
    DOMAIN      Codex has no per-fetch rule
    ALLOW       a Codex allow also runs the command outside the sandbox
    a glob      a COMMAND pattern with *, ? or [ anywhere but a last word *, such as rm -rf */tmp;
                in a DENY also a * glued to the last word, such as git push*
    a HOOK      whose matcher names only tools Codex lacks: Read, WebFetch, Skill, SendMessage,
                MultiEdit or NotebookEdit

Example

  oba skills guardrail new protect-secrets --guard-type COMMAND --decision DENY \
    --pattern "kagi secrets delete *" --pattern "kagi environments delete *" \
    --description "Agents never delete Kagi secrets or environments"

writes .agents/rules/guardrails/protect-secrets.md:

  ---
  type: PERMISSION
  category: SECURITY
  description: Agents never delete Kagi secrets or environments
  guardType: COMMAND
  decision: DENY
  patterns:
    - kagi secrets delete *
    - kagi environments delete *
  ---

  Agents never delete Kagi secrets or environments

which Skills delivers as:

  .claude/settings.json           permissions.deny: "Bash(kagi secrets delete *)",
                                  "Bash(kagi environments delete *)"
  .codex/rules/permissions.rules  prefix_rule(pattern=["kagi", "secrets", "delete"],
                                    decision="forbidden",
                                    justification=".agents/rules/guardrails/protect-secrets.md")
                                  prefix_rule(pattern=["kagi", "environments", "delete"],
                                    decision="forbidden",
                                    justification=".agents/rules/guardrails/protect-secrets.md")`

// newHelp is the help of oba skills guardrail new.
const newHelp = `Writes a guardrail file below --dir (default: the current directory) at
.agents/rules/guardrails/<name>.md and prints the 'oba skills propose' line that sends it for review.
It calls no server and needs no sign-in. A session agent passes its scratch directory as --dir.

<name> is 1 to 60 lower case letters, digits and hyphens. --type defaults to PERMISSION and
--category to SECURITY; flag values may be written in any case, with - for _ (pre-tool-use). The
reason under the frontmatter is --body, else the description; one of them is required.

It refuses, before anything is written, what Skills would refuse on propose: an unknown value, flags
of the other type, a missing required flag, no or more than 20 patterns, a repeated pattern, a
pattern in a provider's spelling or one that breaks its guard type's rule, a bad matcher or script,
and an existing file. Run 'oba skills guardrail --help' for the format and how each provider gets it.`
