# cc-proj-test-lab5 — test scripts for part 4

Artillery scripts that load the data of part 4 and measure its two new endpoints. The data:
auctions in a few categories (`themes.js`), with titles and descriptions that mean something, and
users who bid mostly on auctions in the categories they are interested in. As in a real marketplace, a description is long — 1,000 to 3,000
characters: three sentences about the item, then sentences any listing has (`DETAILS` in
`themes.js`). `npm install`, then run from this directory.

Every script has the target of the instructor's app; give yours with `-t`:

    artillery run -t https://<your-function-app>.azurewebsites.net/rest create-users-fun.yml

## Loading data

In this order — each reads what the previous ones wrote in `users.data` and `auctions.data`:

1. `create-users-fun.yml` — 100 users;
2. `create-auctions-fun.yml` — 300 auctions;
3. `create-bids-fun.yml` — 1,500 bids.

For a larger data size, run the last two again with more, for instance:

    artillery run -t <url> --variables '{"numAuctions": 700}' create-auctions-fun.yml
    artillery run -t <url> --variables '{"numBids": 3500}' create-bids-fun.yml

The new auctions are added to `auctions.data`. Bids can run in several terminals at once to go
faster (a few are rejected — two bids racing for the same auction).

## Measuring

- `search-fun.yml` — only searches, for words in the titles;
- `related-fun.yml` — only `GET /auction/{id}/related`; add `--variables '{"relatedMode":
  "&mode=naive"}'` if your endpoint takes extra parameters.

To compare both versions of an endpoint on the same data, keep the old version reachable — for
instance, use `CONTAINS` when `SEARCH_URL` is not set — instead of cleaning and loading the data
again. `cc-proj-data-clean` empties everything, including the search index; delete `users.data` and
`auctions.data` after it.
