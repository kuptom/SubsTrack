---
description: Run unit tests and report the result
includeContext: false
autoApprove: false
---
Run the unit tests with the command below, then report:
- SUCCESS: total number of tests passed, confirm no failures
- FAILURE: name each failing test class/method verbatim, quote the first assertion/error line, plus the likely cause
Do not modify source files — only report.
!./gradlew test