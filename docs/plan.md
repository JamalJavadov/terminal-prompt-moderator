# Plan

Status: Draft

## Objective

Upgrade the existing minimal static execution UI into a more professional, workflow-focused interface for sequential prompt execution so the current batch state, active prompt, completed prompts, failed prompts, provider/model choice, and exact error details are immediately readable.

## Scope

- Keep the existing Spring Boot static UI approach
- Preserve the current working-directory input flow
- Preserve both manual prompt-row editing and paste-and-parse input flow
- Upgrade the presentation of batch status, running state, completed state, failed state, and per-item outputs
- Keep polling-based updates unless implementation reveals a smaller approved alternative
- Avoid backend contract changes unless the current response shape cannot support the required workflow clarity with a minimal diff

## Assumptions

- The current batch endpoints already provide overall status plus ordered item-level results with `order`, `provider`, `model`, `status`, `output`, `errorCode`, and `errorMessage`
- The existing UI can derive most dashboard summary values from the current batch response and from the locally known prompt list
- The sequential execution model remains unchanged, so at most one prompt is actively running at a time
- The current static page remains the right place for this local debugging surface
- The current provider defaults remain:
  - `CODEX` -> `gpt-5.4`
  - `GEMINI` -> `gemini-3.1-pro-preview`

## Constraints

- Do not implement in this step
- Keep docs-first approval flow
- Minimal diff only
- No separate frontend project
- No framework introduction unless absolutely necessary
- Preserve backend-first architecture
- Preserve sequential execution behavior
- Preserve provider/model routing behavior
- Preserve working-directory validation and structured backend errors
- Preserve `@Valid` at controller boundaries and unified `@ControllerAdvice`
- No unrelated refactor
- No unnecessary abstractions

## UX Goals

- The user can identify the current overall batch state within one glance
- The currently running prompt is visually obvious
- Completed, failed, queued, and timed-out prompts are clearly distinguishable
- Provider and model are always visible for each prompt item
- Failure details are readable without hunting through raw output
- Large outputs remain readable without overwhelming the whole page
- The input flow and the execution-monitoring flow feel connected and coherent
- The interface stays minimal, calm, and practical for local testing

## Information Architecture

1. Header
   - Page title and short purpose label
2. Input area
   - Working directory
   - Paste-and-parse section
   - Manual prompt-row editor
   - Submit action
3. Batch summary strip
   - Overall status
   - Total prompts
   - Completed count
   - Failed count
   - Current running prompt order or a clear idle/completed label
4. Running prompt spotlight
   - Focus card for the single currently executing prompt
   - Provider, model, prompt preview, current status, and latest output preview
5. Prompt execution list
   - One card or timeline row per prompt
   - Clear ordered progression through queued, running, succeeded, failed, and timed-out states
6. Expandable detailed output area
   - Output preview collapsed by default
   - Full output/error visible on demand per prompt

## Visual System

- Use a blue-and-white palette with neutral grays for supporting text and borders
- Favor white cards on a very light blue background or blue-tinted sections
- Use clean typography with strong hierarchy between page title, section titles, summary values, and item metadata
- Use compact but generous spacing so the UI reads like an operations surface instead of a form dump
- Use status badges with restrained color coding:
  - queued: muted blue-gray
  - running: vivid blue
  - succeeded: cool blue-green only if it fits the palette without pulling the design away from blue/white
  - failed: restrained red accent
  - timed_out: amber or orange accent
- Keep decoration functional only:
  - subtle shadows
  - crisp borders
  - restrained rounded corners
  - no fake analytics widgets, no meaningless counters, no heavy gradients

## Motion Rules

- Use lightweight CSS transitions only
- Animate status badge changes subtly
- Give the running prompt a restrained pulse, border glow, or progress emphasis that does not distract
- Animate expand/collapse for output panels with simple height/opacity transitions
- Use a subtle loading state for polling refreshes or initial submission
- Avoid constant motion, large transforms, or decorative animation loops

## Proposed Files To Change

- `docs/plan.md`
- `src/main/resources/static/index.html`
- `src/test/java/com/camal/terminalpromptmoderator/StaticUiContractTest.java`
- `src/test/java/com/camal/terminalpromptmoderator/api/GeminiBatchControllerIntegrationTest.java`
  - only if a minimal response-contract assertion update is needed

## Backend Response Adjustments If Needed

- Preferred plan: no backend changes
- First choice is to derive:
  - total prompts
  - completed count
  - failed count
  - current running prompt
  - queued count
  from the existing `overallStatus` plus ordered item-level results
- If implementation shows the current response is insufficient for clean workflow rendering, allow only the smallest useful additions:
  - `currentRunningOrder`
  - `completedCount`
  - `failedCount`
  - `startedAt`
  - `finishedAt`
- Do not redesign existing endpoints unless a specific readability gap makes it necessary

## Risks + Mitigations

- Risk: the UI becomes visually busier without improving workflow comprehension
  - Mitigation: prioritize layout hierarchy and status clarity over adding more widgets
- Risk: the dashboard duplicates information in too many places
  - Mitigation: use the summary strip for counts, the spotlight for the active item, and the list for ordered detail
- Risk: large outputs make the page hard to scan
  - Mitigation: keep previews collapsed by default and expand only on demand
- Risk: state colors become noisy or inconsistent
  - Mitigation: keep the palette anchored in blue/white and use accent colors only for meaningful state changes
- Risk: implementation introduces backend changes that are not truly needed
  - Mitigation: plan to keep all derivation in the UI first and document any backend addition before making it
- Risk: the current running prompt is ambiguous when polling updates arrive
  - Mitigation: use the first item with `RUNNING` status as the spotlight source and keep queued items visually distinct

## Acceptance Criteria

- The page still supports working-directory input, manual prompt rows, and paste-and-parse input
- The batch summary strip clearly shows overall status, total prompts, completed count, failed count, and current running prompt
- The currently running prompt is visually obvious
- Queued, running, succeeded, failed, and timed-out states are clearly distinguishable
- Each item clearly displays order, provider, model, prompt preview, status, output preview, and exact error message when applicable
- Output can be expanded and collapsed per prompt
- The page remains readable with larger outputs
- Existing sequential execution behavior is unchanged
- Existing provider/model logic is unchanged
- Existing validation and safe error handling remain intact

## Verification Plan

Do not run automatically in this step.

Test coverage to add or update:

- existing flow still works
- status rendering is correct for `QUEUED`, `RUNNING`, `SUCCEEDED`, `FAILED`, and `TIMED_OUT`
- current running prompt is clearly derivable from the rendered state
- exact error message is shown for failed items
- provider and model display is correct
- parsed and manual input modes still work
- larger outputs remain readable and expandable
- existing batch and single execution flows remain intact

Planned automated verification after approval:

- `./gradlew test --tests '*StaticUiContractTest' --tests '*GeminiBatchControllerIntegrationTest'`
- `./gradlew test`

Planned browser verification after approval:

- `./gradlew bootRun`
- Open `http://localhost:8080/`
- Verify the summary strip, running spotlight, and ordered prompt list are readable before submission
- Submit a batch with at least three prompts and confirm the running item highlight moves sequentially
- Confirm succeeded and failed states are visually distinct and that a failure shows the exact `errorMessage`
- Expand and collapse outputs for multiple prompts, including one with larger output
- Verify manual editing flow still works
- Verify paste-and-parse flow still works

Planned visual evidence after approval:

- Capture a screenshot of the idle UI
- Capture a screenshot while one prompt is running
- Capture a screenshot of a completed or failed batch showing summary, spotlight, and item list together
