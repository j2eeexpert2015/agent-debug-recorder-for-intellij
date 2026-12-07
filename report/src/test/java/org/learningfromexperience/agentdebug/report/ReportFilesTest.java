package org.learningfromexperience.agentdebug.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests (JUnit 5) for report file names (OPEN-30; since 29 Nov {@code <application>-v<n>.html}).
 * Run by {@code mvn clean package}.
 *
 * @author Ayan Dutta
 */
class ReportFilesTest {

    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final Instant START = Instant.parse("2026-11-24T05:09:31Z");   // 10:39:31 in Kolkata

    @TempDir
    Path folder;

    @Test
    @DisplayName("RM-U9 the file name is the application and a version number")
    void rmU9() {
        assertEquals("OrdersApplication-v1.html", ReportFiles.fileName("OrdersApplication", 1));
        assertEquals("DiscountTest.appliesDiscount-v12.html", ReportFiles.fileName("DiscountTest.appliesDiscount", 12));
        assertEquals("Investigation-v1.html", ReportFiles.fileName(null, 1));
        assertEquals("My-saved-launch-v2.html", ReportFiles.fileName("My saved: launch?", 2));
    }

    @Test
    @DisplayName("RM-U10 the first report is v1, the next v2; an existing file is never overwritten")
    void rmU10() throws Exception {
        Set<Path> taken = new HashSet<>();
        Path first = ReportFiles.reserve(folder, "OrdersApplication", START, KOLKATA, taken);
        Path second = ReportFiles.reserve(folder, "OrdersApplication", START, KOLKATA, taken);
        assertEquals("OrdersApplication-v1.html", first.getFileName().toString());
        assertEquals("OrdersApplication-v2.html", second.getFileName().toString());
        assertTrue(first.isAbsolute());

        Files.writeString(folder.resolve("Calculator-v1.html"), "older report");
        Path next = ReportFiles.reserve(folder, "Calculator", START, KOLKATA, new HashSet<>());
        assertEquals("Calculator-v2.html", next.getFileName().toString());
    }

    @Test
    @DisplayName("RM-U11 the next version follows the highest one; other applications, old dated names and case do not confuse it")
    void rmU11() throws Exception {
        Files.writeString(folder.resolve("Orders-v1.html"), "x");
        Files.writeString(folder.resolve("Orders-v3.html"), "x");                      // v2 was deleted
        Files.writeString(folder.resolve("orders-v4.html"), "x");                      // other case (Windows)
        Files.writeString(folder.resolve("Orders_2026-11-24_10-39-31.html"), "x");     // old name: ignored
        Files.writeString(folder.resolve("OrdersService-v9.html"), "x");               // another application
        Files.writeString(folder.resolve("Orders-vX.html"), "x");                      // not a version
        assertEquals("Orders-v5.html",
                ReportFiles.reserve(folder, "Orders", START, KOLKATA, new HashSet<>()).getFileName().toString());
        assertEquals("Billing-v1.html",
                ReportFiles.reserve(folder.resolve("not-there-yet"), "Billing", START, KOLKATA, new HashSet<>())
                        .getFileName().toString());
    }

    @Test
    @DisplayName("RM-U12 (REC-160): IntelliJ reports name their kind, -debug or -fix, each with its own versions; plain names stay apart")
    void rmU12() throws Exception {
        assertEquals("ShopFlow-debug-v1.html", ReportFiles.fileName("ShopFlow", ReportFiles.DEBUG, 1));
        assertEquals("ShopFlow-fix-v2.html", ReportFiles.fileName("ShopFlow", ReportFiles.FIX, 2));
        Files.writeString(folder.resolve("ShopFlow-v7.html"), "x");                    // before REC-160: ignored
        Files.writeString(folder.resolve("ShopFlow-debug-v2.html"), "x");
        Set<Path> taken = new HashSet<>();
        assertEquals("ShopFlow-debug-v3.html", ReportFiles.reserve(folder, "ShopFlow", ReportFiles.DEBUG, taken).getFileName().toString());
        assertEquals("ShopFlow-fix-v1.html", ReportFiles.reserve(folder, "ShopFlow", ReportFiles.FIX, taken).getFileName().toString());
        assertEquals("ShopFlow-v8.html", ReportFiles.reserve(folder, "ShopFlow", START, KOLKATA, taken).getFileName().toString());
        assertEquals(ReportFiles.FIX, ReportFiles.kindOf(Path.of("ShopFlow-Fix-v12.html")));
        assertEquals(ReportFiles.DEBUG, ReportFiles.kindOf(Path.of("C:/r/ShopFlow-debug-v1.html")));
        assertEquals(null, ReportFiles.kindOf(Path.of("ShopFlow-v1.html")));
    }
}
