# PayLedger
See [hosted setup and benchmark notes](DEPLOY.md) before deploying.
Every payment accounted for.

![Payment dashboard](docs/dashboard.png)

A Java 21 payment operations service for synthetic INR transfers. The browser uses HTML, CSS, Canvas and vanilla JS. H2 persists records and Gson handles JSON. Dependencies are included. See [illustrated walkthrough](docs/PayLedger-Guide.pdf).

## First run
Extract the whole folder to a writable location. Install a full JDK 21 and check java -version. Windows users double-click Start.bat. On Linux/macOS run sh start.sh. Wait for the server message and visit http://127.0.0.1:8790/ on the same machine. Keep the terminal open. Stop with Ctrl+C. If the port is occupied, close the earlier instance or set PORT and open the corresponding address manually. No preset credentials. Create an account without a code for a private workspace. Email is a local identifier and is not verified. Use synthetic data and a dedicated password.

## Try the controls
1. Submit Treasury to Atlas for 4500. Confirm 4500 and reconcile. In Ledger find Reserve then Release under the same reference.
2. Submit 120000. Approve the hold in Risk review. Confirm 119000. Reconcile to open a case. Investigate and Resolve with a note. Verify the reserve reversed. Fail a separate pending payment to see an immediate reversal. Closing its case will not reverse it twice.
3. In Team create a single-use invitation. Register a different email with that code in another browser. Operators submit, reviewers approve or reject and handle settlement, admins can perform both and disable members. Members see their workspace history. Only local admins can approve their own payments. Invitations expire in 24 hours and sessions expire after eight hours.
4. Use Payments for search and status filters. Export downloads the filtered table. Audit records actions. Sign out invalidates the session.

## Deployment and tests
Run docker compose up --build -d for a loopback deployment. Stop with docker compose down. Keep the named volume. Native runs use ./data instead. Back up that directory while stopped. Use a single instance. Set BIND and PORT for other environments. Terminate TLS at a reverse proxy and set SECURE_COOKIE=true when serving over HTTPS. Protect the service with network access controls.

Run python test.py with Python 3 and JDK 21. It uses a temporary database on port 18927. All state changes use POST /api with X-PayLedger: 1 and a JSON op. See test.py for working requests. A synchronized JDBC transaction commits journal entries, status changes and audit events together. Reference uniqueness is scoped to a workspace. Amounts use BigDecimal. A single journal row holds both sides of each posting. The UI polls every three seconds while visible.

## Scope
This is a small-team sandbox. Confirmations are entered by users. There is no external clearing network, bank balance check, independent bank feed, identity verification, password recovery or MFA. Holds are illustrative rules. The app loads full history on refresh and serializes database operations. Review security, recovery, scaling and compliance before handling real customer data. The audit table is not tamper-proof.

Publish.bat is optional. In a fresh extracted copy it uses Git and GitHub CLI to create a public ayush-h-pawar/PayLedger repository and push the listed project files. Runtime data is excluded.
