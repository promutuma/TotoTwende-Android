# Privacy summary in the parent app: check against the developer notes

**For:** whoever signs off data protection for TotoTwende (with counsel).
**Status:** not approved. No real parent should see this text until it is.
**Date:** 6 December 2026

## What this is

Before a parent turns on trip alerts, the app shows a short privacy summary in five points. The
full notice comes from the server and is published from the dashboard. The summary is written
in the app and does not change with the notice, so it must never say something the notice or
the DPIA contradicts.

The summary was drafted from the developer notes. This document compares each point with:

- `web-engine/docs/developer-notes/08-security-privacy.md`, §2 data inventory and §4 who can see what.
- `web-engine/docs/developer-notes/03-data-model.md`, §5 retention schedule.

The notes say that a Kenyan data-protection lawyer sets the final retention periods and consent
flows before any pilot with real children's data. So the right answer to several rows below is
"counsel decides, then we match".

## Point by point

| # | The app says now | The notes say | Match? | Suggested change |
|---|---|---|---|---|
| 1 | **What we use:** "Your child's first name, school, bus route, and the times their card is tapped on and off the bus." | The school holds the full name, admission number and class. Taps also record **where** the card was tapped. Bus GPS is kept for every trip. The guardian's phone number is stored. | **No**, it leaves out tap location, bus location and the parent's phone. | "Your child's name, school, bus route and stop, and when and where their card is tapped on and off the bus. The bus's location during school trips. Your phone number, to send you alerts." |
| 2 | **What we never do:** "No photos of children, no selling or sharing data for advertising, no tracking outside school trips." | No camera in the app (rule N1). The live position is kept only during a trip. Nothing in the notes about advertising, but nothing contradicts it. | **Yes**, if EELAM commits to "no advertising" in the contract with schools. | Keep. Confirm "no advertising" is in the school agreement. |
| 3 | **Who can see it:** "You, other guardians the school linked to your child, and authorised school staff." | Also: **teachers** (their own classes), the **bus handler** (name and stop, current trip only), **EELAM operations staff** (audited). Sub-processors receive data: **SMS provider** and **Firebase push** (Google) get the child's first name and the event in the message text. | **No**, it leaves out EELAM staff, the handler and the message providers. | "You, other guardians the school linked to your child, authorised school staff and the bus handler. EELAM staff only to run and support the service, and every look is recorded. Text messages and notifications show only your child's first name." |
| 4 | **How long we keep it:** "Bus locations for 30 days, tap records for the school year, then they are deleted." | Bus locations: **90 days** by default, configurable from 30 to 90. Taps: **12 months** (dispute window). Guardian phone: while linked, then 12 months. Consent records: counsel sets. | **No**, both numbers differ. | Wait for counsel. Then either state the chosen numbers ("Bus locations for 90 days, tap records for 12 months...") or have the app read the school's configured values from the server, so the text cannot drift from the settings. |
| 5 | **Your choice:** "You decide for each child. You can turn alerts off at any time, and your child can still ride the bus." | Consent is per child (N4). Withdrawing consent stops tracking. Turning notifications off only stops messages. | **Partly.** "Turn alerts off" mixes two things. | "You decide for each child. You can stop trip alerts at any time in the app, and your child still rides the bus." If the head-count proposal (see `contract-change-proposal-2026-12-06.md`) is accepted, add: "The handler still counts every child on the bus, for safety." |

## Also missing

- **Parents' rights** under the Data Protection Act, 2019: access, correction, deletion, and the
  right to complain to the ODPC. These may belong in the full notice rather than the summary.
  Counsel should confirm that the full notice covers them.
- **Who the data controller is** (the school) and who the processor is (EELAM). Normally in the
  full notice.
- **Consent screen:** it promises "the bus on a map while your child's trip is running". The live
  map is not built yet (planned for S3). Either keep the promise and ship the map before the
  pilot, or say "when the live map is available".

## What needs deciding

1. Counsel sets retention for bus locations, taps, guardian phones and consent records.
2. Approve or edit the wording in the "Suggested change" column.
3. Decide whether the app shows fixed retention numbers or reads them from the server.
4. The Kiswahili version of the approved text goes to the reviewer (see
   `docs/translation/kiswahili-review-2026-12-06.xlsx`, the "Privacy summary" rows).

The app text lives in `feature/parent/src/main/res/values/strings.xml` (`privacy_*` and
`consent_*`) and `values-sw/strings.xml`. Each change is a text edit.
