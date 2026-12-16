# AI code review log

Evidence for the *Tooling* rubric row ("AI code review with three or more
interactions"). Each entry records what the reviewer raised and how it was
answered — accepted, modified or declined — and where the change landed.

Two reviewers, one practice: rounds 1–7 came from the CodeRabbit GitHub App
commenting on pull requests; from round 8 the same reviewer runs locally
through the CodeRabbit CLI (`coderabbit review --committed --base main
--gate major`) before a push. The app's free plan now requires a repository
with 10+ stars, which these repositories do not have, so it no longer comments
on new pull requests. The local gate turned out to be the stricter of the two:
findings are fixed before the commit reaches `main`, so review never blocks a
merge.

| # | Where | Finding | Response |
|---|-------|---------|----------|
| 1 | [PR #23](https://github.com/Ciunas-Bennett/health-tracker-rest/pull/23) | `.coderabbit.yaml`: `path_filters` is not a root-level key, so the exclusion filters were silently ignored | *Accepted* — nested under `reviews`, confirmed against the schema |
| 2 | [PR #23](https://github.com/Ciunas-Bennett/health-tracker-rest/pull/23) | README API documentation links were unreachable: Swagger UI is at `/swagger`, the raw spec at `/openapi`, not the lab paths | *Accepted* — verified against the plugin jars, links corrected |
| 3 | Web Phase 2 PR | `JSON.parse` of the persisted session throws on corrupted storage, and the store is created on every route, so even `/login` fails to render | *Accepted* — `readPersistedSession` validates the shape and discards an unusable session |
| 4 | Web Phase 2 PR | Session lifecycle round: stale 401 wipes a newer session, login-after-logout race, cross-tab desync, deleted account keeps its session, profile update does not refresh shared state, register and login errors conflated, unpinned Font Awesome kit | *Accepted* — token-matched 401 guard, session epoch, storage-event sync, logout on delete, pinned fontawesome-free |
| 5 | Backend Phase 2 PR | Auth round: JWT secret as a literal Deployment env value, `oc login` with TLS verification disabled, email uniqueness only check-then-write, by-email lookup not bound to the caller, malformed bodies answering 500, passwords over BCrypt's 72-byte limit unvalidated, legacy accounts locked out | *Accepted* — OpenShift Secret, cluster CA in CI, unique index with 409 translation, owner-bound lookup, 400 guards, `POST /api/auth/enroll` |
| 6 | Web Phase 2 PR | Second session round: register's automatic login outside the epoch, cross-tab logout not advancing it, half-present persisted session, unconditional logout after deletion, profile PATCH persisting one identity under another's token, views keeping the previous session's rows | *Accepted* — epoch captured at registration and advanced on cross-tab change, deletes and patches bound to their originating session, every view watches the session |
| 7 | Backend Phase 2 PR | Third round: enrollment claim not atomic, 409 returned for any database failure, JSON `null` body bypassing the 400, rollouts allowing authenticated and unauthenticated revisions to coexist | *Accepted* — conditional `UPDATE ... WHERE password_hash IS NULL`, SQLState-23 test, `null` body guard, Recreate strategy |
| 8 | Local CLI, backend Phase 5 | Timeline aggregation counted activities logged for later today, and a window clipped at "now" dropped its pre-window carry-in; a clipped goal timeline measured the required pace against the clipped span | *Accepted* — later-today exclusion, carry-in and full-span pace, each with a unit case |
| 9 | Local CLI, web Phase 5 | `buildPrediction` read `required` from another function's scope (ReferenceError on the first render with a prediction); charts leaked across session changes; a stale chart survived a failed goal fetch; charts had no text alternative | *Accepted* except one — parameter passed explicitly, `isUnmounted` guards, charts destroyed per fetch, visually-hidden summaries. *Declined*: an error/retry prompt instead of the "No goals yet" empty state after a failed goals fetch, judged disproportionate for a demo-scope page |

Local rounds are also visible in the history as the `…from local review`
commits in both repositories.
