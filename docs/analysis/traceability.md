# Iteration 2 requirements and use cases

Feature numbers follow the project briefs. The F- numbers in the [supplementary specification](supplementary-spec.md) identify individual acceptance checks. [Use cases](use-cases.md) describe the actor flows.

| Feature | Use cases | Rules and observable result |
| --- | --- | --- |
| F1 Identify customer | UC1 | BR-8, BR-9. Validate a unique e-mail and allow return visits. |
| F2 Browse | UC2 | BR-10, BR-12. Display opening status and the fee to the customer. |
| F3 Filter | UC3 | BR-9. Filter by district and cuisine. |
| F4 View menu | UC4 | BR-17. Group items and flag unavailable choices. |
| F5 Manage cart | UC5 | BR-1, BR-2, BR-3, BR-5. Keep quantities within 1–20, use one restaurant, combine duplicates and show totals. |
| F6 Place order | UC6 | BR-4, BR-5, BR-6, BR-7. Require an address and a nonempty cart. Save a numbered order with price snapshots. |
| F7 My orders | UC7 | BR-7, BR-18. Restore customer history with the original prices. |
| F8 Manage menu | UC11 | BR-1, BR-17. Apply price and availability changes to carts and future sales. |
| F9 Opening hours | UC2, UC5, UC6 | BR-10. Refuse additions and checkout while closed. |
| F10 Minimum | UC6 | BR-11. Compare the subtotal before delivery fees. |
| F11 Process or cancel | UC6, UC12 | BR-13, BR-14. Accept with 5–90 minutes, reject with a reason or cancel before acceptance. Only accepted orders can become READY. |
| F12 Courier availability | UC13 | BR-16. Refuse going offline with an active job. |
| F13 Dispatch | UC12, UC13, UC14 | BR-15. Assign the nearest free online courier, breaking ties by ID. Give a newly free courier the oldest waiting order. |
| F14 Delivery | UC14 | BR-14, BR-16. Only the assigned courier may collect and deliver in sequence. |
| F15 Fee | UC2, UC5, UC6 | BR-5, BR-12. Charge 15 TL plus 7 TL per started kilometre. |
| F16 Status | UC7, UC8, UC12, UC14 | BR-14, BR-16. Show the customer history, restaurant queue and courier job. |
| F17 Persistence | UC1, UC6, UC7, UC11–UC14 | BR-18. Restore customers, orders, menus and couriers after restart. |
| F18 Audit | UC1–UC8, UC11–UC14 | BR-9. Record operations and refusals and give feedback at the console. |
