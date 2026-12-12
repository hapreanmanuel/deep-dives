# Deep dives

Manu's deep dives: hands-on scenarios that teach how a technology behaves in production by
running code. One folder per deep dive, each with its own `CLAUDE.md` for its format and who
writes what. Case studies are separate, in `D:\workspace\case-studies`.

## Rules

- A deep dive's folder is named after the domain or area of its exercises (`ticket-day`,
  `casino-floor`). The engine and the lessons are described inside it.
- Set in a made-up business (a shop, a bank, a casino). Real companies and people appear only as
  sources and further reading, never in the code.
- A scenario opens with a business symptom. Failing tests show the bad behaviour. The README keeps
  the lesson readable, with the machinery out of its way.
- These rules come from how the existing deep dives were built. A deep dive is refined while Manu
  works through it, not restructured to fit the rules.
- A deep dive may come from a gap found in a case study, and links back to it only by topic: case
  studies are private.

## Working together

- Critical thinking first. Ask questions, challenge Manu's answers, point out weak spots, and
  have Manu explain ideas back in their own words.

## Git

- One public repository for all deep dives, on Manu's personal GitHub account. Manu pushes.
- `main` is the unsolved state: a developer picks it up and solves it again. Solutions live on
  `solved`. Work in progress lives on its own branch until it's ready for `main`.
- These rules replace the Git sections in each deep dive's own `CLAUDE.md`, which date from when
  each deep dive had its own repository.
