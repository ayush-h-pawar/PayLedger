#!/bin/sh
set -eu
cd "$(dirname "$0")"
exec java -cp "h2.jar:gson.jar" PayLedger.java
