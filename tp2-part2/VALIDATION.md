# Part 2 implementation and evaluation record

## Local verification

| Check | Result |
|---|---|
| Maven clean package and Java tests | Passed: 41 tests, 0 failures/errors, 1 skipped. The MongoDB integration test is opt-in. |
| MongoDB integration test | A separate opt-in run against a disposable MongoDB 8.2.12 replica set passed conditional bid and expired-auction checks. |
| Kubernetes manifest validation | Passed strict validation of 15 resources across 7 files. |
| Functions package | Built successfully for the Azure Functions host. |

Expected log output from media tests includes deliberate failures for a missing
mount and corrupt content; those tests assert the errors.

## Live Azure evaluation

The application was deployed to a two-node AKS cluster in Belgium Central.
The same supplied `workload1-fun.yml` and `search-fun.yml` scripts and client
location were used against Part 2 and the Project 1 comparison deployment.
The Project 1 Functions app had to use Linux Basic B1 with `always_on=true`
because Azure denied the Y1 Consumption quota; it is not a Consumption or
cold-start equivalent. See `PART2-REPORT.md` for the complete results and
cost assumptions.

| Check | Observed result |
|---|---|
| Mixed and search workloads | Completed against both deployments; per-endpoint p50/p95/p99 and HTTP/error counts are in the report. |
| New-auction search freshness | Part 2: 665 ms. Project 1: 79.77 seconds in the successful trial; a separate trial exceeded 60 seconds. |
| MongoDB persistence | The 8-GiB PVC retained 382 auction documents after pod recreation. Stable FQDN configuration restored primary election; mongot resynced in 1.95 seconds. |
| Concurrent bids and IDs | Two equal concurrent bids produced one accepted bid; unknown and duplicate IDs returned 404 and 409. |
| mongot outage | Search returned 503 in 2.14 seconds; bid-list remained 200. Search recovered after mongot returned. |
| CronJobs | Both one-minute jobs had 12 consecutive successes after database recovery; each had two failures during the no-primary interval. |
| Pod memory | Point-in-time samples for MongoDB, mongot and both application pods are recorded in the report. |
| API readiness | `/rest/ctrl/version` returned HTTP 200 after evaluation. |

The test found that MongoDB's persisted replica-set config and mongot's seed
used a short pod hostname that did not survive pod recreation. The manifests
now use the MongoDB StatefulSet FQDN. Mongot probes use TCP because its HTTP
health listener binds only to loopback.

Raw Artillery JSON, local seeds and generated credentials are not committed.
The local `.gitignore` excludes generated results and sensitive environment
files. No secrets are required in the repository to recreate the cluster;
`prepare-cluster.ps1` generates local-only credentials.

## AI tool disclosure

Copilot SDK in VS Code assisted with Part 2 code/configuration, debugging,
tests and documentation. Results were checked against Maven output, live HTTP
responses, Artillery runs, Kubernetes job/pod evidence, and Azure resource and
pricing data. The report contains the full disclosure and known limitations.
