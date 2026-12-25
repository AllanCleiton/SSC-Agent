import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.MirrorDatabase;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertTrue;

class MirrorDatabaseTest {

    @Test
    void createsMirrorFileAndTables() throws Exception {
        Path file = Files.createTempDirectory("mirror-test")
                .resolve("espelho.db");
        MirrorDatabase database = new MirrorDatabase(file);
        try (Connection connection = database.open();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT name FROM sqlite_master "
                             + "WHERE type = 'table' AND name = 'pallet'")) {
            assertTrue(result.next());
        }
        assertTrue(Files.exists(file));
    }
}