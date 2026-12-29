# Payment reconciliation in Java

A synthetic ledger and a settlement report disagree. Which payments need investigation? This CLI emits one row per payment ID, using exact decimal comparison and deterministic ordering. No money moves.

The Windows wrapper uses JDK 21 at `%USERPROFILE%\.jdks\payment-recon-21` when present. Elsewhere set JAVA_HOME to JDK 21. In PowerShell, build both JARs and run the tests with the Maven Wrapper. The first build downloads Maven and dependencies.

    .\mvnw.cmd clean package
    $java = "$HOME\.jdks\payment-recon-21\bin\java.exe"
    & $java -jar target/payment-recon-1.0.0.jar samples/ledger.csv samples/settlement.csv

## REST API

    .\mvnw.cmd spring-boot:run

Open [Swagger UI](http://localhost:8080/swagger-ui.html) or [OpenAPI JSON](http://localhost:8080/v3/api-docs). In another terminal run

    curl.exe -F ledger=@samples/ledger.csv -F settlement=@samples/settlement.csv http://localhost:8080/api/v1/reconciliations

Each file may contain up to 1 MiB, with a 3 MiB total request limit. Invalid CSV or missing files return 400, oversized uploads 413, and unsupported request types 415. Counts apply once per ID. The samples produce one match, two mismatches (currency or amount), one duplicate, one missing ledger entry and one missing settlement entry.

## CSV format and sample results

For tests alone, run `.\mvnw.cmd test` (replaces `--test`). On Linux or macOS use `sh mvnw test`.

Compare with samples/expected.csv. The sample has one match and five exceptions. P4 is duplicated even though absent from settlement. Fix duplicate references before interpreting a missing payment. Currency differences take precedence over amount differences.

Input is deliberately narrow. UTF-8, exact header, no quotes, no whitespace, positive amounts with up to two decimals, INR/USD/EUR only. A bad row stops processing before output. IDs are case-sensitive. Both files must fit in memory. The sorted union costs O(n log n) time and O(n) memory. No persistence, authentication, FX conversion or real bank data. Use synthetic fixtures only.
