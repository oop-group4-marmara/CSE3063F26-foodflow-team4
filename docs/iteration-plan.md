# Iteration 2

| Role | Team member |
| --- | --- |
| Iteration Lead | Mesut Ahmet Travacı |
| Quality Lead | Cihangir Yaman |
| Integration Lead | İbrahim Kabadayı |
| Modelling Lead | Ali Eren Şimşir |
| Developers | Ahmad Azizi and Çağatay Kağan Atalay |

The release goal is to take a customer order through owner acceptance, dispatch and delivery, then restore the result after restart. Check price changes and withdrawals before checkout, inject a failed courier write, and replay [the demo](sample-run.txt) before release. Review the diagrams against the same revision as the test run.

---

# Iteration plan, risks and retrospective
_This plan was started at the beginning of Iteration 1 (setup, glossary and domain model rows) and completed after Iteration 1 completion. The table below shows the final state of the GitHub Projects board "Iteration 1" at the time of submission._

## Iteration 1 goal
Understand the product, document its requirements and domain, and deliver a thin, working, end-to-end console slice in which a Customer can browse restaurants and menus, fill a cart and place a cash-on-delivery order (D1–D7, D9).

## Planned work
| ID  | Item (feature / artifact)                                           | Owner (GitHub)    | Reviewer                                 | Estimate (h) | Status |
|-----|---------------------------------------------------------------------|-------------------|------------------------------------------|--------------|--------|
| #13 | Setup: N-Tier architecture skeleton (PR #28)                        | cihangiryaman     | MesutMG, ibrahimkabadayi                 | 3            | Done   |
| #14 | D1: Vision and scope (PR #29)                                       | ibrahimkabadayi   | cihangiryaman, MesutMG                   | 2            | Done   |
| #15 | D2: Glossary (PR #30)                                               | cihangiryaman     | ibrahimkabadayi, MesutMG, Ckatalay       | 2            | Done   |
| #16 | D3: Use-case model (PR #33)                                         | AhmadAziizi       | cihangiryaman, ibrahimkabadayi           | 6            | Done   |
| #18 | D5: Domain model (PR #35)                                           | cihangiryaman     | Ckatalay, ibrahimkabadayi                | 5            | Done   |
| #31 | One example test runs with "mvn test"                               | MesutMG           | ashpynx, Ckatalay                        | 1            | Done   |
| #6  | F1: Identify the customer (PR #36)                                  | ashpynx           | ibrahimkabadayi, MesutMG                 | 3            | Done   |
| #19 | D6: SSD and contracts (PR #41)                                      | AhmadAziizi       | ibrahimkabadayi, MesutMG                 | 2            | Done   |
| #7  | F2: Browse restaurants                                              | cihangiryaman     | MesutMG, AhmadAziizi                     | 2            | Done   |
| #8  | F3: Filter restaurants (PR #46)                                     | ashpynx           | cihangiryaman, ibrahimkabadayi           | 2            | Done   |
| #9  | F4: View a menu (PR #50)                                            | AhmadAziizi       | Ckatalay, MesutMG                        | 2            | Done   |
| #10 | F5: Manage the cart (PR #44)                                        | MesutMG           | cihangiryaman, ibrahimkabadayi           | 3            | Done   |
| #11 | F6: Place an order (PR #49)                                         | Ckatalay          | cihangiryaman, MesutMG, ibrahimkabadayi  | 2            | Done   |
| #12 | F7: My orders (optional) (PR #48)                                   | ibrahimkabadayi   | MesutMG, ashpynx                         | 3            | Done   |
| #17 | D4: Supplementary specification (PR #43)                            | ashpynx           | MesutMG, ibrahimkabadayi                 | 2            | Done   |
| #20 | D7: Working software (5 of 5 sub-issues done)                       | Ckatalay, MesutMG | all members                              | 6            | Done   |
| #23 | – Setup: JUnit (PR #37)                                             | MesutMG           | ibrahimkabadayi, ashpynx                 | 1            | Done   |
| #24 | – Unit tests for domain rules (≥ 10)                                | MesutMG           | AhmadAziizi, Ckatalay                    | 2            | Done   |
| #25 | – README with build and run instructions (PR #34)                   | Ckatalay          | ibrahimkabadayi, cihangiryaman, ashpynx  | 1            | Done   |
| #26 | – Verify iteration                                                  | MesutMG           | Ckatalay, ibrahimkabadayi, cihangiryaman | 1            | Done   |
| #27 | – Test sample run (`docs/sample-run.txt`) (PR #51)                  | Ckatalay          | MesutMG, AhmadAziizi                     | 1            | Done   |
| #21 | D8: Iteration report (PR #39)                                       | ibrahimkabadayi   | all members                              | 3            | Done   |
| #22 | D9: Plan for Iteration 2                                            | whole team        | all members                              | 2            | Done   |
| #   | Submission: tag `iteration-1`, report PDF, zip, upload (one member) | Ckatalay          | ibrahimkabadayi, MesutMG                 | 1            | Done   |

