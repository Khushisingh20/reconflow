package recon;

import recon.service.ReconciliationService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class Reconcile {
    public static void main(String[] args) throws IOException {
        if (args.length != 2) {
            throw new IllegalArgumentException("Supply ledger.csv settlement.csv");
        }
        var rows = ReconciliationService.reconcile(
                Files.readAllLines(Path.of(args[0])), Files.readAllLines(Path.of(args[1])));
        System.out.println("id,status");
        for (var row : rows) {
            System.out.println(row.id() + "," + row.status());
        }
    }
}
