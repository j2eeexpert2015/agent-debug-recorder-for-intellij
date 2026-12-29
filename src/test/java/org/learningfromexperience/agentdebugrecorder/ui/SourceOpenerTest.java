package org.learningfromexperience.agentdebugrecorder.ui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 0.5.8 (Ayan, 20 Dec 2026): a pause's Class.method:line opens the class's file. */
class SourceOpenerTest {

    @Test
    @DisplayName("U-106: a pause's class gives its file: package as folders, top-level class as the file name (inner classes and spaces dropped)")
    void classFile() {
        assertEquals("com/shopflow/order/OrderService.java", SourceOpener.classFile("com.shopflow.order.OrderService"));
        assertEquals("com/shopflow/order/OrderService.java", SourceOpener.classFile(" com.shopflow.order.OrderService$Line "));
        assertEquals("OrderService.java", SourceOpener.classFile("OrderService"));
    }

    @Test
    @DisplayName("U-112 (REC-236): a method or field the agent named opens at the line that declares it, not at a call, a return or a comment; the file's start when none is found")
    void declarationLine() {
        String text = """
                package demo;
                // priceOf( is described here
                public class PriceCalculator {
                    private static final Map<String, BigDecimal> ACTIVE = new HashMap<>();
                    BigDecimal memberPrice(BigDecimal list) {
                        return priceOf(list);
                    }
                    @Override public BigDecimal priceOf(BigDecimal list) {
                        BigDecimal rate = bestRate(list);
                        return new BigDecimal(1);
                    }
                }
                """;
        assertEquals(8, SourceOpener.declarationLine(text, "priceOf"));
        assertEquals(5, SourceOpener.declarationLine(text, "memberPrice"));
        assertEquals(4, SourceOpener.declarationLine(text, "ACTIVE"), "a field");
        assertEquals(1, SourceOpener.declarationLine(text, "bestRate"), "only called here");
        assertEquals(3, SourceOpener.declarationLine(text, "PriceCalculator"), "the class itself (REC-301)");
        assertEquals(3, SourceOpener.declarationLine("package demo;\n@Service\npublic class Shop {\n    public Shop(Clock c) {\n", "Shop"), "not its constructor");
        assertEquals(8, SourceOpener.declarationLine(text.replace("\n", "\r\n"), "priceOf"), "Windows line endings");
    }

    @Test
    @DisplayName("U-121 (REC-300): a line sent with its text is found by the text, nearest to the number: after the change, after the change was taken back, and with more lines above; the number when the text is not there or says too little")
    void nearestLine() {
        String before = "class A {\n    void a() {\n        save(order);\n    }\n}\n";
        String after = "class A {\n    // one\n    // two\n    void a() {\n        synchronized (lock) {\n            save(order);\n        }\n    }\n}\n";
        assertEquals(6, SourceOpener.nearestLine(after, 6, "save(order);"));
        assertEquals(3, SourceOpener.nearestLine(before, 6, "save(order);"), "the change was taken back");
        assertEquals(7, SourceOpener.nearestLine("// more\n" + after, 6, "save(order);"), "edited again");
        assertEquals(6, SourceOpener.nearestLine(after, 6, "store(order);"), "not there");
        assertEquals(6, SourceOpener.nearestLine(after, 6, "}"), "says too little");
        assertEquals(5, SourceOpener.nearestLine("save(order);\n\n\n\nsave(order);\n", 6, "save(order);"), "the nearest of two");
        assertEquals(6, SourceOpener.nearestLine(after.replace("\n", "\r\n"), 6, "save(order);"), "Windows line endings");
    }
}
