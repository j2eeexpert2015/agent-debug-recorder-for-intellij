package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * U-72 (REC-121): which place of the agent's answer the report shows the code of, and which file it means
 * ({@link CauseSource}).
 *
 * @author Ayan Dutta
 */
class CauseSourceTest {

    @Test
    @DisplayName("U-72 the first File.java:line under Root cause, else the first anywhere, with the folders written in front; none: nothing")
    void firstRef() {
        String answer = "## Evidence\nPaused at `InventoryService.java:22`.\n\n## Root cause\n"
                + "`placeOrder` calls it at `OrderService.java:82` as a plain call.\n\n## Fix\nSee `OrderWriter.java:1`.";
        assertEquals(new CauseSource.Ref("", "OrderService.java", 82), CauseSource.firstRef(answer), "under Root cause first");
        assertEquals(new CauseSource.Ref("", "InventoryService.java", 22),
                CauseSource.firstRef("The stock is read at InventoryService.java:22, then reserved."), "no heading: the first anywhere");
        assertEquals(new CauseSource.Ref("shopflow/src/main/java/", "OrderService.java", 82),
                CauseSource.firstRef("## Root cause\nIn shopflow/src/main/java/OrderService.java:82 the call is direct."), "folders kept");
        assertEquals(new CauseSource.Ref("checkout/", "OrderService.java", 82),
                CauseSource.firstRef("## Root cause\nAt checkout\\OrderService.java:82 (Windows path)."), "backslashes as slashes");
        assertEquals(new CauseSource.Ref("", "Cart.kt", 7), CauseSource.firstRef("## Root cause\nCart.kt:7 rounds down."));
        assertNull(CauseSource.firstRef("## Root cause\nThe transaction never starts."));
        assertNull(CauseSource.firstRef(null));
        assertNull(CauseSource.firstRef("see version 1.java:2x"), "not a line number");
    }

    @Test
    @DisplayName("U-72 the file meant: the only one of that name, or the only one under the folders written; else none, never a guess")
    void pickIndex() {
        List<String> two = List.of("C:/p/shopflow/src/main/java/a/checkout/OrderService.java", "C:/p/admin/src/main/java/a/OrderService.java");
        assertEquals(0, CauseSource.pickIndex(List.of("C:/p/a/OrderService.java"), "", "OrderService.java"), "the only one");
        assertEquals(-1, CauseSource.pickIndex(two, "", "OrderService.java"), "two of that name: none");
        assertEquals(0, CauseSource.pickIndex(two, "checkout/", "OrderService.java"), "the folders pick it");
        assertEquals(1, CauseSource.pickIndex(two, "admin/src/main/java/a/", "OrderService.java"));
        assertEquals(-1, CauseSource.pickIndex(List.of("C:/p/shop/a/OrderService.java", "C:/p/admin/a/OrderService.java"), "a/",
                "OrderService.java"), "folders that fit both: none");
        assertEquals(-1, CauseSource.pickIndex(two, "billing/", "OrderService.java"), "folders that fit neither: none");
        assertEquals(-1, CauseSource.pickIndex(List.of(), "", "OrderService.java"));
    }

    @Test
    @DisplayName("U-72 every place the answer names, in order, each once")
    void allRefs() {
        assertEquals(List.of(new CauseSource.Ref("", "OrderService.java", 91), new CauseSource.Ref("", "InventoryService.java", 22),
                        new CauseSource.Ref("checkout/", "OrderService.java", 82)),
                CauseSource.allRefs("Pause 1 (`OrderService.java:91`), pause 2 (`InventoryService.java:22`), again InventoryService.java:22, "
                        + "and checkout/OrderService.java:82."));
        assertEquals(List.of(), CauseSource.allRefs("No places here."));
    }

    @Test
    @DisplayName("U-72 the code as the report reads it: the source lines and the line at each place, escaped; nothing read: nothing")
    void json() {
        String source = CauseSource.source("src/A.java", 80, List.of("a", "\tb \"c\" \\d"), 82);
        assertEquals("{\"path\":\"src/A.java\",\"from\":80,\"highlightFrom\":82,\"highlightTo\":82,\"lines\":[\"a\",\"\\tb \\\"c\\\" \\\\d\"]}", source);
        java.util.Map<String, String> refs = new java.util.LinkedHashMap<>();
        refs.put("A.java:91", "    save(order);");
        assertEquals("{\"source\":" + source + ",\"refs\":{\"A.java:91\":\"    save(order);\"}}", CauseSource.analysisJson(source, refs));
        assertEquals("{\"refs\":{\"A.java:91\":\"    save(order);\"}}", CauseSource.analysisJson(null, refs));
        assertNull(CauseSource.analysisJson(null, java.util.Map.of()));
    }

    @Test
    @DisplayName("U-115 (REC-237): the picture turned off goes with the answer's analysis; on, the analysis is unchanged")
    void pictureOffGoesWithTheAnswer() {
        assertEquals("{\"picture\":false}", CauseSource.withPicture(null, false));
        assertEquals("{\"picture\":false,\"refs\":{}}", CauseSource.withPicture("{\"refs\":{}}", false));
        assertEquals("{\"refs\":{}}", CauseSource.withPicture("{\"refs\":{}}", true));
        assertNull(CauseSource.withPicture(null, true));
    }

    @Test
    @DisplayName("U-116 (REC-239): the place on the \"Starts at\" line wins over an earlier place under Root cause; without a place on it, the first one as before")
    void startsAtLine() {
        assertEquals(new CauseSource.Ref("", "SaleTest.java", 19), CauseSource.firstRef("## Root cause\n1. **In short**: read at `Price.java:14`.\n"
                + "2. **Starts at**: `SaleTest.java:19`\n3. **Deciding value**: at `Price.java:14`.\n\n## Fix\nEnd it."));
        assertEquals(new CauseSource.Ref("", "Price.java", 14), CauseSource.firstRef("## Root cause\nRead at `Price.java:14`.\n**Starts at**: not known\n\n## Fix\nNone."));
    }
}
