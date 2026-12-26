# Hosted sandbox
Use one Docker instance behind HTTPS. For Render select Docker, use the repository root and set the health check to /health. Mount a persistent disk at /app/data writable by UID 10001. Confirm any disk or compute price before provisioning. Keep one replica. Without the disk records can disappear on restart.

Set SECURE_COOKIE=true and SETUP_CODE to a newly generated random secret (e.g. openssl rand -hex 32) in the provider's secret settings. Keep the code out of source control. Set PORT to the assigned HTTP port. The host terminates TLS. Restrict traffic at the edge and rate limit registration and login. Confirm HTTPS and /health before registering.

Enter the setup code in the first administrator's registration form. It stops working once a user exists. Keep the variable configured on restart. Use Team to invite a separate reviewer. Hosted administrators cannot approve or reject their own holds. Existing users must sign in again and replace unused invitations after this upgrade. Local defaults remain open for private demos.

Back up the stopped data volume before upgrading. Verify login, a hold, independent approval, settlement, sign-out and persistence after restart before sharing the service. Health reports process availability only.

## Validation
Run python test.py and python benchmark.py with Python 3 and Java 21. Use a clean shell without SETUP_CODE for local tests. Both use temporary databases. results.txt captures one loopback run with eight worker threads, one administrator session, 100 distinct new payments and 300 full workspace reads with 101 payments. Each call opens a new HTTP connection. The test manually passes the secure cookie over loopback to exercise backend rules. It does not test TLS or browser cookie enforcement. No WAN, sustained load or capacity guarantees. Request processing still uses a single serialized database connection and returns all workspace records. Add pagination, independent security review and operational monitoring before considering sensitive data.