## Plan for Iteration 2
**Goal:** Deliver the core order flow with restaurant owners and couriers, so that an order moves from PLACED to delivered.

| Item                           | Notes                                                                                                                                                                                                                                                                                                            | Priority |
|--------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------|
| Planning first                 | Complete this file in the first planning meeting: rotate roles, and give every task an owner, a reviewer and an estimate.                                                                                                                                                                                        | Must     |
| Owner and courier functions    | Menu management, accept or reject orders, courier assignment, pick up and deliver.                                                                                                                                                                                                                               | Must     |
| Order life cycle and new rules | Status changes after PLACED (state machine), distance-based fee, opening hours, minimum basket.                                                                                                                                                                                                                  | Must     |
| JSON persistence and logging   | Replaces in-memory storage; add `java.util.logging`.                                                                                                                                                                                                                                                             | Should   |
| Coverage and CI                | JaCoCo report, GitHub Actions (bonus).                                                                                                                                                                                                                                                                           | Could    |

## Top risks
| # | Risk                                                                                                                                                                                                                                                          | Likelihood (L/M/H) | Impact (L/M/H) | Mitigation                                                                                                                                                                                                                                                                                                                       |
|---|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------|----------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 1 | Documents, diagrams and code drift apart (glossary terms, BR-x in use cases, domain model vs. classes, SSD vs. `OrderingService`). The review already found BR-8 missing from the glossary and UC1, and an SSD that is longer than the main success scenario. | M                  | H              | The Modelling lead checks consistency before every tag. Every BR-1 to BR-9 is mapped to one class and to a use-case step or extension. Diagrams are updated in the same PR as the code.                                                                                                                                          |
| 2 | Uneven participation, last-minute merging, or reviews that are not visible, which hurts Process & teamwork and the individual contribution factor.                                                                                                            | M                  | M              | Small PRs with at least one approving reviewer from another member. Keep the board current and update this plan at every stand-up. Every member merges at least one PR. Report problems to the assistant early.                                                                                                                  |
| 3 | Iteration 2 requirements (restaurant owners, couriers, order life cycle, distance-based fees, opening hours, minimum basket, persistence) force a major rework of the Iteration 1 design, because early design choices make them hard to add.                 | H                  | H              | Keep the domain free of input and output so it can be reused and tested alone. Keep Order recording item names and prices at placement (BR-7). Keep all JSON reading in the infrastructure layer, and let the loader already read minimumBasket. Review the design against the known I2 requirements before tagging iteration-2. |
| 4 | New Iteration 2 rules (distance-based fee, minimum basket, order life cycle) are added in services or the UI instead of domain classes, as happened in Iteration 1.                                                                                           | M                  | H              | Rules live in domain constructors and methods. Services only coordinate and the UI only catches exceptions (BR-9). Every new rule gets a domain unit test.                                                                                                                                                                       |
| 5 | Iteration 2 scope is large (owner and courier functions, order state machine, new rules, JSON persistence), and if work starts late again, the Must items may not be finished and demo-ready by the deadline.                                                 | M                  | H              | Start with the Must items and treat JSON persistence and CI as cuttable. Hold the planning meeting in the first days, merge small pull requests often, and hold a short stand-up every two days. Check the board against the "Done when" criteria one week before the deadline and cut Could/Should items first if behind.       |

## Retrospective (end of iteration)
* **Keep** — what worked: Work was tracked on the GitHub Projects board, with issues linked to pull requests and the documents (D1, D2, D3, D5) merged early through PRs. All planned items, including the optional F7, were finished.
* **Problem** — what did not: This plan was only completed late, so the board and the plan were out of sync at delivery, and the feature work started late in the iteration. Business rules were placed in services instead of domain classes, money was stored as `double`, services threw raw `Exception`, and `ConsoleUI` initially grew into a 617-line god class. These were addressed by splitting `ConsoleUI` into menu classes and `ConsoleRenderer`, and introducing specific unchecked exceptions (`IllegalArgumentException`, `IllegalStateException`).
* **Try** — one concrete change for the next iteration: Complete this file in the first planning meeting of Iteration 2, with owners, reviewers and estimates, and update it at every stand-up.