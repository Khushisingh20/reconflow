# Payment reconciliation in Java

A synthetic ledger and a settlement report disagree. Which payments need investigation? This CLI emits one row per payment ID, using exact decimal comparison and deterministic ordering. No money moves.

Set JAVA_HOME to JDK 21. In PowerShell, run the JUnit 5 tests and build the executable JAR with the Maven Wrapper. The first build downloads Maven and dependencies.

    .\mvnw.cmd clean package
    & "$env:JAVA_HOME\bin\java.exe" -jar target/payment-recon-1.0.0.jar samples/ledger.csv samples/settlement.csv

For tests alone, run `.\mvnw.cmd test` (replaces `--test`). On Linux or macOS use `sh mvnw test`.

Compare with samples/expected.csv. The sample has one match and five exceptions. P4 is duplicated even though absent from settlement. Fix duplicate references before interpreting a missing payment. Currency differences take precedence over amount differences.

Input is deliberately narrow. UTF-8, exact header, no quotes, no whitespace, positive amounts with up to two decimals, INR/USD/EUR only. A bad row stops processing before output. IDs are case-sensitive. Both files must fit in memory. The sorted union costs O(n log n) time and O(n) memory. No persistence, authentication, FX conversion or real bank data. Use synthetic fixtures only.
