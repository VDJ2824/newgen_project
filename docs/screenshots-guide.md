# Adding terminal screenshots to the presentation

The presentation has 21 slides: four introductory slides, sixteen screenshot slides and one closing slide. Screenshot spaces are deliberately empty so you can use your own tested output.

## Slide layout

| Slide | Content | Console options |
|---|---|---|
| 1 | What the application does | Introduction |
| 2 | Main features and PERSONAL/EDUCATION defaults | Overview |
| 3 | Workflow, rejection paths and transaction controls | Overview |
| 4 | Console, services, DAO/database and background jobs | Overview |
| 5 | Customer creation and search | 1, 2 |
| 6 | Draft creation and editing | 3, 4 |
| 7 | Eligible result and failed rules | 5 |
| 8 | Review and credit decisions | 6, 7 |
| 9 | Application Form / regeneration output | 7, 14 |
| 10 | Disbursement and saved confirmation | 8, 10 |
| 11 | Application status/assessment and audit history | 9 |
| 12 | Application register | 11 → 1 |
| 13 | Product/status and branch/product pipeline | 11 → 2 |
| 14 | Daily/monthly/quarterly and branch disbursements | 11 → 3 |
| 15 | Overdue reviews | 11 → 4 |
| 16 | Customers without any disbursement | 11 → 5 |
| 17 | Repeat applicants | 11 → 6 |
| 18 | Review utility, CSV and repeat-run alert result | 12 |
| 19 | Core push and EXIT history | 13, 9 |
| 20 | Utility run log and normal console exit | 15, 0 |
| 21 | Thank you / questions | Closing |

## Insert your captures

1. Open `docs/demo.pptx` in PowerPoint. Use Insert → Pictures to add your PNG/JPG capture.
2. Position it in the labeled area and preserve its proportions. Crop to the relevant input/result rather than stretching the image.
3. Remove the placeholder rectangle and its instruction text once you have placed the screenshot. Keep a short label where it helps explain the result.
4. Use one readable screenshot per area. If a result is long, duplicate its slide instead of shrinking terminal text; update the small footer slide number if needed.
5. Do not include passwords, connection credentials or real KYC data in screenshots. Use the fictional test cases you ran.

For reports with several views, include representative output or duplicate the report slide for additional periods/branches. An empty result is valid when your dataset has no matching rows; explain the filter or dataset instead of inventing results.

The speaker notes suggest what to explain. `demo-script.md` contains the live sequence and exact code methods to open if the evaluator asks about the implementation. Keep examples consistent with the customer IDs, dates and references visible in your own captures.
