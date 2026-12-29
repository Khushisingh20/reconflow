import java.sql.DriverManager;
import java.util.Set;

/** Local operator utility. Run with the API stopped so no old sessions survive. */
public class SetLocalRole {
    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !Set.of("ANALYST", "REVIEWER", "ADMIN").contains(args[1])) {
            throw new IllegalArgumentException("Supply the registered lowercase username and ANALYST, REVIEWER or ADMIN");
        }
        String url = System.getenv().getOrDefault("RECON_DB_URL", "jdbc:postgresql://127.0.0.1:55432/recon");
        if (!url.matches("jdbc:postgresql://(127[.]0[.]0[.]1|localhost):[0-9]+/[a-zA-Z0-9_]+")) {
            throw new IllegalArgumentException("Only a local PostgreSQL URL with an explicit port is supported");
        }
        try (var db = DriverManager.getConnection(url, System.getenv("RECON_DB_USER"), System.getenv("RECON_DB_PASSWORD"));
             var update = db.prepareStatement("update app_account set role=? where username=?")) {
            update.setString(1, args[1]);
            update.setString(2, args[0]);
            if (update.executeUpdate() != 1) throw new IllegalArgumentException("Unknown username");
            System.out.println("Local role updated. Sign in again.");
        }
    }
}
